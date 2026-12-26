package com.ohadapps.vibechitect.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.toJson
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min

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
    val wallPaint = Paint().apply {
        color = if (dark) Color.rgb(220, 230, 242) else Color.rgb(71, 85, 105)
        strokeWidth = max(4f, 0.15f * scale); strokeCap = Paint.Cap.SQUARE; isAntiAlias = true
    }
    walls.forEach { canvas.drawLine(sx(it.a.x), sy(it.a.y), sx(it.b.x), sy(it.b.y), wallPaint) }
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

fun exportPdf(p: Project): ByteArray {
    val doc = PdfDocument()
    val page = doc.startPage(PdfDocument.PageInfo.Builder(1191, 842, 1).create())
    drawPlan(page.canvas, p, 1191, 842)
    doc.finishPage(page)
    return ByteArrayOutputStream().also { doc.writeTo(it); doc.close() }.toByteArray()
}

fun exportArchivibe(p: Project): ByteArray {
    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
        zip.putNextEntry(ZipEntry("model.json")); zip.write(p.toJson().toByteArray()); zip.closeEntry()
        val meta = JSONObject().put("app", "Vibechitect").put("format", 1).put("name", p.name)
        zip.putNextEntry(ZipEntry("meta.json")); zip.write(meta.toString().toByteArray()); zip.closeEntry()
        zip.putNextEntry(ZipEntry("plan.svg")); zip.write(exportSvg(p).toByteArray()); zip.closeEntry()
    }
    return out.toByteArray()
}
