package com.ohadapps.vibechitect.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/** Tolerance for treating two points/lengths as equal, in metres. */
internal const val EPS = 1e-9

internal fun Vec2.distanceTo(other: Vec2): Double = hypot(x - other.x, y - other.y)

internal fun Vec2.isFinitePoint(): Boolean = x.isFinite() && y.isFinite()

internal fun Vec2.approxEquals(other: Vec2, eps: Double = 1e-6): Boolean =
    distanceTo(other) <= eps

/** Length of a wall in metres. */
fun wallLength(w: Wall): Double = w.a.distanceTo(w.b)

/** Floor area of a room in square metres (shoelace formula, always >= 0). */
fun roomArea(room: Room): Double {
    val p = room.polygon
    if (p.size < 3) return 0.0
    var sum = 0.0
    for (i in p.indices) {
        val cur = p[i]
        val next = p[(i + 1) % p.size]
        sum += cur.x * next.y - next.x * cur.y
    }
    return abs(sum) / 2.0
}

/**
 * Snaps [v] to the nearest multiple of [gridM]. Returns [v] unchanged when
 * snapping is disabled or the grid size is not positive.
 */
fun snapValue(v: Double, gridM: Double, enabled: Boolean): Double {
    if (!enabled || gridM <= 0.0 || !v.isFinite()) return v
    val snapped = round(v / gridM) * gridM
    // Avoid -0.0 leaking into coordinates/JSON.
    return if (snapped == 0.0) 0.0 else snapped
}

/** Shortest distance from [point] to the segment [a]-[b]. */
internal fun distancePointToSegment(point: Vec2, a: Vec2, b: Vec2): Double {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val lengthSq = dx * dx + dy * dy
    if (lengthSq <= EPS) return point.distanceTo(a)
    val t = (((point.x - a.x) * dx + (point.y - a.y) * dy) / lengthSq)
        .coerceIn(0.0, 1.0)
    val closest = Vec2(a.x + t * dx, a.y + t * dy)
    return point.distanceTo(closest)
}

/**
 * The wall on [floorId] closest to [point], or null if there is none within
 * [maxDistM] metres.
 */
fun nearestWall(p: Project, floorId: String, point: Vec2, maxDistM: Double): Wall? {
    if (maxDistM < 0.0) return null
    var best: Wall? = null
    var bestDist = Double.POSITIVE_INFINITY
    for (wall in p.walls) {
        if (wall.floorId != floorId) continue
        val d = distancePointToSegment(point, wall.a, wall.b)
        if (d < bestDist) {
            bestDist = d
            best = wall
        }
    }
    return if (best != null && bestDist <= maxDistM) best else null
}

/**
 * The wall endpoint (corner) on [floorId] closest to [point], or null if
 * there is none within [maxDistM] metres.
 */
fun nearestCorner(p: Project, floorId: String, point: Vec2, maxDistM: Double): Vec2? {
    if (maxDistM < 0.0) return null
    var best: Vec2? = null
    var bestDist = Double.POSITIVE_INFINITY
    for (wall in p.walls) {
        if (wall.floorId != floorId) continue
        for (end in listOf(wall.a, wall.b)) {
            val d = point.distanceTo(end)
            if (d < bestDist) {
                bestDist = d
                best = end
            }
        }
    }
    return if (best != null && bestDist <= maxDistM) best else null
}

/** True if the 1D intervals [aStart,aEnd] and [bStart,bEnd] overlap by more than [EPS]. */
internal fun intervalsOverlap(aStart: Double, aEnd: Double, bStart: Double, bEnd: Double): Boolean =
    min(aEnd, bEnd) - max(aStart, bStart) > EPS

/** Signed doubled area of triangle a-b-c; sign gives orientation. */
private fun orient(a: Vec2, b: Vec2, c: Vec2): Double =
    (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)

/**
 * True if segments [a1]-[a2] and [b1]-[b2] cross at a point interior to
 * both. Touching at endpoints or collinear overlap does not count, so
 * adjacent room edges sharing a corner are not "intersecting".
 */
internal fun segmentsProperlyIntersect(a1: Vec2, a2: Vec2, b1: Vec2, b2: Vec2): Boolean {
    val d1 = orient(b1, b2, a1)
    val d2 = orient(b1, b2, a2)
    val d3 = orient(a1, a2, b1)
    val d4 = orient(a1, a2, b2)
    return ((d1 > EPS && d2 < -EPS) || (d1 < -EPS && d2 > EPS)) &&
        ((d3 > EPS && d4 < -EPS) || (d3 < -EPS && d4 > EPS))
}

/**
 * True if the closed [polygon] crosses itself (a "bow-tie" or similar),
 * which would make its area and room detection meaningless.
 */
internal fun polygonSelfIntersects(polygon: List<Vec2>): Boolean {
    val n = polygon.size
    if (n < 4) return false
    for (i in 0 until n) {
        val a1 = polygon[i]
        val a2 = polygon[(i + 1) % n]
        for (j in i + 1 until n) {
            // Skip edges that share a vertex (adjacent, incl. wrap-around).
            if (j == i + 1 || (i == 0 && j == n - 1)) continue
            val b1 = polygon[j]
            val b2 = polygon[(j + 1) % n]
            if (segmentsProperlyIntersect(a1, a2, b1, b2)) return true
        }
    }
    return false
}

/** True if two walls occupy the same segment on the same floor, either direction. */
internal fun sameSegment(w1: Wall, w2: Wall): Boolean =
    w1.floorId == w2.floorId &&
        ((w1.a.approxEquals(w2.a) && w1.b.approxEquals(w2.b)) ||
            (w1.a.approxEquals(w2.b) && w1.b.approxEquals(w2.a)))
