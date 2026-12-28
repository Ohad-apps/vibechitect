package com.ohadapps.vibechitect.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

/**
 * Camera directions inside the editor itself.
 *
 * PLAN is the familiar top view (x east, y north). FRONT and SIDE are
 * elevation editors: the horizontal axis is the house length (x) or
 * width (y), the vertical axis is height above ground (z). Drawing in
 * Front places a wall along the length of the house on the south face;
 * drawing in Side places it along the width on the west face. The
 * height band you draw in decides the floor, so drawing higher up
 * builds the next storey. Everything is local geometry.
 */
enum class EditorView(val label: String, val hint: String) {
    PLAN("Plan", "Top view · draw walls along length and width"),
    FRONT("Front", "Front view · horizontal = length, vertical = height and floors"),
    SIDE("Side", "Side view · horizontal = width, vertical = height and floors")
}

/** Result of converting one elevation stroke into a plan wall stroke. */
data class ElevationStrokeResult(
    val stroke: SketchStroke,
    val floorId: String,
    /** Suggested floor height from the drawn top edge, if it reads clearly. */
    val floorHeightM: Double?
)

/** The floor whose height band contains elevation [zM], or null above the top. */
fun floorForElevation(project: Project, zM: Double): Floor? {
    val floors = project.floors.sortedBy { it.level }
    if (floors.isEmpty()) return null
    if (zM < floors.first().elevationM) return floors.first()
    return floors.firstOrNull { zM < it.elevationM + it.heightM }
}

/**
 * Returns a project with enough floors to cover elevation [zM], adding
 * blank storeys on top when the user draws above the current roof line.
 * The active floor is left unchanged; the caller decides where to draw.
 */
fun ensureFloorForElevation(project: Project, zM: Double): Project {
    var result = project
    var guard = 0
    while (floorForElevation(result, zM) == null && guard++ < 12) {
        val activeBefore = result.activeFloorId
        result = addFloor(result, copyWalls = false).copy(activeFloorId = activeBefore)
    }
    return result
}

private fun snapHalf(v: Double): Double = round(v / SKETCH_GRID_M) * SKETCH_GRID_M

/**
 * Converts a stroke drawn in Front or Side elevation coordinates
 * (Vec2(horizontal metres, height metres)) into a plan stroke.
 *
 * The horizontal extent becomes a straight wall along the facade:
 * Front walls run along x at the southmost existing y (or y = 0 for a
 * house started from the elevation), Side walls run along y at the
 * westmost existing x (or x = 0). A mostly-vertical stroke still makes
 * a short facade segment at that position, so corner posts drawn in
 * elevation are not lost. Returns null for a tap.
 */
fun elevationStrokeToPlan(
    project: Project,
    view: EditorView,
    points: List<Vec2>
): ElevationStrokeResult? {
    require(view != EditorView.PLAN) { "Plan strokes need no conversion" }
    if (points.size < 2) return null
    val minH = points.minOf { it.x }
    val maxH = points.maxOf { it.x }
    val minZ = points.minOf { it.y }
    val maxZ = points.maxOf { it.y }
    if (maxH - minH < 0.25 && maxZ - minZ < 0.25) return null

    val floor = floorForElevation(project, (minZ + maxZ) / 2.0)
        ?: project.floors.maxByOrNull { it.level }
        ?: return null
    val floorWalls = project.walls.filter { it.floorId == floor.id }
    val allWalls = project.walls

    // A vertical stroke reads as a corner: give it a minimum facade run.
    val from = snapHalf(if (maxH - minH < 0.5) minH - 0.25 else minH)
    val to = snapHalf(if (maxH - minH < 0.5) maxH + 0.25 else maxH)
    val stroke = when (view) {
        EditorView.FRONT -> {
            val facadeY = (floorWalls.ifEmpty { allWalls })
                .minOfOrNull { min(it.a.y, it.b.y) } ?: 0.0
            SketchStroke(listOf(Vec2(from, facadeY), Vec2(to, facadeY)), floor.id)
        }
        EditorView.SIDE -> {
            val facadeX = (floorWalls.ifEmpty { allWalls })
                .minOfOrNull { min(it.a.x, it.b.x) } ?: 0.0
            SketchStroke(listOf(Vec2(facadeX, from), Vec2(facadeX, to)), floor.id)
        }
        EditorView.PLAN -> error("unreachable")
    }

    // If the stroke reaches a clear top edge above the floor, that is
    // the storey height the user just drew (clamped to sane values).
    val drawnHeight = maxZ - floor.elevationM
    val floorHeight = if (drawnHeight in 2.2..4.2 && abs(drawnHeight - floor.heightM) > 0.15) {
        snapHalf(drawnHeight)
    } else {
        null
    }
    return ElevationStrokeResult(stroke, floor.id, floorHeight)
}

/** Applies a drawn storey height, shifting every floor above it. */
fun setFloorHeight(project: Project, floorId: String, heightM: Double): Project {
    val height = heightM.coerceIn(2.2, 4.2)
    val target = project.floors.firstOrNull { it.id == floorId } ?: return project
    val delta = height - target.heightM
    if (abs(delta) < 0.01) return project
    return project.copy(
        floors = project.floors.map { floor ->
            when {
                floor.id == floorId -> floor.copy(heightM = height)
                floor.level > target.level ->
                    floor.copy(elevationM = max(0.0, floor.elevationM + delta))
                else -> floor
            }
        },
        updatedAt = System.currentTimeMillis()
    )
}

/**
 * Interprets strokes for every floor, bottom to top, preserving the
 * active floor. Strokes without a floor belong to the active floor
 * (projects saved before multi-floor sketching).
 */
fun interpretAllFloors(
    base: Project,
    strokes: List<SketchStroke>,
    gridM: Double = SKETCH_GRID_M
): SketchResult {
    if (base.floors.isEmpty()) return interpretSketch(base, strokes, gridM)
    var project = base
    var rooms = 0
    var walls = 0
    var area = 0.0
    val notes = mutableListOf<String>()
    for (floor in base.floors.sortedBy { it.level }) {
        val result = interpretSketch(
            project.copy(activeFloorId = floor.id),
            strokes,
            gridM
        )
        project = result.project
        rooms += result.roomCount
        walls += result.wallCount
        area += result.totalAreaM2
        notes += result.notes.map { "${floor.name}: $it" }
    }
    project = project.copy(activeFloorId = base.activeFloorId)
    return SketchResult(project, rooms, walls, area, notes)
}
