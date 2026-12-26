package com.ohadapps.vibechitect.core

import kotlin.math.max
import kotlin.math.min

/**
 * Scaled sheet layout (spec ch. 10): A3 landscape paper, true scale
 * (1:50 means 1 m of model = 20 mm of paper), frame, title block, north
 * point, scale bar and room schedule. Pure geometry in paper millimetres so
 * the PDF writer and the on-screen sheet preview share one layout.
 */

data class SheetLayout(
    val pageWidthMm: Double = 420.0,   // A3 landscape
    val pageHeightMm: Double = 297.0,
    val scaleDenominator: Int = 50,
    /** Plan origin (model metres) mapped to paper mm, and paper mm per model metre. */
    val planOriginXMm: Double,
    val planOriginYMm: Double, // paper y of model y=0, measured from top
    val mmPerMetre: Double,
    val fits: Boolean,
    val planWidthMm: Double,
    val planHeightMm: Double,
    val sheetNumber: String = "A-101"
) {
    fun paperX(modelX: Double): Double = planOriginXMm + modelX * mmPerMetre
    fun paperY(modelY: Double): Double = planOriginYMm - modelY * mmPerMetre
    val scaleLabel: String get() = "1:$scaleDenominator"
}

/** Model bounds of a floor including grids/components, padded. */
fun planBounds(p: Project, floorId: String): DoubleArray? {
    val pts = mutableListOf<Vec2>()
    p.walls.filter { it.floorId == floorId }.forEach { pts += it.a; pts += it.b }
    p.rooms.filter { it.floorId == floorId }.forEach { pts += it.polygon }
    p.components.filter { it.floorId == floorId }.forEach { pts += it.at }
    if (pts.isEmpty()) return null
    return doubleArrayOf(
        pts.minOf { it.x }, pts.minOf { it.y },
        pts.maxOf { it.x }, pts.maxOf { it.y }
    )
}

/**
 * Lays the active floor on an A3 sheet at [scaleDenominator]. The drawing
 * area leaves room for the title block (right) and schedule (bottom right).
 * [SheetLayout.fits] is false when the plan at true scale exceeds the
 * drawing area — the sheet still renders at true scale, clipped, and the
 * UI says so instead of silently rescaling.
 */
fun sheetLayout(p: Project, scaleDenominator: Int = p.sheetScale): SheetLayout {
    val denom = scaleDenominator.coerceIn(10, 500)
    val mmPerMetre = 1000.0 / denom
    val bounds = planBounds(p, p.activeFloorId)
        ?: return SheetLayout(
            scaleDenominator = denom,
            planOriginXMm = 60.0, planOriginYMm = 200.0,
            mmPerMetre = mmPerMetre, fits = true,
            planWidthMm = 0.0, planHeightMm = 0.0
        )
    val padM = 0.8
    val minX = bounds[0] - padM; val minY = bounds[1] - padM
    val maxX = bounds[2] + padM; val maxY = bounds[3] + padM
    val planW = (maxX - minX) * mmPerMetre
    val planH = (maxY - minY) * mmPerMetre
    // Drawing area inside the frame, left of the title/schedule column.
    val drawX = 18.0; val drawY = 18.0
    val drawW = 420.0 - 18.0 - 118.0
    val drawH = 297.0 - 36.0
    val fits = planW <= drawW && planH <= drawH
    val originX = drawX + max(0.0, (drawW - planW) / 2.0) - minX * mmPerMetre
    val originY = drawY + max(0.0, (drawH - planH) / 2.0) + maxY * mmPerMetre
    return SheetLayout(
        scaleDenominator = denom,
        planOriginXMm = originX, planOriginYMm = originY,
        mmPerMetre = mmPerMetre, fits = fits,
        planWidthMm = planW, planHeightMm = planH
    )
}

/** Scale-bar segments in model metres for a sheet scale. */
fun scaleBarSegments(scaleDenominator: Int): List<Double> = when {
    scaleDenominator <= 50 -> listOf(0.0, 1.0, 2.0, 3.0, 5.0)
    scaleDenominator <= 100 -> listOf(0.0, 1.0, 2.0, 5.0, 10.0)
    else -> listOf(0.0, 5.0, 10.0, 20.0)
}

/** Paper-mm length of a model length at this sheet scale. */
fun paperMm(modelM: Double, scaleDenominator: Int): Double =
    modelM * 1000.0 / scaleDenominator

internal fun clampSheetScale(denom: Int): Int = min(500, max(10, denom))
