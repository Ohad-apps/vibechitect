package com.ohadapps.vibechitect.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohadapps.vibechitect.core.ComponentKind
import com.ohadapps.vibechitect.core.DimAnchor
import com.ohadapps.vibechitect.core.Inference
import com.ohadapps.vibechitect.core.InferenceKind
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.Units
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.autoMergeHiddenWallIds
import com.ohadapps.vibechitect.core.autoMergeOutlines
import com.ohadapps.vibechitect.core.componentCorners
import com.ohadapps.vibechitect.core.dimensionLength
import com.ohadapps.vibechitect.core.inferSnap
import com.ohadapps.vibechitect.core.nearestCorner
import com.ohadapps.vibechitect.core.nearestDimAnchor
import com.ohadapps.vibechitect.core.nearestWall
import com.ohadapps.vibechitect.core.pointInPolygonInclusive
import com.ohadapps.vibechitect.core.resolveDimension
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.snapValue
import com.ohadapps.vibechitect.core.wallLength
import com.ohadapps.vibechitect.core.wallTypeOf
import kotlinx.coroutines.withTimeoutOrNull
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

/** A drawn-but-uncommitted wall/room waiting on the numeric pill. */
private sealed class PendingDraw {
    data class WallPending(val a: Vec2, val b: Vec2) : PendingDraw()
    data class RoomPending(val x: Double, val y: Double, val w: Double, val h: Double) : PendingDraw()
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
    ortho: Boolean = false,
    polar: Boolean = true,
    onRadial: (Offset, Vec2) -> Unit = { _, _ -> },
    onDimensionPair: (DimAnchor, DimAnchor) -> Unit = { _, _ -> },
    onComponentTap: (Vec2) -> Unit = {},
    selectedComponentId: String? = null,
    demoInference: Boolean = false,
    demoPill: Boolean = false,
    modifier: Modifier = Modifier
) {
    var dragStart by remember {
        mutableStateOf(if (demoInference) Vec2(5.6, 1.0) else null)
    }
    var dragNow by remember {
        mutableStateOf(if (demoInference) Vec2(5.6, 3.0) else null)
    }
    var sizeWallId by remember { mutableStateOf<String?>(null) }
    var vibeStroke by remember { mutableStateOf<List<Vec2>>(emptyList()) }
    var measureStart by remember { mutableStateOf<Vec2?>(null) }
    var moveRoomId by remember { mutableStateOf<String?>(null) }
    var sizeDelta by remember { mutableStateOf(Vec2(0.0, 0.0)) }
    var inference by remember {
        mutableStateOf<Inference?>(
            if (demoInference) inferSnap(
                project.copy(gridAxes = emptyList()), project.activeFloorId,
                Vec2(5.6, 3.08), anchor = Vec2(5.6, 1.0),
                radiusM = 0.35, polarIncrementDeg = null
            ) else null
        )
    }
    var pending by remember {
        mutableStateOf<PendingDraw?>(
            if (demoPill) PendingDraw.WallPending(Vec2(0.5, 5.8), Vec2(3.7, 5.8))
            else null
        )
    }
    var pillEditing by remember { mutableStateOf(false) }
    var dimAnchorA by remember { mutableStateOf<DimAnchor?>(null) }
    var dimPointA by remember { mutableStateOf<Vec2?>(null) }

    fun snapRadiusM(): Double = (26f / transform.scale).toDouble().coerceIn(0.12, 0.6)

    fun infer(raw: Vec2, anchor: Vec2?): Inference {
        val inf = inferSnap(
            project, project.activeFloorId, raw, anchor = anchor,
            radiusM = snapRadiusM(), ortho = ortho,
            polarIncrementDeg = if (polar && !ortho) 15.0 else null
        )
        inference = inf
        return inf
    }

    Box(modifier.fillMaxSize()) {
    Canvas(
        modifier = Modifier.fillMaxSize().background(palette.bg)
            .pointerInput(tool, project.activeFloorId, ortho, polar) {
                awaitPointerEventScope {
                    var stylusDown = false
                    var lastPinchDist = 0f
                    var lastPinchCenter: Offset? = null
                    var downAtMs = 0L
                    var downPos: Offset? = null
                    var moved = false
                    var radialFired = false
                    var pointerDown = false
                    while (true) {
                        // Long-press detection: stationary pen/finger opens radial.
                        val event = if (pointerDown && !moved && !radialFired &&
                            (tool == Tool.SELECT || tool == Tool.SIZE)
                        ) {
                            val timed = withTimeoutOrNull(520) { awaitPointerEvent() }
                            if (timed == null) {
                                val pos = downPos
                                if (pos != null) {
                                    radialFired = true
                                    onRadial(pos, transform.toWorld(pos))
                                }
                                continue
                            }
                            timed
                        } else {
                            awaitPointerEvent()
                        }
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
                            dragStart = null; dragNow = null; inference = null
                            pressed.forEach { it.consume() }
                            continue
                        }
                        lastPinchDist = 0f; lastPinchCenter = null
                        val change = event.changes.firstOrNull() ?: continue
                        val isStylus = change.type == PointerType.Stylus ||
                            change.type == PointerType.Eraser
                        if (isStylus && change.pressed) stylusDown = true
                        if (!change.pressed) stylusDown = false
                        if (stylusDown && !isStylus) continue
                        val rawWorld = transform.toWorld(change.position)
                        when {
                            change.pressed && !change.previousPressed -> {
                                pointerDown = true; moved = false; radialFired = false
                                downAtMs = System.currentTimeMillis()
                                downPos = change.position
                                val start = when (tool) {
                                    Tool.WALL, Tool.ROOM, Tool.CIRCLE, Tool.MEASURE,
                                    Tool.DIMENSION, Tool.COMPONENT ->
                                        infer(rawWorld, null).point
                                    else -> Vec2(
                                        snapValue(rawWorld.x, project.gridM / 10.0, project.snap),
                                        snapValue(rawWorld.y, project.gridM / 10.0, project.snap)
                                    )
                                }
                                dragStart = start; dragNow = start
                                onCursor(start)
                                if (tool == Tool.VIBE) vibeStroke = listOf(start)
                                if (tool == Tool.SELECT) {
                                    moveRoomId = project.rooms.firstOrNull { r ->
                                        r.floorId == project.activeFloorId &&
                                            pointInPolygonInclusive(start, r.polygon)
                                    }?.id
                                }
                                if (tool == Tool.SIZE) {
                                    sizeWallId = nearestWall(
                                        project, project.activeFloorId, start, 0.6)?.id
                                    sizeDelta = Vec2(0.0, 0.0)
                                }
                                change.consume()
                            }
                            change.pressed && change.previousPressed -> {
                                val dp = downPos
                                if (dp != null &&
                                    hypot(change.position.x - dp.x,
                                        change.position.y - dp.y) > 14f
                                ) moved = true
                                val s = dragStart
                                val now = when (tool) {
                                    Tool.WALL, Tool.ROOM, Tool.MEASURE, Tool.DIMENSION ->
                                        infer(rawWorld, s).point
                                    Tool.CIRCLE -> infer(rawWorld, s).point
                                    else -> Vec2(
                                        snapValue(rawWorld.x, project.gridM / 10.0, project.snap),
                                        snapValue(rawWorld.y, project.gridM / 10.0, project.snap)
                                    )
                                }
                                dragNow = now
                                onCursor(now)
                                if (tool == Tool.VIBE) vibeStroke = vibeStroke + now
                                if (tool == Tool.SELECT && s != null && !isStylus &&
                                    moveRoomId == null
                                ) {
                                    val prevWorld = transform.toWorld(change.previousPosition)
                                    val nowWorld = transform.toWorld(change.position)
                                    transform.origin += Offset(
                                        ((nowWorld.x - prevWorld.x) * transform.scale).toFloat(),
                                        (-(nowWorld.y - prevWorld.y) * transform.scale).toFloat()
                                    )
                                }
                                if (tool == Tool.SIZE && s != null) {
                                    sizeDelta = Vec2(
                                        snapValue(now.x - s.x, 0.1, project.snap),
                                        snapValue(now.y - s.y, 0.1, project.snap)
                                    )
                                }
                                change.consume()
                            }
                            !change.pressed && change.previousPressed -> {
                                pointerDown = false
                                val s = dragStart
                                val e = dragNow ?: rawWorld
                                if (s != null && !radialFired) {
                                    when (tool) {
                                        Tool.VIBE -> {
                                            if (vibeStroke.size >= 2) onVibeRegion(vibeStroke)
                                            else onTapPoint(e)
                                            vibeStroke = emptyList()
                                        }
                                        Tool.MEASURE -> {
                                            val pt = infer(rawWorld, measureStart).point
                                            val m0 = measureStart
                                            if (m0 == null) {
                                                measureStart = pt
                                                onMeasure("Measure: tap the second point")
                                            } else {
                                                val d = hypot(pt.x - m0.x, pt.y - m0.y)
                                                onMeasure("Distance ${fmt(d)} m")
                                                measureStart = null
                                            }
                                        }
                                        Tool.DIMENSION -> {
                                            val anchor = nearestDimAnchor(
                                                project, project.activeFloorId, e)
                                            val first = dimAnchorA
                                            if (first == null) {
                                                dimAnchorA = anchor; dimPointA = e
                                                onMeasure("Dimension: tap the second point")
                                            } else {
                                                onDimensionPair(first, anchor)
                                                dimAnchorA = null; dimPointA = null
                                            }
                                        }
                                        Tool.COMPONENT -> onComponentTap(e)
                                        Tool.SELECT -> {
                                            val rid = moveRoomId
                                            val ddx = snapValue(e.x - s.x, 0.1, project.snap)
                                            val ddy = snapValue(e.y - s.y, 0.1, project.snap)
                                            if (rid != null &&
                                                (abs(ddx) > 0.15 || abs(ddy) > 0.15)
                                            ) {
                                                onMoveRoom(rid, ddx, ddy)
                                            } else onTapPoint(e)
                                            moveRoomId = null
                                        }
                                        Tool.ROOM -> {
                                            val x = min(s.x, e.x); val y = min(s.y, e.y)
                                            val w = abs(e.x - s.x); val h = abs(e.y - s.y)
                                            if (w >= 0.5 && h >= 0.5) {
                                                pending = PendingDraw.RoomPending(x, y, w, h)
                                            } else onTapPoint(e)
                                        }
                                        Tool.CIRCLE -> {
                                            val r = hypot(e.x - s.x, e.y - s.y)
                                            if (r >= 0.5) onCircleRoom(s, r) else onTapPoint(e)
                                        }
                                        Tool.WALL -> {
                                            if (hypot(e.x - s.x, e.y - s.y) >= 0.3) {
                                                pending = PendingDraw.WallPending(s, e)
                                            } else onTapPoint(e)
                                        }
                                        Tool.SIZE -> {
                                            val id = sizeWallId
                                            if (id != null &&
                                                (abs(sizeDelta.x) > 0.01 ||
                                                    abs(sizeDelta.y) > 0.01)
                                            ) {
                                                val wall = project.walls
                                                    .firstOrNull { it.id == id }
                                                if (wall != null) {
                                                    val len = wallLength(wall)
                                                        .coerceAtLeast(0.001)
                                                    val nx = -(wall.b.y - wall.a.y) / len
                                                    val ny = (wall.b.x - wall.a.x) / len
                                                    val along = sizeDelta.x * nx +
                                                        sizeDelta.y * ny
                                                    onSizeMove(id, nx * along, ny * along)
                                                }
                                            } else onTapPoint(e)
                                            sizeWallId = null
                                            sizeDelta = Vec2(0.0, 0.0)
                                        }
                                        else -> onTapPoint(e)
                                    }
                                }
                                if (!demoInference) {
                                    dragStart = null; dragNow = null
                                }
                                change.consume()
                            }
                        }
                    }
                }
            }
    ) {
        drawPlanScene(
            project, palette, tool, transform, selectedWallId, selectedRoomIds,
            selectedComponentId, vibeRegion, vibeStroke, dragStart, dragNow,
            sizeWallId, sizeDelta, measureStart, dimPointA, inference, pending
        )
    }

    // Numeric pill bar for a pending wall/room: tap value to type exact.
    pending?.let { pend ->
        val label = when (pend) {
            is PendingDraw.WallPending ->
                "Wall ${fmt(hypot(pend.b.x - pend.a.x, pend.b.y - pend.a.y))} m"
            is PendingDraw.RoomPending ->
                "Room ${fmt(pend.w)} × ${fmt(pend.h)} m"
        }
        Surface(
            color = palette.panel, shape = RoundedCornerShape(999.dp),
            shadowElevation = 8.dp,
            modifier = Modifier.align(Alignment.BottomCenter)
                .padding(bottom = 64.dp)
                .border(1.5.dp, palette.accent, RoundedCornerShape(999.dp))
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(label, color = palette.text, fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        .background(palette.accentSoft)
                        .clickable { pillEditing = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp))
                Text("tap value = exact", color = palette.muted, fontSize = 11.sp)
                Button(onClick = {
                    when (pend) {
                        is PendingDraw.WallPending -> onWallLine(pend.a, pend.b)
                        is PendingDraw.RoomPending ->
                            onRoomRect(pend.x, pend.y, pend.w, pend.h)
                    }
                    pending = null
                }) { Text("✓ Apply") }
                OutlinedButton(onClick = { pending = null }) { Text("✗") }
            }
        }
    }

    if (pillEditing) {
        val pend = pending
        if (pend != null) {
            PillEditDialog(
                palette = palette, pending = pend,
                onApply = { updated -> pending = updated; pillEditing = false },
                onDismiss = { pillEditing = false }
            )
        } else pillEditing = false
    }
    }
}

@Composable
private fun PillEditDialog(
    palette: Palette,
    pending: PendingDraw,
    onApply: (PendingDraw) -> Unit,
    onDismiss: () -> Unit
) {
    val current = when (pending) {
        is PendingDraw.WallPending ->
            hypot(pending.b.x - pending.a.x, pending.b.y - pending.a.y)
        is PendingDraw.RoomPending -> pending.w
    }
    var text by remember {
        mutableStateOf(
            when (pending) {
                is PendingDraw.WallPending -> fmt(current)
                is PendingDraw.RoomPending -> "${fmt(pending.w)} x ${fmt(pending.h)}"
            }
        )
    }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exact size — tap-to-type") },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { text = it; error = null },
                    singleLine = true,
                    label = {
                        Text(
                            if (pending is PendingDraw.RoomPending)
                                "Width x Height" else "Length"
                        )
                    },
                    modifier = Modifier.width(320.dp)
                )
                Spacer(Modifier.padding(4.dp))
                Text(
                    "Accepts 3.2m · 320cm · 3200mm · 3200 · 10'6\" · 2*450+100 · +200",
                    color = palette.muted, fontSize = 12.sp
                )
                error?.let {
                    Text("⚠ $it", color = palette.danger, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                when (pending) {
                    is PendingDraw.WallPending -> {
                        Units.parseLengthM(text, currentM = current)
                            .onSuccess { len ->
                                if (len < 0.05) {
                                    error = "Wall must be at least 0.05 m"
                                } else {
                                    val dx = pending.b.x - pending.a.x
                                    val dy = pending.b.y - pending.a.y
                                    val cur = hypot(dx, dy).coerceAtLeast(1e-9)
                                    onApply(
                                        PendingDraw.WallPending(
                                            pending.a,
                                            Vec2(
                                                pending.a.x + dx / cur * len,
                                                pending.a.y + dy / cur * len
                                            )
                                        )
                                    )
                                }
                            }
                            .onFailure { error = it.message }
                    }
                    is PendingDraw.RoomPending -> {
                        val parts = text.split(Regex("[xX×]")).map { it.trim() }
                        if (parts.size != 2) {
                            error = "Write width x height, e.g. 3.2m x 4m"
                        } else {
                            val w = Units.parseLengthM(parts[0], pending.w)
                            val h = Units.parseLengthM(parts[1], pending.h)
                            if (w.isSuccess && h.isSuccess) {
                                onApply(pending.copy(
                                    w = w.getOrThrow(), h = h.getOrThrow()))
                            } else {
                                error = (w.exceptionOrNull() ?: h.exceptionOrNull())
                                    ?.message
                            }
                        }
                    }
                }
            }) { Text("Set exact") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)

// ------------------------------------------------------------ scene drawing

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPlanScene(
    project: Project,
    palette: Palette,
    tool: Tool,
    t: ViewTransform,
    selectedWallId: String?,
    selectedRoomIds: Set<String>,
    selectedComponentId: String?,
    vibeRegion: List<Vec2>,
    vibeStroke: List<Vec2>,
    dragStart: Vec2?,
    dragNow: Vec2?,
    sizeWallId: String?,
    sizeDelta: Vec2,
    measureStart: Vec2?,
    dimPointA: Vec2?,
    inference: Inference?,
    pending: PendingDraw?
) {
    val topLeft = t.toWorld(Offset(0f, 0f))
    val bottomRight = t.toWorld(Offset(size.width, size.height))
    var gx = kotlin.math.floor(min(topLeft.x, bottomRight.x))
    while (gx <= max(topLeft.x, bottomRight.x)) {
        val major = abs(gx % 5.0) < 0.01
        drawLine(if (major) palette.gridMajor else palette.gridMinor,
            Offset(t.toScreen(Vec2(gx, 0.0)).x, 0f),
            Offset(t.toScreen(Vec2(gx, 0.0)).x, size.height),
            if (major) 1.4f else 1f)
        gx += 1.0
    }
    var gy = kotlin.math.floor(min(topLeft.y, bottomRight.y))
    while (gy <= max(topLeft.y, bottomRight.y)) {
        val major = abs(gy % 5.0) < 0.01
        drawLine(if (major) palette.gridMajor else palette.gridMinor,
            Offset(0f, t.toScreen(Vec2(0.0, gy)).y),
            Offset(size.width, t.toScreen(Vec2(0.0, gy)).y),
            if (major) 1.4f else 1f)
        gy += 1.0
    }

    val hiddenByAutoMerge = autoMergeHiddenWallIds(project, project.activeFloorId)
    val floorWalls = project.walls.filter {
        it.floorId == project.activeFloorId && it.id !in hiddenByAutoMerge &&
            it.layer !in project.hiddenLayers
    }
    val ghostWalls = project.walls.filter { it.floorId != project.activeFloorId }
    val boundsPts = floorWalls.flatMap { listOf(it.a, it.b) }
    val minBX = boundsPts.minOfOrNull { it.x } ?: 0.0
    val maxBX = boundsPts.maxOfOrNull { it.x } ?: 0.0
    val minBY = boundsPts.minOfOrNull { it.y } ?: 0.0
    val maxBY = boundsPts.maxOfOrNull { it.y } ?: 0.0

    // Datum grids A/B/C · 1/2/3 with bubbles.
    val gridColor = Color(0xFF94A3B8)
    for (g in project.gridAxes) {
        val dash = PathEffect.dashPathEffect(floatArrayOf(22f, 7f, 5f, 7f))
        if (g.vertical) {
            val x = t.toScreen(Vec2(g.positionM, 0.0)).x
            drawLine(gridColor.copy(alpha = 0.75f),
                Offset(x, t.toScreen(Vec2(0.0, maxBY + 0.9)).y),
                Offset(x, t.toScreen(Vec2(0.0, minBY - 0.9)).y),
                1.6f, pathEffect = dash)
            drawGridBubble(t, palette, Vec2(g.positionM, maxBY + 1.3), g.label)
        } else {
            val y = t.toScreen(Vec2(0.0, g.positionM)).y
            drawLine(gridColor.copy(alpha = 0.75f),
                Offset(t.toScreen(Vec2(minBX - 0.9, 0.0)).x, y),
                Offset(t.toScreen(Vec2(maxBX + 0.9, 0.0)).x, y),
                1.6f, pathEffect = dash)
            drawGridBubble(t, palette, Vec2(minBX - 1.3, g.positionM), g.label)
        }
    }

    fun drawWallSeg(a: Vec2, b: Vec2, thickness: Double, color: Color, alpha: Float = 1f) {
        drawLine(color.copy(alpha = alpha), t.toScreen(a), t.toScreen(b),
            strokeWidth = max(3f, (thickness * t.scale).toFloat()), cap = StrokeCap.Square)
    }
    ghostWalls.forEach { drawWallSeg(it.a, it.b, it.thicknessM, palette.muted, 0.25f) }

    // Room fills + labels.
    project.rooms.filter {
        it.floorId == project.activeFloorId && it.layer !in project.hiddenLayers
    }.forEach { room ->
        if (room.polygon.size >= 3) {
            val path = Path().apply {
                val first = t.toScreen(room.polygon.first()); moveTo(first.x, first.y)
                room.polygon.drop(1).forEach { val o = t.toScreen(it); lineTo(o.x, o.y) }
                close()
            }
            drawPath(path, palette.accentSoft.copy(
                alpha = if (room.id in selectedRoomIds) 0.65f else 0.35f))
            if (room.id in selectedRoomIds) {
                drawPath(path, palette.accent, style = Stroke(width = 3.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 8f))))
            }
            val cx = room.polygon.map { it.x }.average()
            val cy = room.polygon.map { it.y }.average()
            val c = t.toScreen(Vec2(cx, cy))
            val xs = room.polygon.map { it.x }; val ys = room.polygon.map { it.y }
            val w = xs.max() - xs.min(); val h = ys.max() - ys.min()
            drawContext.canvas.nativeCanvas.apply {
                val paint = android.graphics.Paint().apply {
                    color = android.graphics.Color.argb(255,
                        (palette.text.red * 255).toInt(),
                        (palette.text.green * 255).toInt(),
                        (palette.text.blue * 255).toInt())
                    textSize = 30f
                    textAlign = android.graphics.Paint.Align.CENTER
                    isAntiAlias = true
                    typeface = android.graphics.Typeface.create(
                        android.graphics.Typeface.SANS_SERIF,
                        android.graphics.Typeface.BOLD)
                }
                drawText(room.name.uppercase(), c.x, c.y - 4f, paint)
                paint.textSize = 24f
                paint.typeface = android.graphics.Typeface.SANS_SERIF
                paint.color = android.graphics.Color.argb(255,
                    (palette.muted.red * 255).toInt(),
                    (palette.muted.green * 255).toInt(),
                    (palette.muted.blue * 255).toInt())
                drawText("(${fmt(w)}m × ${fmt(h)}m) · ${fmt(roomArea(room))} m²",
                    c.x, c.y + 30f, paint)
            }
        }
    }

    // Stairs (legacy element).
    project.stairs.filter { it.floorId == project.activeFloorId }.forEach { stair ->
        val steps = 10
        for (i in 0 until steps) {
            val y0 = stair.origin.y + stair.lengthM * i / steps
            val y1 = stair.origin.y + stair.lengthM * (i + 1) / steps
            drawRect(palette.accentSoft,
                topLeft = t.toScreen(Vec2(stair.origin.x, y1)),
                size = Size((stair.widthM * t.scale).toFloat(),
                    ((y1 - y0) * t.scale).toFloat()))
            drawLine(palette.dimension, t.toScreen(Vec2(stair.origin.x, y0)),
                t.toScreen(Vec2(stair.origin.x + stair.widthM, y0)), 1.6f)
        }
        drawLine(palette.accent,
            t.toScreen(Vec2(stair.origin.x + stair.widthM / 2, stair.origin.y)),
            t.toScreen(Vec2(stair.origin.x + stair.widthM / 2,
                stair.origin.y + stair.lengthM)), 2.4f)
    }

    // Components (blocks) with kind symbols.
    for (inst in project.components.filter { it.floorId == project.activeFloorId }) {
        val type = project.componentTypes.firstOrNull { it.id == inst.typeId } ?: continue
        val corners = componentCorners(type, inst)
        val path = Path().apply {
            val first = t.toScreen(corners.first()); moveTo(first.x, first.y)
            corners.drop(1).forEach { val o = t.toScreen(it); lineTo(o.x, o.y) }
            close()
        }
        val compColor = Color(type.colorArgb)
        val selected = inst.id == selectedComponentId
        drawPath(path, compColor.copy(alpha = 0.16f))
        drawPath(path, if (selected) palette.accent else compColor,
            style = Stroke(width = if (selected) 4f else 2.6f))
        val c = t.toScreen(inst.at)
        when (type.kind) {
            ComponentKind.COLUMN -> {
                drawLine(compColor, t.toScreen(corners[0]), t.toScreen(corners[2]), 2f)
                drawLine(compColor, t.toScreen(corners[1]), t.toScreen(corners[3]), 2f)
            }
            ComponentKind.STAIR -> {
                for (i in 1..7) {
                    val f = i / 8.0
                    val a = Vec2(
                        corners[0].x + (corners[3].x - corners[0].x) * f,
                        corners[0].y + (corners[3].y - corners[0].y) * f)
                    val b = Vec2(
                        corners[1].x + (corners[2].x - corners[1].x) * f,
                        corners[1].y + (corners[2].y - corners[1].y) * f)
                    drawLine(compColor, t.toScreen(a), t.toScreen(b), 1.6f)
                }
            }
            ComponentKind.WC, ComponentKind.SINK ->
                drawCircle(compColor, radius = max(6f, type.widthM.toFloat() * t.scale / 3f),
                    center = c, style = Stroke(2.2f))
            ComponentKind.BED, ComponentKind.SOFA -> {
                val a = Vec2(
                    corners[3].x + (corners[0].x - corners[3].x) * 0.25,
                    corners[3].y + (corners[0].y - corners[3].y) * 0.25)
                val b = Vec2(
                    corners[2].x + (corners[1].x - corners[2].x) * 0.25,
                    corners[2].y + (corners[1].y - corners[2].y) * 0.25)
                drawLine(compColor, t.toScreen(a), t.toScreen(b), 2.2f)
            }
            else -> drawCircle(compColor, radius = 4f, center = c)
        }
        drawContext.canvas.nativeCanvas.apply {
            val paint = android.graphics.Paint().apply {
                color = android.graphics.Color.argb(255,
                    (palette.muted.red * 255).toInt(),
                    (palette.muted.green * 255).toInt(),
                    (palette.muted.blue * 255).toInt())
                textSize = 19f
                textAlign = android.graphics.Paint.Align.CENTER
                isAntiAlias = true
            }
            drawText(type.name.substringBefore(' '), c.x,
                c.y + (type.depthM * t.scale / 2).toFloat() + 22f, paint)
        }
    }

    // Walls: type colour body + composite layer lines.
    floorWalls.forEach { wall ->
        val isSizeTarget = tool == Tool.SIZE && wall.id == sizeWallId
        val off = if (isSizeTarget) sizeDelta else Vec2(0.0, 0.0)
        val a = Vec2(wall.a.x + off.x, wall.a.y + off.y)
        val b = Vec2(wall.b.x + off.x, wall.b.y + off.y)
        val type = project.wallTypeOf(wall)
        val typeColor = type?.let { Color(it.colorArgb) }
        drawWallSeg(a, b, wall.thicknessM + 0.06, palette.wallFill)
        drawWallSeg(a, b, wall.thicknessM,
            if (wall.id == selectedWallId || isSizeTarget) palette.accent
            else typeColor ?: palette.wall)
        if (type != null && type.layers.size > 1 && wall.id != selectedWallId) {
            val len = wallLength(wall).coerceAtLeast(1e-9)
            val nx = -(wall.b.y - wall.a.y) / len
            val ny = (wall.b.x - wall.a.x) / len
            var acc = -wall.thicknessM / 2.0
            for (layer in type.layers.dropLast(1)) {
                acc += layer.thicknessM
                drawLine(palette.bg.copy(alpha = 0.85f),
                    t.toScreen(Vec2(a.x + nx * acc, a.y + ny * acc)),
                    t.toScreen(Vec2(b.x + nx * acc, b.y + ny * acc)), 1.6f)
            }
        }
    }

    // Openings (hosted): punch + symbol + mark.
    project.openings.forEach { o ->
        val wall = floorWalls.firstOrNull { it.id == o.wallId } ?: return@forEach
        val len = wallLength(wall); if (len == 0.0) return@forEach
        val ux = (wall.b.x - wall.a.x) / len; val uy = (wall.b.y - wall.a.y) / len
        val p1 = Vec2(wall.a.x + ux * o.offsetM, wall.a.y + uy * o.offsetM)
        val p2 = Vec2(wall.a.x + ux * (o.offsetM + o.widthM),
            wall.a.y + uy * (o.offsetM + o.widthM))
        drawLine(palette.bg, t.toScreen(p1), t.toScreen(p2),
            strokeWidth = max(4f, (wall.thicknessM * t.scale).toFloat() + 2f),
            cap = StrokeCap.Square)
        if (o.type == OpeningType.WINDOW) {
            drawLine(palette.window, t.toScreen(p1), t.toScreen(p2), 3.5f)
            val n = Vec2(-uy * 0.07, ux * 0.07)
            drawLine(palette.window, t.toScreen(Vec2(p1.x + n.x, p1.y + n.y)),
                t.toScreen(Vec2(p2.x + n.x, p2.y + n.y)), 1.8f)
            drawLine(palette.window, t.toScreen(Vec2(p1.x - n.x, p1.y - n.y)),
                t.toScreen(Vec2(p2.x - n.x, p2.y - n.y)), 1.8f)
        } else {
            val rightHanded = o.swing.contains("right")
            val hinge = if (rightHanded) p2 else p1
            val leafDir = if (rightHanded) -1.0 else 1.0
            drawLine(palette.door, t.toScreen(p1), t.toScreen(p2), 2.5f)
            val leafEnd = Vec2(hinge.x - uy * o.widthM * leafDir,
                hinge.y + ux * o.widthM * leafDir)
            drawLine(palette.door, t.toScreen(hinge), t.toScreen(leafEnd), 3f)
            val arc = Path()
            val startAng = atan2(leafEnd.y - hinge.y, leafEnd.x - hinge.x)
            for (i in 0..24) {
                val ang = startAng - leafDir * (Math.PI / 2) * i / 24.0
                val pt = Vec2(hinge.x + cos(ang) * o.widthM,
                    hinge.y + sin(ang) * o.widthM)
                val o2 = t.toScreen(pt)
                if (i == 0) arc.moveTo(o2.x, o2.y) else arc.lineTo(o2.x, o2.y)
            }
            drawPath(arc, palette.door.copy(alpha = 0.55f), style = Stroke(width = 2f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 7f))))
        }
        if (o.mark.isNotBlank()) {
            val mid = t.toScreen(Vec2((p1.x + p2.x) / 2, (p1.y + p2.y) / 2))
            drawContext.canvas.nativeCanvas.apply {
                val paint = android.graphics.Paint().apply {
                    color = android.graphics.Color.argb(255,
                        (palette.text.red * 255).toInt(),
                        (palette.text.green * 255).toInt(),
                        (palette.text.blue * 255).toInt())
                    textSize = 20f
                    textAlign = android.graphics.Paint.Align.CENTER
                    isAntiAlias = true
                    typeface = android.graphics.Typeface.create(
                        android.graphics.Typeface.SANS_SERIF,
                        android.graphics.Typeface.BOLD)
                }
                drawText(o.mark, mid.x, mid.y - 16f, paint)
            }
        }
    }

    // Associative dimensions (bound to geometry; orphaned = red).
    for (dim in project.dimensions.filter { it.floorId == project.activeFloorId }) {
        val ends = resolveDimension(project, dim)
        if (ends == null) continue
        val (a, b) = ends
        drawAssocDimension(t, palette, a, b, dim.offsetM,
            dimensionLength(project, dim) ?: hypot(b.x - a.x, b.y - a.y))
    }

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

    // Vibe Sketch region.
    val vibePts = if (vibeStroke.isNotEmpty()) vibeStroke else vibeRegion
    if (vibePts.size >= 2) {
        val path = Path().apply {
            val first = t.toScreen(vibePts.first()); moveTo(first.x, first.y)
            vibePts.drop(1).forEach { val o = t.toScreen(it); lineTo(o.x, o.y) }
            close()
        }
        drawPath(path, palette.accent.copy(alpha = 0.14f))
        drawPath(path, palette.accent, style = Stroke(width = 4f,
            cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 9f))))
    }

    // Pending wall/room preview.
    when (val pend = pending) {
        is PendingDraw.WallPending -> {
            drawLine(palette.accent, t.toScreen(pend.a), t.toScreen(pend.b),
                6f, cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 9f)))
            drawNumericPill(t, palette, pend.b,
                "${fmt(hypot(pend.b.x - pend.a.x, pend.b.y - pend.a.y))} m")
        }
        is PendingDraw.RoomPending -> {
            val tl = t.toScreen(Vec2(pend.x, pend.y + pend.h))
            drawRect(palette.accent, topLeft = tl,
                size = Size((pend.w * t.scale).toFloat(), (pend.h * t.scale).toFloat()),
                style = Stroke(width = 3.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 8f))))
            drawNumericPill(t, palette, Vec2(pend.x + pend.w, pend.y + pend.h),
                "${fmt(pend.w)} × ${fmt(pend.h)} m")
        }
        null -> {}
    }

    measureStart?.let { m0 ->
        drawCircle(palette.accent, radius = 12f, center = t.toScreen(m0),
            style = Stroke(3.5f))
        dragNow?.let { e2 ->
            drawLine(palette.accent, t.toScreen(m0), t.toScreen(e2), 3f)
            drawNumericPill(t, palette, e2,
                "${fmt(hypot(e2.x - m0.x, e2.y - m0.y))} m")
        }
    }
    dimPointA?.let { a ->
        drawCircle(palette.dimension, radius = 11f, center = t.toScreen(a),
            style = Stroke(3.5f))
        dragNow?.let { e2 ->
            drawLine(palette.dimension, t.toScreen(a), t.toScreen(e2), 2.6f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 7f)))
            drawNumericPill(t, palette, e2,
                "${fmt(hypot(e2.x - a.x, e2.y - a.y))} m")
        }
    }

    // Drag preview + live numeric pill.
    val s = dragStart; val e = dragNow
    if (s != null && e != null &&
        (tool == Tool.ROOM || tool == Tool.WALL || tool == Tool.CIRCLE)
    ) {
        val dash = Stroke(width = 3f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
        when (tool) {
            Tool.ROOM -> {
                val tl = t.toScreen(Vec2(min(s.x, e.x), max(s.y, e.y)))
                drawRect(palette.accent, topLeft = tl,
                    size = Size((abs(e.x - s.x) * t.scale).toFloat(),
                        (abs(e.y - s.y) * t.scale).toFloat()), style = dash)
                drawNumericPill(t, palette, e,
                    "${fmt(abs(e.x - s.x))} × ${fmt(abs(e.y - s.y))} m")
            }
            Tool.WALL -> {
                drawLine(palette.accent, t.toScreen(s), t.toScreen(e), 4f,
                    cap = StrokeCap.Round)
                val ang = inference?.angleDeg
                drawNumericPill(t, palette, e,
                    "${fmt(hypot(e.x - s.x, e.y - s.y))} m" +
                        (ang?.let { " · ${it.toInt()}°" } ?: ""))
            }
            Tool.CIRCLE -> {
                val r = hypot(e.x - s.x, e.y - s.y)
                drawCircle(palette.accent, radius = (r * t.scale).toFloat(),
                    center = t.toScreen(s), style = dash)
                drawNumericPill(t, palette, e, "⌀ ${fmt(r * 2)} m")
            }
            else -> {}
        }
    }
    if (tool == Tool.SIZE && sizeWallId != null) {
        val wall = project.walls.firstOrNull { it.id == sizeWallId }
        if (wall != null) {
            val mid = Vec2((wall.a.x + wall.b.x) / 2 + sizeDelta.x,
                (wall.a.y + wall.b.y) / 2 + sizeDelta.y)
            drawNumericPill(t, palette, mid,
                "offset ${fmt(hypot(sizeDelta.x, sizeDelta.y))} m")
        }
    }
    if (tool == Tool.BEVEL) {
        dragNow?.let { pt ->
            nearestCorner(project, project.activeFloorId, pt, 1.2)?.let { corner ->
                drawCircle(palette.accent, radius = 16f,
                    center = t.toScreen(corner), style = Stroke(3f))
            }
        }
    }

    // Inference glyph + reason (explains itself).
    inference?.let { inf ->
        if (inf.kind != InferenceKind.NONE && inf.kind != InferenceKind.GRID) {
            inf.guideFrom?.let { from ->
                inf.guideTo?.let { to ->
                    drawLine(Color(0xFFF59E0B), t.toScreen(from), t.toScreen(to),
                        2.4f, pathEffect = PathEffect.dashPathEffect(
                            floatArrayOf(12f, 8f)))
                }
            }
            drawSnapGlyph(t, inf)
            if (inf.reason.isNotBlank()) {
                drawReasonChip(t, palette, inf.point, inf.reason)
            }
        }
    }

    // North arrow, top-right of canvas.
    val nRad = Math.toRadians(project.northDeg)
    val nc = Offset(size.width - 64f, 72f)
    val tip = Offset(
        nc.x + (sin(nRad) * 34).toFloat(),
        nc.y - (cos(nRad) * 34).toFloat()
    )
    drawCircle(palette.panel.copy(alpha = 0.92f), radius = 44f, center = nc)
    drawCircle(palette.panelBorder, radius = 44f, center = nc, style = Stroke(2f))
    drawLine(palette.accent, nc, tip, 4f, cap = StrokeCap.Round)
    drawContext.canvas.nativeCanvas.apply {
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(255,
                (palette.text.red * 255).toInt(),
                (palette.text.green * 255).toInt(),
                (palette.text.blue * 255).toInt())
            textSize = 30f
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF,
                android.graphics.Typeface.BOLD)
        }
        drawText("N", tip.x, tip.y - 10f, paint)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawGridBubble(
    t: ViewTransform, palette: Palette, at: Vec2, label: String
) {
    val c = t.toScreen(at)
    drawCircle(palette.panel, radius = 21f, center = c)
    drawCircle(Color(0xFF94A3B8), radius = 21f, center = c, style = Stroke(2f))
    drawContext.canvas.nativeCanvas.apply {
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(255,
                (palette.text.red * 255).toInt(),
                (palette.text.green * 255).toInt(),
                (palette.text.blue * 255).toInt())
            textSize = 24f
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF,
                android.graphics.Typeface.BOLD)
        }
        drawText(label, c.x, c.y + 8f, paint)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAssocDimension(
    t: ViewTransform, palette: Palette, a: Vec2, b: Vec2,
    offsetM: Double, lengthM: Double
) {
    val dx = b.x - a.x; val dy = b.y - a.y
    val len = hypot(dx, dy).coerceAtLeast(1e-9)
    val nx = -dy / len; val ny = dx / len
    val a2 = Vec2(a.x + nx * offsetM, a.y + ny * offsetM)
    val b2 = Vec2(b.x + nx * offsetM, b.y + ny * offsetM)
    val dimColor = palette.dimension
    drawLine(dimColor.copy(alpha = 0.55f), t.toScreen(a), t.toScreen(a2), 1.2f)
    drawLine(dimColor.copy(alpha = 0.55f), t.toScreen(b), t.toScreen(b2), 1.2f)
    drawLine(dimColor, t.toScreen(a2), t.toScreen(b2), 1.8f)
    // Arrowheads at both ends, pointing outward-in.
    fun arrow(at: Vec2, dirX: Double, dirY: Double) {
        val tip = t.toScreen(at)
        val back = 0.16
        val spread = 0.055
        val p1 = t.toScreen(Vec2(
            at.x - dirX * back - ny * spread, at.y - dirY * back - nx * spread))
        val p2 = t.toScreen(Vec2(
            at.x - dirX * back + ny * spread, at.y - dirY * back + nx * spread))
        val path = Path().apply {
            moveTo(tip.x, tip.y); lineTo(p1.x, p1.y); lineTo(p2.x, p2.y); close()
        }
        drawPath(path, dimColor)
    }
    arrow(a2, -dx / len, -dy / len)
    arrow(b2, dx / len, dy / len)
    val mid = t.toScreen(Vec2((a2.x + b2.x) / 2, (a2.y + b2.y) / 2))
    drawContext.canvas.nativeCanvas.apply {
        val paint = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(255,
                (palette.dimension.red * 255).toInt(),
                (palette.dimension.green * 255).toInt(),
                (palette.dimension.blue * 255).toInt())
            textSize = 25f
            textAlign = android.graphics.Paint.Align.CENTER
            isAntiAlias = true
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF,
                android.graphics.Typeface.BOLD)
        }
        // Paper-true-ish label with background for legibility.
        val label = "${fmt(lengthM)} m"
        val w = paint.measureText(label)
        val bg = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(225,
                (palette.bg.red * 255).toInt(),
                (palette.bg.green * 255).toInt(),
                (palette.bg.blue * 255).toInt())
        }
        drawRect(mid.x - w / 2 - 6f, mid.y - 30f, mid.x + w / 2 + 6f, mid.y - 2f, bg)
        drawText(label, mid.x, mid.y - 9f, paint)
    }
}

/** Distinct glyph per snap kind: square/triangle/circle/X/right-angle/diamond. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawSnapGlyph(
    t: ViewTransform, inf: Inference
) {
    val c = t.toScreen(inf.point)
    val amber = Color(0xFFF59E0B)
    val r = 15f
    when (inf.kind) {
        InferenceKind.ENDPOINT -> drawRect(amber,
            topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2, r * 2),
            style = Stroke(3.5f))
        InferenceKind.MIDPOINT -> {
            val path = Path().apply {
                moveTo(c.x, c.y - r); lineTo(c.x - r, c.y + r)
                lineTo(c.x + r, c.y + r); close()
            }
            drawPath(path, amber, style = Stroke(3.5f))
        }
        InferenceKind.CENTER ->
            drawCircle(amber, radius = r, center = c, style = Stroke(3.5f))
        InferenceKind.INTERSECTION -> {
            drawLine(amber, Offset(c.x - r, c.y - r), Offset(c.x + r, c.y + r), 3.5f)
            drawLine(amber, Offset(c.x - r, c.y + r), Offset(c.x + r, c.y - r), 3.5f)
        }
        InferenceKind.PERPENDICULAR -> {
            drawLine(amber, Offset(c.x - r, c.y + r), Offset(c.x - r, c.y - r), 3.5f)
            drawLine(amber, Offset(c.x - r, c.y + r), Offset(c.x + r, c.y + r), 3.5f)
            drawCircle(amber, radius = 4f, center = c)
        }
        InferenceKind.GRID_AXIS, InferenceKind.NEAREST -> {
            val path = Path().apply {
                moveTo(c.x, c.y - r); lineTo(c.x + r, c.y)
                lineTo(c.x, c.y + r); lineTo(c.x - r, c.y); close()
            }
            drawPath(path, amber, style = Stroke(3.5f))
        }
        InferenceKind.ALIGNMENT, InferenceKind.POLAR -> {
            drawCircle(amber, radius = r * 0.7f, center = c, style = Stroke(3.5f))
            drawCircle(amber, radius = 4f, center = c)
        }
        else -> {}
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawReasonChip(
    t: ViewTransform, palette: Palette, at: Vec2, reason: String
) {
    val o = t.toScreen(at)
    drawContext.canvas.nativeCanvas.apply {
        val paint = android.graphics.Paint().apply {
            textSize = 27f; isAntiAlias = true
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF,
                android.graphics.Typeface.BOLD)
        }
        val w = paint.measureText(reason)
        val x = (o.x + 26f).coerceAtMost(size.width - w - 30f)
        val y = (o.y - 34f).coerceAtLeast(46f)
        val bg = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(242, 245, 158, 11)
        }
        drawRoundRect(x - 12f, y - 32f, x + w + 12f, y + 10f, 14f, 14f, bg)
        paint.color = android.graphics.Color.rgb(30, 20, 0)
        drawText(reason, x, y, paint)
    }
}

/** Live numeric pill near the pen during a drag. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawNumericPill(
    t: ViewTransform, palette: Palette, at: Vec2, label: String
) {
    val o = t.toScreen(at)
    drawContext.canvas.nativeCanvas.apply {
        val paint = android.graphics.Paint().apply {
            textSize = 30f; isAntiAlias = true
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF,
                android.graphics.Typeface.BOLD)
        }
        val w = paint.measureText(label)
        val x = (o.x + 30f).coerceAtMost(size.width - w - 36f)
        val y = (o.y + 58f).coerceAtMost(size.height - 24f)
        val bg = android.graphics.Paint().apply {
            color = android.graphics.Color.argb(255,
                (palette.accent.red * 255).toInt(),
                (palette.accent.green * 255).toInt(),
                (palette.accent.blue * 255).toInt())
        }
        drawRoundRect(x - 14f, y - 36f, x + w + 14f, y + 12f, 24f, 24f, bg)
        paint.color = android.graphics.Color.WHITE
        drawText(label, x, y, paint)
    }
}
