package com.ohadapps.vibechitect.core

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

/**
 * Professional snap + inference (spec ch. 6): endpoint / midpoint / centre /
 * intersection / perpendicular / nearest-on-wall / grid-axis / alignment /
 * polar, each with a glyph kind and a plain-language reason such as
 * "Aligned with Room 1 north wall". Ranking is type priority, then distance.
 * Ortho and polar locks constrain the raw point before candidate search.
 */

enum class InferenceKind {
    ENDPOINT, INTERSECTION, MIDPOINT, CENTER, PERPENDICULAR,
    GRID_AXIS, ALIGNMENT, NEAREST, POLAR, GRID, NONE
}

data class Inference(
    val point: Vec2,
    val kind: InferenceKind,
    val reason: String,
    /** Guide line to draw (from, to), when the inference has a direction. */
    val guideFrom: Vec2? = null,
    val guideTo: Vec2? = null,
    val angleDeg: Double? = null
)

private data class Candidate(
    val point: Vec2,
    val kind: InferenceKind,
    val reason: String,
    val priority: Int,
    val distance: Double,
    val guideFrom: Vec2? = null,
    val guideTo: Vec2? = null
)

/** Applies ortho (H/V) or polar (angle increment) lock around [anchor]. */
fun applyAngleLock(
    anchor: Vec2, raw: Vec2, ortho: Boolean, polarIncrementDeg: Double?
): Vec2 {
    val dx = raw.x - anchor.x
    val dy = raw.y - anchor.y
    if (hypot(dx, dy) < 1e-9) return raw
    if (ortho) {
        return if (abs(dx) >= abs(dy)) Vec2(raw.x, anchor.y) else Vec2(anchor.x, raw.y)
    }
    if (polarIncrementDeg != null && polarIncrementDeg > 0.0) {
        val len = hypot(dx, dy)
        val ang = atan2(dy, dx)
        val step = Math.toRadians(polarIncrementDeg)
        val snapped = round(ang / step) * step
        // Only lock when reasonably close to an increment (within 4 degrees).
        if (abs(ang - snapped) <= Math.toRadians(4.0)) {
            return Vec2(anchor.x + cos(snapped) * len, anchor.y + sin(snapped) * len)
        }
    }
    return raw
}

/**
 * Finds the strongest inference for [raw] on [floorId]. [anchor] is the
 * gesture start (enables perpendicular + angle locks + alignment reasons).
 * [radiusM] is the snap radius in model metres (caller converts from dp).
 */
fun inferSnap(
    p: Project,
    floorId: String,
    rawInput: Vec2,
    anchor: Vec2? = null,
    radiusM: Double = 0.35,
    ortho: Boolean = false,
    polarIncrementDeg: Double? = 15.0
): Inference {
    val raw = if (anchor != null) applyAngleLock(anchor, rawInput, ortho, polarIncrementDeg)
    else rawInput
    val walls = p.walls.filter { it.floorId == floorId }
    val candidates = mutableListOf<Candidate>()

    fun add(
        point: Vec2, kind: InferenceKind, reason: String, priority: Int,
        guideFrom: Vec2? = null, guideTo: Vec2? = null, radius: Double = radiusM
    ) {
        val d = hypot(point.x - raw.x, point.y - raw.y)
        if (d <= radius) {
            candidates += Candidate(point, kind, reason, priority, d, guideFrom, guideTo)
        }
    }

    // Endpoints / graph nodes.
    val nodes = wallGraph(p, floorId)
    for (node in nodes) {
        val junction = node.wallIds.size >= 2
        add(
            node.point, InferenceKind.ENDPOINT,
            if (junction) "Endpoint — junction of ${node.wallIds.size} walls" else "Endpoint",
            priority = 0
        )
    }
    // Intersections of wall centrelines.
    for (i in walls.indices) for (j in i + 1 until walls.size) {
        val hit = segmentIntersection(walls[i].a, walls[i].b, walls[j].a, walls[j].b)
            ?: continue
        add(hit, InferenceKind.INTERSECTION, "Intersection of two walls", priority = 1)
    }
    // Midpoints + opening centres.
    for (w in walls) {
        add(
            Vec2((w.a.x + w.b.x) / 2, (w.a.y + w.b.y) / 2),
            InferenceKind.MIDPOINT, "Midpoint of wall", priority = 2
        )
    }
    for (o in p.openings) {
        val w = walls.firstOrNull { it.id == o.wallId } ?: continue
        val len = wallLength(w).coerceAtLeast(1e-9)
        val t = (o.offsetM + o.widthM / 2.0) / len
        add(
            Vec2(w.a.x + (w.b.x - w.a.x) * t, w.a.y + (w.b.y - w.a.y) * t),
            InferenceKind.MIDPOINT,
            "Centre of ${if (o.type == OpeningType.DOOR) "door" else "window"}",
            priority = 2
        )
    }
    // Centres: rooms and components.
    for (room in p.rooms.filter { it.floorId == floorId }) {
        if (room.polygon.size >= 3) {
            add(polygonCentroid(room.polygon), InferenceKind.CENTER,
                "Centre of ${room.name}", priority = 3)
        }
    }
    for (inst in p.components.filter { it.floorId == floorId }) {
        val type = p.componentTypeOf(inst)
        add(inst.at, InferenceKind.CENTER,
            "Centre of ${type?.name ?: "component"}", priority = 3)
    }
    // Perpendicular foot from anchor onto each wall.
    if (anchor != null) {
        for (w in walls) {
            val foot = projectOnSegment(anchor, w.a, w.b) ?: continue
            if (hypot(foot.x - anchor.x, foot.y - anchor.y) < 0.05) continue
            add(foot, InferenceKind.PERPENDICULAR, "Perpendicular to wall",
                priority = 4, guideFrom = anchor, guideTo = foot)
        }
    }
    // Grid axes (lines, plus axis intersections via endpoint-like points).
    for (g in p.gridAxes) {
        val point = if (g.vertical) Vec2(g.positionM, raw.y) else Vec2(raw.x, g.positionM)
        add(point, InferenceKind.GRID_AXIS, "On grid ${g.label}", priority = 5,
            guideFrom = if (g.vertical) Vec2(g.positionM, raw.y - 1.0) else Vec2(raw.x - 1.0, g.positionM),
            guideTo = if (g.vertical) Vec2(g.positionM, raw.y + 1.0) else Vec2(raw.x + 1.0, g.positionM))
    }
    for (gv in p.gridAxes.filter { it.vertical }) {
        for (gh in p.gridAxes.filter { !it.vertical }) {
            add(Vec2(gv.positionM, gh.positionM), InferenceKind.INTERSECTION,
                "Grid ${gv.label}/${gh.label} intersection", priority = 1)
        }
    }
    // Alignment: same x or y as a node, with a reasoned room-wall name.
    for (node in nodes) {
        if (abs(node.point.y - raw.y) <= radiusM && abs(node.point.x - raw.x) > radiusM) {
            val pt = Vec2(raw.x, node.point.y)
            add(pt, InferenceKind.ALIGNMENT,
                alignmentReason(p, floorId, node.point, horizontal = true),
                priority = 6, guideFrom = node.point, guideTo = pt)
        }
        if (abs(node.point.x - raw.x) <= radiusM && abs(node.point.y - raw.y) > radiusM) {
            val pt = Vec2(node.point.x, raw.y)
            add(pt, InferenceKind.ALIGNMENT,
                alignmentReason(p, floorId, node.point, horizontal = false),
                priority = 6, guideFrom = node.point, guideTo = pt)
        }
    }
    // Nearest point on a wall.
    for (w in walls) {
        val near = projectOnSegment(raw, w.a, w.b) ?: continue
        add(near, InferenceKind.NEAREST, "On wall", priority = 7)
    }

    val best = candidates.minWithOrNull(
        compareBy<Candidate> { it.priority }.thenBy { it.distance }
    )
    if (best != null) {
        return Inference(
            best.point, best.kind, best.reason, best.guideFrom, best.guideTo,
            angleDeg = anchor?.let { angleDeg(it, best.point) }
        )
    }
    // Polar lock alone (angle snapped, no object candidate).
    if (anchor != null && (ortho || polarIncrementDeg != null) &&
        hypot(raw.x - rawInput.x, raw.y - rawInput.y) > 1e-9
    ) {
        val deg = angleDeg(anchor, raw)
        return Inference(
            raw, InferenceKind.POLAR,
            if (ortho) "Ortho ${deg.toInt()}°" else "Polar ${deg.toInt()}°",
            guideFrom = anchor, guideTo = raw, angleDeg = deg
        )
    }
    // Modelling grid fallback.
    if (p.snap) {
        val g = Vec2(
            snapValue(raw.x, p.gridM / 10.0, true),
            snapValue(raw.y, p.gridM / 10.0, true)
        )
        return Inference(g, InferenceKind.GRID, "Grid ${fmtM(p.gridM / 10.0)}",
            angleDeg = anchor?.let { angleDeg(it, g) })
    }
    return Inference(raw, InferenceKind.NONE, "",
        angleDeg = anchor?.let { angleDeg(it, raw) })
}

fun angleDeg(from: Vec2, to: Vec2): Double {
    var deg = Math.toDegrees(atan2(to.y - from.y, to.x - from.x))
    if (deg < 0) deg += 360.0
    return deg
}

/** "Aligned with Room 1 north wall" when the node sits on a named room edge. */
private fun alignmentReason(
    p: Project, floorId: String, node: Vec2, horizontal: Boolean
): String {
    for (room in p.rooms.filter { it.floorId == floorId }) {
        if (room.polygon.size < 3) continue
        val xs = room.polygon.map { it.x }
        val ys = room.polygon.map { it.y }
        val onRoom = room.polygon.any {
            hypot(it.x - node.x, it.y - node.y) < 1e-6
        }
        if (!onRoom) continue
        val side = if (horizontal) {
            when {
                abs(node.y - ys.max()) < 1e-6 -> "north"
                abs(node.y - ys.min()) < 1e-6 -> "south"
                else -> null
            }
        } else {
            when {
                abs(node.x - xs.max()) < 1e-6 -> "east"
                abs(node.x - xs.min()) < 1e-6 -> "west"
                else -> null
            }
        }
        if (side != null) return "Aligned with ${room.name} $side wall"
    }
    return if (horizontal) "Aligned horizontally with wall end"
    else "Aligned vertically with wall end"
}

internal fun projectOnSegment(pt: Vec2, a: Vec2, b: Vec2): Vec2? {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lenSq = dx * dx + dy * dy
    if (lenSq < 1e-12) return null
    val t = (((pt.x - a.x) * dx + (pt.y - a.y) * dy) / lenSq).coerceIn(0.0, 1.0)
    return Vec2(a.x + t * dx, a.y + t * dy)
}

internal fun segmentIntersection(a: Vec2, b: Vec2, c: Vec2, d: Vec2): Vec2? {
    val d1x = b.x - a.x; val d1y = b.y - a.y
    val d2x = d.x - c.x; val d2y = d.y - c.y
    val denom = d1x * d2y - d1y * d2x
    if (abs(denom) < 1e-12) return null
    val t = ((c.x - a.x) * d2y - (c.y - a.y) * d2x) / denom
    val u = ((c.x - a.x) * d1y - (c.y - a.y) * d1x) / denom
    if (t !in 0.0..1.0 || u !in 0.0..1.0) return null
    return Vec2(a.x + t * d1x, a.y + t * d1y)
}

/** Best dimension anchor near a tap: wall end > opening centre > wall mid > grid > point. */
fun nearestDimAnchor(
    p: Project, floorId: String, raw: Vec2, radiusM: Double = 0.45
): DimAnchor {
    var best: Pair<DimAnchor, Double>? = null
    fun consider(anchor: DimAnchor, point: Vec2, bonus: Double) {
        val d = hypot(point.x - raw.x, point.y - raw.y) - bonus
        if (d <= radiusM && (best == null || d < best!!.second)) best = anchor to d
    }
    for (w in p.walls.filter { it.floorId == floorId }) {
        consider(DimAnchor(DimAnchorKind.WALL_END, wallId = w.id, end = 0), w.a, 0.15)
        consider(DimAnchor(DimAnchorKind.WALL_END, wallId = w.id, end = 1), w.b, 0.15)
        consider(
            DimAnchor(DimAnchorKind.WALL_MID, wallId = w.id),
            Vec2((w.a.x + w.b.x) / 2, (w.a.y + w.b.y) / 2), 0.05
        )
    }
    for (o in p.openings) {
        val anchor = DimAnchor(DimAnchorKind.OPENING_CENTER, openingId = o.id)
        resolveAnchor(p, anchor)?.let { consider(anchor, it, 0.1) }
    }
    for (g in p.gridAxes) {
        val pt = if (g.vertical) Vec2(g.positionM, raw.y) else Vec2(raw.x, g.positionM)
        consider(DimAnchor(DimAnchorKind.GRID, gridId = g.id), pt, 0.0)
    }
    return best?.first ?: DimAnchor(DimAnchorKind.POINT, point = raw)
}
