package com.ohadapps.vibechitect.core

import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Partial eraser for the one-tool sketch canvas — pure, unit-tested.
 *
 * The eraser is a disc of a chosen thickness dragged along a path. It
 * removes only the ink it actually passes over: a wall crossed by the
 * eraser is cut at that spot and both remaining pieces stay, a wall
 * rubbed along loses just the rubbed length. Nothing is deleted whole
 * unless the eraser covers the whole stroke.
 *
 * Thicknesses are in plan metres. The finest (0.5 m, one grid cell)
 * still cuts a gap wider than the sketch engine's endpoint-clustering
 * tolerance (0.45 m), so a cut is never silently healed back into a
 * closed wall — the live plan and 3D update to match the cut.
 */
enum class EraserSize(val label: String, val diameterM: Double) {
    FINE("S", 0.5),
    MEDIUM("M", 1.0),
    LARGE("L", 1.5),
    XL("XL", 2.5);

    val radiusM: Double get() = diameterM / 2
}

/** Outcome of one eraser pass: the surviving ink + how much was cut. */
data class EraseResult(
    val strokes: List<SketchStroke>,
    val removedLengthM: Double,
    val changed: Boolean
)

/** Shortest distance from [point] to a polyline (a single point works). */
fun distanceToPolyline(point: Vec2, path: List<Vec2>): Double {
    if (path.isEmpty()) return Double.POSITIVE_INFINITY
    if (path.size == 1) return hypot(point.x - path[0].x, point.y - path[0].y)
    var best = Double.POSITIVE_INFINITY
    for (i in 0 until path.size - 1) {
        best = min(best, distancePointToSegment(point, path[i], path[i + 1]))
    }
    return best
}

/** Total ink length of a stroke, in metres. */
fun strokeLengthM(stroke: SketchStroke): Double =
    stroke.points.zipWithNext().sumOf { (a, b) -> hypot(b.x - a.x, b.y - a.y) }

/**
 * Erases [eraserPath] (plan metres) at [radiusM] from [strokes].
 * Strokes the eraser never touches are returned exactly as they were;
 * touched strokes come back as the surviving runs, cut where the
 * eraser passed. Crumbs shorter than 0.15 m are dropped.
 */
fun eraseFromStrokes(
    strokes: List<SketchStroke>,
    eraserPath: List<Vec2>,
    radiusM: Double
): EraseResult {
    if (strokes.isEmpty() || eraserPath.isEmpty() || radiusM <= 0.0) {
        return EraseResult(strokes, 0.0, changed = false)
    }
    // Sample finely enough that the cut edge lands within ~2 cm of the
    // true disc boundary even for the finest eraser.
    val step = min(0.05, max(0.01, radiusM / 6))
    val out = mutableListOf<SketchStroke>()
    var removed = 0.0
    var changed = false

    for (stroke in strokes) {
        val samples = sampleStroke(stroke, step)
        if (samples.size < 2) {
            // A dot: erased only if the disc covers it.
            val covered = samples.any { distanceToPolyline(it, eraserPath) <= radiusM }
            if (covered) changed = true else out += stroke
            continue
        }
        val kept = samples.map { distanceToPolyline(it, eraserPath) > radiusM }
        if (kept.all { it }) {
            out += stroke // untouched: keep the original ink exactly
            continue
        }
        changed = true
        // Walk the samples, keeping runs of surviving ink. Removed
        // length counts every sub-segment with an erased end.
        var run = mutableListOf<Vec2>()
        fun flushRun() {
            if (run.size >= 2) {
                val piece = SketchStroke(run.toList())
                val len = strokeLengthM(piece)
                if (len >= 0.15) out += piece else removed += len
            }
            run = mutableListOf()
        }
        for (i in samples.indices) {
            if (kept[i]) {
                run += samples[i]
            } else {
                flushRun()
            }
            if (i > 0 && (!kept[i] || !kept[i - 1])) {
                removed += hypot(
                    samples[i].x - samples[i - 1].x,
                    samples[i].y - samples[i - 1].y
                )
            }
        }
        flushRun()
    }
    return EraseResult(out, removed, changed)
}

/** Densifies a stroke to roughly [step]-metre samples, vertices kept. */
private fun sampleStroke(stroke: SketchStroke, step: Double): List<Vec2> {
    val pts = stroke.points.filter { it.isFinitePoint() }
    if (pts.size < 2) return pts
    val out = mutableListOf(pts.first())
    for (i in 0 until pts.size - 1) {
        val a = pts[i]; val b = pts[i + 1]
        val len = hypot(b.x - a.x, b.y - a.y)
        val parts = max(1, ceil(len / step).toInt())
        for (s in 1..parts) {
            val t = s.toDouble() / parts
            out += Vec2(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
        }
    }
    return out
}
