
package com.ohadapps.vibechitect.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.RoofType
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.wallLength
import kotlin.math.cos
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

private data class P3(val x: Double, val y: Double, val z: Double)

/** Isometric-style extruded 3D with orbit drag. Painter-sorted wall boxes, roofs, stairs. */
@Composable
fun ThreeDCanvas(project: Project, palette: Palette, modifier: Modifier = Modifier) {
    var yaw by remember { mutableStateOf(-0.65) }
    var pitch by remember { mutableStateOf(0.62) }
    Canvas(
        modifier.fillMaxSize().background(palette.bg)
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    yaw += drag.x * 0.008
                    pitch = (pitch + drag.y * 0.006).coerceIn(0.15, 1.25)
                    change.consume()
                }
            }
    ) {
        val walls = project.walls
        if (walls.isEmpty()) return@Canvas
        val cx = walls.flatMap { listOf(it.a.x, it.b.x) }.average()
        val cy = walls.flatMap { listOf(it.a.y, it.b.y) }.average()
        val span = max(
            walls.maxOf { max(it.a.x, it.b.x) } - walls.minOf { min(it.a.x, it.b.x) },
            walls.maxOf { max(it.a.y, it.b.y) } - walls.minOf { min(it.a.y, it.b.y) }
        ).coerceAtLeast(4.0)
        val scale = (min(size.width, size.height) / (span * 1.9)).toFloat()
        val center = Offset(size.width * 0.5f, size.height * 0.58f)
        fun project3(p: P3): Offset {
            val x = p.x - cx; val y = p.y - cy
            val rx = x * cos(yaw) - y * sin(yaw)
            val ry = x * sin(yaw) + y * cos(yaw)
            val screenY = ry * sin(pitch) - p.z * cos(pitch)
            return Offset(center.x + (rx * scale).toFloat(), center.y + (screenY * scale).toFloat())
        }
        fun depth(p: P3): Double {
            val x = p.x - cx; val y = p.y - cy
            return x * sin(yaw) + y * cos(yaw)
        }
        data class Face(val pts: List<P3>, val color: Color, val stroke: Boolean = true)
        val faces = mutableListOf<Face>()
        fun shade(base: Color, f: Float) = Color(
            (base.red * f).coerceIn(0f, 1f), (base.green * f).coerceIn(0f, 1f),
            (base.blue * f).coerceIn(0f, 1f), base.alpha)

        // ground slab
        val minX = walls.minOf { min(it.a.x, it.b.x) } - 1.5
        val maxX = walls.maxOf { max(it.a.x, it.b.x) } + 1.5
        val minY = walls.minOf { min(it.a.y, it.b.y) } - 1.5
        val maxY = walls.maxOf { max(it.a.y, it.b.y) } + 1.5
        faces += Face(listOf(P3(minX, minY, -0.05), P3(maxX, minY, -0.05),
            P3(maxX, maxY, -0.05), P3(minX, maxY, -0.05)), palette.gridMajor, stroke = false)

        project.floors.sortedBy { it.level }.forEach { floor ->
            val baseZ = floor.elevationM
            // floor slab from room polygons
            project.rooms.filter { it.floorId == floor.id }.forEach { room ->
                if (room.polygon.size >= 3) {
                    faces += Face(room.polygon.map { P3(it.x, it.y, baseZ + 0.02) },
                        shade(palette.accentSoft, if (palette.dark) 1.4f else 0.96f), stroke = false)
                }
            }
            walls.filter { it.floorId == floor.id }.forEach { wall ->
                val len = wallLength(wall); if (len == 0.0) return@forEach
                val ux = (wall.b.x - wall.a.x) / len; val uy = (wall.b.y - wall.a.y) / len
                val nx = -uy * wall.thicknessM / 2; val ny = ux * wall.thicknessM / 2
                val a1 = P3(wall.a.x + nx, wall.a.y + ny, baseZ)
                val b1 = P3(wall.b.x + nx, wall.b.y + ny, baseZ)
                val b2 = P3(wall.b.x - nx, wall.b.y - ny, baseZ)
                val a2 = P3(wall.a.x - nx, wall.a.y - ny, baseZ)
                val h = wall.heightM
                fun up(p: P3) = P3(p.x, p.y, p.z + h)
                val sideShade = if (kotlin.math.abs(ux) > kotlin.math.abs(uy)) 0.92f else 1.05f
                faces += Face(listOf(a1, b1, up(b1), up(a1)), shade(palette.wallFill, sideShade))
                faces += Face(listOf(b2, a2, up(a2), up(b2)), shade(palette.wallFill, sideShade * 0.82f))
                faces += Face(listOf(a1, a2, up(a2), up(a1)), shade(palette.wallFill, 0.88f))
                faces += Face(listOf(b1, b2, up(b2), up(b1)), shade(palette.wallFill, 0.88f))
                faces += Face(listOf(up(a1), up(b1), up(b2), up(a2)), shade(palette.wallFill, 1.12f))
                // openings as colored panels slightly proud of the wall face
                project.openings.filter { it.wallId == wall.id }.forEach { o ->
                    val o1 = P3(wall.a.x + ux * o.offsetM + nx * 1.15, wall.a.y + uy * o.offsetM + ny * 1.15, baseZ + o.sillM)
                    val o2 = P3(wall.a.x + ux * (o.offsetM + o.widthM) + nx * 1.15,
                        wall.a.y + uy * (o.offsetM + o.widthM) + ny * 1.15, baseZ + o.sillM)
                    val color = if (o.type == OpeningType.DOOR) palette.door else palette.window
                    faces += Face(listOf(o1, o2, P3(o2.x, o2.y, o2.z + o.heightM),
                        P3(o1.x, o1.y, o1.z + o.heightM)), color.copy(alpha = 0.9f))
                }
            }
            // stairs as steps
            project.stairs.filter { it.floorId == floor.id }.forEach { stair ->
                val steps = 12
                for (i in 0 until steps) {
                    val y0 = stair.origin.y + stair.lengthM * i / steps
                    val y1 = stair.origin.y + stair.lengthM * (i + 1) / steps
                    val z = baseZ + floor.heightM * (i + 1) / steps
                    faces += Face(listOf(
                        P3(stair.origin.x, y0, z), P3(stair.origin.x + stair.widthM, y0, z),
                        P3(stair.origin.x + stair.widthM, y1, z), P3(stair.origin.x, y1, z)),
                        shade(palette.accentSoft, 1.05f))
                }
            }
            // roof
            project.roofs.filter { it.floorId == floor.id }.forEach { roof ->
                val fWalls = walls.filter { it.floorId == floor.id }.ifEmpty { walls }
                val rMinX = fWalls.minOf { min(it.a.x, it.b.x) } - roof.overhangM
                val rMaxX = fWalls.maxOf { max(it.a.x, it.b.x) } + roof.overhangM
                val rMinY = fWalls.minOf { min(it.a.y, it.b.y) } - roof.overhangM
                val rMaxY = fWalls.maxOf { max(it.a.y, it.b.y) } + roof.overhangM
                val topZ = baseZ + floor.heightM
                if (roof.type == RoofType.FLAT) {
                    faces += Face(listOf(P3(rMinX, rMinY, topZ + 0.18), P3(rMaxX, rMinY, topZ + 0.18),
                        P3(rMaxX, rMaxY, topZ + 0.18), P3(rMinX, rMaxY, topZ + 0.18)),
                        shade(palette.wallFill, 1.08f))
                } else {
                    val ridgeZ = topZ + kotlin.math.tan(Math.toRadians(roof.pitchDeg)) * (rMaxY - rMinY) / 2
                    val midY = (rMinY + rMaxY) / 2
                    faces += Face(listOf(P3(rMinX, rMinY, topZ), P3(rMaxX, rMinY, topZ),
                        P3(rMaxX, midY, ridgeZ), P3(rMinX, midY, ridgeZ)), shade(palette.accent, 0.75f))
                    faces += Face(listOf(P3(rMaxX, rMaxY, topZ), P3(rMinX, rMaxY, topZ),
                        P3(rMinX, midY, ridgeZ), P3(rMaxX, midY, ridgeZ)), shade(palette.accent, 0.95f))
                    faces += Face(listOf(P3(rMinX, rMinY, topZ), P3(rMinX, midY, ridgeZ), P3(rMinX, rMaxY, topZ)),
                        shade(palette.wallFill, 0.9f))
                    faces += Face(listOf(P3(rMaxX, rMaxY, topZ), P3(rMaxX, midY, ridgeZ), P3(rMaxX, rMinY, topZ)),
                        shade(palette.wallFill, 0.9f))
                }
            }
        }

        faces.sortedBy { f -> f.pts.map { depth(it) }.average() }.forEach { face ->
            val path = Path().apply {
                val first = project3(face.pts.first()); moveTo(first.x, first.y)
                face.pts.drop(1).forEach { val o = project3(it); lineTo(o.x, o.y) }
                close()
            }
            drawPath(path, face.color)
            if (face.stroke) drawPath(path, palette.wall.copy(alpha = 0.55f), style = Stroke(1.4f))
        }
        drawContext.canvas.nativeCanvas.apply {
            val paint = android.graphics.Paint().apply {
                color = android.graphics.Color.argb(255, (palette.muted.red * 255).toInt(),
                    (palette.muted.green * 255).toInt(), (palette.muted.blue * 255).toInt())
                textSize = 26f; isAntiAlias = true
            }
            drawText("Drag to orbit · ${project.floors.size} floor(s)", 28f, size.height - 28f, paint)
        }
    }
}
