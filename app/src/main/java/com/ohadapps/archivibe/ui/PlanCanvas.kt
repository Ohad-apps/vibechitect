
package com.ohadapps.vibechitect.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.nearestCorner
import com.ohadapps.vibechitect.core.autoMergeHiddenWallIds
import com.ohadapps.vibechitect.core.autoMergeOutlines
import com.ohadapps.vibechitect.core.nearestWall
import com.ohadapps.vibechitect.core.pointInPolygonInclusive
import com.ohadapps.vibechitect.core.snapPoint
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.snapValue
import com.ohadapps.vibechitect.core.wallLength
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class ViewTransform {
    var scale by mutableStateOf(72f) // px per metre
    var origin by mutableStateOf(Offset(180f, 620f)) // screen px of world (0,0)
    fun toScreen(v: Vec2) = Offset(origin.x + (v.x * scale).toFloat(), origin.y - (v.y * scale).toFloat())
    fun toWorld(o: Offset) = Vec2(((o.x - origin.x) / scale).toDouble(), ((origin.y - o.y) / scale).toDouble())
    fun fit(project: Project, width: Float, height: Float) {
        val pts = project.walls.flatMap { listOf(it.a, it.b) }
        if (pts.isEmpty()) { scale = 72f; origin = Offset(width * 0.22f, height * 0.78f); return }
        val minX = pts.minOf { it.x } - 1.2; val maxX = pts.maxOf { it.x } + 1.2
        val minY = pts.minOf { it.y } - 1.2; val maxY = pts.maxOf { it.y } + 1.2
        scale = min(width / (maxX - minX).toFloat(), height / (maxY - minY).toFloat()).coerceIn(18f, 220f)
        origin = Offset((-minX * scale).toFloat(), (maxY * scale).toFloat())
    }
}

@Composable
fun PlanCanvas(
    project: Project,
    palette: Palette,
    tool: Tool,
    transform: ViewTransform,
    selectedWallId: String?,
    onCursor: (Vec2) -> Unit,
    onRoomRect: (Double, Double, Double, Double) -> Unit,
    onCircleRoom: (Vec2, Double) -> Unit,
    onWallLine: (Vec2, Vec2) -> Unit,
    onTapPoint: (Vec2) -> Unit,
    onSizeMove: (String, Double, Double) -> Unit,
    selectedRoomIds: Set<String> = emptySet(),
    vibeRegion: List<Vec2> = emptyList(),
    onVibeRegion: (List<Vec2>) -> Unit = {},
    onMoveRoom: (String, Double, Double) -> Unit = { _, _, _ -> },
    onMeasure: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var dragStart by remember { mutableStateOf<Vec2?>(null) }
    var dragNow by remember { mutableStateOf<Vec2?>(null) }
    var sizeWallId by remember { mutableStateOf<String?>(null) }
    var vibeStroke by remember { mutableStateOf<List<Vec2>>(emptyList()) }
    var measureStart by remember { mutableStateOf<Vec2?>(null) }
    var moveRoomId by remember { mutableStateOf<String?>(null) }
    var sizeDelta by remember { mutableStateOf(Vec2(0.0, 0.0)) }

    fun snapped(v: Vec2) = Vec2(
        snapValue(v.x, project.gridM / 10.0, project.snap),
        snapValue(v.y, project.gridM / 10.0, project.snap)
    )

    Canvas(
        modifier = modifier.fillMaxSize().background(palette.bg)
            .pointerInput(tool, project.activeFloorId) {
                awaitPointerEventScope {
                    var stylusDown = false
                    var lastPinchDist = 0f
                    var lastPinchCenter: Offset? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val a = pressed[0].position; val b = pressed[1].position
                            val dist = hypot(a.x - b.x, a.y - b.y)
                            val center = Offset((a.x + b.x) / 2, (a.y + b.y) / 2)
                            if (lastPinchDist > 0f && dist > 0f) {
                                val factor = (dist / lastPinchDist).coerceIn(0.8f, 1.25f)
                                val before = transform.toWorld(center)
                                transform.scale = (transform.scale * factor).coerceIn(14f, 320f)
                                val afterScreen = transform.toScreen(before)
                                transform.origin += center - afterScreen
                                lastPinchCenter?.let { transform.origin += center - it }
                            }
                            lastPinchDist = dist; lastPinchCenter = center
                            dragStart = null; dragNow = null
                            pressed.forEach { it.consume() }
                            continue
                        }
                        lastPinchDist = 0f; lastPinchCenter = null
                        val change = event.changes.firstOrNull() ?: continue
                        val isStylus = change.type == PointerType.Stylus || change.type == PointerType.Eraser
                        if (isStylus && change.pressed) stylusDown = true
                        if (!change.pressed) stylusDown = false
                        // Palm rejection: ignore touch while the pen is down.
                        if (stylusDown && !isStylus) continue
                        val world = snapped(transform.toWorld(change.position))
                        onCursor(world)
                        when {
                            change.pressed && !change.previousPressed -> {
                                dragStart = world; dragNow = world
                                if (tool == Tool.VIBE) vibeStroke = listOf(world)
                                if (tool == Tool.SELECT) {
                                    moveRoomId = project.rooms.firstOrNull { r ->
                                        r.floorId == project.activeFloorId &&
                                            pointInPolygonInclusive(world, r.polygon)
                                    }?.id
                                }
                                if (tool == Tool.SIZE) {
                                    sizeWallId = nearestWall(project, project.activeFloorId, world, 0.6)?.id
                                    sizeDelta = Vec2(0.0, 0.0)
                                }
                                change.consume()
                            }
                            change.pressed && change.previousPressed -> {
                                dragNow = world
                                if (tool == Tool.VIBE) vibeStroke = vibeStroke + world
                                val s = dragStart
                                if (tool == Tool.SELECT && s != null && !isStylus && moveRoomId == null) {
                                    val prevWorld = transform.toWorld(change.previousPosition)
                                    val nowWorld = transform.toWorld(change.position)
                                    transform.origin += Offset(
                                        ((nowWorld.x - prevWorld.x) * transform.scale).toFloat(),
                                        (-(nowWorld.y - prevWorld.y) * transform.scale).toFloat()
                                    )
                                }
                                if (tool == Tool.SIZE && s != null) {
                                    sizeDelta = Vec2(
                                        snapValue(world.x - s.x, 0.1, project.snap),
                                        snapValue(world.y - s.y, 0.1, project.snap)
                                    )
                                }
                                change.consume()
                            }
                            !change.pressed && change.previousPressed -> {
                                val s = dragStart; val e = dragNow ?: world
                                if (s != null) {
                                    when (tool) {
                                        Tool.VIBE -> {
                                            if (vibeStroke.size >= 2) onVibeRegion(vibeStroke)
                                            else onTapPoint(e)
                                            vibeStroke = emptyList()
                                        }
                                        Tool.MEASURE -> {
                                            val snappedPt = snapPoint(project, project.activeFloorId, e).point
                                            val m0 = measureStart
                                            if (m0 == null) {
                                                measureStart = snappedPt
                                                onMeasure("Measure: tap the second point")
                                            } else {
                                                val d = hypot(snappedPt.x - m0.x, snappedPt.y - m0.y)
                                                onMeasure("Distance ${fmt(d)} m")
                                                measureStart = null
                                            }
                                        }
                                        Tool.SELECT -> {
                                            val rid = moveRoomId
                                            val ddx = snapValue(e.x - s.x, 0.1, project.snap)
                                            val ddy = snapValue(e.y - s.y, 0.1, project.snap)
                                            if (rid != null && (abs(ddx) > 0.15 || abs(ddy) > 0.15)) {
                                                onMoveRoom(rid, ddx, ddy)
                                            } else onTapPoint(e)
                                            moveRoomId = null
                                        }
                                        Tool.ROOM -> {
                                            val x = min(s.x, e.x); val y = min(s.y, e.y)
                                            val w = abs(e.x - s.x); val h = abs(e.y - s.y)
                                            if (w >= 0.5 && h >= 0.5) onRoomRect(x, y, w, h) else onTapPoint(e)
                                        }
                                        Tool.CIRCLE -> {
                                            val r = hypot(e.x - s.x, e.y - s.y)
                                            if (r >= 0.5) onCircleRoom(s, r) else onTapPoint(e)
                                        }
                                        Tool.WALL -> {
                                            if (hypot(e.x - s.x, e.y - s.y) >= 0.3) onWallLine(s, e) else onTapPoint(e)
                                        }
                                        Tool.SIZE -> {
                                            val id = sizeWallId
                                            if (id != null && (abs(sizeDelta.x) > 0.01 || abs(sizeDelta.y) > 0.01)) {
                                                // Move along the wall normal only, like a dimension drag.
                                                val wall = project.walls.firstOrNull { it.id == id }
                                                if (wall != null) {
                                                    val len = wallLength(wall).coerceAtLeast(0.001)
                                                    val nx = -(wall.b.y - wall.a.y) / len
                                                    val ny = (wall.b.x - wall.a.x) / len
                                                    val along = sizeDelta.x * nx + sizeDelta.y * ny
                                                    onSizeMove(id, nx * along, ny * along)
                                                }
                                            } else onTapPoint(e)
                                            sizeWallId = null; sizeDelta = Vec2(0.0, 0.0)
                                        }
                                        else -> onTapPoint(e)
                                    }
                                }
                                dragStart = null; dragNow = null
                                change.consume()
                            }
                        }
                    }
                }
            }
    ) {
        val t = transform
        // Grid
        val topLeft = t.toWorld(Offset(0f, 0f)); val bottomRight = t.toWorld(Offset(size.width, size.height))
        var gx = kotlin.math.floor(min(topLeft.x, bottomRight.x))
        while (gx <= max(topLeft.x, bottomRight.x)) {
            val major = abs(gx % 5.0) < 0.01
            drawLine(if (major) palette.gridMajor else palette.gridMinor,
                Offset(t.toScreen(Vec2(gx, 0.0)).x, 0f), Offset(t.toScreen(Vec2(gx, 0.0)).x, size.height),
                if (major) 1.4f else 1f)
            gx += 1.0
        }
        var gy = kotlin.math.floor(min(topLeft.y, bottomRight.y))
        while (gy <= max(topLeft.y, bottomRight.y)) {
            val major = abs(gy % 5.0) < 0.01
            drawLine(if (major) palette.gridMajor else palette.gridMinor,
                Offset(0f, t.toScreen(Vec2(0.0, gy)).y), Offset(size.width, t.toScreen(Vec2(0.0, gy)).y),
                if (major) 1.4f else 1f)
            gy += 1.0
        }

        val hiddenByAutoMerge = autoMergeHiddenWallIds(project, project.activeFloorId)
        val floorWalls = project.walls.filter {
            it.floorId == project.activeFloorId && it.id !in hiddenByAutoMerge &&
                it.layer !in project.hiddenLayers
        }
        val ghostWalls = project.walls.filter { it.floorId != project.activeFloorId }

        fun drawWall(a: Vec2, b: Vec2, thickness: Double, color: androidx.compose.ui.graphics.Color, alpha: Float = 1f) {
            drawLine(color.copy(alpha = alpha), t.toScreen(a), t.toScreen(b),
                strokeWidth = max(3f, (thickness * t.scale).toFloat()), cap = StrokeCap.Square)
        }
        ghostWalls.forEach { drawWall(it.a, it.b, it.thicknessM, palette.muted, 0.25f) }

        // Room fills + labels
        project.rooms.filter { it.floorId == project.activeFloorId && it.layer !in project.hiddenLayers }.forEach { room ->
            if (room.polygon.size >= 3) {
                val path = Path().apply {
                    val first = t.toScreen(room.polygon.first()); moveTo(first.x, first.y)
                    room.polygon.drop(1).forEach { val o = t.toScreen(it); lineTo(o.x, o.y) }
                    close()
                }
                drawPath(path, palette.accentSoft.copy(alpha = if (room.id in selectedRoomIds) 0.65f else 0.35f))
                if (room.id in selectedRoomIds) {
                    drawPath(path, palette.accent, style = Stroke(width = 3.5f,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 8f))))
                }
                val cx = room.polygon.map { it.x }.average(); val cy = room.polygon.map { it.y }.average()
                val c = t.toScreen(Vec2(cx, cy))
                val xs = room.polygon.map { it.x }; val ys = room.polygon.map { it.y }
                val w = xs.max() - xs.min(); val h = ys.max() - ys.min()
                drawContext.canvas.nativeCanvas.apply {
                    val paint = android.graphics.Paint().apply {
                        color = android.graphics.Color.argb(255,
                            (palette.text.red * 255).toInt(), (palette.text.green * 255).toInt(), (palette.text.blue * 255).toInt())
                        textSize = 30f; textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true
                        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
                    }
                    drawText(room.name.uppercase(), c.x, c.y - 4f, paint)
                    paint.textSize = 24f; paint.typeface = android.graphics.Typeface.SANS_SERIF
                    paint.color = android.graphics.Color.argb(255,
                        (palette.muted.red * 255).toInt(), (palette.muted.green * 255).toInt(), (palette.muted.blue * 255).toInt())
                    drawText("(${fmt(w)}m × ${fmt(h)}m) · ${fmt(roomArea(room))} m²", c.x, c.y + 30f, paint)
                }
            }
        }

        // Stairs
        project.stairs.filter { it.floorId == project.activeFloorId }.forEach { stair ->
            val steps = 10
            for (i in 0 until steps) {
                val y0 = stair.origin.y + stair.lengthM * i / steps
                val y1 = stair.origin.y + stair.lengthM * (i + 1) / steps
                drawRect(palette.accentSoft,
                    topLeft = t.toScreen(Vec2(stair.origin.x, y1)),
                    size = Size((stair.widthM * t.scale).toFloat(), ((y1 - y0) * t.scale).toFloat()))
                drawLine(palette.dimension, t.toScreen(Vec2(stair.origin.x, y0)),
                    t.toScreen(Vec2(stair.origin.x + stair.widthM, y0)), 1.6f)
            }
            drawLine(palette.accent, t.toScreen(Vec2(stair.origin.x + stair.widthM / 2, stair.origin.y)),
                t.toScreen(Vec2(stair.origin.x + stair.widthM / 2, stair.origin.y + stair.lengthM)), 2.4f)
        }

        // Walls (with SIZE preview offset)
        floorWalls.forEach { wall ->
            val isSizeTarget = tool == Tool.SIZE && wall.id == sizeWallId
            val off = if (isSizeTarget) sizeDelta else Vec2(0.0, 0.0)
            val a = Vec2(wall.a.x + off.x, wall.a.y + off.y)
            val b = Vec2(wall.b.x + off.x, wall.b.y + off.y)
            drawWall(a, b, wall.thicknessM + 0.06, palette.wallFill)
            drawWall(a, b, wall.thicknessM, if (wall.id == selectedWallId || isSizeTarget) palette.accent else palette.wall)
        }

        // Openings
        project.openings.forEach { o ->
            val wall = floorWalls.firstOrNull { it.id == o.wallId } ?: return@forEach
            val len = wallLength(wall); if (len == 0.0) return@forEach
            val ux = (wall.b.x - wall.a.x) / len; val uy = (wall.b.y - wall.a.y) / len
            val p1 = Vec2(wall.a.x + ux * o.offsetM, wall.a.y + uy * o.offsetM)
            val p2 = Vec2(wall.a.x + ux * (o.offsetM + o.widthM), wall.a.y + uy * (o.offsetM + o.widthM))
            // punch the wall
            drawLine(palette.bg, t.toScreen(p1), t.toScreen(p2),
                strokeWidth = max(4f, (wall.thicknessM * t.scale).toFloat() + 2f), cap = StrokeCap.Square)
            if (o.type == OpeningType.WINDOW) {
                drawLine(palette.window, t.toScreen(p1), t.toScreen(p2), 3.5f)
                val n = Vec2(-uy * 0.07, ux * 0.07)
                drawLine(palette.window, t.toScreen(Vec2(p1.x + n.x, p1.y + n.y)), t.toScreen(Vec2(p2.x + n.x, p2.y + n.y)), 1.8f)
                drawLine(palette.window, t.toScreen(Vec2(p1.x - n.x, p1.y - n.y)), t.toScreen(Vec2(p2.x - n.x, p2.y - n.y)), 1.8f)
            } else {
                drawLine(palette.door, t.toScreen(p1), t.toScreen(p2), 2.5f)
                val hinge = p1
                val leafEnd = Vec2(hinge.x - uy * o.widthM, hinge.y + ux * o.widthM)
                drawLine(palette.door, t.toScreen(hinge), t.toScreen(leafEnd), 3f)
                val arc = Path()
                val startAng = atan2(leafEnd.y - hinge.y, leafEnd.x - hinge.x)
                for (i in 0..24) {
                    val ang = startAng - (Math.PI / 2) * i / 24.0
                    val pt = Vec2(hinge.x + cos(ang) * o.widthM, hinge.y + sin(ang) * o.widthM)
                    val o2 = t.toScreen(pt)
                    if (i == 0) arc.moveTo(o2.x, o2.y) else arc.lineTo(o2.x, o2.y)
                }
                drawPath(arc, palette.door.copy(alpha = 0.55f), style = Stroke(width = 2f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 7f))))
            }
        }

        // Dimensions for rooms (top + right of each room bbox)
        project.rooms.filter { it.floorId == project.activeFloorId }.forEach { room ->
            if (room.polygon.isEmpty()) return@forEach
            val xs = room.polygon.map { it.x }; val ys = room.polygon.map { it.y }
            drawDimension(t, palette, Vec2(xs.min(), ys.max()), Vec2(xs.max(), ys.max()), 0.55, horizontal = true)
            drawDimension(t, palette, Vec2(xs.max(), ys.min()), Vec2(xs.max(), ys.max()), 0.55, horizontal = false)
        }

        // Auto Merge union outlines
        if (project.autoMerge) {
            autoMergeOutlines(project, project.activeFloorId).forEach { outline ->
                val path = Path().apply {
                    val first = t.toScreen(outline.first()); moveTo(first.x, first.y)
                    outline.drop(1).forEach { val o = t.toScreen(it); lineTo(o.x, o.y) }
                    close()
                }
                drawPath(path, palette.accent, style = Stroke(width = 4f))
            }
        }
        // Vibe Sketch freehand region (live stroke + confirmed region)
        val vibePts = if (vibeStroke.isNotEmpty()) vibeStroke else vibeRegion
        if (vibePts.size >= 2) {
            val path = Path().apply {
                val first = t.toScreen(vibePts.first()); moveTo(first.x, first.y)
                vibePts.drop(1).forEach { val o = t.toScreen(it); lineTo(o.x, o.y) }
                close()
            }
            drawPath(path, palette.accent.copy(alpha = 0.14f))
            drawPath(path, palette.accent, style = Stroke(width = 4f, cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 9f))))
        }
        measureStart?.let { m0 ->
            drawCircle(palette.accent, radius = 12f, center = t.toScreen(m0), style = Stroke(3.5f))
            dragNow?.let { e2 ->
                drawLine(palette.accent, t.toScreen(m0), t.toScreen(e2), 3f)
                drawPreviewLabel(t, palette, e2,
                    "${fmt(hypot(e2.x - m0.x, e2.y - m0.y))} m")
            }
        }
        // Drag preview
        val s = dragStart; val e = dragNow
        if (s != null && e != null && (tool == Tool.ROOM || tool == Tool.WALL || tool == Tool.CIRCLE)) {
            val dash = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
            when (tool) {
                Tool.ROOM -> {
                    val tl = t.toScreen(Vec2(min(s.x, e.x), max(s.y, e.y)))
                    drawRect(palette.accent, topLeft = tl,
                        size = Size((abs(e.x - s.x) * t.scale).toFloat(), (abs(e.y - s.y) * t.scale).toFloat()), style = dash)
                    drawPreviewLabel(t, palette, e, "${fmt(abs(e.x - s.x))} × ${fmt(abs(e.y - s.y))} m")
                }
                Tool.WALL -> {
                    drawLine(palette.accent, t.toScreen(s), t.toScreen(e), 4f, cap = StrokeCap.Round)
                    drawPreviewLabel(t, palette, e, "${fmt(hypot(e.x - s.x, e.y - s.y))} m")
                }
                Tool.CIRCLE -> {
                    val r = hypot(e.x - s.x, e.y - s.y)
                    drawCircle(palette.accent, radius = (r * t.scale).toFloat(), center = t.toScreen(s), style = dash)
                    drawPreviewLabel(t, palette, e, "⌀ ${fmt(r * 2)} m")
                }
                else -> {}
            }
        }
        if (tool == Tool.BEVEL) {
            dragNow?.let { pt ->
                nearestCorner(project, project.activeFloorId, pt, 1.2)?.let { corner ->
                    drawCircle(palette.accent, radius = 16f, center = t.toScreen(corner), style = Stroke(3f))
                }
            }
        }
    }
}

fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPreviewLabel(
    t: ViewTransform, palette: Palette, at: Vec2, label: String
) {
    val o = t.toScreen(at)
    drawContext.canvas.nativeCanvas.apply {
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(255, (palette.accent.red * 255).toInt(),
                (palette.accent.green * 255).toInt(), (palette.accent.blue * 255).toInt())
            textSize = 28f; isAntiAlias = true
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
        }
        drawText(label, o.x + 18f, o.y - 18f, paint)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDimension(
    t: ViewTransform, palette: Palette, a: Vec2, b: Vec2, offsetM: Double, horizontal: Boolean
) {
    val off = if (horizontal) Vec2(0.0, offsetM) else Vec2(offsetM, 0.0)
    val a2 = Vec2(a.x + off.x, a.y + off.y); val b2 = Vec2(b.x + off.x, b.y + off.y)
    val sa = t.toScreen(a2); val sb = t.toScreen(b2)
    drawLine(palette.dimension, t.toScreen(a), sa, 1.2f)
    drawLine(palette.dimension, t.toScreen(b), sb, 1.2f)
    drawLine(palette.dimension, sa, sb, 1.6f)
    // end ticks
    val tick = 7f
    if (horizontal) {
        drawLine(palette.dimension, Offset(sa.x, sa.y - tick), Offset(sa.x, sa.y + tick), 1.8f)
        drawLine(palette.dimension, Offset(sb.x, sb.y - tick), Offset(sb.x, sb.y + tick), 1.8f)
    } else {
        drawLine(palette.dimension, Offset(sa.x - tick, sa.y), Offset(sa.x + tick, sa.y), 1.8f)
        drawLine(palette.dimension, Offset(sb.x - tick, sb.y), Offset(sb.x + tick, sb.y), 1.8f)
    }
    val len = hypot(b.x - a.x, b.y - a.y)
    val mid = Offset((sa.x + sb.x) / 2, (sa.y + sb.y) / 2)
    drawContext.canvas.nativeCanvas.apply {
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(255, (palette.dimension.red * 255).toInt(),
                (palette.dimension.green * 255).toInt(), (palette.dimension.blue * 255).toInt())
            textSize = 25f; textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true
        }
        if (horizontal) drawText("${fmt(len)} m", mid.x, mid.y - 10f, paint)
        else {
            save(); rotate(-90f, mid.x, mid.y)
            drawText("${fmt(len)} m", mid.x, mid.y - 10f, paint); restore()
        }
    }
}
