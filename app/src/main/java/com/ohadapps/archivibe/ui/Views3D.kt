package com.ohadapps.vibechitect.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ohadapps.vibechitect.core.CameraPreset
import com.ohadapps.vibechitect.core.CameraState
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.RoofType
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.clampCamera
import com.ohadapps.vibechitect.core.easeInOutCubic
import com.ohadapps.vibechitect.core.lerpCamera
import com.ohadapps.vibechitect.core.Vec3
import com.ohadapps.vibechitect.core.faceNormal
import com.ohadapps.vibechitect.core.groundShadow
import com.ohadapps.vibechitect.core.isBackFace
import com.ohadapps.vibechitect.core.perspectiveScale
import com.ohadapps.vibechitect.core.projectPoint
import com.ohadapps.vibechitect.core.sunShadeFactor
import com.ohadapps.vibechitect.core.wallFaceRects
import com.ohadapps.vibechitect.core.wallLength
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Front / Side elevation and Section: same parametric model, projected. */
@Composable
fun ElevationCanvas(project: Project, palette: Palette, mode: ViewMode, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize().background(palette.bg)) {
        val side = mode == ViewMode.SIDE
        fun horiz(v: Vec2) = if (side) v.y else v.x
        val walls = project.walls
        if (walls.isEmpty()) return@Canvas
        val floors = project.floors.sortedBy { it.level }
        val minH = walls.minOf { min(horiz(it.a), horiz(it.b)) } - 1.0
        val maxH = walls.maxOf { max(horiz(it.a), horiz(it.b)) } + 1.0
        val totalHeight = floors.sumOf { it.heightM } + 2.2
        val scale = min(size.width / (maxH - minH).toFloat(), size.height / totalHeight.toFloat())
        val groundY = size.height * 0.74f
        fun sx(h: Double) = ((h - minH) * scale).toFloat()
        fun sz(z: Double) = groundY - (z * scale).toFloat()

        // sky grid
        var gz = 0.0
        while (gz <= totalHeight) {
            drawLine(palette.gridMinor, Offset(0f, sz(gz)), Offset(size.width, sz(gz)), 1f); gz += 1.0
        }
        // ground
        drawLine(palette.dimension, Offset(0f, groundY), Offset(size.width, groundY), 3f)
        var hatch = 0f
        while (hatch < size.width) {
            drawLine(palette.dimension, Offset(hatch, groundY), Offset(hatch - 14f, groundY + 16f), 1.4f)
            hatch += 34f
        }

        floors.forEach { floor ->
            val baseZ = floor.elevationM
            val floorWalls = walls.filter { it.floorId == floor.id }
            // slab
            if (floorWalls.isNotEmpty()) {
                val fMin = floorWalls.minOf { min(horiz(it.a), horiz(it.b)) }
                val fMax = floorWalls.maxOf { max(horiz(it.a), horiz(it.b)) }
                drawRect(palette.wallFill, topLeft = Offset(sx(fMin), sz(baseZ + 0.18)),
                    size = Size(((fMax - fMin) * scale).toFloat(), (0.18 * scale).toFloat()))
                drawRect(palette.wall, topLeft = Offset(sx(fMin), sz(baseZ + floor.heightM)),
                    size = Size(((fMax - fMin) * scale).toFloat(), 3f))
            }
            floorWalls.forEach { wall ->
                val h1 = horiz(wall.a); val h2 = horiz(wall.b)
                val left = min(h1, h2); val widthM = max(0.15, kotlin.math.abs(h2 - h1))
                val facing = widthM > 0.4
                drawRect(if (facing) palette.wallFill else palette.wall,
                    topLeft = Offset(sx(left), sz(baseZ + wall.heightM)),
                    size = Size((widthM * scale).toFloat(), (wall.heightM * scale).toFloat()))
                drawRect(palette.wall,
                    topLeft = Offset(sx(left), sz(baseZ + wall.heightM)),
                    size = Size((widthM * scale).toFloat(), (wall.heightM * scale).toFloat()),
                    style = Stroke(2f))
                if (mode == ViewMode.SECTION && facing) {
                    var hx = sx(left)
                    while (hx < sx(left + widthM)) {
                        drawLine(palette.dimension.copy(alpha = 0.4f),
                            Offset(hx, sz(baseZ)), Offset(hx + 18f, sz(baseZ + wall.heightM)), 1f)
                        hx += 26f
                    }
                }
                // openings on facing walls
                if (facing) {
                    project.openings.filter { it.wallId == wall.id }.forEach { o ->
                        val len = wallLength(wall); if (len == 0.0) return@forEach
                        val t1 = o.offsetM / len; val t2 = (o.offsetM + o.widthM) / len
                        val oh1 = h1 + (h2 - h1) * t1; val oh2 = h1 + (h2 - h1) * t2
                        val oLeft = min(oh1, oh2); val oWidth = kotlin.math.abs(oh2 - oh1)
                        val color = if (o.type == OpeningType.DOOR) palette.door else palette.window
                        drawRect(palette.bg, topLeft = Offset(sx(oLeft), sz(baseZ + o.sillM + o.heightM)),
                            size = Size((oWidth * scale).toFloat(), (o.heightM * scale).toFloat()))
                        drawRect(color, topLeft = Offset(sx(oLeft), sz(baseZ + o.sillM + o.heightM)),
                            size = Size((oWidth * scale).toFloat(), (o.heightM * scale).toFloat()),
                            style = Stroke(3f))
                        if (o.type == OpeningType.WINDOW) {
                            drawLine(color, Offset(sx(oLeft + oWidth / 2), sz(baseZ + o.sillM)),
                                Offset(sx(oLeft + oWidth / 2), sz(baseZ + o.sillM + o.heightM)), 2f)
                        }
                    }
                }
            }
            // roof
            project.roofs.filter { it.floorId == floor.id }.forEach { roof ->
                val fWalls = floorWalls.ifEmpty { walls }
                val fMin = fWalls.minOf { min(horiz(it.a), horiz(it.b)) } - roof.overhangM
                val fMax = fWalls.maxOf { max(horiz(it.a), horiz(it.b)) } + roof.overhangM
                val topZ = baseZ + floor.heightM
                if (roof.type == RoofType.FLAT) {
                    drawRect(palette.wall, topLeft = Offset(sx(fMin), sz(topZ + 0.22)),
                        size = Size(((fMax - fMin) * scale).toFloat(), (0.22 * scale).toFloat()))
                } else {
                    val ridgeZ = topZ + kotlin.math.tan(Math.toRadians(roof.pitchDeg)) * (fMax - fMin) / 2
                    val path = Path().apply {
                        moveTo(sx(fMin), sz(topZ)); lineTo(sx((fMin + fMax) / 2), sz(ridgeZ))
                        lineTo(sx(fMax), sz(topZ)); close()
                    }
                    drawPath(path, palette.accentSoft)
                    drawPath(path, palette.wall, style = Stroke(3f))
                }
            }
            drawContext.canvas.nativeCanvas.apply {
                val paint = android.graphics.Paint().apply {
                    color = android.graphics.Color.argb(255, (palette.muted.red * 255).toInt(),
                        (palette.muted.green * 255).toInt(), (palette.muted.blue * 255).toInt())
                    textSize = 26f; isAntiAlias = true
                }
                drawText("${floor.name}  +${fmt(baseZ)}m", 28f, sz(baseZ) - 10f, paint)
            }
        }
    }
}

/**
 * Live 3D panel with a small local rendering engine: sun lighting by
 * face normal, cast ground shadows, real opening cut-outs with glass
 * and door panels, floor slabs with thickness, solid stairs, furniture
 * blocks, a pitched roof with fascia, backface culling, painter depth
 * sorting and gentle perspective in the low camera presets. Preset
 * chips fly the camera; dragging orbits, pinch zooms, double-tap
 * returns to Isometric. All maths lives in core/Camera.kt and
 * core/Render3D.kt and is unit-tested. No network, no key.
 */
@Composable
fun ThreeDCanvas(
    project: Project,
    palette: Palette,
    modifier: Modifier = Modifier,
    camera: CameraState,
    selectedPreset: CameraPreset?,
    onCameraChange: (CameraState, CameraPreset?) -> Unit
) {
    val scope = rememberCoroutineScope()
    var flight by remember { mutableStateOf<Job?>(null) }

    fun flyTo(preset: CameraPreset) {
        flight?.cancel()
        val from = camera
        val to = preset.state()
        onCameraChange(from, preset)
        flight = scope.launch {
            val durationMs = 650L
            var startMs = -1L
            while (true) {
                val now = withFrameMillis { it }
                if (startMs < 0) startMs = now
                val t = ((now - startMs).toDouble() / durationMs).coerceIn(0.0, 1.0)
                onCameraChange(lerpCamera(from, to, easeInOutCubic(t)), preset)
                if (t >= 1.0) break
            }
        }
    }

    Box(modifier.background(palette.bg)) {
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        flight?.cancel()
                        onCameraChange(
                            clampCamera(
                                CameraState(
                                    yawRad = camera.yawRad + pan.x * 0.008,
                                    pitchRad = camera.pitchRad + pan.y * 0.006,
                                    zoom = camera.zoom * zoom,
                                    perspective = camera.perspective
                                )
                            ),
                            null
                        )
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { flyTo(CameraPreset.ISOMETRIC) })
                }
        ) {
            val walls = project.walls
            // Sky first, even before anything is drawn.
            drawRect(
                Brush.verticalGradient(
                    if (palette.dark) listOf(Color(0xFF0B1626), Color(0xFF16283F), palette.bg)
                    else listOf(Color(0xFFDCEEFF), Color(0xFFF2F8FF), palette.bg)
                )
            )
            if (walls.isEmpty()) return@Canvas

            val minX = walls.minOf { min(it.a.x, it.b.x) }
            val maxX = walls.maxOf { max(it.a.x, it.b.x) }
            val minY = walls.minOf { min(it.a.y, it.b.y) }
            val maxY = walls.maxOf { max(it.a.y, it.b.y) }
            val cx = (minX + maxX) / 2
            val cy = (minY + maxY) / 2
            val totalHeight = project.floors.maxOfOrNull { it.elevationM + it.heightM } ?: 2.8
            val span = max(maxX - minX, maxY - minY).coerceAtLeast(4.0)
            val fitSpan = max(span, totalHeight * 1.75)
            val scale = (min(size.width, size.height) / (fitSpan * 1.85) * camera.zoom).toFloat()
            val centerY = size.height * (0.64f - 0.16f * sin(camera.pitchRad).toFloat())
            val center = Offset(size.width * 0.5f, centerY)

            fun depthOf(p: Vec3): Double =
                projectPoint(camera, cx, cy, p.x, p.y, p.z).depth
            fun project3(p: Vec3): Offset {
                val q = projectPoint(camera, cx, cy, p.x, p.y, p.z)
                val k = scale * perspectiveScale(camera.perspective, q.depth, span).toFloat()
                return Offset(center.x + (q.x * k).toFloat(), center.y + (q.y * k).toFloat())
            }
            fun pathOf(points: List<Vec3>): Path = Path().apply {
                val first = project3(points.first()); moveTo(first.x, first.y)
                points.drop(1).forEach { val o = project3(it); lineTo(o.x, o.y) }
                close()
            }
            fun shade(base: Color, factor: Double): Color {
                val f = factor.toFloat()
                return Color(
                    (base.red * f).coerceIn(0f, 1f),
                    (base.green * f).coerceIn(0f, 1f),
                    (base.blue * f).coerceIn(0f, 1f),
                    base.alpha
                )
            }

            data class Face(
                val pts: List<Vec3>,
                val color: Color,
                val stroke: Boolean = true,
                val cull: Boolean = true,
                val bias: Double = 0.0
            )
            val faces = mutableListOf<Face>()
            val shadowFaces = mutableListOf<List<Vec3>>()

            fun addFace(pts: List<Vec3>, base: Color, stroke: Boolean = true, bias: Double = 0.0) {
                if (pts.size < 3) return
                val normal = faceNormal(pts)
                if (isBackFace(normal, camera)) return
                faces += Face(pts, shade(base, sunShadeFactor(normal)), stroke, bias = bias)
            }
            fun addBox(
                corners: List<Vec2>, baseZ: Double, height: Double, base: Color,
                top: Boolean = true, bias: Double = 0.0
            ) {
                // corners in order around the footprint
                for (i in corners.indices) {
                    val a = corners[i]
                    val b = corners[(i + 1) % corners.size]
                    addFace(
                        listOf(
                            Vec3(a.x, a.y, baseZ), Vec3(b.x, b.y, baseZ),
                            Vec3(b.x, b.y, baseZ + height), Vec3(a.x, a.y, baseZ + height)
                        ), base, bias = bias
                    )
                }
                if (top) {
                    addFace(corners.map { Vec3(it.x, it.y, baseZ + height) }, base, bias = bias)
                }
            }

            // ---- Ground: lawn, pavement, grid ------------------------------
            val lawn = if (palette.dark) Color(0xFF17301F) else Color(0xFFDCEBD2)
            val pavement = if (palette.dark) Color(0xFF243145) else Color(0xFFE7E2D6)
            val groundHalf = span * 1.15 + 4.0
            val ground = listOf(
                Vec3(cx - groundHalf, cy - groundHalf, -0.04),
                Vec3(cx + groundHalf, cy - groundHalf, -0.04),
                Vec3(cx + groundHalf, cy + groundHalf, -0.04),
                Vec3(cx - groundHalf, cy + groundHalf, -0.04)
            )
            drawPath(pathOf(ground), lawn)
            val pad = listOf(
                Vec3(minX - 1.4, minY - 1.4, -0.01), Vec3(maxX + 1.4, minY - 1.4, -0.01),
                Vec3(maxX + 1.4, maxY + 1.4, -0.01), Vec3(minX - 1.4, maxY + 1.4, -0.01)
            )
            drawPath(pathOf(pad), pavement)
            drawPath(pathOf(pad), palette.wall.copy(alpha = 0.25f), style = Stroke(1.4f))
            // Paving joints every metre on the pad.
            var gx = kotlin.math.ceil(minX - 1.4)
            while (gx <= maxX + 1.4) {
                drawLine(
                    palette.wall.copy(alpha = 0.10f),
                    project3(Vec3(gx, minY - 1.4, 0.0)),
                    project3(Vec3(gx, maxY + 1.4, 0.0)), 1f
                )
                gx += 1.0
            }
            var gy = kotlin.math.ceil(minY - 1.4)
            while (gy <= maxY + 1.4) {
                drawLine(
                    palette.wall.copy(alpha = 0.10f),
                    project3(Vec3(minX - 1.4, gy, 0.0)),
                    project3(Vec3(maxX + 1.4, gy, 0.0)), 1f
                )
                gy += 1.0
            }

            // ---- Building ---------------------------------------------------
            val wallBase = if (palette.dark) Color(0xFFC9D4E2) else Color(0xFFF4EFE6)
            val partitionBase = if (palette.dark) Color(0xFF9FB2C8) else Color(0xFFE9E2D4)
            val slabBase = if (palette.dark) Color(0xFF5B6B80) else Color(0xFFD8D2C4)
            val roofBase = if (palette.dark) Color(0xFF8A5A44) else Color(0xFFB06A4A)
            val glassBase = Color(0xFF7FC7E8)

            project.floors.sortedBy { it.level }.forEach { floor ->
                val baseZ = floor.elevationM
                // Floor slab with real thickness under the rooms.
                val rooms = project.rooms.filter { it.floorId == floor.id && it.polygon.size >= 3 }
                if (rooms.isNotEmpty()) {
                    rooms.forEach { room ->
                        addBox(room.polygon, baseZ - 0.16, 0.18, slabBase, bias = 1.5)
                    }
                } else if (walls.any { it.floorId == floor.id }) {
                    addBox(
                        listOf(
                            Vec2(minX, minY), Vec2(maxX, minY),
                            Vec2(maxX, maxY), Vec2(minX, maxY)
                        ),
                        baseZ - 0.16, 0.18, slabBase, bias = 1.5
                    )
                }

                walls.filter { it.floorId == floor.id }.forEach { wall ->
                    val len = wallLength(wall); if (len == 0.0) return@forEach
                    val ux = (wall.b.x - wall.a.x) / len
                    val uy = (wall.b.y - wall.a.y) / len
                    val nx = -uy
                    val ny = ux
                    val half = wall.thicknessM / 2
                    val h = wall.heightM
                    val openings = project.openings.filter { it.wallId == wall.id }
                    val base = if (wall.typeId == "wt-part-100") partitionBase else wallBase
                    fun at(along: Double, side: Double, z: Double) = Vec3(
                        wall.a.x + ux * along + nx * side,
                        wall.a.y + uy * along + ny * side,
                        baseZ + z
                    )
                    // Both faces, segmented around real opening holes.
                    for (sideSign in listOf(1.0, -1.0)) {
                        val side = half * sideSign
                        wallFaceRects(len, h, openings).forEach { rect ->
                            val pts = listOf(
                                at(rect.fromM, side, rect.bottomM),
                                at(rect.toM, side, rect.bottomM),
                                at(rect.toM, side, rect.topM),
                                at(rect.fromM, side, rect.topM)
                            )
                            val outward = Vec3(nx * sideSign, ny * sideSign, 0.0)
                            addFace(
                                if (faceNormal(pts).dot(outward) < 0) pts.reversed() else pts,
                                base
                            )
                        }
                        // Reveal depth inside each hole, so it reads as a cut.
                        openings.forEach { o ->
                            val reveal = Color(0xFF8B93A1)
                            addFace(
                                listOf(
                                    at(o.offsetM, side, o.sillM),
                                    at(o.offsetM, 0.0, o.sillM),
                                    at(o.offsetM, 0.0, o.sillM + o.heightM),
                                    at(o.offsetM, side, o.sillM + o.heightM)
                                ), reveal, stroke = false
                            )
                            addFace(
                                listOf(
                                    at(o.offsetM + o.widthM, 0.0, o.sillM),
                                    at(o.offsetM + o.widthM, side, o.sillM),
                                    at(o.offsetM + o.widthM, side, o.sillM + o.heightM),
                                    at(o.offsetM + o.widthM, 0.0, o.sillM + o.heightM)
                                ), reveal, stroke = false
                            )
                        }
                    }
                    // End caps and top.
                    addFace(
                        listOf(at(0.0, -half, 0.0), at(0.0, half, 0.0), at(0.0, half, h), at(0.0, -half, h)),
                        base
                    )
                    addFace(
                        listOf(at(len, half, 0.0), at(len, -half, 0.0), at(len, -half, h), at(len, half, h)),
                        base
                    )
                    addFace(
                        listOf(at(0.0, -half, h), at(len, -half, h), at(len, half, h), at(0.0, half, h)),
                        shade(base, 1.05)
                    )
                    shadowFaces += groundShadow(
                        listOf(at(0.0, -half, h), at(len, -half, h), at(len, half, h), at(0.0, half, h))
                    )

                    // Glass / door panel inside the hole, with frame + mullions.
                    openings.forEach { o ->
                        val panel = listOf(
                            at(o.offsetM, 0.0, o.sillM),
                            at(o.offsetM + o.widthM, 0.0, o.sillM),
                            at(o.offsetM + o.widthM, 0.0, o.sillM + o.heightM),
                            at(o.offsetM, 0.0, o.sillM + o.heightM)
                        )
                        if (o.type == OpeningType.WINDOW) {
                            faces += Face(
                                panel, glassBase.copy(alpha = 0.55f),
                                stroke = false, cull = false, bias = -0.02
                            )
                            // Frame and cross mullions as thin raised faces.
                            val frame = Color(0xFF475569)
                            val t = 0.055
                            fun bar(from: Double, to: Double, bottom: Double, top: Double) {
                                faces += Face(
                                    listOf(
                                        at(from, 0.0, bottom), at(to, 0.0, bottom),
                                        at(to, 0.0, top), at(from, 0.0, top)
                                    ), frame, stroke = false, cull = false, bias = -0.03
                                )
                            }
                            bar(o.offsetM, o.offsetM + o.widthM, o.sillM, o.sillM + t)
                            bar(o.offsetM, o.offsetM + o.widthM, o.sillM + o.heightM - t, o.sillM + o.heightM)
                            bar(o.offsetM, o.offsetM + t, o.sillM, o.sillM + o.heightM)
                            bar(o.offsetM + o.widthM - t, o.offsetM + o.widthM, o.sillM, o.sillM + o.heightM)
                            bar(
                                o.offsetM + o.widthM / 2 - t / 2, o.offsetM + o.widthM / 2 + t / 2,
                                o.sillM, o.sillM + o.heightM
                            )
                            bar(
                                o.offsetM, o.offsetM + o.widthM,
                                o.sillM + o.heightM / 2 - t / 2, o.sillM + o.heightM / 2 + t / 2
                            )
                        } else {
                            val doorBase = if (palette.dark) Color(0xFF7C5A3E) else Color(0xFF9A6B45)
                            faces += Face(panel, shade(doorBase, 0.95), cull = false, bias = -0.02)
                            // Door leaf split + handle height line.
                            val mid = o.offsetM + o.widthM / 2
                            faces += Face(
                                listOf(
                                    at(mid - 0.02, 0.0, o.sillM), at(mid + 0.02, 0.0, o.sillM),
                                    at(mid + 0.02, 0.0, o.sillM + o.heightM),
                                    at(mid - 0.02, 0.0, o.sillM + o.heightM)
                                ), shade(doorBase, 0.7), stroke = false, cull = false, bias = -0.03
                            )
                        }
                    }
                }

                // Solid stairs: tread + riser per step, along its direction.
                project.stairs.filter { it.floorId == floor.id }.forEach { stair ->
                    val steps = max(6, stair.risers)
                    val rad = Math.toRadians(stair.directionDeg)
                    val dirX = kotlin.math.cos(rad); val dirY = kotlin.math.sin(rad)
                    val sideX = -dirY; val sideY = dirX
                    for (i in 0 until steps) {
                        val run0 = stair.lengthM * i / steps
                        val run1 = stair.lengthM * (i + 1) / steps
                        val zTop = baseZ + floor.heightM * (i + 1) / steps
                        fun pt(run: Double, side: Double, z: Double) = Vec3(
                            stair.origin.x + dirX * run + sideX * side,
                            stair.origin.y + dirY * run + sideY * side,
                            z
                        )
                        val stepBase = slabBase
                        addFace(
                            listOf(
                                pt(run0, 0.0, zTop), pt(run1, 0.0, zTop),
                                pt(run1, stair.widthM, zTop), pt(run0, stair.widthM, zTop)
                            ), stepBase
                        )
                        addFace(
                            listOf(
                                pt(run0, 0.0, zTop - floor.heightM / steps),
                                pt(run0, stair.widthM, zTop - floor.heightM / steps),
                                pt(run0, stair.widthM, zTop), pt(run0, 0.0, zTop)
                            ), shade(stepBase, 0.82)
                        )
                        addFace(
                            listOf(
                                pt(run0, stair.widthM, baseZ), pt(run1, stair.widthM, baseZ),
                                pt(run1, stair.widthM, zTop), pt(run0, stair.widthM, zTop)
                            ), shade(stepBase, 0.9)
                        )
                    }
                }

                // Furniture / components as shaded blocks.
                project.components.filter { it.floorId == floor.id }.forEach { inst ->
                    val type = project.componentTypes.firstOrNull { it.id == inst.typeId }
                        ?: return@forEach
                    val rad = Math.toRadians(inst.rotationDeg)
                    val cosR = kotlin.math.cos(rad); val sinR = kotlin.math.sin(rad)
                    fun corner(dx: Double, dy: Double) = Vec2(
                        inst.at.x + dx * cosR - dy * sinR,
                        inst.at.y + dx * sinR + dy * cosR
                    )
                    val w = type.widthM / 2; val d = type.depthM / 2
                    addBox(
                        listOf(
                            corner(-w, -d), corner(w, -d), corner(w, d), corner(-w, d)
                        ),
                        baseZ + 0.02, type.heightM, Color(type.colorArgb), bias = -0.4
                    )
                }

                // Roof with fascia thickness and a ridge.
                project.roofs.filter { it.floorId == floor.id }.forEach { roof ->
                    val fWalls = walls.filter { it.floorId == floor.id }.ifEmpty { walls }
                    val rMinX = fWalls.minOf { min(it.a.x, it.b.x) } - roof.overhangM
                    val rMaxX = fWalls.maxOf { max(it.a.x, it.b.x) } + roof.overhangM
                    val rMinY = fWalls.minOf { min(it.a.y, it.b.y) } - roof.overhangM
                    val rMaxY = fWalls.maxOf { max(it.a.y, it.b.y) } + roof.overhangM
                    val topZ = baseZ + floor.heightM
                    if (roof.type == RoofType.FLAT) {
                        addBox(
                            listOf(
                                Vec2(rMinX, rMinY), Vec2(rMaxX, rMinY),
                                Vec2(rMaxX, rMaxY), Vec2(rMinX, rMaxY)
                            ),
                            topZ, 0.22, roofBase, bias = -2.0
                        )
                        shadowFaces += groundShadow(
                            listOf(
                                Vec3(rMinX, rMinY, topZ + 0.22), Vec3(rMaxX, rMinY, topZ + 0.22),
                                Vec3(rMaxX, rMaxY, topZ + 0.22), Vec3(rMinX, rMaxY, topZ + 0.22)
                            )
                        )
                    } else {
                        val ridgeZ = topZ +
                            kotlin.math.tan(Math.toRadians(roof.pitchDeg)) * (rMaxY - rMinY) / 2
                        val midY = (rMinY + rMaxY) / 2
                        val fascia = 0.16
                        // South and north slopes.
                        addFace(
                            listOf(
                                Vec3(rMinX, rMinY, topZ), Vec3(rMaxX, rMinY, topZ),
                                Vec3(rMaxX, midY, ridgeZ), Vec3(rMinX, midY, ridgeZ)
                            ), roofBase, bias = -2.0
                        )
                        addFace(
                            listOf(
                                Vec3(rMaxX, rMaxY, topZ), Vec3(rMinX, rMaxY, topZ),
                                Vec3(rMinX, midY, ridgeZ), Vec3(rMaxX, midY, ridgeZ)
                            ), roofBase, bias = -2.0
                        )
                        // Gable ends.
                        addFace(
                            listOf(
                                Vec3(rMinX, rMinY, topZ), Vec3(rMinX, midY, ridgeZ),
                                Vec3(rMinX, rMaxY, topZ)
                            ), wallBase, bias = -1.9
                        )
                        addFace(
                            listOf(
                                Vec3(rMaxX, rMaxY, topZ), Vec3(rMaxX, midY, ridgeZ),
                                Vec3(rMaxX, rMinY, topZ)
                            ), wallBase, bias = -1.9
                        )
                        // Fascia boards under the eaves.
                        addFace(
                            listOf(
                                Vec3(rMinX, rMinY, topZ - fascia), Vec3(rMaxX, rMinY, topZ - fascia),
                                Vec3(rMaxX, rMinY, topZ), Vec3(rMinX, rMinY, topZ)
                            ), shade(roofBase, 0.75), bias = -2.1
                        )
                        addFace(
                            listOf(
                                Vec3(rMaxX, rMaxY, topZ - fascia), Vec3(rMinX, rMaxY, topZ - fascia),
                                Vec3(rMinX, rMaxY, topZ), Vec3(rMaxX, rMaxY, topZ)
                            ), shade(roofBase, 0.75), bias = -2.1
                        )
                        shadowFaces += groundShadow(
                            listOf(
                                Vec3(rMinX, rMinY, topZ), Vec3(rMaxX, rMinY, topZ),
                                Vec3(rMaxX, midY, ridgeZ), Vec3(rMinX, midY, ridgeZ)
                            )
                        )
                        shadowFaces += groundShadow(
                            listOf(
                                Vec3(rMaxX, rMaxY, topZ), Vec3(rMinX, rMaxY, topZ),
                                Vec3(rMinX, midY, ridgeZ), Vec3(rMaxX, midY, ridgeZ)
                            )
                        )
                    }
                }
            }

            // Cast shadows on the ground, under the building.
            shadowFaces.forEach { shadow ->
                drawPath(pathOf(shadow), Color.Black.copy(alpha = if (palette.dark) 0.34f else 0.22f))
            }

            // Painter: farthest faces first.
            faces.sortedByDescending { face ->
                face.pts.map { depthOf(it) }.average() + face.bias
            }.forEach { face ->
                val path = pathOf(face.pts)
                drawPath(path, face.color)
                if (face.stroke) {
                    drawPath(
                        path, palette.wall.copy(alpha = 0.35f),
                        style = Stroke(1.1f)
                    )
                }
            }

            // A few simple trees so the house sits in a place, not a void.
            val treeSpots = listOf(
                Vec3(minX - 3.2, minY - 2.4, 0.0),
                Vec3(maxX + 3.4, minY - 2.0, 0.0),
                Vec3(maxX + 3.0, maxY + 2.6, 0.0)
            )
            treeSpots.sortedByDescending { depthOf(it) }.forEach { spot ->
                val base = project3(spot)
                val top = project3(Vec3(spot.x, spot.y, 2.6))
                val k = scale * perspectiveScale(
                    camera.perspective, depthOf(spot), span
                ).toFloat()
                drawLine(Color(0xFF7A5A3E), base, top, strokeWidth = max(3f, 0.14f * k))
                val leaf = if (palette.dark) Color(0xFF2E6B3E) else Color(0xFF5FA85C)
                drawCircle(leaf.copy(alpha = 0.92f), 0.95f * k, Offset(top.x, top.y - 0.55f * k))
                drawCircle(
                    shade(leaf, 1.15).copy(alpha = 0.92f), 0.68f * k,
                    Offset(top.x - 0.45f * k, top.y - 0.15f * k)
                )
                drawCircle(
                    shade(leaf, 0.88).copy(alpha = 0.92f), 0.62f * k,
                    Offset(top.x + 0.48f * k, top.y - 0.2f * k)
                )
            }

            drawContext.canvas.nativeCanvas.apply {
                val paint = android.graphics.Paint().apply {
                    color = android.graphics.Color.argb(
                        255, (palette.muted.red * 255).toInt(),
                        (palette.muted.green * 255).toInt(), (palette.muted.blue * 255).toInt()
                    )
                    textSize = 24f; isAntiAlias = true
                }
                val viewName = selectedPreset?.label ?: "Free orbit"
                val floorsText = if (project.floors.size > 1) {
                    " · ${project.floors.size} floors"
                } else ""
                drawText(
                    "$viewName$floorsText · drag · pinch zoom · double-tap resets",
                    24f, size.height - 22f, paint
                )
            }
        }

        // Camera preset chips, overlaid so the model keeps the whole card.
        Row(
            Modifier.align(Alignment.TopStart).fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            CameraPreset.entries.forEach { preset ->
                val active = preset == selectedPreset
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(
                            if (active) palette.accent
                            else palette.panel.copy(alpha = 0.88f)
                        )
                        .border(
                            1.dp,
                            if (active) palette.accent else palette.panelBorder,
                            RoundedCornerShape(999.dp)
                        )
                        .clickable { flyTo(preset) }
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                ) {
                    Text(
                        preset.label,
                        color = if (active) Color.White else palette.text,
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
