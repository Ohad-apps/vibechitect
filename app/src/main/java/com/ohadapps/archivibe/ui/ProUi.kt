package com.ohadapps.vibechitect.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohadapps.vibechitect.core.ComponentType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.WallType
import com.ohadapps.vibechitect.core.quantities
import com.ohadapps.vibechitect.core.resolveDimension
import com.ohadapps.vibechitect.core.sheetLayout
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Professional UI surfaces: 8-item radial (marking) menu, quantities /
 * schedules dialog with stated rules, scaled sheet preview, wall-type and
 * component-library dialogs.
 */

data class RadialItem(val label: String, val glyph: String, val action: String)

/** The 8 stable radial directions for a selected wall (spec ch. 7). */
val WALL_RADIAL_ITEMS: List<RadialItem> = listOf(
    RadialItem("Move", "✥", "move"),
    RadialItem("Split", "✂", "split"),
    RadialItem("Door", "⌐", "door"),
    RadialItem("Window", "▦", "window"),
    RadialItem("Type", "▤", "type"),
    RadialItem("Dim.", "↦", "dimension"),
    RadialItem("Copy", "⧉", "copy"),
    RadialItem("Delete", "⌫", "delete")
)

/**
 * Radial menu centred at [centerPx] (canvas pixels). Tap an item, or flick
 * from the centre in its direction and release. Centre tap cancels.
 */
@Composable
fun RadialMenu(
    pal: Palette,
    centerPx: Offset,
    contextLabel: String,
    items: List<RadialItem> = WALL_RADIAL_ITEMS,
    onAction: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val density = LocalDensity.current
    val radiusPx = with(density) { 118.dp.toPx() }
    var flick by remember { mutableStateOf<Offset?>(null) }
    Box(Modifier.fillMaxSize()) {
        // Flick capture layer around the menu.
        Box(
            Modifier.offset {
                IntOffset(
                    (centerPx.x - radiusPx * 1.7f).roundToInt(),
                    (centerPx.y - radiusPx * 1.7f).roundToInt()
                )
            }.size(with(density) { (radiusPx * 3.4f).toDp() })
                .pointerInput(items) {
                    detectDragGestures(
                        onDragStart = { flick = it },
                        onDragEnd = {
                            val start = flick
                            if (start != null) {
                                val centre = Offset(size.width / 2f, size.height / 2f)
                                val dx = start.x - centre.x
                                val dy = start.y - centre.y
                                if (hypot(dx, dy) > radiusPx * 0.45f) {
                                    val idx = radialIndexFor(dx, dy, items.size)
                                    onAction(items[idx].action)
                                }
                            }
                            flick = null
                        },
                        onDragCancel = { flick = null },
                        onDrag = { change, _ -> flick = change.position }
                    )
                }
        )
        // Items.
        items.forEachIndexed { i, item ->
            val angle = -Math.PI / 2 + i * 2 * Math.PI / items.size
            val x = centerPx.x + (cos(angle) * radiusPx).toFloat()
            val y = centerPx.y + (sin(angle) * radiusPx).toFloat()
            val itemSize = 76.dp
            Column(
                Modifier.offset {
                    IntOffset(
                        (x - with(density) { itemSize.toPx() } / 2).roundToInt(),
                        (y - with(density) { itemSize.toPx() } / 2).roundToInt()
                    )
                }.size(itemSize)
                    .shadow(6.dp, CircleShape)
                    .clip(CircleShape)
                    .background(pal.panel)
                    .border(
                        1.5.dp,
                        if (item.action == "delete") pal.danger else pal.accent,
                        CircleShape
                    )
                    .clickable { onAction(item.action) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(item.glyph, color = pal.accent, fontSize = 20.sp)
                Text(item.label, color = pal.text, fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold)
            }
        }
        // Centre hub.
        val hubSize = 92.dp
        Column(
            Modifier.offset {
                IntOffset(
                    (centerPx.x - with(density) { hubSize.toPx() } / 2).roundToInt(),
                    (centerPx.y - with(density) { hubSize.toPx() } / 2).roundToInt()
                )
            }.size(hubSize)
                .shadow(8.dp, CircleShape)
                .clip(CircleShape)
                .background(pal.accentSoft)
                .border(2.dp, pal.accent, CircleShape)
                .clickable { onDismiss() }
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(contextLabel, color = pal.text, fontSize = 12.sp,
                fontWeight = FontWeight.Bold, maxLines = 2)
            Text("tap to close", color = pal.muted, fontSize = 9.sp)
        }
    }
}

/** Direction -> radial slot index (0 = up, clockwise). */
fun radialIndexFor(dx: Float, dy: Float, count: Int): Int {
    var angle = atan2(dy.toDouble(), dx.toDouble()) + Math.PI / 2
    if (angle < 0) angle += 2 * Math.PI
    val step = 2 * Math.PI / count
    return ((angle + step / 2) / step).toInt() % count
}

// ------------------------------------------------------------- quantities

@Composable
fun QuantitiesDialog(
    pal: Palette, project: Project,
    onExportCsv: () -> Unit, onClose: () -> Unit
) {
    val q = quantities(project)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Quantities & schedules — ${project.name}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("ROOMS", fontWeight = FontWeight.Bold, color = pal.accent)
                q.rooms.forEach { room ->
                    Row(Modifier.fillMaxWidth()) {
                        Text(room.name, Modifier.weight(1f))
                        Text("perimeter ${fmt(room.perimeterM)} m   ")
                        Text("${fmt(room.areaM2)} m²", fontWeight = FontWeight.SemiBold)
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    Text("Total room area", Modifier.weight(1f),
                        fontWeight = FontWeight.Bold)
                    Text("${fmt(q.totalRoomAreaM2)} m²", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(10.dp))
                Text("WALLS BY TYPE", fontWeight = FontWeight.Bold, color = pal.accent)
                q.wallsByType.forEach { w ->
                    Text(
                        "${w.typeName} — ${w.wallCount} walls · ${fmt(w.lengthM)} m · " +
                            "net ${fmt(w.netAreaM2)} m² · ${fmt(w.volumeM3)} m³" +
                            if (w.openingDeductionM2 > 0)
                                " (openings −${fmt(w.openingDeductionM2)} m²)" else ""
                    )
                }
                Spacer(Modifier.height(10.dp))
                Text("OPENINGS & COMPONENTS", fontWeight = FontWeight.Bold,
                    color = pal.accent)
                q.openings.forEach { o ->
                    Text("${o.kind}: ${o.count} (total width ${fmt(o.totalWidthM)} m)")
                }
                q.componentsByType.forEach { (name, count) ->
                    Text("$name: $count")
                }
                Spacer(Modifier.height(10.dp))
                Text("CALCULATION RULES", fontWeight = FontWeight.Bold,
                    color = pal.accent)
                q.rules.forEach { rule ->
                    Text("• $rule", fontSize = 12.sp, color = pal.muted)
                }
            }
        },
        confirmButton = {
            Button(onClick = onExportCsv) { Text("Export CSV") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}

// ------------------------------------------------------------------ sheet

@Composable
fun SheetDialog(
    pal: Palette, project: Project,
    onScale: (Int) -> Unit, onExportPdf: (Int) -> Unit, onClose: () -> Unit
) {
    var scale by remember { mutableStateOf(project.sheetScale) }
    val layout = sheetLayout(project, scale)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Sheet ${layout.sheetNumber} — scaled preview (A3)") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    listOf(50, 100).forEach { denom ->
                        val selected = scale == denom
                        Box(
                            Modifier.clip(RoundedCornerShape(9.dp))
                                .background(if (selected) pal.accent else pal.accentSoft)
                                .clickable { scale = denom; onScale(denom) }
                                .padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text("1:$denom",
                                color = if (selected) Color.White else pal.text,
                                fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(
                        if (layout.fits) "Plan fits at 1:$scale (true scale)"
                        else "⚠ Plan exceeds sheet at 1:$scale — PDF stays true scale, clipped",
                        color = if (layout.fits) pal.muted else pal.danger,
                        fontSize = 13.sp
                    )
                }
                Spacer(Modifier.height(10.dp))
                // Miniature of the printed sheet, same layout maths as the PDF.
                Canvas(
                    Modifier.fillMaxWidth().height(330.dp)
                        .border(1.dp, pal.panelBorder)
                        .background(Color.White)
                ) {
                    val sx = size.width / layout.pageWidthMm.toFloat()
                    val sy = size.height / layout.pageHeightMm.toFloat()
                    fun X(mm: Double) = (mm * sx).toFloat()
                    fun Y(mm: Double) = (mm * sy).toFloat()
                    fun px(mx: Double) = X(layout.paperX(mx))
                    fun py(my: Double) = Y(layout.paperY(my))
                    drawRect(Color(0xFF0F172A), Offset(X(10.0), Y(10.0)),
                        Size(X(400.0), Y(277.0)), style = Stroke(1.6f))
                    drawLine(Color(0xFF94A3B8), Offset(X(302.0), Y(10.0)),
                        Offset(X(302.0), Y(287.0)), 1f)
                    val bounds = com.ohadapps.vibechitect.core
                        .planBounds(project, project.activeFloorId)
                    if (bounds != null) {
                        for (g in project.gridAxes) {
                            if (g.vertical) {
                                drawLine(Color(0xFF94A3B8),
                                    Offset(px(g.positionM), py(bounds[1] - 0.9)),
                                    Offset(px(g.positionM), py(bounds[3] + 0.9)), 0.8f)
                            } else {
                                drawLine(Color(0xFF94A3B8),
                                    Offset(px(bounds[0] - 0.9), py(g.positionM)),
                                    Offset(px(bounds[2] + 0.9), py(g.positionM)), 0.8f)
                            }
                        }
                    }
                    for (room in project.rooms.filter {
                        it.floorId == project.activeFloorId
                    }) {
                        if (room.polygon.size < 3) continue
                        val path = Path()
                        room.polygon.forEachIndexed { i, pt ->
                            if (i == 0) path.moveTo(px(pt.x), py(pt.y))
                            else path.lineTo(px(pt.x), py(pt.y))
                        }
                        path.close()
                        drawPath(path, Color(0xFFE3F0FC))
                    }
                    for (wall in project.walls.filter {
                        it.floorId == project.activeFloorId
                    }) {
                        val color = project.wallTypes
                            .firstOrNull { it.id == wall.typeId }?.colorArgb
                            ?.let { Color(it) } ?: Color(0xFF475569)
                        drawLine(color, Offset(px(wall.a.x), py(wall.a.y)),
                            Offset(px(wall.b.x), py(wall.b.y)),
                            strokeWidth = maxOf(1.2f,
                                (wall.thicknessM * layout.mmPerMetre * sx).toFloat()))
                    }
                    for (dim in project.dimensions.filter {
                        it.floorId == project.activeFloorId
                    }) {
                        val ends = resolveDimension(project, dim) ?: continue
                        drawLine(Color(0xFF64748B),
                            Offset(px(ends.first.x), py(ends.first.y)),
                            Offset(px(ends.second.x), py(ends.second.y)), 1f)
                    }
                    drawContext.canvas.nativeCanvas.apply {
                        val paint = android.graphics.Paint().apply {
                            color = android.graphics.Color.rgb(15, 23, 42)
                            isAntiAlias = true
                        }
                        paint.textSize = Y(7.0)
                        paint.typeface = android.graphics.Typeface.create(
                            android.graphics.Typeface.SANS_SERIF,
                            android.graphics.Typeface.BOLD)
                        drawText(project.name, X(306.0), Y(24.0), paint)
                        paint.textSize = Y(4.6)
                        drawText("Sheet ${layout.sheetNumber} — Floor plan",
                            X(306.0), Y(33.0), paint)
                        paint.typeface = android.graphics.Typeface.SANS_SERIF
                        drawText("Scale 1:$scale (A3)", X(306.0), Y(42.0), paint)
                        drawText("North ${project.northDeg.toInt()}°",
                            X(306.0), Y(51.0), paint)
                        val q = quantities(project, project.activeFloorId)
                        var ty = 66.0
                        paint.typeface = android.graphics.Typeface.create(
                            android.graphics.Typeface.SANS_SERIF,
                            android.graphics.Typeface.BOLD)
                        drawText("ROOM SCHEDULE", X(306.0), Y(ty), paint)
                        paint.typeface = android.graphics.Typeface.SANS_SERIF
                        ty += 8.0
                        for (room in q.rooms) {
                            drawText(room.name, X(306.0), Y(ty), paint)
                            paint.textAlign = android.graphics.Paint.Align.RIGHT
                            drawText("${fmt(room.areaM2)} m²", X(406.0), Y(ty), paint)
                            paint.textAlign = android.graphics.Paint.Align.LEFT
                            ty += 6.4
                        }
                        paint.textSize = Y(4.2)
                        drawText("Scale 1:$scale on A3 · N ↑", X(20.0), Y(284.0), paint)
                        // Room labels on the sheet preview.
                        paint.textAlign = android.graphics.Paint.Align.CENTER
                        paint.textSize = Y(4.4)
                        for (room in project.rooms.filter {
                            it.floorId == project.activeFloorId
                        }) {
                            if (room.polygon.isEmpty()) continue
                            val cx = room.polygon.map { it.x }.average()
                            val cy = room.polygon.map { it.y }.average()
                            drawText(room.name.uppercase(), px(cx), py(cy), paint)
                        }
                        paint.textAlign = android.graphics.Paint.Align.LEFT
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Frame, title block, north point, scale bar, grids, dimensions " +
                        "and room schedule print exactly as previewed.",
                    color = pal.muted, fontSize = 12.sp
                )
            }
        },
        confirmButton = {
            Button(onClick = { onExportPdf(scale) }) {
                Text("Export PDF 1:$scale")
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } }
    )
}

// ------------------------------------------------------------- wall types

@Composable
fun WallTypesDialog(
    pal: Palette, project: Project, selectedWallId: String?,
    onAssign: (String) -> Unit,
    onAdjustThickness: (WallType, Double) -> Unit,
    onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Wall types — composite build-ups") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (selectedWallId == null) {
                    Text("Select a wall first to assign a type. " +
                        "Editing a type updates every wall of that type.",
                        color = pal.muted, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                }
                project.wallTypes.forEach { type ->
                    val count = project.walls.count { it.typeId == type.id }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(18.dp).clip(RoundedCornerShape(4.dp))
                            .background(Color(type.colorArgb)))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${type.name} · ${fmt(type.thicknessM * 1000)} mm · $count walls",
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                type.layers.joinToString("  |  ") { layer ->
                                    "${layer.material} ${fmt(layer.thicknessM * 1000)}"
                                } + if (type.fireRating.isNotBlank())
                                    "  ·  ${type.fireRating}" else "",
                                color = pal.muted, fontSize = 12.sp
                            )
                        }
                        TextButton(onClick = { onAdjustThickness(type, -0.01) }) {
                            Text("−10")
                        }
                        TextButton(onClick = { onAdjustThickness(type, 0.01) }) {
                            Text("+10")
                        }
                        if (selectedWallId != null) {
                            OutlinedButton(onClick = { onAssign(type.id) }) {
                                Text("Assign")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Done") } }
    )
}

// ------------------------------------------------------------- components

@Composable
fun ComponentsDialog(
    pal: Palette, project: Project, selectedTypeId: String,
    onPick: (ComponentType) -> Unit,
    onAdjustType: (ComponentType, Double, Double) -> Unit,
    onClose: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Component library — tap to place") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    "Placed instances follow type edits. Doors/windows are hosted " +
                        "openings — use the Door/Window tools on a wall.",
                    color = pal.muted, fontSize = 13.sp
                )
                Spacer(Modifier.height(8.dp))
                project.componentTypes.forEach { type ->
                    val count = project.components.count { it.typeId == type.id }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(18.dp).clip(RoundedCornerShape(4.dp))
                            .background(Color(type.colorArgb)))
                        Spacer(Modifier.width(10.dp))
                        Column(
                            Modifier.weight(1f).clickable { onPick(type) }
                        ) {
                            Text(
                                type.name + if (type.id == selectedTypeId) "  ✓" else "",
                                fontWeight = FontWeight.SemiBold,
                                color = if (type.id == selectedTypeId) pal.accent
                                else pal.text
                            )
                            Text(
                                "${fmt(type.widthM)} × ${fmt(type.depthM)} m · " +
                                    "h ${fmt(type.heightM)} m · $count placed",
                                color = pal.muted, fontSize = 12.sp
                            )
                        }
                        TextButton(onClick = { onAdjustType(type, 0.1, 0.0) }) {
                            Text("W+")
                        }
                        TextButton(onClick = { onAdjustType(type, 0.0, 0.1) }) {
                            Text("D+")
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Done") } }
    )
}
