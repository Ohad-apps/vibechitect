package com.ohadapps.vibechitect.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.componentCorners
import com.ohadapps.vibechitect.core.dimensionLength
import com.ohadapps.vibechitect.core.quantities
import com.ohadapps.vibechitect.core.resolveDimension
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.scaleBarSegments
import com.ohadapps.vibechitect.core.sheetLayout
import com.ohadapps.vibechitect.core.toJson
import com.ohadapps.vibechitect.core.wallLength
import com.ohadapps.vibechitect.core.wallTypeOf
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private fun drawPlan(canvas: Canvas, p: Project, w: Int, h: Int, dark: Boolean = false) {
    canvas.drawColor(if (dark) Color.rgb(16, 21, 32) else Color.rgb(247, 249, 251))
    val walls = p.walls.filter { it.floorId == p.activeFloorId }
    if (walls.isEmpty()) return
    val minX = walls.minOf { min(it.a.x, it.b.x) } - 1.0
    val maxX = walls.maxOf { max(it.a.x, it.b.x) } + 1.0
    val minY = walls.minOf { min(it.a.y, it.b.y) } - 1.0
    val maxY = walls.maxOf { max(it.a.y, it.b.y) } + 1.0
    val scale = min(w / (maxX - minX), h / (maxY - minY)).toFloat()
    fun sx(x: Double) = ((x - minX) * scale).toFloat()
    fun sy(y: Double) = (h - (y - minY) * scale).toFloat()
    val grid = Paint().apply { color = if (dark) Color.rgb(35, 45, 64) else Color.rgb(226, 233, 240); strokeWidth = 1f }
    var gx = kotlin.math.floor(minX)
    while (gx <= maxX) { canvas.drawLine(sx(gx), 0f, sx(gx), h.toFloat(), grid); gx += 1.0 }
    var gy = kotlin.math.floor(minY)
    while (gy <= maxY) { canvas.drawLine(0f, sy(gy), w.toFloat(), sy(gy), grid); gy += 1.0 }
    for (wall in walls) {
        val typeColor = p.wallTypeOf(wall)?.colorArgb?.toInt()
        val paint = Paint().apply {
            color = typeColor ?: if (dark) Color.rgb(220, 230, 242) else Color.rgb(71, 85, 105)
            strokeWidth = max(4f, (wall.thicknessM * scale).toFloat())
            strokeCap = Paint.Cap.SQUARE; isAntiAlias = true
        }
        canvas.drawLine(sx(wall.a.x), sy(wall.a.y), sx(wall.b.x), sy(wall.b.y), paint)
    }
    val doorPaint = Paint().apply { color = Color.rgb(27, 111, 209); strokeWidth = max(3f, 0.08f * scale); isAntiAlias = true }
    val winPaint = Paint().apply { color = Color.rgb(55, 182, 232); strokeWidth = max(3f, 0.08f * scale); isAntiAlias = true }
    p.openings.forEach { o ->
        val wall = p.walls.firstOrNull { it.id == o.wallId } ?: return@forEach
        val len = kotlin.math.hypot(wall.b.x - wall.a.x, wall.b.y - wall.a.y)
        if (len == 0.0) return@forEach
        val ux = (wall.b.x - wall.a.x) / len; val uy = (wall.b.y - wall.a.y) / len
        val x1 = wall.a.x + ux * o.offsetM; val y1 = wall.a.y + uy * o.offsetM
        val x2 = wall.a.x + ux * (o.offsetM + o.widthM); val y2 = wall.a.y + uy * (o.offsetM + o.widthM)
        canvas.drawLine(sx(x1), sy(y1), sx(x2), sy(y2), if (o.type == OpeningType.DOOR) doorPaint else winPaint)
    }
    for (inst in p.components.filter { it.floorId == p.activeFloorId }) {
        val type = p.componentTypes.firstOrNull { it.id == inst.typeId } ?: continue
        val corners = componentCorners(type, inst)
        val path = Path()
        corners.forEachIndexed { i, c ->
            if (i == 0) path.moveTo(sx(c.x), sy(c.y)) else path.lineTo(sx(c.x), sy(c.y))
        }
        path.close()
        canvas.drawPath(path, Paint().apply {
            color = type.colorArgb.toInt(); style = Paint.Style.STROKE
            strokeWidth = 2.5f; isAntiAlias = true
        })
    }
    val text = Paint().apply {
        color = if (dark) Color.WHITE else Color.rgb(15, 23, 42)
        textSize = max(22f, scale * 0.32f); textAlign = Paint.Align.CENTER; isAntiAlias = true
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
    }
    p.rooms.filter { it.floorId == p.activeFloorId }.forEach { r ->
        if (r.polygon.isEmpty()) return@forEach
        val cx = r.polygon.map { it.x }.average(); val cy = r.polygon.map { it.y }.average()
        canvas.drawText(r.name.uppercase(), sx(cx), sy(cy), text)
    }
    val title = Paint().apply {
        color = if (dark) Color.WHITE else Color.rgb(15, 23, 42)
        textSize = 30f; isAntiAlias = true
        typeface = android.graphics.Typeface.create(android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
    }
    canvas.drawText("${p.name}  ·  Vibechitect", 36f, 52f, title)
}

fun exportPng(p: Project, dark: Boolean = false): ByteArray {
    val bmp = Bitmap.createBitmap(2400, 1600, Bitmap.Config.ARGB_8888)
    drawPlan(Canvas(bmp), p, 2400, 1600, dark)
    return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}

/**
 * Scaled A3 sheet (landscape) at true scale: frame, plan at 1:50 / 1:100,
 * datum grids with bubbles, associative dimensions, north point, scale bar,
 * title block and room schedule. Paper coordinates come from the pure
 * [sheetLayout] so the printed scale is exact (1 m = 1000/denominator mm).
 */
fun exportPdf(p: Project, scaleDenominator: Int = p.sheetScale): ByteArray {
    val layout = sheetLayout(p, scaleDenominator)
    val ptPerMm = 72.0 / 25.4
    val pageW = (layout.pageWidthMm * ptPerMm).toInt()   // 1191 pt
    val pageH = (layout.pageHeightMm * ptPerMm).toInt()  // 842 pt
    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
    val canvas = page.canvas
    fun X(mm: Double) = (mm * ptPerMm).toFloat()
    fun Y(mm: Double) = (mm * ptPerMm).toFloat()
    fun px(modelX: Double) = X(layout.paperX(modelX))
    fun py(modelY: Double) = Y(layout.paperY(modelY))
    val mmPerM = layout.mmPerMetre

    canvas.drawColor(Color.WHITE)
    val ink = Paint().apply { color = Color.rgb(15, 23, 42); isAntiAlias = true }
    val thin = Paint().apply {
        color = Color.rgb(71, 85, 105); style = Paint.Style.STROKE
        strokeWidth = 0.7f; isAntiAlias = true
    }
    val frame = Paint().apply {
        color = Color.rgb(15, 23, 42); style = Paint.Style.STROKE
        strokeWidth = 1.6f; isAntiAlias = true
    }
    // Sheet frame + title column divider.
    canvas.drawRect(X(10.0), Y(10.0), X(410.0), Y(287.0), frame)
    canvas.drawLine(X(302.0), Y(10.0), X(302.0), Y(287.0), thin)

    // Plan, clipped to the drawing area.
    canvas.save()
    canvas.clipRect(X(12.0), Y(12.0), X(300.0), Y(285.0))
    val bounds = com.ohadapps.vibechitect.core.planBounds(p, p.activeFloorId)
    if (bounds != null) {
        val gridPaint = Paint().apply {
            color = Color.rgb(148, 163, 184); style = Paint.Style.STROKE
            strokeWidth = 0.5f; isAntiAlias = true
            pathEffect = android.graphics.DashPathEffect(floatArrayOf(14f, 5f, 3f, 5f), 0f)
        }
        for (g in p.gridAxes) {
            if (g.vertical) {
                canvas.drawLine(px(g.positionM), py(bounds[1] - 0.9),
                    px(g.positionM), py(bounds[3] + 0.9), gridPaint)
                val bx = px(g.positionM); val by = py(bounds[3] + 1.25)
                canvas.drawCircle(bx, by, X(4.2), Paint().apply {
                    color = Color.WHITE; style = Paint.Style.FILL })
                canvas.drawCircle(bx, by, X(4.2), thin)
                canvas.drawText(g.label, bx, by + X(1.6), Paint().apply {
                    color = ink.color; textSize = X(4.2); textAlign = Paint.Align.CENTER
                    isAntiAlias = true
                })
            } else {
                canvas.drawLine(px(bounds[0] - 0.9), py(g.positionM),
                    px(bounds[2] + 0.9), py(g.positionM), gridPaint)
                val bx = px(bounds[0] - 1.25); val by = py(g.positionM)
                canvas.drawCircle(bx, by, X(4.2), Paint().apply {
                    color = Color.WHITE; style = Paint.Style.FILL })
                canvas.drawCircle(bx, by, X(4.2), thin)
                canvas.drawText(g.label, bx, by + X(1.6), Paint().apply {
                    color = ink.color; textSize = X(4.2); textAlign = Paint.Align.CENTER
                    isAntiAlias = true
                })
            }
        }
    }
    // Room fills + labels.
    for (room in p.rooms.filter { it.floorId == p.activeFloorId }) {
        if (room.polygon.size < 3) continue
        val path = Path()
        room.polygon.forEachIndexed { i, pt ->
            if (i == 0) path.moveTo(px(pt.x), py(pt.y)) else path.lineTo(px(pt.x), py(pt.y))
        }
        path.close()
        canvas.drawPath(path, Paint().apply { color = Color.rgb(227, 240, 252) })
        val cx = room.polygon.map { it.x }.average()
        val cy = room.polygon.map { it.y }.average()
        canvas.drawText(room.name.uppercase(), px(cx), py(cy), Paint().apply {
            color = ink.color; textSize = X(4.6); textAlign = Paint.Align.CENTER
            isAntiAlias = true
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
        })
        canvas.drawText("${fmt(roomArea(room))} m²", px(cx), py(cy) + X(5.2),
            Paint().apply {
                color = Color.rgb(100, 116, 139); textSize = X(3.8)
                textAlign = Paint.Align.CENTER; isAntiAlias = true
            })
    }
    // Components.
    for (inst in p.components.filter { it.floorId == p.activeFloorId }) {
        val type = p.componentTypes.firstOrNull { it.id == inst.typeId } ?: continue
        val corners = componentCorners(type, inst)
        val path = Path()
        corners.forEachIndexed { i, c ->
            if (i == 0) path.moveTo(px(c.x), py(c.y)) else path.lineTo(px(c.x), py(c.y))
        }
        path.close()
        canvas.drawPath(path, Paint().apply {
            color = type.colorArgb.toInt(); style = Paint.Style.STROKE
            strokeWidth = 1.1f; isAntiAlias = true
        })
    }
    // Walls by type colour, true thickness.
    for (wall in p.walls.filter { it.floorId == p.activeFloorId }) {
        val typeColor = p.wallTypeOf(wall)?.colorArgb?.toInt() ?: Color.rgb(71, 85, 105)
        canvas.drawLine(px(wall.a.x), py(wall.a.y), px(wall.b.x), py(wall.b.y),
            Paint().apply {
                color = typeColor; strokeCap = Paint.Cap.SQUARE; isAntiAlias = true
                strokeWidth = max(1.2f, X(wall.thicknessM * mmPerM))
            })
    }
    // Openings.
    for (o in p.openings) {
        val wall = p.walls.firstOrNull { it.id == o.wallId } ?: continue
        if (wall.floorId != p.activeFloorId) continue
        val len = wallLength(wall); if (len == 0.0) continue
        val ux = (wall.b.x - wall.a.x) / len; val uy = (wall.b.y - wall.a.y) / len
        val x1 = wall.a.x + ux * o.offsetM; val y1 = wall.a.y + uy * o.offsetM
        val x2 = wall.a.x + ux * (o.offsetM + o.widthM)
        val y2 = wall.a.y + uy * (o.offsetM + o.widthM)
        canvas.drawLine(px(x1), py(y1), px(x2), py(y2), Paint().apply {
            color = Color.WHITE; strokeCap = Paint.Cap.SQUARE
            strokeWidth = max(1.4f, X(wall.thicknessM * mmPerM) + 1f)
        })
        canvas.drawLine(px(x1), py(y1), px(x2), py(y2), Paint().apply {
            color = if (o.type == OpeningType.DOOR) Color.rgb(27, 111, 209)
            else Color.rgb(55, 182, 232)
            strokeWidth = 1.6f; isAntiAlias = true
        })
        if (o.mark.isNotBlank()) {
            canvas.drawText(o.mark, px((x1 + x2) / 2), py((y1 + y2) / 2) - X(2.6),
                Paint().apply {
                    color = ink.color; textSize = X(3.2)
                    textAlign = Paint.Align.CENTER; isAntiAlias = true
                })
        }
    }
    // Associative dimensions.
    val dimPaint = Paint().apply {
        color = Color.rgb(100, 116, 139); style = Paint.Style.STROKE
        strokeWidth = 0.7f; isAntiAlias = true
    }
    for (dim in p.dimensions.filter { it.floorId == p.activeFloorId }) {
        val ends = resolveDimension(p, dim) ?: continue
        val (a, b) = ends
        val dx = b.x - a.x; val dy = b.y - a.y
        val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1e-9)
        val nx = -dy / len; val ny = dx / len
        val a2x = a.x + nx * dim.offsetM; val a2y = a.y + ny * dim.offsetM
        val b2x = b.x + nx * dim.offsetM; val b2y = b.y + ny * dim.offsetM
        canvas.drawLine(px(a.x), py(a.y), px(a2x), py(a2y), dimPaint)
        canvas.drawLine(px(b.x), py(b.y), px(b2x), py(b2y), dimPaint)
        canvas.drawLine(px(a2x), py(a2y), px(b2x), py(b2y), dimPaint)
        val tick = 0.14
        canvas.drawLine(px(a2x - nx * tick), py(a2y - ny * tick),
            px(a2x + nx * tick), py(a2y + ny * tick), dimPaint)
        canvas.drawLine(px(b2x - nx * tick), py(b2y - ny * tick),
            px(b2x + nx * tick), py(b2y + ny * tick), dimPaint)
        canvas.drawText("${fmt(dimensionLength(p, dim) ?: len)} m",
            px((a2x + b2x) / 2), py((a2y + b2y) / 2) - X(1.8), Paint().apply {
                color = Color.rgb(71, 85, 105); textSize = X(3.8)
                textAlign = Paint.Align.CENTER; isAntiAlias = true
            })
    }
    canvas.restore()

    // North point (top of drawing area), rotated by project north.
    val nRad = Math.toRadians(p.northDeg)
    val ncx = X(288.0); val ncy = Y(30.0); val nLen = X(11.0)
    val tipX = ncx + (sin(nRad) * nLen).toFloat()
    val tipY = ncy - (cos(nRad) * nLen).toFloat()
    canvas.drawCircle(ncx, ncy, X(13.0), thin)
    canvas.drawLine(ncx, ncy, tipX, tipY, Paint().apply {
        color = ink.color; strokeWidth = 1.8f; isAntiAlias = true })
    canvas.drawText("N", tipX, tipY - X(2.0), Paint().apply {
        color = ink.color; textSize = X(6.0); textAlign = Paint.Align.CENTER
        isAntiAlias = true
        typeface = android.graphics.Typeface.create(
            android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
    })

    // Scale bar (true paper length) + scale label.
    val barY = Y(276.0)
    var barX = X(20.0)
    val segments = scaleBarSegments(layout.scaleDenominator)
    for (i in 0 until segments.size - 1) {
        val segMm = (segments[i + 1] - segments[i]) * mmPerM
        val rect = RectF(barX, barY, barX + X(segMm), barY + X(2.6))
        canvas.drawRect(rect, Paint().apply {
            color = if (i % 2 == 0) ink.color else Color.WHITE
            style = Paint.Style.FILL
        })
        canvas.drawRect(rect, thin)
        canvas.drawText("${segments[i].toInt()}", barX, barY - X(1.8), Paint().apply {
            color = ink.color; textSize = X(3.4); textAlign = Paint.Align.CENTER
            isAntiAlias = true
        })
        barX += X(segMm)
    }
    canvas.drawText("${segments.last().toInt()} m", barX, barY - X(1.8), Paint().apply {
        color = ink.color; textSize = X(3.4); textAlign = Paint.Align.CENTER
        isAntiAlias = true
    })
    canvas.drawText("Scale ${layout.scaleLabel} on A3", X(20.0), Y(286.0),
        Paint().apply { color = ink.color; textSize = X(4.2); isAntiAlias = true })
    if (!layout.fits) {
        canvas.drawText(
            "⚠ Plan exceeds sheet at ${layout.scaleLabel} — drawn true scale, clipped",
            X(120.0), Y(286.0), Paint().apply {
                color = Color.rgb(220, 38, 38); textSize = X(4.2); isAntiAlias = true
            })
    }

    // Title block + room schedule (right column).
    val colX = 306.0
    val floor = p.floors.firstOrNull { it.id == p.activeFloorId }
    val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    var ty = 24.0
    fun titleLine(text: String, sizeMm: Double, bold: Boolean = false, gap: Double = 7.0) {
        canvas.drawText(text, X(colX), Y(ty), Paint().apply {
            color = ink.color; textSize = X(sizeMm); isAntiAlias = true
            if (bold) typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
        })
        ty += gap
    }
    titleLine(p.name, 7.0, bold = true, gap = 9.0)
    titleLine("Sheet ${layout.sheetNumber} — Floor plan", 4.6, bold = true)
    titleLine("Floor: ${floor?.name ?: "-"}  (+${fmt(floor?.elevationM ?: 0.0)} m)", 4.2)
    titleLine("Scale: ${layout.scaleLabel} (A3)", 4.2)
    titleLine("Date: $date", 4.2)
    titleLine("North: ${p.northDeg.toInt()}°", 4.2)
    titleLine("Drawn with Vibechitect", 4.2, gap = 11.0)
    canvas.drawLine(X(colX), Y(ty - 4.0), X(406.0), Y(ty - 4.0), thin)

    val q = quantities(p, p.activeFloorId)
    titleLine("ROOM SCHEDULE", 4.6, bold = true, gap = 8.0)
    for (room in q.rooms) {
        canvas.drawText(room.name, X(colX), Y(ty), Paint().apply {
            color = ink.color; textSize = X(4.0); isAntiAlias = true })
        canvas.drawText("${fmt(room.areaM2)} m²", X(406.0), Y(ty), Paint().apply {
            color = ink.color; textSize = X(4.0); textAlign = Paint.Align.RIGHT
            isAntiAlias = true })
        ty += 6.4
    }
    canvas.drawLine(X(colX), Y(ty - 3.6), X(406.0), Y(ty - 3.6), thin)
    canvas.drawText("Total", X(colX), Y(ty + 2.4), Paint().apply {
        color = ink.color; textSize = X(4.2); isAntiAlias = true
        typeface = android.graphics.Typeface.create(
            android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
    })
    canvas.drawText("${fmt(q.totalRoomAreaM2)} m²", X(406.0), Y(ty + 2.4),
        Paint().apply {
            color = ink.color; textSize = X(4.2); textAlign = Paint.Align.RIGHT
            isAntiAlias = true
            typeface = android.graphics.Typeface.create(
                android.graphics.Typeface.SANS_SERIF, android.graphics.Typeface.BOLD)
        })
    ty += 14.0
    titleLine("QUANTITIES", 4.6, bold = true, gap = 8.0)
    for (wallQ in q.wallsByType) {
        titleLine("${wallQ.typeName}: ${fmt(wallQ.lengthM)} m", 3.8, gap = 5.8)
    }
    for (openingQ in q.openings) {
        titleLine("${openingQ.kind}: ${openingQ.count}", 3.8, gap = 5.8)
    }
    ty += 4.0
    titleLine("Area rule: to wall centre-lines.", 3.2, gap = 5.0)
    titleLine("Wall length: centreline, joins once.", 3.2, gap = 5.0)

    doc.finishPage(page)
    return ByteArrayOutputStream().also { doc.writeTo(it); doc.close() }.toByteArray()
}

fun exportArchivibe(p: Project): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        zip.putNextEntry(ZipEntry("model.json")); zip.write(p.toJson().toByteArray()); zip.closeEntry()
        val meta = JSONObject().put("app", "Vibechitect").put("format", 2).put("name", p.name)
        zip.putNextEntry(ZipEntry("meta.json")); zip.write(meta.toString().toByteArray()); zip.closeEntry()
        zip.putNextEntry(ZipEntry("plan.svg")); zip.write(exportSvg(p).toByteArray()); zip.closeEntry()
        zip.putNextEntry(ZipEntry("quantities.csv"))
        zip.write(com.ohadapps.vibechitect.core.quantitiesCsv(p).toByteArray()); zip.closeEntry()
    }
    return out.toByteArray()
}
