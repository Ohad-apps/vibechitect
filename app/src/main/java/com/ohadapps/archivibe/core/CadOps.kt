package com.ohadapps.vibechitect.core

import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Professional CAD operations: Boolean union (Pathfinder-style merge),
 * auto-merge, room move/duplicate/mirror/offset/split/array, align and
 * distribute, wall trim/extend/split, object snap and measurement.
 * Pure Kotlin so everything is unit-testable on the JVM.
 */

private fun cadId(prefix: String) = "$prefix-${UUID.randomUUID()}"
private fun Project.touch() = copy(updatedAt = System.currentTimeMillis())

// ---------------------------------------------------------------- polygon

fun polygonCentroid(poly: List<Vec2>): Vec2 =
    if (poly.isEmpty()) Vec2(0.0, 0.0)
    else Vec2(poly.map { it.x }.average(), poly.map { it.y }.average())

fun pointInPolygonInclusive(pt: Vec2, poly: List<Vec2>): Boolean {
    if (poly.size < 3) return false
    for (i in poly.indices) {
        if (distancePointToSegment(pt, poly[i], poly[(i + 1) % poly.size]) < 1e-7) return true
    }
    var inside = false
    var j = poly.lastIndex
    for (i in poly.indices) {
        val a = poly[i]; val b = poly[j]
        if ((a.y > pt.y) != (b.y > pt.y) &&
            pt.x < (b.x - a.x) * (pt.y - a.y) / (b.y - a.y) + a.x) inside = !inside
        j = i
    }
    return inside
}

private fun keyOf(v: Vec2) = "${Math.round(v.x * 1e6)},${Math.round(v.y * 1e6)}"

/**
 * Boolean union of two or more simple polygons (Pathfinder Unite).
 * Edges are split at every vertex-on-edge and crossing, opposite directed
 * sub-edges (shared borders) cancel, and the remaining boundary is traced.
 * Adjacent rooms of different sizes produce the stepped outline.
 * Returns the outer loop, or null when the polygons do not touch/overlap
 * into a single region.
 */
fun unionPolygons(polys: List<List<Vec2>>): List<Vec2>? {
    val clean = polys.filter { it.size >= 3 }
    if (clean.isEmpty()) return null
    if (clean.size == 1) return clean.first()
    // Normalise winding to CCW so shared borders run in opposite directions.
    fun signedArea(p: List<Vec2>): Double {
        var s = 0.0
        for (i in p.indices) { val a = p[i]; val b = p[(i + 1) % p.size]; s += a.x * b.y - b.x * a.y }
        return s / 2.0
    }
    val ccw = clean.map { if (signedArea(it) < 0) it.reversed() else it }
    val edges = mutableListOf<Pair<Vec2, Vec2>>()
    ccw.forEach { p -> for (i in p.indices) edges += p[i] to p[(i + 1) % p.size] }
    val vertices = ccw.flatten()

    fun splitPoints(a: Vec2, b: Vec2): List<Vec2> {
        val pts = mutableListOf(a, b)
        val dx = b.x - a.x; val dy = b.y - a.y
        val lenSq = dx * dx + dy * dy
        if (lenSq < EPS) return pts
        fun addIfOn(p: Vec2) {
            val t = ((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq
            if (t in 0.000001..0.999999 &&
                distancePointToSegment(p, a, b) < 1e-7) pts += p
        }
        vertices.forEach(::addIfOn)
        for ((c, d) in edges) {
            // Proper crossing of a-b with c-d.
            val d1x = dx; val d1y = dy; val d2x = d.x - c.x; val d2y = d.y - c.y
            val denom = d1x * d2y - d1y * d2x
            if (abs(denom) < EPS) continue
            val t = ((c.x - a.x) * d2y - (c.y - a.y) * d2x) / denom
            val u = ((c.x - a.x) * d1y - (c.y - a.y) * d1x) / denom
            if (t in 0.000001..0.999999 && u in 0.000001..0.999999) {
                pts += Vec2(a.x + t * dx, a.y + t * dy)
            }
        }
        return pts.distinctBy { keyOf(it) }
            .sortedBy { hypot(it.x - a.x, it.y - a.y) }
    }

    val directed = mutableListOf<Pair<Vec2, Vec2>>()
    for ((a, b) in edges) {
        val pts = splitPoints(a, b)
        for (i in 0 until pts.size - 1) {
            if (pts[i].distanceTo(pts[i + 1]) > 1e-9) directed += pts[i] to pts[i + 1]
        }
    }
    // Cancel opposite pairs (shared internal borders).
    val remaining = directed.toMutableList()
    var i = 0
    while (i < remaining.size) {
        val e = remaining[i]
        val j = remaining.indexOfFirst {
            it.first.approxEquals(e.second, 1e-6) && it.second.approxEquals(e.first, 1e-6)
        }
        if (j >= 0 && j != i) {
            val hi = max(i, j); val lo = min(i, j)
            remaining.removeAt(hi); remaining.removeAt(lo)
            i = 0
        } else i++
    }
    if (remaining.isEmpty()) return null
    // Trace loops; keep the largest (outer) loop.
    val byStart = remaining.groupBy { keyOf(it.first) }
    val used = BooleanArray(remaining.size)
    var best: List<Vec2>? = null
    var bestArea = -1.0
    for (start in remaining.indices) {
        if (used[start]) continue
        val loop = mutableListOf<Vec2>()
        var idx = start
        while (!used[idx]) {
            used[idx] = true
            val e = remaining[idx]
            loop += e.first
            val nexts = byStart[keyOf(e.second)].orEmpty()
            val nextIdx = nexts.map { remaining.indexOf(it) }.firstOrNull { !used[it] }
                ?: break
            idx = nextIdx
        }
        if (loop.size >= 3) {
            val area = abs(signedArea(loop))
            if (area > bestArea) { bestArea = area; best = loop }
        }
    }
    val result = best ?: return null
    // Drop collinear points for a clean outline.
    val simplified = result.filterIndexed { idx, p ->
        val prev = result[(idx - 1 + result.size) % result.size]
        val next = result[(idx + 1) % result.size]
        val cross = (p.x - prev.x) * (next.y - p.y) - (p.y - prev.y) * (next.x - p.x)
        abs(cross) > 1e-9
    }
    return if (simplified.size >= 3) simplified else result
}

/** True when two rooms share a border segment or overlap. */
fun roomsTouch(a: Room, b: Room): Boolean =
    unionPolygons(listOf(a.polygon, b.polygon)) != null &&
        roomArea(a.copy(polygon = unionPolygons(listOf(a.polygon, b.polygon))!!)) <
        roomArea(a) + roomArea(b) - 1e-6

// ---------------------------------------------------------------- merge

/**
 * Pathfinder-style merge of [roomIds] into one room with the union outline.
 * Walls strictly inside the union (the shared borders) and their openings
 * are removed; missing boundary walls are created.
 */
fun mergeRooms(p: Project, roomIds: Collection<String>): Project {
    val rooms = p.rooms.filter { it.id in roomIds }
    require(rooms.size >= 2) { "Select at least two rooms to merge" }
    require(rooms.map { it.floorId }.distinct().size == 1) {
        "Rooms on different floors cannot merge"
    }
    require(roomsTouchAny(rooms) || roomsOverlap(rooms)) {
        "Rooms do not touch, so they cannot merge"
    }
    val union = unionPolygons(rooms.map { it.polygon })
        ?: throw IllegalArgumentException("Rooms do not touch, so they cannot merge")
    val floorId = rooms.first().floorId
    fun onBoundary(w: Wall): Boolean =
        (0..10).all { k ->
            val t = k / 10.0
            val pt = Vec2(w.a.x + (w.b.x - w.a.x) * t, w.a.y + (w.b.y - w.a.y) * t)
            union.indices.any { i ->
                distancePointToSegment(pt, union[i], union[(i + 1) % union.size]) < 1e-6
            }
        }
    val keptWalls = p.walls.filter { w ->
        w.floorId != floorId || onBoundary(w) ||
            !pointInPolygonInclusive(
                Vec2((w.a.x + w.b.x) / 2, (w.a.y + w.b.y) / 2), union)
    }
    val keptIds = keptWalls.map { it.id }.toSet()
    var walls = keptWalls
    for (i in union.indices) {
        val a = union[i]; val b = union[(i + 1) % union.size]
        val covered = walls.any { w ->
            w.floorId == floorId &&
                distancePointToSegment(a, w.a, w.b) < 1e-6 &&
                distancePointToSegment(b, w.a, w.b) < 1e-6
        }
        if (!covered) walls = walls + Wall(cadId("wall"), floorId, a, b)
    }
    val merged = Room(
        id = cadId("room"), floorId = floorId,
        name = rooms.joinToString(" + ") { it.name }.take(60),
        polygon = union, layer = rooms.first().layer, groupId = rooms.first().groupId
    )
    return p.copy(
        walls = walls,
        openings = p.openings.filter { it.wallId in keptIds },
        rooms = p.rooms.filter { it.id !in roomIds } + merged
    ).touch()
}

private fun roomsOverlap(rooms: List<Room>): Boolean {
    for (i in rooms.indices) for (j in i + 1 until rooms.size) {
        val a = rooms[i].polygon; val b = rooms[j].polygon
        if (a.any { pointInPolygonInclusive(it, b) } ||
            b.any { pointInPolygonInclusive(it, a) }) return true
        for (x in a.indices) for (y in b.indices) {
            if (segmentsProperlyIntersect(
                    a[x], a[(x + 1) % a.size], b[y], b[(y + 1) % b.size])) return true
        }
    }
    return false
}

private fun roomsTouchAny(rooms: List<Room>): Boolean {
    for (i in rooms.indices) for (j in i + 1 until rooms.size) {
        val a = rooms[i].polygon; val b = rooms[j].polygon
        for (x in a.indices) for (y in b.indices) {
            val a1 = a[x]; val a2 = a[(x + 1) % a.size]
            val b1 = b[y]; val b2 = b[(y + 1) % b.size]
            if (distancePointToSegment(a1, b1, b2) < 1e-6 &&
                distancePointToSegment(a2, b1, b2) < 1e-6) return true
        }
    }
    return false
}

/** Union outline of every touching cluster on a floor (for Auto Merge). */
fun autoMergeOutlines(p: Project, floorId: String): List<List<Vec2>> {
    val rooms = p.rooms.filter { it.floorId == floorId }
    val clusters = mutableListOf<MutableList<Room>>()
    for (room in rooms) {
        val cluster = clusters.firstOrNull { c -> c.any { roomsTouchAny(listOf(it, room)) } }
        if (cluster != null) cluster += room else clusters += mutableListOf(room)
    }
    return clusters.filter { it.size > 1 }
        .mapNotNull { unionPolygons(it.map { r -> r.polygon }) }
}

/** Walls hidden by Auto Merge: shared borders between touching rooms. */
fun autoMergeHiddenWallIds(p: Project, floorId: String): Set<String> {
    if (!p.autoMerge) return emptySet()
    val outlines = autoMergeOutlines(p, floorId)
    if (outlines.isEmpty()) return emptySet()
    return p.walls.filter { w ->
        w.floorId == floorId && outlines.any { union ->
            val mid = Vec2((w.a.x + w.b.x) / 2, (w.a.y + w.b.y) / 2)
            pointInPolygonInclusive(mid, union) &&
                union.indices.none { i ->
                    distancePointToSegment(mid, union[i], union[(i + 1) % union.size]) < 1e-6
                }
        }
    }.map { it.id }.toSet()
}

fun setAutoMerge(p: Project, on: Boolean): Project = p.copy(autoMerge = on).touch()

// ---------------------------------------------------------------- room ops

/** Moves one room (and its own walls). Shared walls stay with the neighbour
 *  and a fresh wall is created for the moved room, so merged neighbours can
 *  still be moved apart individually. */
fun moveRoom(p: Project, roomId: String, dx: Double, dy: Double): Project {
    val room = p.rooms.firstOrNull { it.id == roomId }
        ?: throw IllegalArgumentException("Room not found: $roomId")
    require(room.layer !in p.lockedLayers) { "Layer \"${room.layer}\" is locked" }
    fun onBoundary(w: Wall, poly: List<Vec2>) =
        poly.indices.any { i ->
            val a = poly[i]; val b = poly[(i + 1) % poly.size]
            distancePointToSegment(w.a, a, b) < 1e-6 &&
                distancePointToSegment(w.b, a, b) < 1e-6
        }
    var walls = p.walls
    for (w in p.walls.filter { it.floorId == room.floorId && onBoundary(it, room.polygon) }) {
        val shared = p.rooms.any { other ->
            other.id != roomId && other.floorId == room.floorId && onBoundary(w, other.polygon)
        }
        val moved = w.copy(a = Vec2(w.a.x + dx, w.a.y + dy), b = Vec2(w.b.x + dx, w.b.y + dy))
        walls = if (shared) walls + moved.copy(id = cadId("wall"))
        else walls.map { if (it.id == w.id) moved else it }
    }
    val movedRoom = room.copy(polygon = room.polygon.map { Vec2(it.x + dx, it.y + dy) })
    return p.copy(walls = walls, rooms = p.rooms.map { if (it.id == roomId) movedRoom else it }).touch()
}

private fun copyRoomAt(p: Project, room: Room, transform: (Vec2) -> Vec2, name: String): Project {
    val poly = room.polygon.map(transform)
    var walls = p.walls
    for (i in poly.indices) {
        val a = poly[i]; val b = poly[(i + 1) % poly.size]
        val candidate = Wall(cadId("wall"), room.floorId, a, b, layer = room.layer)
        if (walls.none { sameSegment(it, candidate) }) walls = walls + candidate
    }
    val copy = room.copy(id = cadId("room"), name = name, polygon = poly)
    return p.copy(walls = walls, rooms = p.rooms + copy).touch()
}

fun duplicateRoom(p: Project, roomId: String, dx: Double = 1.0, dy: Double = 1.0): Project {
    val room = p.rooms.firstOrNull { it.id == roomId }
        ?: throw IllegalArgumentException("Room not found: $roomId")
    return copyRoomAt(p, room, { Vec2(it.x + dx, it.y + dy) }, room.name + " copy")
}

/** Rectangular array of copies (cols x rows, spaced by room size + gap). */
fun arrayRoom(p: Project, roomId: String, cols: Int, rows: Int, gapM: Double = 0.5): Project {
    val room = p.rooms.firstOrNull { it.id == roomId }
        ?: throw IllegalArgumentException("Room not found: $roomId")
    require(cols in 1..10 && rows in 1..10) { "Array size must be 1..10" }
    val xs = room.polygon.map { it.x }; val ys = room.polygon.map { it.y }
    val stepX = (xs.max() - xs.min()) + gapM
    val stepY = (ys.max() - ys.min()) + gapM
    var next = p
    for (r in 0 until rows) for (c in 0 until cols) {
        if (r == 0 && c == 0) continue
        val base = next.rooms.first { it.id == roomId }
        next = copyRoomAt(next, base,
            { Vec2(it.x + c * stepX, it.y + r * stepY) }, "${room.name} ${r * cols + c + 1}")
    }
    return next
}

/** Mirror a room across a vertical (or horizontal) axis through its centre,
 *  replacing it in place. */
fun mirrorRoom(p: Project, roomId: String, vertical: Boolean = true): Project {
    val room = p.rooms.firstOrNull { it.id == roomId }
        ?: throw IllegalArgumentException("Room not found: $roomId")
    val c = polygonCentroid(room.polygon)
    val mirrored = room.polygon.map {
        if (vertical) Vec2(2 * c.x - it.x, it.y) else Vec2(it.x, 2 * c.y - it.y)
    }
    return replaceRoomPolygon(p, room, mirrored)
}

/** Offset a room outline outward (positive) or inward by [distanceM]. */
fun offsetRoom(p: Project, roomId: String, distanceM: Double): Project {
    val room = p.rooms.firstOrNull { it.id == roomId }
        ?: throw IllegalArgumentException("Room not found: $roomId")
    val poly = room.polygon
    val centroid = polygonCentroid(poly)
    // Move each vertex away from / towards the centroid along its bisector;
    // exact for rectangles, a clean approximation for other convex rooms.
    val offset = poly.map { v ->
        val dx = v.x - centroid.x; val dy = v.y - centroid.y
        val len = hypot(dx, dy).coerceAtLeast(1e-6)
        val xs = poly.map { it.x }; val ys = poly.map { it.y }
        val isRect = poly.size == 4
        if (isRect) Vec2(
            v.x + (if (v.x <= centroid.x) -distanceM else distanceM),
            v.y + (if (v.y <= centroid.y) -distanceM else distanceM)
        ) else Vec2(v.x + dx / len * distanceM, v.y + dy / len * distanceM)
    }
    require(roomArea(room.copy(polygon = offset)) > 0.05) { "Offset would collapse the room" }
    return replaceRoomPolygon(p, room, offset)
}

private fun replaceRoomPolygon(p: Project, room: Room, polygon: List<Vec2>): Project {
    fun onBoundary(w: Wall, poly: List<Vec2>) = poly.indices.any { i ->
        val a = poly[i]; val b = poly[(i + 1) % poly.size]
        distancePointToSegment(w.a, a, b) < 1e-6 && distancePointToSegment(w.b, a, b) < 1e-6
    }
    val removed = p.walls.filter {
        it.floorId == room.floorId && onBoundary(it, room.polygon) &&
            p.rooms.none { o -> o.id != room.id && o.floorId == room.floorId && onBoundary(it, o.polygon) }
    }.map { it.id }.toSet()
    var walls = p.walls.filter { it.id !in removed }
    for (i in polygon.indices) {
        val candidate = Wall(cadId("wall"), room.floorId,
            polygon[i], polygon[(i + 1) % polygon.size], layer = room.layer)
        if (walls.none { sameSegment(it, candidate) }) walls = walls + candidate
    }
    return p.copy(
        walls = walls,
        openings = p.openings.filter { it.wallId !in removed },
        rooms = p.rooms.map { if (it.id == room.id) it.copy(polygon = polygon) else it }
    ).touch()
}

/** Split a rectangular room into two along a vertical/horizontal centre line. */
fun splitRoom(p: Project, roomId: String, vertical: Boolean = true): Project {
    val room = p.rooms.firstOrNull { it.id == roomId }
        ?: throw IllegalArgumentException("Room not found: $roomId")
    val xs = room.polygon.map { it.x }; val ys = room.polygon.map { it.y }
    val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
    require(room.polygon.size == 4) { "Split works on rectangular rooms" }
    val halves: List<List<Vec2>>
    val divider: Wall
    if (vertical) {
        val mid = (minX + maxX) / 2
        halves = listOf(
            listOf(Vec2(minX, minY), Vec2(mid, minY), Vec2(mid, maxY), Vec2(minX, maxY)),
            listOf(Vec2(mid, minY), Vec2(maxX, minY), Vec2(maxX, maxY), Vec2(mid, maxY)))
        divider = Wall(cadId("wall"), room.floorId, Vec2(mid, minY), Vec2(mid, maxY))
    } else {
        val mid = (minY + maxY) / 2
        halves = listOf(
            listOf(Vec2(minX, minY), Vec2(maxX, minY), Vec2(maxX, mid), Vec2(minX, mid)),
            listOf(Vec2(minX, mid), Vec2(maxX, mid), Vec2(maxX, maxY), Vec2(minX, maxY)))
        divider = Wall(cadId("wall"), room.floorId, Vec2(minX, mid), Vec2(maxX, mid))
    }
    var next = p.copy(rooms = p.rooms.filter { it.id != roomId })
    if (next.walls.none { sameSegment(it, divider) }) next = next.copy(walls = next.walls + divider)
    halves.forEachIndexed { i, poly ->
        next = next.copy(rooms = next.rooms + room.copy(
            id = cadId("room"), name = "${room.name} ${'A' + i}", polygon = poly))
    }
    return next.touch()
}

enum class AlignMode { LEFT, RIGHT, TOP, BOTTOM, CENTER_X, CENTER_Y }

fun alignRooms(p: Project, roomIds: Collection<String>, mode: AlignMode): Project {
    val rooms = p.rooms.filter { it.id in roomIds }
    require(rooms.size >= 2) { "Select at least two rooms to align" }
    fun bounds(r: Room): DoubleArray {
        val xs = r.polygon.map { it.x }; val ys = r.polygon.map { it.y }
        return doubleArrayOf(xs.min(), ys.min(), xs.max(), ys.max())
    }
    val all = rooms.map(::bounds)
    val target = when (mode) {
        AlignMode.LEFT -> all.minOf { it[0] }; AlignMode.RIGHT -> all.maxOf { it[2] }
        AlignMode.BOTTOM -> all.minOf { it[1] }; AlignMode.TOP -> all.maxOf { it[3] }
        AlignMode.CENTER_X -> all.map { (it[0] + it[2]) / 2 }.average()
        AlignMode.CENTER_Y -> all.map { (it[1] + it[3]) / 2 }.average()
    }
    var next = p
    for (room in rooms) {
        val b = bounds(room)
        val dx = when (mode) {
            AlignMode.LEFT -> target - b[0]; AlignMode.RIGHT -> target - b[2]
            AlignMode.CENTER_X -> target - (b[0] + b[2]) / 2; else -> 0.0
        }
        val dy = when (mode) {
            AlignMode.BOTTOM -> target - b[1]; AlignMode.TOP -> target - b[3]
            AlignMode.CENTER_Y -> target - (b[1] + b[3]) / 2; else -> 0.0
        }
        if (abs(dx) > 1e-9 || abs(dy) > 1e-9) next = moveRoom(next, room.id, dx, dy)
    }
    return next
}

/** Evenly distribute room centres along X (or Y). */
fun distributeRooms(p: Project, roomIds: Collection<String>, horizontal: Boolean = true): Project {
    val rooms = p.rooms.filter { it.id in roomIds }
    require(rooms.size >= 3) { "Select at least three rooms to distribute" }
    val centres = rooms.map { it to polygonCentroid(it.polygon) }
    val sorted = centres.sortedBy { if (horizontal) it.second.x else it.second.y }
    val first = if (horizontal) sorted.first().second.x else sorted.first().second.y
    val last = if (horizontal) sorted.last().second.x else sorted.last().second.y
    var next = p
    sorted.forEachIndexed { i, (room, centre) ->
        val target = first + (last - first) * i / (sorted.size - 1)
        val d = target - (if (horizontal) centre.x else centre.y)
        if (abs(d) > 1e-9) {
            next = if (horizontal) moveRoom(next, room.id, d, 0.0)
            else moveRoom(next, room.id, 0.0, d)
        }
    }
    return next
}

fun groupRooms(p: Project, roomIds: Collection<String>, groupId: String?): Project =
    p.copy(rooms = p.rooms.map { if (it.id in roomIds) it.copy(groupId = groupId) else it }).touch()

fun setLayerHidden(p: Project, layer: String, hidden: Boolean): Project =
    p.copy(hiddenLayers = if (hidden) p.hiddenLayers + layer else p.hiddenLayers - layer).touch()

fun setLayerLocked(p: Project, layer: String, locked: Boolean): Project =
    p.copy(lockedLayers = if (locked) p.lockedLayers + layer else p.lockedLayers - layer).touch()

// ---------------------------------------------------------------- wall ops

/** Split a wall at parameter [t] (0..1). Openings stay with their half. */
fun splitWall(p: Project, wallId: String, t: Double = 0.5): Project {
    val wall = p.walls.firstOrNull { it.id == wallId }
        ?: throw IllegalArgumentException("Wall not found: $wallId")
    require(t in 0.05..0.95) { "Split point must be inside the wall" }
    val mid = Vec2(wall.a.x + (wall.b.x - wall.a.x) * t, wall.a.y + (wall.b.y - wall.a.y) * t)
    val len = wallLength(wall)
    val first = wall.copy(b = mid)
    val second = wall.copy(id = cadId("wall"), a = mid)
    val openings = p.openings.map { o ->
        when {
            o.wallId != wallId -> o
            o.offsetM + o.widthM <= len * t + 1e-9 -> o
            o.offsetM >= len * t - 1e-9 -> o.copy(wallId = second.id, offsetM = o.offsetM - len * t)
            else -> throw IllegalArgumentException("An opening crosses the split point")
        }
    }
    return p.copy(
        walls = p.walls.flatMap { if (it.id == wallId) listOf(first, second) else listOf(it) },
        openings = openings
    ).touch()
}

private fun lineIntersection(a: Vec2, b: Vec2, c: Vec2, d: Vec2): Vec2? {
    val d1x = b.x - a.x; val d1y = b.y - a.y
    val d2x = d.x - c.x; val d2y = d.y - c.y
    val denom = d1x * d2y - d1y * d2x
    if (abs(denom) < EPS) return null
    val t = ((c.x - a.x) * d2y - (c.y - a.y) * d2x) / denom
    return Vec2(a.x + t * d1x, a.y + t * d1y)
}

/** Extend a wall's far end to the nearest crossing wall line. */
fun extendWall(p: Project, wallId: String): Project {
    val wall = p.walls.firstOrNull { it.id == wallId }
        ?: throw IllegalArgumentException("Wall not found: $wallId")
    val dir = Vec2(wall.b.x - wall.a.x, wall.b.y - wall.a.y)
    val len = hypot(dir.x, dir.y).coerceAtLeast(1e-9)
    var best: Vec2? = null; var bestDist = Double.MAX_VALUE
    for (other in p.walls) {
        if (other.id == wallId || other.floorId != wall.floorId) continue
        val hit = lineIntersection(wall.a, wall.b, other.a, other.b) ?: continue
        val along = ((hit.x - wall.a.x) * dir.x + (hit.y - wall.a.y) * dir.y) / len
        if (along > len + 1e-6 && along < bestDist) { bestDist = along; best = hit }
    }
    val target = best ?: throw IllegalArgumentException("No wall to extend to")
    return p.copy(walls = p.walls.map { if (it.id == wallId) it.copy(b = target) else it }).touch()
}

/** Trim a wall's far end back to the nearest crossing wall. */
fun trimWall(p: Project, wallId: String): Project {
    val wall = p.walls.firstOrNull { it.id == wallId }
        ?: throw IllegalArgumentException("Wall not found: $wallId")
    val dir = Vec2(wall.b.x - wall.a.x, wall.b.y - wall.a.y)
    val len = hypot(dir.x, dir.y).coerceAtLeast(1e-9)
    var best: Vec2? = null; var bestAlong = -1.0
    for (other in p.walls) {
        if (other.id == wallId || other.floorId != wall.floorId) continue
        val hit = lineIntersection(wall.a, wall.b, other.a, other.b) ?: continue
        if (distancePointToSegment(hit, other.a, other.b) > 1e-6) continue
        val along = ((hit.x - wall.a.x) * dir.x + (hit.y - wall.a.y) * dir.y) / len
        if (along in 0.05..(len - 0.05) && along > bestAlong) { bestAlong = along; best = hit }
    }
    val target = best ?: throw IllegalArgumentException("No crossing wall to trim to")
    val openings = p.openings.filter {
        it.wallId != wallId || it.offsetM + it.widthM <= bestAlong + 1e-9
    }
    return p.copy(
        walls = p.walls.map { if (it.id == wallId) it.copy(b = target) else it },
        openings = openings
    ).touch()
}

// ---------------------------------------------------------------- snap/measure

enum class SnapKind { ENDPOINT, MIDPOINT, CENTER, INTERSECTION, GRID }
data class SnapResult(val point: Vec2, val kind: SnapKind)

/** Object snap: endpoint > intersection > midpoint > centre > grid. */
fun snapPoint(p: Project, floorId: String, raw: Vec2, radiusM: Double = 0.35): SnapResult {
    val walls = p.walls.filter { it.floorId == floorId }
    walls.flatMap { listOf(it.a, it.b) }.minByOrNull { it.distanceTo(raw) }
        ?.takeIf { it.distanceTo(raw) <= radiusM }
        ?.let { return SnapResult(it, SnapKind.ENDPOINT) }
    var bestHit: Vec2? = null; var bestDist = radiusM
    for (i in walls.indices) for (j in i + 1 until walls.size) {
        val hit = lineIntersection(walls[i].a, walls[i].b, walls[j].a, walls[j].b) ?: continue
        if (distancePointToSegment(hit, walls[i].a, walls[i].b) > 1e-6) continue
        if (distancePointToSegment(hit, walls[j].a, walls[j].b) > 1e-6) continue
        val d = hit.distanceTo(raw)
        if (d <= bestDist) { bestDist = d; bestHit = hit }
    }
    bestHit?.let { return SnapResult(it, SnapKind.INTERSECTION) }
    walls.map { Vec2((it.a.x + it.b.x) / 2, (it.a.y + it.b.y) / 2) }
        .minByOrNull { it.distanceTo(raw) }
        ?.takeIf { it.distanceTo(raw) <= radiusM }
        ?.let { return SnapResult(it, SnapKind.MIDPOINT) }
    p.rooms.filter { it.floorId == floorId }.map { polygonCentroid(it.polygon) }
        .minByOrNull { it.distanceTo(raw) }
        ?.takeIf { it.distanceTo(raw) <= radiusM }
        ?.let { return SnapResult(it, SnapKind.CENTER) }
    return SnapResult(
        Vec2(snapValue(raw.x, p.gridM / 10.0, p.snap), snapValue(raw.y, p.gridM / 10.0, p.snap)),
        SnapKind.GRID
    )
}

fun measureDistance(a: Vec2, b: Vec2): Double = a.distanceTo(b)
fun measureArea(poly: List<Vec2>): Double =
    roomArea(Room("measure", "", "measure", poly))
