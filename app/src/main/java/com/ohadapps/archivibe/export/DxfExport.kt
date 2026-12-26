package com.ohadapps.vibechitect.export

import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.wallLength
import kotlin.math.max

/**
 * ASCII DXF (R12 subset, readable by AutoCAD/LibreCAD/QCAD) of the plan.
 * Layers: WALLS (wall outlines), DOORS, WINDOWS, DIMENSIONS (room labels
 * and wall lengths as TEXT). Units are metres. Floors are stacked along +Y
 * with a label, lowest floor first.
 */
fun exportDxf(p: Project): String {
    val sb = StringBuilder()
    fun pair(code: Int, value: Any) {
        sb.appendLine(code)
        sb.appendLine(value)
    }
    fun line(layer: String, a: Vec2, b: Vec2) {
        pair(0, "LINE"); pair(8, layer)
        pair(10, num(a.x)); pair(20, num(a.y)); pair(30, 0)
        pair(11, num(b.x)); pair(21, num(b.y)); pair(31, 0)
    }
    fun text(layer: String, at: Vec2, height: Double, content: String) {
        pair(0, "TEXT"); pair(8, layer)
        pair(10, num(at.x)); pair(20, num(at.y)); pair(30, 0)
        pair(40, num(height)); pair(1, dxfText(content)); pair(72, 1)
        pair(11, num(at.x)); pair(21, num(at.y)); pair(31, 0)
    }

    pair(0, "SECTION"); pair(2, "HEADER")
    pair(9, "\$ACADVER"); pair(1, "AC1009")
    pair(9, "\$INSUNITS"); pair(70, 6) // 6 = metres
    pair(0, "ENDSEC")

    pair(0, "SECTION"); pair(2, "TABLES")
    pair(0, "TABLE"); pair(2, "LAYER"); pair(70, 4)
    for ((name, color) in listOf(
        "WALLS" to 7, "DOORS" to 1, "WINDOWS" to 5, "DIMENSIONS" to 3
    )) {
        pair(0, "LAYER"); pair(2, name); pair(70, 0); pair(62, color)
        pair(6, "CONTINUOUS")
    }
    pair(0, "ENDTAB"); pair(0, "ENDSEC")

    pair(0, "SECTION"); pair(2, "ENTITIES")
    var yOffset = 0.0
    for (floor in sortedFloors(p)) {
        val b = floorBounds(p, floor)
        text(
            "DIMENSIONS", Vec2(b?.minX ?: 0.0, yOffset + (b?.height ?: 0.0) + 0.8),
            0.4, "${p.name} - ${floor.name} (level ${floor.level})"
        )
        fun shift(v: Vec2) = Vec2(v.x, v.y - (b?.minY ?: 0.0) + yOffset)

        val walls = wallsOn(p, floor)
        for (w in walls) {
            // Wall outline: rectangle around the centreline.
            val half = w.thicknessM / 2.0
            val len = wallLength(w)
            val c1 = shift(wallPoint(w, 0.0, -half))
            val c2 = shift(wallPoint(w, len, -half))
            val c3 = shift(wallPoint(w, len, half))
            val c4 = shift(wallPoint(w, 0.0, half))
            line("WALLS", c1, c2); line("WALLS", c2, c3)
            line("WALLS", c3, c4); line("WALLS", c4, c1)
            if (len >= 0.3) {
                val mid = shift(wallPoint(w, len / 2.0, half + 0.3))
                text("DIMENSIONS", mid, 0.25, "${fmt(len)} m")
            }
        }

        for (o in p.openings) {
            val w = walls.firstOrNull { it.id == o.wallId } ?: continue
            val layer = if (o.type == OpeningType.DOOR) "DOORS" else "WINDOWS"
            val half = w.thicknessM / 2.0
            // Opening jambs + centreline segment on its own layer.
            line(
                layer,
                shift(wallPoint(w, o.offsetM, -half)),
                shift(wallPoint(w, o.offsetM, half))
            )
            line(
                layer,
                shift(wallPoint(w, o.offsetM + o.widthM, -half)),
                shift(wallPoint(w, o.offsetM + o.widthM, half))
            )
            line(
                layer,
                shift(wallPoint(w, o.offsetM)),
                shift(wallPoint(w, o.offsetM + o.widthM))
            )
            if (o.type == OpeningType.DOOR) {
                // Door leaf, open 90 degrees from the hinge.
                val hinge = wallPoint(w, o.offsetM)
                val (_, n) = wallDir(w)
                val leafEnd = Vec2(
                    hinge.x + n.x * o.widthM, hinge.y + n.y * o.widthM
                )
                line(layer, shift(hinge), shift(leafEnd))
            }
        }

        for (room in p.rooms.filter { it.floorId == floor.id }) {
            if (room.polygon.isEmpty()) continue
            val cx = room.polygon.map { it.x }.average()
            val cy = room.polygon.map { it.y }.average()
            text("DIMENSIONS", shift(Vec2(cx, cy + 0.2)), 0.35, room.name)
            text(
                "DIMENSIONS", shift(Vec2(cx, cy - 0.3)), 0.25,
                "${fmt(roomArea(room))} m2"
            )
        }

        yOffset += max(b?.height ?: 1.0, 1.0) + 3.0
    }
    pair(0, "ENDSEC")
    pair(0, "EOF")
    return sb.toString()
}

/** DXF text is single-line; strip control characters. */
private fun dxfText(s: String): String =
    s.replace(Regex("[\\r\\n\\t]"), " ").take(120)
