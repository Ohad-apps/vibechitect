package com.ohadapps.vibechitect.export

import com.ohadapps.vibechitect.core.Floor
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.Wall
import java.util.Locale
import kotlin.math.hypot

/** Axis-aligned bounds in plan metres. */
internal data class Bounds(
    val minX: Double, val minY: Double, val maxX: Double, val maxY: Double
) {
    val width: Double get() = maxX - minX
    val height: Double get() = maxY - minY
    val center: Vec2 get() = Vec2((minX + maxX) / 2.0, (minY + maxY) / 2.0)

    fun expanded(m: Double): Bounds =
        Bounds(minX - m, minY - m, maxX + m, maxY + m)

    companion object {
        fun of(points: List<Vec2>): Bounds? {
            if (points.isEmpty()) return null
            return Bounds(
                points.minOf { it.x }, points.minOf { it.y },
                points.maxOf { it.x }, points.maxOf { it.y }
            )
        }
    }
}

/** Bounds of everything drawn on [floor] (walls, rooms, stairs), or null. */
internal fun floorBounds(p: Project, floor: Floor): Bounds? {
    val pts = mutableListOf<Vec2>()
    p.walls.filter { it.floorId == floor.id }.forEach { pts += it.a; pts += it.b }
    p.rooms.filter { it.floorId == floor.id }.forEach { pts += it.polygon }
    p.stairs.filter { it.floorId == floor.id }.forEach { pts += it.origin }
    return Bounds.of(pts)
}

/** Floors in building order (lowest first). */
internal fun sortedFloors(p: Project): List<Floor> = p.floors.sortedBy { it.level }

internal fun wallsOn(p: Project, floor: Floor): List<Wall> =
    p.walls.filter { it.floorId == floor.id }

/** Unit direction a->b and its left normal; zero-length walls give (1,0)/(0,1). */
internal fun wallDir(w: Wall): Pair<Vec2, Vec2> {
    val dx = w.b.x - w.a.x
    val dy = w.b.y - w.a.y
    val len = hypot(dx, dy)
    if (len < 1e-9) return Vec2(1.0, 0.0) to Vec2(0.0, 1.0)
    val ux = dx / len
    val uy = dy / len
    return Vec2(ux, uy) to Vec2(-uy, ux)
}

/** Point at [along] metres from wall start, [side] metres to the left. */
internal fun wallPoint(w: Wall, along: Double, side: Double = 0.0): Vec2 {
    val (u, n) = wallDir(w)
    return Vec2(
        w.a.x + u.x * along + n.x * side,
        w.a.y + u.y * along + n.y * side
    )
}

internal fun fmt(v: Double, digits: Int = 2): String =
    String.format(Locale.US, "%.${digits}f", if (v == 0.0) 0.0 else v)

/** Compact number for STEP/glTF: no scientific notation, trimmed zeros. */
internal fun num(v: Double): String {
    if (!v.isFinite()) return "0"
    var s = String.format(Locale.US, "%.6f", v)
    if (s.contains('.')) s = s.trimEnd('0').trimEnd('.')
    if (s == "-0" || s.isEmpty()) s = "0"
    return s
}

internal fun xmlEscape(s: String): String = s
    .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    .replace("\"", "&quot;")
