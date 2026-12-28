package com.ohadapps.vibechitect.core

import java.util.UUID
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin

/**
 * Local sketch-to-model engine — the heart of the one-tool Vibechitect.
 *
 * The user draws freehand strokes (S Pen or finger) on a grid, in plan
 * metres. This engine turns those strokes into the same parametric
 * [Project] the rest of the app (merge, dimensions, quantities and
 * export) already understands, instantly and on-device:
 *
 * 1. each stroke is simplified (Ramer–Douglas–Peucker) and near-axis
 *    segments are orthogonalised;
 * 2. endpoints snap to the grid and near endpoints are clustered together,
 *    so a roughly closed rectangle actually closes;
 * 3. collinear overlaps merge, T-junctions and crossings split segments,
 *    giving a clean planar wall graph;
 * 4. rooms are the bounded faces of that graph (half-edge traversal), so
 *    L-shaped and shared-wall plans work, not just rectangles;
 * 5. a short tick drawn across a wall becomes a door opening;
 * 6. walls bounding one room become external typed walls, walls shared by
 *    two rooms become partitions.
 *
 * No network and no key: the live plan + 3D preview update while the
 * pen is still moving.
 *
 * Pure Kotlin so it is unit-tested on the JVM.
 */

/**
 * One freehand stroke, points in plan metres (x east, y north).
 * [floorId] says which storey it belongs to; null means the active
 * floor, for projects saved before multi-floor sketching.
 */
data class SketchStroke(val points: List<Vec2>, val floorId: String? = null)

/** Result of interpreting a sketch: the rebuilt project plus a summary. */
data class SketchResult(
    val project: Project,
    val roomCount: Int,
    val wallCount: Int,
    val totalAreaM2: Double,
    val notes: List<String>
)

private data class Seg(val a: Vec2, val b: Vec2) {
    val length: Double get() = a.distanceTo(b)
}

private fun sketchId(prefix: String) = "$prefix-${UUID.randomUUID()}"

/** Grid the sketch snaps to, in metres. Half-metre keeps rooms honest. */
const val SKETCH_GRID_M = 0.5

/**
 * Interprets [strokes] into a parametric project derived from [base].
 * Floors, wall types, components, stairs and roofs are preserved from
 * [base]; walls and rooms on the active floor are rebuilt from the sketch.
 * Openings and dimension anchors are remapped onto matching new walls when
 * the geometry still exists, and room names survive by centroid match.
 */
fun interpretSketch(
    base: Project,
    strokes: List<SketchStroke>,
    gridM: Double = SKETCH_GRID_M
): SketchResult {
    val floorId = base.activeFloorId
    val floorHeightM = base.floors.firstOrNull { it.id == floorId }?.heightM ?: 2.8
    val notes = mutableListOf<String>()

    var segments = strokes
        .filter { it.floorId == null || it.floorId == floorId }
        .flatMap { strokeSegments(it) }
    segments = segments.map { orthogonalise(it) }
    segments = segments.map { Seg(snapToGrid(it.a, gridM), snapToGrid(it.b, gridM)) }
    segments = clusterEndpoints(segments)
    segments = segments.filter { it.length >= 0.45 }
    segments = dedupeSegments(segments)
    segments = mergeCollinear(segments)

    // Short tick across a longer wall = door. Detect before splitting so
    // the tick itself never becomes a wall.
    val doorTicks = mutableListOf<Pair<Seg, Vec2>>() // wall segment -> crossing point
    val tickSegs = mutableSetOf<Seg>()
    for (seg in segments) {
        if (seg.length !in 0.45..1.5) continue
        val host = segments.firstOrNull { other ->
            other != seg && other.length >= 2.0 &&
                angleBetweenDeg(seg, other) > 50.0 &&
                segmentIntersection(seg, other) != null
        }
        if (host != null) {
            doorTicks += host to segmentIntersection(seg, host)!!
            tickSegs += seg
        }
    }
    if (tickSegs.isNotEmpty()) {
        segments = segments.filter { it !in tickSegs }
        notes += "${tickSegs.size} door tick(s) became door openings"
    }

    segments = splitAtJunctions(segments)
    // No collinear merge here: split pieces must stay split at junctions,
    // otherwise the wall graph loses the node rooms turn at.
    segments = dedupeSegments(segments).filter { it.length >= 0.3 }

    val faces = boundedFaces(segments)
        .filter { abs(signedArea(it)) >= 0.8 }
        .sortedWith(compareBy({ it.minOf { p -> p.y } }, { it.minOf { p -> p.x } }))

    // How many rooms touch each segment decides external vs partition.
    fun faceUses(face: List<Vec2>, seg: Seg): Boolean {
        for (i in face.indices) {
            val a = face[i]; val b = face[(i + 1) % face.size]
            if ((a.approxEquals(seg.a, 1e-6) && b.approxEquals(seg.b, 1e-6)) ||
                (a.approxEquals(seg.b, 1e-6) && b.approxEquals(seg.a, 1e-6))
            ) return true
        }
        return false
    }

    val otherFloorWalls = base.walls.filter { it.floorId != floorId }
    val newWalls = segments.map { seg ->
        val touching = faces.count { faceUses(it, seg) }
        when {
            touching >= 2 -> Wall(
                id = sketchId("wall"), floorId = floorId, a = seg.a, b = seg.b,
                thicknessM = 0.10, heightM = floorHeightM, typeId = "wt-part-100"
            )
            touching == 1 -> Wall(
                id = sketchId("wall"), floorId = floorId, a = seg.a, b = seg.b,
                thicknessM = 0.30, heightM = floorHeightM, typeId = "wt-ext-300"
            )
            else -> Wall(
                id = sketchId("wall"), floorId = floorId, a = seg.a, b = seg.b,
                thicknessM = 0.15, heightM = floorHeightM, typeId = null
            )
        }
    }
    val segToWall = segments.zip(newWalls).toMap()

    val usedNames = mutableSetOf<String>()
    val newRooms = faces.mapIndexed { index, face ->
        val centroid = polygonCentroid(face)
        val keptName = base.rooms
            .filter { it.floorId == floorId && it.name !in usedNames }
            .firstOrNull { pointInPolygonInclusive(centroid, it.polygon) }
            ?.name
        val name = keptName ?: run {
            var n = index + 1
            while ("Room $n" in usedNames) n++
            "Room $n"
        }
        usedNames += name
        Room(id = sketchId("room"), floorId = floorId, name = name, polygon = face)
    }

    // Preserve openings whose wall geometry still exists (remapped), then
    // add the door ticks. Near-duplicates collapse to one opening.
    val openings = mutableListOf<Opening>()
    fun addOpeningOnce(o: Opening) {
        val dup = openings.any {
            it.wallId == o.wallId && it.type == o.type && abs(it.offsetM - o.offsetM) < 0.35
        }
        if (!dup) openings += o
    }
    for (old in base.openings) {
        val oldWall = base.walls.firstOrNull { it.id == old.wallId } ?: continue
        if (oldWall.floorId != floorId) { openings += old; continue }
        val match = newWalls.firstOrNull { wallOnSameLine(it, oldWall) } ?: continue
        val centreOnOld = pointAlong(oldWall.a, oldWall.b, old.offsetM + old.widthM / 2)
        val along = projectionAlong(match.a, match.b, centreOnOld)
        val offset = (along - old.widthM / 2).coerceIn(0.0, max(0.0, wallLength(match) - old.widthM))
        if (wallLength(match) >= old.widthM) {
            addOpeningOnce(old.copy(id = sketchId("opening"), wallId = match.id, offsetM = offset))
        }
    }
    for ((hostSeg, at) in doorTicks) {
        // The host may have been split; find the piece containing the tick.
        val host = newWalls.firstOrNull { w ->
            distancePointToSegment(at, w.a, w.b) < 0.3 &&
                projectionAlong(w.a, w.b, at) in 0.45..(wallLength(w) - 0.45)
        } ?: segToWall[hostSeg] ?: continue
        val width = 0.9
        if (wallLength(host) < width + 0.2) continue
        val offset = (projectionAlong(host.a, host.b, at) - width / 2)
            .coerceIn(0.0, wallLength(host) - width)
        addOpeningOnce(
            Opening(
                id = sketchId("opening"), wallId = host.id, type = OpeningType.DOOR,
                offsetM = offset, widthM = width, heightM = 2.1, sillM = 0.0,
                mark = "D-${(openings.count { it.type == OpeningType.DOOR } + 1).toString().padStart(2, '0')}"
            )
        )
    }

    // Remap associative dimensions onto matching walls; drop orphaned ones
    // rather than letting them lie.
    val dimensions = base.dimensions.mapNotNull { dim ->
        fun remap(anchor: DimAnchor): DimAnchor? = when (anchor.kind) {
            DimAnchorKind.WALL_END, DimAnchorKind.WALL_MID -> {
                val oldWall = base.walls.firstOrNull { it.id == anchor.wallId }
                val match = oldWall?.let { ow ->
                    newWalls.firstOrNull { wallOnSameLine(it, ow) }
                }
                match?.let { anchor.copy(wallId = it.id) }
            }
            DimAnchorKind.OPENING_CENTER ->
                if (openings.any { it.id == anchor.openingId }) anchor else null
            else -> anchor
        }
        val a = remap(dim.anchorA); val b = remap(dim.anchorB)
        if (a == null || b == null) null else dim.copy(anchorA = a, anchorB = b)
    }

    var project = base.copy(
        walls = otherFloorWalls + newWalls,
        rooms = base.rooms.filter { it.floorId != floorId } + newRooms,
        openings = openings,
        dimensions = dimensions,
        updatedAt = System.currentTimeMillis()
    )
    if (newWalls.isNotEmpty()) {
        project = runCatching { autoGrids(project, floorId) }.getOrDefault(project)
    }

    val area = newRooms.sumOf { roomArea(it) }
    if (newRooms.isNotEmpty()) {
        notes += "${newRooms.size} room(s), ${fmtM(area)} m² total"
    } else if (newWalls.isNotEmpty()) {
        notes += "Walls drawn — close a loop to make a room"
    }
    return SketchResult(project, newRooms.size, newWalls.size, area, notes)
}

/** Strokes that reproduce every floor's walls (migration / undo seed). */
fun strokesFromProject(project: Project): List<SketchStroke> =
    project.walls.map { SketchStroke(listOf(it.a, it.b), it.floorId) }

/** Demo sketch: two rooms sharing a wall, with a door tick — used by screenshots. */
fun demoStrokes(): List<SketchStroke> {
    fun wobbly(vararg pts: Pair<Double, Double>): SketchStroke {
        // Slight hand wobble so the demo looks sketched, not CAD-drawn; the
        // engine straightens it, which is exactly the point of the demo.
        val out = mutableListOf<Vec2>()
        for (i in 0 until pts.size - 1) {
            val (ax, ay) = pts[i]; val (bx, by) = pts[i + 1]
            val steps = max(2, (hypot(bx - ax, by - ay) / 0.7).toInt())
            for (s in 0 until steps) {
                val t = s.toDouble() / steps
                val wob = sin(t * 9.0 + i * 2.0) * 0.07
                val dx = bx - ax; val dy = by - ay
                val len = hypot(dx, dy).coerceAtLeast(0.001)
                out += Vec2(ax + dx * t - dy / len * wob, ay + dy * t + dx / len * wob)
            }
        }
        out += Vec2(pts.last().first, pts.last().second)
        return SketchStroke(out)
    }
    return listOf(
        // Living room outline 0,0 -> 5,4 (open side shared with kitchen)
        wobbly(0.1 to 0.1, 5.0 to 0.0, 5.1 to 4.0, 0.0 to 4.1, 0.1 to 0.1),
        // Kitchen / second room 5,0 -> 8.5,4 sharing the x=5 wall
        wobbly(5.0 to 0.0, 8.6 to 0.1, 8.5 to 4.0, 5.1 to 4.0),
        // Door tick across the shared wall
        wobbly(4.6 to 2.0, 5.5 to 2.1)
    )
}

// ---------------------------------------------------------------------------
// Stroke simplification
// ---------------------------------------------------------------------------

private fun strokeSegments(stroke: SketchStroke): List<Seg> {
    val pts = stroke.points.filter { it.isFinitePoint() }
    if (pts.size < 2) return emptyList()
    val simplified = ramerDouglasPeucker(pts, epsilon = 0.14)
    val segs = mutableListOf<Seg>()
    for (i in 0 until simplified.size - 1) {
        val seg = Seg(simplified[i], simplified[i + 1])
        if (seg.length >= 0.3) segs += seg
    }
    // Merge consecutive near-collinear segments (a long wall drawn in pieces).
    var merged = true
    while (merged && segs.size > 1) {
        merged = false
        for (i in 0 until segs.size - 1) {
            val a = segs[i]; val b = segs[i + 1]
            if (a.b.distanceTo(b.a) < 0.3 && angleBetweenDeg(a, b) < 14.0) {
                segs[i] = Seg(a.a, b.b)
                segs.removeAt(i + 1)
                merged = true
                break
            }
        }
    }
    return segs
}

private fun ramerDouglasPeucker(points: List<Vec2>, epsilon: Double): List<Vec2> {
    if (points.size < 3) return points
    val first = points.first(); val last = points.last()
    var maxDist = 0.0; var index = 0
    for (i in 1 until points.size - 1) {
        val d = distancePointToSegment(points[i], first, last)
        if (d > maxDist) { maxDist = d; index = i }
    }
    return if (maxDist > epsilon) {
        ramerDouglasPeucker(points.subList(0, index + 1), epsilon) +
            ramerDouglasPeucker(points.subList(index, points.size), epsilon).drop(1)
    } else {
        listOf(first, last)
    }
}

private fun orthogonalise(seg: Seg): Seg {
    val dx = seg.b.x - seg.a.x; val dy = seg.b.y - seg.a.y
    if (seg.length < 0.45) return seg
    val angle = abs(Math.toDegrees(atan2(dy, dx))) % 90.0
    val offAxis = min(angle, 90.0 - angle)
    if (offAxis > 20.0) return seg // a real diagonal, keep it
    return if (abs(dx) >= abs(dy)) {
        val y = (seg.a.y + seg.b.y) / 2
        Seg(Vec2(seg.a.x, y), Vec2(seg.b.x, y))
    } else {
        val x = (seg.a.x + seg.b.x) / 2
        Seg(Vec2(x, seg.a.y), Vec2(x, seg.b.y))
    }
}

private fun snapToGrid(p: Vec2, gridM: Double): Vec2 =
    Vec2(snapValue(p.x, gridM, true), snapValue(p.y, gridM, true))

/** Pulls endpoints that nearly meet onto one shared point (grid-snapped). */
private fun clusterEndpoints(segments: List<Seg>): List<Seg> {
    val points = segments.flatMap { listOf(it.a, it.b) }
    val clusters = mutableListOf<MutableList<Vec2>>()
    for (p in points) {
        val cluster = clusters.firstOrNull { c ->
            c.any { it.distanceTo(p) <= 0.45 }
        }
        if (cluster != null) cluster += p else clusters += mutableListOf(p)
    }
    fun representative(p: Vec2): Vec2 {
        val cluster = clusters.first { c -> c.any { it.distanceTo(p) < 1e-9 } }
        if (cluster.size == 1) return p
        val cx = cluster.map { it.x }.average()
        val cy = cluster.map { it.y }.average()
        return Vec2(
            round(cx / SKETCH_GRID_M) * SKETCH_GRID_M,
            round(cy / SKETCH_GRID_M) * SKETCH_GRID_M
        )
    }
    return segments.map { Seg(representative(it.a), representative(it.b)) }
}

private fun dedupeSegments(segments: List<Seg>): List<Seg> {
    val out = mutableListOf<Seg>()
    for (seg in segments) {
        val dup = out.any {
            (it.a.approxEquals(seg.a, 1e-6) && it.b.approxEquals(seg.b, 1e-6)) ||
                (it.a.approxEquals(seg.b, 1e-6) && it.b.approxEquals(seg.a, 1e-6))
        }
        if (!dup) out += seg
    }
    return out
}

/** Merges collinear overlapping/touching segments into one longer wall. */
private fun mergeCollinear(segments: List<Seg>): List<Seg> {
    val segs = segments.toMutableList()
    var changed = true
    while (changed) {
        changed = false
        outer@ for (i in segs.indices) {
            for (j in i + 1 until segs.size) {
                val merged = tryMergeCollinear(segs[i], segs[j]) ?: continue
                segs[i] = merged
                segs.removeAt(j)
                changed = true
                break@outer
            }
        }
    }
    return segs
}

private fun tryMergeCollinear(a: Seg, b: Seg): Seg? {
    if (angleBetweenDeg(a, b) > 3.0) return null
    // Both endpoints of b must lie (nearly) on a's line.
    if (distancePointToLine(b.a, a) > 0.12 || distancePointToLine(b.b, a) > 0.12) return null
    val lenA = a.length
    if (lenA < EPS) return null
    val t1 = projectionAlong(a.a, a.b, b.a)
    val t2 = projectionAlong(a.a, a.b, b.b)
    val lo = min(t1, t2); val hi = max(t1, t2)
    if (lo > lenA + 0.45 || hi < -0.45) return null // gap too large
    val start = min(0.0, lo); val end = max(lenA, hi)
    return Seg(pointAlong(a.a, a.b, start), pointAlong(a.a, a.b, end))
}

/** Splits segments at T-junctions and proper crossings. */
private fun splitAtJunctions(segments: List<Seg>): List<Seg> {
    val out = mutableListOf<Seg>()
    for (seg in segments) {
        val cuts = sortedSetOf<Double>()
        for (other in segments) {
            if (other == seg) continue
            for (p in listOf(other.a, other.b)) {
                if (distancePointToSegment(p, seg.a, seg.b) < 0.28) {
                    val t = projectionAlong(seg.a, seg.b, p)
                    if (t in 0.3..(seg.length - 0.3)) cuts += t
                }
            }
            segmentIntersection(seg, other)?.let { hit ->
                val t = projectionAlong(seg.a, seg.b, hit)
                if (t in 0.3..(seg.length - 0.3)) cuts += t
            }
        }
        val ts = (listOf(0.0) + cuts.filter { c ->
            cuts.none { it != c && abs(it - c) < 0.3 && it < c }
        } + listOf(seg.length)).sorted()
        for (i in 0 until ts.size - 1) {
            if (ts[i + 1] - ts[i] >= 0.3) {
                out += Seg(pointAlong(seg.a, seg.b, ts[i]), pointAlong(seg.a, seg.b, ts[i + 1]))
            }
        }
    }
    return out
}

// ---------------------------------------------------------------------------
// Planar faces (rooms)
// ---------------------------------------------------------------------------

/**
 * Bounded faces of the segment graph via half-edge traversal: always take
 * the next edge clockwise from the twin, which keeps the face on the left.
 * Bounded faces come out counter-clockwise (positive signed area); the
 * outer face is clockwise and discarded by the caller.
 */
private fun boundedFaces(segments: List<Seg>): List<List<Vec2>> {
    data class DirEdge(val from: Vec2, val to: Vec2)
    val edges = segments.flatMap { listOf(DirEdge(it.a, it.b), DirEdge(it.b, it.a)) }
    fun key(p: Vec2) = "${round(p.x * 1000).toLong()}:${round(p.y * 1000).toLong()}"
    val outgoing = edges.groupBy { key(it.from) }
    fun angle(e: DirEdge) = atan2(e.to.y - e.from.y, e.to.x - e.from.x)

    val visited = mutableSetOf<DirEdge>()
    val faces = mutableListOf<List<Vec2>>()
    for (start in edges) {
        if (start in visited) continue
        val cycle = mutableListOf<DirEdge>()
        var current = start
        var guard = 0
        while (current !in visited && guard++ < edges.size + 2) {
            visited += current
            cycle += current
            val outs = outgoing[key(current.to)] ?: break
            val twinAngle = atan2(current.from.y - current.to.y, current.from.x - current.to.x)
            // Predecessor of the twin in CCW order = sharpest right turn.
            val sorted = outs.sortedBy { angle(it) }
            val next = sorted.lastOrNull { angle(it) < twinAngle - 1e-9 } ?: sorted.last()
            current = next
        }
        if (cycle.size >= 3 && current == start) {
            val polygon = simplifyPolygon(cycle.map { it.from })
            if (polygon.size >= 3 && signedArea(polygon) > 0.0) faces += polygon
        }
    }
    return faces.distinctBy { face ->
        face.map { key(it) }.sorted().joinToString("|")
    }
}

private fun simplifyPolygon(raw: List<Vec2>): List<Vec2> {
    fun dedupe(pts: List<Vec2>): List<Vec2> {
        val out = pts.filterIndexed { i, pt -> i == 0 || pt.distanceTo(pts[i - 1]) > 1e-9 }
        return if (out.size > 1 && out.first().distanceTo(out.last()) < 1e-9) out.dropLast(1) else out
    }
    var pts = dedupe(raw)
    // Dangling walls make the face walk go out-and-back (a spike whose
    // neighbours are the same point); drop spike tips.
    var changed = true
    while (changed && pts.size > 3) {
        changed = false
        for (i in pts.indices) {
            val prev = pts[(i - 1 + pts.size) % pts.size]
            val next = pts[(i + 1) % pts.size]
            if (prev.distanceTo(next) < 1e-9) {
                pts = dedupe(pts.filterIndexed { j, _ -> j != i })
                changed = true
                break
            }
        }
    }
    if (pts.size < 4) return pts
    val out = mutableListOf<Vec2>()
    for (i in pts.indices) {
        val prev = pts[(i - 1 + pts.size) % pts.size]
        val cur = pts[i]
        val next = pts[(i + 1) % pts.size]
        val cross = (cur.x - prev.x) * (next.y - cur.y) - (cur.y - prev.y) * (next.x - cur.x)
        if (abs(cross) > 1e-6) out += cur
    }
    return dedupe(if (out.size >= 3) out else pts)
}

private fun signedArea(polygon: List<Vec2>): Double {
    var sum = 0.0
    for (i in polygon.indices) {
        val a = polygon[i]; val b = polygon[(i + 1) % polygon.size]
        sum += a.x * b.y - b.x * a.y
    }
    return sum / 2.0
}

// ---------------------------------------------------------------------------
// Small geometry helpers
// ---------------------------------------------------------------------------

private fun angleBetweenDeg(a: Seg, b: Seg): Double {
    val a1 = atan2(a.b.y - a.a.y, a.b.x - a.a.x)
    val a2 = atan2(b.b.y - b.a.y, b.b.x - b.a.x)
    var diff = abs(Math.toDegrees(a1 - a2)) % 180.0
    if (diff > 90.0) diff = 180.0 - diff
    return diff
}

private fun segmentIntersection(a: Seg, b: Seg): Vec2? {
    val d1x = a.b.x - a.a.x; val d1y = a.b.y - a.a.y
    val d2x = b.b.x - b.a.x; val d2y = b.b.y - b.a.y
    val denom = d1x * d2y - d1y * d2x
    if (abs(denom) < 1e-9) return null
    val t = ((b.a.x - a.a.x) * d2y - (b.a.y - a.a.y) * d2x) / denom
    val u = ((b.a.x - a.a.x) * d1y - (b.a.y - a.a.y) * d1x) / denom
    if (t !in 0.02..0.98 || u !in 0.02..0.98) return null
    return Vec2(a.a.x + d1x * t, a.a.y + d1y * t)
}

private fun distancePointToLine(p: Vec2, seg: Seg): Double {
    val dx = seg.b.x - seg.a.x; val dy = seg.b.y - seg.a.y
    val len = hypot(dx, dy)
    if (len < EPS) return p.distanceTo(seg.a)
    return abs(dy * p.x - dx * p.y + seg.b.x * seg.a.y - seg.b.y * seg.a.x) / len
}

/** Distance along a->b of the projection of [p] (metres from a). */
private fun projectionAlong(a: Vec2, b: Vec2, p: Vec2): Double {
    val dx = b.x - a.x; val dy = b.y - a.y
    val len = hypot(dx, dy)
    if (len < EPS) return 0.0
    return ((p.x - a.x) * dx + (p.y - a.y) * dy) / len
}

private fun pointAlong(a: Vec2, b: Vec2, distM: Double): Vec2 {
    val dx = b.x - a.x; val dy = b.y - a.y
    val len = hypot(dx, dy)
    if (len < EPS) return a
    return Vec2(a.x + dx / len * distM, a.y + dy / len * distM)
}

private fun wallOnSameLine(a: Wall, b: Wall): Boolean {
    val segA = Seg(a.a, a.b); val segB = Seg(b.a, b.b)
    if (angleBetweenDeg(segA, segB) > 3.0) return false
    if (distancePointToLine(b.a, segA) > 0.3 || distancePointToLine(b.b, segA) > 0.3) return false
    // Intervals must overlap.
    val t1 = projectionAlong(a.a, a.b, b.a)
    val t2 = projectionAlong(a.a, a.b, b.b)
    return max(min(t1, t2), 0.0) < min(max(t1, t2), wallLength(a))
}

/** Compass direction of a plan vector. */
internal fun compassOf(dx: Double, dy: Double): String {
    val deg = (Math.toDegrees(atan2(dy, dx)) + 360.0) % 360.0
    return when {
        deg < 45 || deg >= 315 -> "east"
        deg < 135 -> "north"
        deg < 225 -> "west"
        else -> "south"
    }
}

internal fun Vec2.rotated(deg: Double): Vec2 {
    val r = Math.toRadians(deg)
    return Vec2(x * cos(r) - y * sin(r), x * sin(r) + y * cos(r))
}
