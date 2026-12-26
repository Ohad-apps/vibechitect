package com.ohadapps.vibechitect.export

import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.componentCorners
import com.ohadapps.vibechitect.core.dimensionLength
import com.ohadapps.vibechitect.core.resolveDimension
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.wallLength
import com.ohadapps.vibechitect.core.wallTypeOf
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * ASCII DXF (R12 subset, readable by AutoCAD/LibreCAD/QCAD) of the plan.
 * Layers: WALLS (centrelines), WALL-<type> (typed outlines, e.g.
 * WALL-EXT-300), DOORS, WINDOWS, DIMENSIONS (associative dimensions as
 * geometry + text), GRIDS (datum axes with bubbles), COMPONENTS, ROOMS,
 * NORTH. Units are metres. Floors stack along +Y, lowest first.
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
    fun circle(layer: String, centre: Vec2, radius: Double) {
        pair(0, "CIRCLE"); pair(8, layer)
        pair(10, num(centre.x)); pair(20, num(centre.y)); pair(30, 0)
        pair(40, num(radius))
    }
    fun text(layer: String, at: Vec2, height: Double, content: String) {
        pair(0, "TEXT"); pair(8, layer)
        pair(10, num(at.x)); pair(20, num(at.y)); pair(30, 0)
        pair(40, num(height)); pair(1, dxfText(content)); pair(72, 1)
        pair(11, num(at.x)); pair(21, num(at.y)); pair(31, 0)
    }
    fun typeLayer(typeName: String?): String {
        if (typeName == null) return "WALL-UNTYPED"
        val code = typeName.substringBefore(' ')
            .uppercase().replace(Regex("[^A-Z0-9-]"), "-")
        return "WALL-$code"
    }

    pair(0, "SECTION"); pair(2, "HEADER")
    pair(9, "\$ACADVER"); pair(1, "AC1009")
    pair(9, "\$INSUNITS"); pair(70, 6) // 6 = metres
    pair(0, "ENDSEC")

    val typeLayers = p.walls.map { typeLayer(p.wallTypeOf(it)?.name) }.distinct()
    val layers = listOf(
        "WALLS" to 7, "DOORS" to 1, "WINDOWS" to 5, "DIMENSIONS" to 3,
        "GRIDS" to 8, "COMPONENTS" to 2, "ROOMS" to 4, "NORTH" to 1
    ) + typeLayers.map { it to 7 }
    pair(0, "SECTION"); pair(2, "TABLES")
    pair(0, "TABLE"); pair(2, "LAYER"); pair(70, layers.size)
    for ((name, color) in layers) {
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

        if (b != null) {
            for (g in p.gridAxes) {
                if (g.vertical) {
                    line("GRIDS", shift(Vec2(g.positionM, b.minY - 0.7)),
                        shift(Vec2(g.positionM, b.maxY + 0.7)))
                    val bubble = shift(Vec2(g.positionM, b.maxY + 1.05))
                    circle("GRIDS", bubble, 0.32)
                    text("GRIDS", Vec2(bubble.x, bubble.y - 0.14), 0.34, g.label)
                } else {
                    line("GRIDS", shift(Vec2(b.minX - 0.7, g.positionM)),
                        shift(Vec2(b.maxX + 0.7, g.positionM)))
                    val bubble = shift(Vec2(b.minX - 1.05, g.positionM))
                    circle("GRIDS", bubble, 0.32)
                    text("GRIDS", Vec2(bubble.x, bubble.y - 0.14), 0.34, g.label)
                }
            }
            val rad = Math.toRadians(p.northDeg)
            val base = shift(Vec2(b.maxX + 0.4, b.maxY - 0.4))
            val tip = Vec2(base.x + sin(rad) * 0.9, base.y + cos(rad) * 0.9)
            line("NORTH", base, tip)
            text("NORTH", Vec2(tip.x, tip.y + 0.12), 0.4, "N")
        }

        val walls = wallsOn(p, floor)
        for (w in walls) {
            val layer = typeLayer(p.wallTypeOf(w)?.name)
            val half = w.thicknessM / 2.0
            val len = wallLength(w)
            val c1 = shift(wallPoint(w, 0.0, -half))
            val c2 = shift(wallPoint(w, len, -half))
            val c3 = shift(wallPoint(w, len, half))
            val c4 = shift(wallPoint(w, 0.0, half))
            line(layer, c1, c2); line(layer, c2, c3)
            line(layer, c3, c4); line(layer, c4, c1)
            line("WALLS", shift(w.a), shift(w.b))
            val type = p.wallTypeOf(w)
            if (type != null && type.layers.size > 1) {
                var acc = -half
                for (layerDef in type.layers.dropLast(1)) {
                    acc += layerDef.thicknessM
                    line(layer, shift(wallPoint(w, 0.0, acc)),
                        shift(wallPoint(w, len, acc)))
                }
            }
        }

        for (o in p.openings) {
            val w = walls.firstOrNull { it.id == o.wallId } ?: continue
            val layer = if (o.type == OpeningType.DOOR) "DOORS" else "WINDOWS"
            val half = w.thicknessM / 2.0
            line(layer, shift(wallPoint(w, o.offsetM, -half)),
                shift(wallPoint(w, o.offsetM, half)))
            line(layer, shift(wallPoint(w, o.offsetM + o.widthM, -half)),
                shift(wallPoint(w, o.offsetM + o.widthM, half)))
            line(layer, shift(wallPoint(w, o.offsetM)),
                shift(wallPoint(w, o.offsetM + o.widthM)))
            if (o.type == OpeningType.DOOR) {
                val hinge = wallPoint(w, o.offsetM)
                val (_, n) = wallDir(w)
                val leafEnd = Vec2(hinge.x + n.x * o.widthM, hinge.y + n.y * o.widthM)
                line(layer, shift(hinge), shift(leafEnd))
            }
            if (o.mark.isNotBlank()) {
                val mid = shift(wallPoint(w, o.offsetM + o.widthM / 2.0, half + 0.28))
                text(layer, mid, 0.22, o.mark)
            }
        }

        for (dim in p.dimensions.filter { it.floorId == floor.id }) {
            val ends = resolveDimension(p, dim) ?: continue
            val (a, bb) = ends
            val dx = bb.x - a.x; val dy = bb.y - a.y
            val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1e-9)
            val nx = -dy / len; val ny = dx / len
            val a2 = Vec2(a.x + nx * dim.offsetM, a.y + ny * dim.offsetM)
            val b2 = Vec2(bb.x + nx * dim.offsetM, bb.y + ny * dim.offsetM)
            line("DIMENSIONS", shift(a), shift(a2))
            line("DIMENSIONS", shift(bb), shift(b2))
            line("DIMENSIONS", shift(a2), shift(b2))
            val tick = 0.12
            line("DIMENSIONS",
                shift(Vec2(a2.x - nx * tick, a2.y - ny * tick)),
                shift(Vec2(a2.x + nx * tick, a2.y + ny * tick)))
            line("DIMENSIONS",
                shift(Vec2(b2.x - nx * tick, b2.y - ny * tick)),
                shift(Vec2(b2.x + nx * tick, b2.y + ny * tick)))
            val mid = shift(Vec2((a2.x + b2.x) / 2, (a2.y + b2.y) / 2 + 0.12))
            text("DIMENSIONS", mid, 0.26, "${fmt(dimensionLength(p, dim) ?: len)} m")
        }

        for (inst in p.components.filter { it.floorId == floor.id }) {
            val type = p.componentTypes.firstOrNull { it.id == inst.typeId } ?: continue
            val corners = componentCorners(type, inst).map { shift(it) }
            for (i in corners.indices) {
                line("COMPONENTS", corners[i], corners[(i + 1) % corners.size])
            }
            text("COMPONENTS", shift(inst.at), 0.2, type.name)
        }

        for (room in p.rooms.filter { it.floorId == floor.id }) {
            if (room.polygon.isEmpty()) continue
            val cx = room.polygon.map { it.x }.average()
            val cy = room.polygon.map { it.y }.average()
            text("ROOMS", shift(Vec2(cx, cy + 0.2)), 0.35, room.name)
            text("ROOMS", shift(Vec2(cx, cy - 0.3)), 0.25,
                "${fmt(roomArea(room))} m2")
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
