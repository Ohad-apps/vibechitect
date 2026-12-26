package com.ohadapps.vibechitect.core

import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Professional CAD foundations (spec phases 0-2): wall types with composite
 * layers, datum grids + north, hosted-opening edits, associative dimensions,
 * component library instances, wall-graph derivation and quantity takeoff
 * with stated rules. Pure Kotlin, unit-tested on the JVM.
 */

private fun proId(prefix: String) = "$prefix-${UUID.randomUUID()}"
private fun Project.touchPro() = copy(updatedAt = System.currentTimeMillis())

// ---------------------------------------------------------------- wall types

fun defaultWallTypes(): List<WallType> = listOf(
    WallType(
        id = "wt-ext-300", name = "EXT-300 External masonry",
        layers = listOf(
            WallLayer("Render", "Cement render", 0.02, "finish"),
            WallLayer("Blockwork", "Concrete block", 0.20, "structure"),
            WallLayer("Insulation", "EPS insulation", 0.06, "insulation"),
            WallLayer("Plaster", "Gypsum plaster", 0.02, "finish")
        ),
        colorArgb = 0xFFB45309, external = true, loadBearing = true, fireRating = "REI 60"
    ),
    WallType(
        id = "wt-part-100", name = "P-100 Partition",
        layers = listOf(
            WallLayer("Board", "Gypsum board", 0.015, "finish"),
            WallLayer("Stud + wool", "Metal stud / mineral wool", 0.07, "structure"),
            WallLayer("Board", "Gypsum board", 0.015, "finish")
        ),
        colorArgb = 0xFF1B6FD1, external = false, loadBearing = false, fireRating = "EI 30"
    ),
    WallType(
        id = "wt-conc-200", name = "C-200 Concrete",
        layers = listOf(WallLayer("Concrete", "Reinforced concrete", 0.20, "structure")),
        colorArgb = 0xFF475569, external = true, loadBearing = true, fireRating = "REI 90"
    ),
    WallType(
        id = "wt-glass-50", name = "G-50 Glazed screen",
        layers = listOf(WallLayer("Glazing", "Double glazing", 0.05, "finish")),
        colorArgb = 0xFF37B6E8, external = false, loadBearing = false
    )
)

fun Project.wallTypeOf(wall: Wall): WallType? =
    wallTypes.firstOrNull { it.id == wall.typeId }

/** Assigns a wall type; the wall thickness follows the type build-up. */
fun setWallType(p: Project, wallId: String, typeId: String?): Project {
    val type = typeId?.let { id ->
        p.wallTypes.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("Wall type not found: $id")
    }
    require(p.walls.any { it.id == wallId }) { "Wall not found: $wallId" }
    return p.copy(walls = p.walls.map { w ->
        if (w.id == wallId) w.copy(
            typeId = typeId,
            thicknessM = type?.thicknessM ?: w.thicknessM
        ) else w
    }).touchPro()
}

/**
 * Edits a wall type (name/layers/flags). Every instance wall's thickness is
 * re-derived from the new build-up — type edit, instance follow.
 */
fun updateWallType(p: Project, updated: WallType): Project {
    require(updated.layers.isNotEmpty()) { "Wall type needs at least one layer" }
    require(updated.layers.all { it.thicknessM > 0.0 && it.thicknessM.isFinite() }) {
        "Every wall layer needs a positive thickness"
    }
    require(p.wallTypes.any { it.id == updated.id }) { "Wall type not found: ${updated.id}" }
    return p.copy(
        wallTypes = p.wallTypes.map { if (it.id == updated.id) updated else it },
        walls = p.walls.map { w ->
            if (w.typeId == updated.id) w.copy(thicknessM = updated.thicknessM) else w
        }
    ).touchPro()
}

fun addWallType(p: Project, name: String, thicknessM: Double, material: String): Project {
    require(name.isNotBlank()) { "Wall type needs a name" }
    require(thicknessM > 0.01) { "Wall type thickness must be over 10 mm" }
    val type = WallType(
        id = proId("wt"), name = name.trim(),
        layers = listOf(WallLayer("Core", material.ifBlank { "Masonry" }, thicknessM))
    )
    return p.copy(wallTypes = p.wallTypes + type).touchPro()
}

// ---------------------------------------------------------------- grids/north

/**
 * Generates datum grid axes from the plan extents: vertical A, B, C… through
 * the distinct wall x-coordinates and horizontal 1, 2, 3… through the
 * distinct wall y-coordinates (merged within 50 mm).
 */
fun autoGrids(p: Project, floorId: String = p.activeFloorId): Project {
    val walls = p.walls.filter { it.floorId == floorId }
    require(walls.isNotEmpty()) { "Draw walls first — grids follow the plan extents" }
    fun distinct(values: List<Double>): List<Double> {
        val out = mutableListOf<Double>()
        for (v in values.sorted()) if (out.none { abs(it - v) < 0.05 }) out += v
        return out
    }
    val xs = distinct(walls.flatMap { listOf(it.a.x, it.b.x) })
    val ys = distinct(walls.flatMap { listOf(it.a.y, it.b.y) })
    val axes = mutableListOf<GridAxis>()
    xs.forEachIndexed { i, x ->
        axes += GridAxis(proId("grid"), gridLabel(i), vertical = true, positionM = x)
    }
    ys.forEachIndexed { i, y ->
        axes += GridAxis(proId("grid"), "${i + 1}", vertical = false, positionM = y)
    }
    return p.copy(gridAxes = axes).touchPro()
}

fun gridLabel(index: Int): String {
    var n = index
    var s = ""
    do {
        s = ('A' + (n % 26)) + s
        n = n / 26 - 1
    } while (n >= 0)
    return s
}

fun addGridAxis(p: Project, vertical: Boolean, positionM: Double): Project {
    require(positionM.isFinite()) { "Grid position must be finite" }
    val same = p.gridAxes.filter { it.vertical == vertical }
    val label = if (vertical) gridLabel(same.size) else "${same.size + 1}"
    return p.copy(
        gridAxes = p.gridAxes + GridAxis(proId("grid"), label, vertical, positionM)
    ).touchPro()
}

fun setNorth(p: Project, northDeg: Double): Project {
    require(northDeg.isFinite()) { "North angle must be finite" }
    val norm = ((northDeg % 360.0) + 360.0) % 360.0
    return p.copy(northDeg = norm).touchPro()
}

/** Compass word for a plan direction, honouring project north rotation. */
fun compassWord(dx: Double, dy: Double, northDeg: Double = 0.0): String {
    if (hypot(dx, dy) < 1e-9) return "here"
    val rad = Math.toRadians(northDeg)
    // Rotate the direction into the north frame (north = +Y after rotation).
    val rx = dx * cos(rad) - dy * sin(rad)
    val ry = dx * sin(rad) + dy * cos(rad)
    return when {
        abs(ry) >= abs(rx) * 2.414 -> if (ry > 0) "north" else "south"
        abs(rx) >= abs(ry) * 2.414 -> if (rx > 0) "east" else "west"
        ry > 0 && rx > 0 -> "north-east"
        ry > 0 -> "north-west"
        rx > 0 -> "south-east"
        else -> "south-west"
    }
}

// ------------------------------------------------------- hosted opening edits

private fun Project.requireOpening(openingId: String): Opening =
    openings.firstOrNull { it.id == openingId }
        ?: throw IllegalArgumentException("Opening not found: $openingId")

/** Slides a hosted opening along its wall; refuses to strand it past an end. */
fun moveOpening(p: Project, openingId: String, deltaM: Double): Project {
    val o = p.requireOpening(openingId)
    val wall = p.walls.firstOrNull { it.id == o.wallId }
        ?: throw IllegalArgumentException("Host wall missing for opening $openingId")
    val len = wallLength(wall)
    val next = o.offsetM + deltaM
    require(next >= -1e-9 && next + o.widthM <= len + 1e-9) {
        "Opening would leave its host wall (${fmtM(len)} long) — " +
            "nearest valid offset is ${fmtM(next.coerceIn(0.0, maxOf(0.0, len - o.widthM)))}"
    }
    checkOpeningClash(p, o.copy(offsetM = next))
    return p.copy(openings = p.openings.map {
        if (it.id == openingId) it.copy(offsetM = next) else it
    }).touchPro()
}

/** Resizes a hosted opening about its centre, keeping it inside the host. */
fun resizeOpening(p: Project, openingId: String, widthM: Double): Project {
    val o = p.requireOpening(openingId)
    val wall = p.walls.firstOrNull { it.id == o.wallId }
        ?: throw IllegalArgumentException("Host wall missing for opening $openingId")
    val len = wallLength(wall)
    require(widthM >= 0.3) { "Opening width must be at least 0.30 m" }
    require(widthM <= len) {
        "Opening ${fmtM(widthM)} is wider than its host wall (${fmtM(len)})"
    }
    val centre = o.offsetM + o.widthM / 2.0
    val offset = (centre - widthM / 2.0).coerceIn(0.0, len - widthM)
    val resized = o.copy(offsetM = offset, widthM = widthM)
    checkOpeningClash(p, resized)
    return p.copy(openings = p.openings.map { if (it.id == openingId) resized else it })
        .touchPro()
}

/** Flips door handing (swing side / hinge side). */
fun flipOpening(p: Project, openingId: String): Project {
    val o = p.requireOpening(openingId)
    val flipped = when (o.swing) {
        "inward_left" -> "inward_right"
        "inward_right" -> "inward_left"
        "outward_left" -> "outward_right"
        "outward_right" -> "outward_left"
        else -> "inward_right"
    }
    return p.copy(openings = p.openings.map {
        if (it.id == openingId) it.copy(swing = flipped) else it
    }).touchPro()
}

private fun checkOpeningClash(p: Project, candidate: Opening) {
    val clash = p.openings.firstOrNull { other ->
        other.id != candidate.id && other.wallId == candidate.wallId &&
            candidate.offsetM < other.offsetM + other.widthM - 1e-9 &&
            other.offsetM < candidate.offsetM + candidate.widthM - 1e-9
    }
    require(clash == null) { "Opening would overlap another opening on the same wall" }
}

/** Sets a wall's exact length by moving its b end (neighbours follow). */
fun setWallLength(p: Project, wallId: String, lengthM: Double): Project {
    val wall = p.walls.firstOrNull { it.id == wallId }
        ?: throw IllegalArgumentException("Wall not found: $wallId")
    require(lengthM >= 0.05) { "Wall length must be at least 0.05 m" }
    val len = wallLength(wall)
    require(len > 1e-9) { "Wall has zero length" }
    val ux = (wall.b.x - wall.a.x) / len
    val uy = (wall.b.y - wall.a.y) / len
    val newB = Vec2(wall.a.x + ux * lengthM, wall.a.y + uy * lengthM)
    return moveWallEnd(p, wallId, end = 1, to = newB)
}

/** Moves one wall endpoint; every wall/room vertex sharing it follows (graph node move). */
fun moveWallEnd(p: Project, wallId: String, end: Int, to: Vec2): Project {
    val wall = p.walls.firstOrNull { it.id == wallId }
        ?: throw IllegalArgumentException("Wall not found: $wallId")
    val from = if (end == 0) wall.a else wall.b
    fun moved(pt: Vec2) = if (hypot(pt.x - from.x, pt.y - from.y) < 1e-6) to else pt
    val walls = p.walls.map { w ->
        if (w.floorId != wall.floorId) w else w.copy(a = moved(w.a), b = moved(w.b))
    }
    for (w in walls) {
        if (w.floorId != wall.floorId) continue
        require(wallLength(w) >= 0.05) {
            "That move would collapse a wall below 50 mm"
        }
        for (o in p.openings.filter { it.wallId == w.id }) {
            require(o.offsetM + o.widthM <= wallLength(w) + 1e-9) {
                "That move would strand a ${o.type.name.lowercase()} past its host wall end"
            }
        }
    }
    val rooms = p.rooms.map { r ->
        if (r.floorId != wall.floorId) r
        else r.copy(polygon = r.polygon.map { moved(it) })
    }
    return p.copy(walls = walls, rooms = rooms).touchPro()
}

internal fun fmtM(v: Double): String =
    String.format(java.util.Locale.US, "%.2f m", v)

// ------------------------------------------------------- associative dimensions

/** Resolves an anchor to a plan point, or null when its reference is gone (orphaned). */
fun resolveAnchor(p: Project, anchor: DimAnchor, other: Vec2? = null): Vec2? =
    when (anchor.kind) {
        DimAnchorKind.WALL_END -> p.walls.firstOrNull { it.id == anchor.wallId }
            ?.let { if (anchor.end == 0) it.a else it.b }
        DimAnchorKind.WALL_MID -> p.walls.firstOrNull { it.id == anchor.wallId }
            ?.let { Vec2((it.a.x + it.b.x) / 2, (it.a.y + it.b.y) / 2) }
        DimAnchorKind.OPENING_CENTER -> {
            val o = p.openings.firstOrNull { it.id == anchor.openingId }
            val w = o?.let { op -> p.walls.firstOrNull { it.id == op.wallId } }
            if (o == null || w == null) null else {
                val len = wallLength(w).coerceAtLeast(1e-9)
                val t = (o.offsetM + o.widthM / 2.0) / len
                Vec2(w.a.x + (w.b.x - w.a.x) * t, w.a.y + (w.b.y - w.a.y) * t)
            }
        }
        DimAnchorKind.GRID -> p.gridAxes.firstOrNull { it.id == anchor.gridId }?.let { g ->
            if (g.vertical) Vec2(g.positionM, other?.y ?: 0.0)
            else Vec2(other?.x ?: 0.0, g.positionM)
        }
        DimAnchorKind.POINT -> anchor.point
    }

/** Both resolved ends of a dimension, or null when orphaned. */
fun resolveDimension(p: Project, dim: Dimension): Pair<Vec2, Vec2>? {
    val a0 = resolveAnchor(p, dim.anchorA)
    val b0 = resolveAnchor(p, dim.anchorB)
    val a = resolveAnchor(p, dim.anchorA, b0) ?: return null
    val b = resolveAnchor(p, dim.anchorB, a) ?: return null
    return a to b
}

fun dimensionLength(p: Project, dim: Dimension): Double? =
    resolveDimension(p, dim)?.let { (a, b) -> hypot(b.x - a.x, b.y - a.y) }

fun addDimension(
    p: Project, floorId: String, anchorA: DimAnchor, anchorB: DimAnchor,
    offsetM: Double = 0.6
): Project {
    val dim = Dimension(proId("dim"), floorId, anchorA, anchorB, offsetM)
    val len = dimensionLength(p, dim)
        ?: throw IllegalArgumentException("Dimension anchors do not resolve to geometry")
    require(len >= 0.05) { "Dimension is shorter than 50 mm — pick two distinct points" }
    return p.copy(dimensions = p.dimensions + dim).touchPro()
}

/** Convenience: associative dimension along a whole wall. */
fun addWallDimension(p: Project, wallId: String, offsetM: Double = 0.6): Project {
    val wall = p.walls.firstOrNull { it.id == wallId }
        ?: throw IllegalArgumentException("Wall not found: $wallId")
    return addDimension(
        p, wall.floorId,
        DimAnchor(DimAnchorKind.WALL_END, wallId = wallId, end = 0),
        DimAnchor(DimAnchorKind.WALL_END, wallId = wallId, end = 1),
        offsetM
    )
}

fun deleteDimension(p: Project, dimensionId: String): Project =
    p.copy(dimensions = p.dimensions.filter { it.id != dimensionId }).touchPro()

/** Dimensions whose reference vanished — shown orphaned, never silently wrong. */
fun orphanedDimensions(p: Project): List<Dimension> =
    p.dimensions.filter { resolveDimension(p, it) == null }

// ---------------------------------------------------------------- components

fun defaultComponentTypes(): List<ComponentType> = listOf(
    ComponentType("ct-column", "Column 300×300", ComponentKind.COLUMN, 0.3, 0.3, 2.8, 0xFF334155),
    ComponentType("ct-stair", "Stair flight", ComponentKind.STAIR, 1.0, 3.6, 2.8, 0xFF1B6FD1),
    ComponentType("ct-table", "Table 1600×900", ComponentKind.TABLE, 1.6, 0.9, 0.75, 0xFF92400E),
    ComponentType("ct-sofa", "Sofa 2100×900", ComponentKind.SOFA, 2.1, 0.9, 0.85, 0xFF0F766E),
    ComponentType("ct-bed", "Bed 1600×2000", ComponentKind.BED, 1.6, 2.0, 0.55, 0xFF7C3AED),
    ComponentType("ct-wc", "WC", ComponentKind.WC, 0.4, 0.7, 0.45, 0xFF0284C7),
    ComponentType("ct-sink", "Basin 600", ComponentKind.SINK, 0.6, 0.5, 0.85, 0xFF0284C7),
    ComponentType("ct-desk", "Desk 1400×700", ComponentKind.DESK, 1.4, 0.7, 0.75, 0xFF92400E),
    ComponentType("ct-shelf", "Shelf 1000×350", ComponentKind.SHELF, 1.0, 0.35, 1.8, 0xFF57534E)
)

fun Project.componentTypeOf(instance: ComponentInstance): ComponentType? =
    componentTypes.firstOrNull { it.id == instance.typeId }

fun addComponent(p: Project, floorId: String, typeId: String, at: Vec2, rotationDeg: Double = 0.0): Project {
    require(p.componentTypes.any { it.id == typeId }) { "Component type not found: $typeId" }
    require(at.x.isFinite() && at.y.isFinite()) { "Component position must be finite" }
    val inst = ComponentInstance(proId("cmp"), typeId, floorId, at, rotationDeg)
    return p.copy(components = p.components + inst).touchPro()
}

fun moveComponent(p: Project, instanceId: String, dx: Double, dy: Double): Project {
    require(p.components.any { it.id == instanceId }) { "Component not found: $instanceId" }
    return p.copy(components = p.components.map {
        if (it.id == instanceId) it.copy(at = Vec2(it.at.x + dx, it.at.y + dy)) else it
    }).touchPro()
}

fun rotateComponent(p: Project, instanceId: String, deltaDeg: Double = 90.0): Project {
    require(p.components.any { it.id == instanceId }) { "Component not found: $instanceId" }
    return p.copy(components = p.components.map {
        if (it.id == instanceId) it.copy(rotationDeg = (it.rotationDeg + deltaDeg) % 360.0) else it
    }).touchPro()
}

fun duplicateComponent(p: Project, instanceId: String, dx: Double = 0.6, dy: Double = 0.6): Project {
    val src = p.components.firstOrNull { it.id == instanceId }
        ?: throw IllegalArgumentException("Component not found: $instanceId")
    val copy = src.copy(id = proId("cmp"), at = Vec2(src.at.x + dx, src.at.y + dy))
    return p.copy(components = p.components + copy).touchPro()
}

fun deleteComponent(p: Project, instanceId: String): Project =
    p.copy(components = p.components.filter { it.id != instanceId }).touchPro()

/** Type edit: resizing a component type resizes every instance of it. */
fun updateComponentType(p: Project, updated: ComponentType): Project {
    require(updated.widthM > 0.05 && updated.depthM > 0.05) {
        "Component footprint must be over 50 mm"
    }
    require(p.componentTypes.any { it.id == updated.id }) {
        "Component type not found: ${updated.id}"
    }
    return p.copy(componentTypes = p.componentTypes.map {
        if (it.id == updated.id) updated else it
    }).touchPro()
}

/** Footprint corners of an instance in plan coordinates (rotation applied). */
fun componentCorners(type: ComponentType, inst: ComponentInstance): List<Vec2> {
    val hw = type.widthM / 2.0
    val hd = type.depthM / 2.0
    val rad = Math.toRadians(inst.rotationDeg)
    val c = cos(rad); val s = sin(rad)
    return listOf(
        Vec2(-hw, -hd), Vec2(hw, -hd), Vec2(hw, hd), Vec2(-hw, hd)
    ).map { v -> Vec2(inst.at.x + v.x * c - v.y * s, inst.at.y + v.x * s + v.y * c) }
}

// ---------------------------------------------------------------- wall graph

/** A junction node of the derived wall graph with its incident wall ids. */
data class GraphNode(val point: Vec2, val wallIds: List<String>)

/**
 * Derives the semantic wall graph for a floor: shared endpoints become
 * nodes, walls are typed edges. This is the source-of-truth view used by
 * snap reasoning, quantities and the agent world model.
 */
fun wallGraph(p: Project, floorId: String): List<GraphNode> {
    val nodes = mutableListOf<Pair<Vec2, MutableList<String>>>()
    fun add(pt: Vec2, wallId: String) {
        val hit = nodes.firstOrNull { hypot(it.first.x - pt.x, it.first.y - pt.y) < 1e-6 }
        if (hit == null) nodes += pt to mutableListOf(wallId)
        else if (wallId !in hit.second) hit.second += wallId
    }
    p.walls.filter { it.floorId == floorId }.forEach { add(it.a, it.id); add(it.b, it.id) }
    return nodes.map { GraphNode(it.first, it.second.toList()) }
}

// ---------------------------------------------------------------- quantities

data class RoomQuantity(val roomId: String, val name: String, val areaM2: Double, val perimeterM: Double)
data class WallTypeQuantity(
    val typeId: String?, val typeName: String, val wallCount: Int,
    val lengthM: Double, val grossAreaM2: Double, val openingDeductionM2: Double,
    val netAreaM2: Double, val volumeM3: Double
)
data class OpeningQuantity(val kind: String, val count: Int, val totalWidthM: Double)

data class QuantityReport(
    val rooms: List<RoomQuantity>,
    val totalRoomAreaM2: Double,
    val wallsByType: List<WallTypeQuantity>,
    val openings: List<OpeningQuantity>,
    val componentsByType: List<Pair<String, Int>>,
    val rules: List<String>
)

val QUANTITY_RULES: List<String> = listOf(
    "Room area: polygon area to wall centre-lines (finish-face rule not applied).",
    "Wall length: centreline length; joins counted once at graph nodes.",
    "Wall area: length × wall height, minus hosted opening area (width × height).",
    "Wall volume: net area × type thickness (sum of composite layers).",
    "Openings: counted per kind; widths summed as scheduled.",
    "Components: instances counted by type."
)

/** Live quantity takeoff from the semantic model, rules stated in [QUANTITY_RULES]. */
fun quantities(p: Project, floorId: String? = null): QuantityReport {
    val rooms = p.rooms.filter { floorId == null || it.floorId == floorId }
    val roomQ = rooms.map { room ->
        val per = room.polygon.indices.sumOf { i ->
            val a = room.polygon[i]
            val b = room.polygon[(i + 1) % room.polygon.size]
            hypot(b.x - a.x, b.y - a.y)
        }
        RoomQuantity(room.id, room.name, roomArea(room), per)
    }.sortedBy { it.name }
    val walls = p.walls.filter { floorId == null || it.floorId == floorId }
    val wallQ = walls.groupBy { it.typeId }.map { (typeId, group) ->
        val type = p.wallTypes.firstOrNull { it.id == typeId }
        val length = group.sumOf { wallLength(it) }
        val gross = group.sumOf { wallLength(it) * it.heightM }
        val deduction = p.openings.filter { o -> group.any { it.id == o.wallId } }
            .sumOf { it.widthM * it.heightM }
        val net = maxOf(0.0, gross - deduction)
        val thickness = type?.thicknessM ?: group.firstOrNull()?.thicknessM ?: 0.0
        WallTypeQuantity(
            typeId = typeId,
            typeName = type?.name ?: "Untyped wall",
            wallCount = group.size,
            lengthM = length,
            grossAreaM2 = gross,
            openingDeductionM2 = deduction,
            netAreaM2 = net,
            volumeM3 = net * thickness
        )
    }.sortedByDescending { it.lengthM }
    val floorWallIds = walls.map { it.id }.toSet()
    val openingQ = OpeningType.values().map { kind ->
        val list = p.openings.filter { it.type == kind && it.wallId in floorWallIds }
        OpeningQuantity(
            if (kind == OpeningType.DOOR) "Doors" else "Windows",
            list.size, list.sumOf { it.widthM }
        )
    }
    val compQ = p.components
        .filter { floorId == null || it.floorId == floorId }
        .groupBy { it.typeId }
        .map { (typeId, list) ->
            (p.componentTypes.firstOrNull { it.id == typeId }?.name ?: typeId) to list.size
        }.sortedBy { it.first }
    return QuantityReport(
        rooms = roomQ,
        totalRoomAreaM2 = roomQ.sumOf { it.areaM2 },
        wallsByType = wallQ,
        openings = openingQ,
        componentsByType = compQ,
        rules = QUANTITY_RULES
    )
}

/** CSV schedule with the quantity rules printed at the top. */
fun quantitiesCsv(p: Project): String {
    val q = quantities(p)
    val sb = StringBuilder()
    sb.appendLine("# Vibechitect quantities — ${p.name}")
    q.rules.forEach { sb.appendLine("# Rule: $it") }
    sb.appendLine("section,item,count,length_m,area_m2,net_area_m2,volume_m3")
    q.rooms.forEach {
        sb.appendLine("room,${csv(it.name)},1,${num2(it.perimeterM)},${num2(it.areaM2)},,")
    }
    sb.appendLine("room,TOTAL,, ,${num2(q.totalRoomAreaM2)},,")
    q.wallsByType.forEach {
        sb.appendLine(
            "wall,${csv(it.typeName)},${it.wallCount},${num2(it.lengthM)}," +
                "${num2(it.grossAreaM2)},${num2(it.netAreaM2)},${num2(it.volumeM3)}"
        )
    }
    q.openings.forEach {
        sb.appendLine("opening,${it.kind},${it.count},${num2(it.totalWidthM)},,,")
    }
    q.componentsByType.forEach {
        sb.appendLine("component,${csv(it.first)},${it.second},,,,")
    }
    return sb.toString()
}

private fun csv(s: String): String =
    if (s.contains(',') || s.contains('"')) "\"" + s.replace("\"", "\"\"") + "\"" else s

private fun num2(v: Double): String = String.format(java.util.Locale.US, "%.2f", v)
