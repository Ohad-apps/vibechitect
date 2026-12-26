package com.ohadapps.vibechitect.ai

import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.Room
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.Wall
import com.ohadapps.vibechitect.core.polygonCentroid
import com.ohadapps.vibechitect.core.quantities
import com.ohadapps.vibechitect.core.wallTypeOf
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.wallLength
import kotlin.math.abs

/**
 * The agent's world model. An internal action log records everything the
 * user and the agent did (never shown in full in the UI); before every AI
 * call the app sends an efficient, current state summary built from the
 * model itself plus the recent log, so the agent always knows where the
 * north wall of Room 1 is.
 */

enum class Actor { USER, AGENT, SYSTEM }

data class LogEntry(val at: Long, val actor: Actor, val description: String)

class ActionLog(private val cap: Int = 200) {
    private val entries = ArrayDeque<LogEntry>()
    fun record(actor: Actor, description: String) {
        entries.addLast(LogEntry(System.currentTimeMillis(), actor, description.take(200)))
        while (entries.size > cap) entries.removeFirst()
    }
    fun recent(n: Int = 12): List<LogEntry> = entries.takeLast(n)
    fun size(): Int = entries.size
}

enum class Compass { NORTH, SOUTH, EAST, WEST }

fun compassFromWord(word: String): Compass? = when (word.lowercase().trim()) {
    "north", "n", "צפון", "צפוני", "צפונית", "עליון", "עליונה", "למעלה" -> Compass.NORTH
    "south", "s", "דרום", "דרומי", "דרומית", "תחתון", "תחתונה", "למטה" -> Compass.SOUTH
    "east", "e", "מזרח", "מזרחי", "מזרחית", "ימין", "ימני" -> Compass.EAST
    "west", "w", "מערב", "מערבי", "מערבית", "שמאל", "שמאלי" -> Compass.WEST
    else -> null
}

/** Compass side of [wall] relative to [room]'s centre. */
fun wallCompass(room: Room, wall: Wall): Compass {
    val c = polygonCentroid(room.polygon)
    val mid = Vec2((wall.a.x + wall.b.x) / 2, (wall.a.y + wall.b.y) / 2)
    val dx = mid.x - c.x; val dy = mid.y - c.y
    return if (abs(dy) >= abs(dx)) {
        if (dy >= 0) Compass.NORTH else Compass.SOUTH
    } else {
        if (dx >= 0) Compass.EAST else Compass.WEST
    }
}

private fun wallOnRoomBoundary(wall: Wall, room: Room): Boolean {
    val poly = room.polygon
    return poly.indices.any { i ->
        val a = poly[i]; val b = poly[(i + 1) % poly.size]
        fun dist(pt: Vec2): Double {
            val dx = b.x - a.x; val dy = b.y - a.y
            val lenSq = dx * dx + dy * dy
            if (lenSq < 1e-12) return pt.distanceTo(a)
            val t = (((pt.x - a.x) * dx + (pt.y - a.y) * dy) / lenSq).coerceIn(0.0, 1.0)
            return pt.distanceTo(Vec2(a.x + t * dx, a.y + t * dy))
        }
        dist(wall.a) < 1e-6 && dist(wall.b) < 1e-6
    }
}

private fun Vec2.distanceTo(o: Vec2) = kotlin.math.hypot(x - o.x, y - o.y)

/** Boundary walls of a room grouped by compass side, longest first. */
fun roomWallsByCompass(p: Project, room: Room): Map<Compass, List<Wall>> =
    p.walls.filter { it.floorId == room.floorId && wallOnRoomBoundary(it, room) }
        .groupBy { wallCompass(room, it) }
        .mapValues { (_, walls) -> walls.sortedByDescending { wallLength(it) } }

/** Finds a room by id, exact name, or "room1"/"חדר 1" style reference. */
fun resolveRoom(p: Project, ref: String): Room {
    val r = ref.trim().lowercase()
    p.rooms.firstOrNull { it.id == ref }?.let { return it }
    p.rooms.firstOrNull { it.name.lowercase() == r }?.let { return it }
    val num = Regex("\\d+").find(r)?.value
    if (num != null) {
        p.rooms.firstOrNull {
            it.name.lowercase().replace(" ", "") in
                setOf("room$num", "חדר$num") || it.id == "room-$num"
        }?.let { return it }
    }
    throw IllegalArgumentException(
        "No room \"$ref\". Rooms are: " +
            p.rooms.joinToString(", ") { "\"${it.name}\" (${it.id})" }.ifBlank { "none" })
}

/**
 * Resolves "the north wall of Room 1" to a concrete wall, or throws with
 * the available sides so the agent/user can correct the reference.
 */
fun resolveCompassWall(p: Project, roomRef: String, directionWord: String): Wall {
    val room = resolveRoom(p, roomRef)
    val compass = compassFromWord(directionWord)
        ?: throw IllegalArgumentException(
            "Unknown direction \"$directionWord\" (use north/south/east/west)")
    val byCompass = roomWallsByCompass(p, room)
    return byCompass[compass]?.firstOrNull()
        ?: throw IllegalArgumentException(
            "\"${room.name}\" has no ${compass.name.lowercase()} wall. " +
                "Available sides: " +
                byCompass.keys.joinToString(", ") { it.name.lowercase() }.ifBlank { "none" })
}

/**
 * Compact, current world summary for the agent: floors, rooms with stable
 * ids, boundary walls by compass with ids/lengths/openings, other walls,
 * and the recent action log. [focusRegion] (Vibe Sketch sketch) adds the
 * marked area and the elements inside it.
 */
fun describeWorld(
    p: Project,
    log: ActionLog? = null,
    focusRegion: List<Vec2>? = null
): String {
    val sb = StringBuilder()
    sb.appendLine("WORLD STATE (current, trust this over memory):")
    sb.appendLine(
        "Project \"${clean(p.name)}\", autoMerge=${p.autoMerge}, " +
            "activeFloor=${p.activeFloorId}, northDeg=${p.northDeg.toInt()}, " +
            "sheetScale=1:${p.sheetScale}")
    if (p.gridAxes.isNotEmpty()) {
        sb.appendLine(
            "Grids: " + p.gridAxes.joinToString(", ") { g ->
                "${g.label}=${if (g.vertical) "x" else "y"}${fmt(g.positionM)}"
            })
    }
    if (p.wallTypes.isNotEmpty()) {
        sb.appendLine(
            "Wall types: " + p.wallTypes.joinToString(", ") { t ->
                "${t.name} (${fmt(t.thicknessM)}m, ${clean(t.materialSummary)})"
            })
    }
    for (floor in p.floors.sortedBy { it.level }) {
        val active = if (floor.id == p.activeFloorId) " ACTIVE" else ""
        sb.appendLine(
            "Floor ${floor.level} \"${clean(floor.name)}\" id=${floor.id}$active " +
                "elevation=${fmt(floor.elevationM)} height=${fmt(floor.heightM)}")
        val rooms = p.rooms.filter { it.floorId == floor.id }
        if (rooms.isEmpty()) sb.appendLine("  rooms: none")
        for (room in rooms) {
            val xs = room.polygon.map { it.x }; val ys = room.polygon.map { it.y }
            val bounds = if (xs.isEmpty()) "" else
                " x ${fmt(xs.min())}..${fmt(xs.max())} y ${fmt(ys.min())}..${fmt(ys.max())}" +
                    " (${fmt(xs.max() - xs.min())}x${fmt(ys.max() - ys.min())} m)"
            sb.appendLine(
                "  room \"${clean(room.name)}\" id=${room.id} area=${fmt(roomArea(room))} m2$bounds")
            val byCompass = roomWallsByCompass(p, room)
            for (compass in Compass.values()) {
                val walls = byCompass[compass].orEmpty()
                if (walls.isEmpty()) continue
                val desc = walls.joinToString("; ") { w ->
                    val openings = p.openings.filter { it.wallId == w.id }
                    val oText = if (openings.isEmpty()) "" else openings.joinToString(
                        prefix = " [", postfix = "]", separator = ", ") { o ->
                        "${if (o.type == OpeningType.DOOR) "door" else "window"} " +
                            "${fmt(o.widthM)}m@${fmt(o.offsetM)}"
                    }
                    "wall id=${w.id} (${fmt(w.a.x)},${fmt(w.a.y)})->" +
                        "(${fmt(w.b.x)},${fmt(w.b.y)}) len=${fmt(wallLength(w))} " +
                        "type=${p.wallTypeOf(w)?.name ?: "untyped"}$oText"
                }
                sb.appendLine("    ${compass.name.lowercase()}: $desc")
            }
        }
        val roomWallIds = rooms.flatMap { room ->
            roomWallsByCompass(p, room).values.flatten().map { it.id }
        }.toSet()
        val loose = p.walls.filter { it.floorId == floor.id && it.id !in roomWallIds }
        if (loose.isNotEmpty()) {
            sb.appendLine("  loose walls:")
            loose.forEach { w ->
                sb.appendLine(
                    "    wall id=${w.id} (${fmt(w.a.x)},${fmt(w.a.y)})->" +
                        "(${fmt(w.b.x)},${fmt(w.b.y)}) len=${fmt(wallLength(w))}")
            }
        }
        val stairs = p.stairs.count { it.floorId == floor.id }
        if (stairs > 0) sb.appendLine("  stairs: $stairs")
        p.roofs.firstOrNull { it.floorId == floor.id }?.let {
            sb.appendLine("  roof: ${it.type.name.lowercase()}")
        }
    }
    val q = quantities(p)
    sb.appendLine(
        "Quantities: total room area ${fmt(q.totalRoomAreaM2)} m2; " +
            q.wallsByType.joinToString(", ") {
                "${it.typeName} ${fmt(it.lengthM)}m"
            } + "; " + q.openings.joinToString(", ") { "${it.kind} ${it.count}" })
    if (p.components.isNotEmpty()) {
        sb.appendLine(
            "Components: " + p.components.joinToString(", ") { inst ->
                val t = p.componentTypes.firstOrNull { it.id == inst.typeId }
                "${t?.name ?: inst.typeId} id=${inst.id} at " +
                    "(${fmt(inst.at.x)},${fmt(inst.at.y)})"
            })
    }
    if (p.dimensions.isNotEmpty()) {
        sb.appendLine("Associative dimensions: ${p.dimensions.size} (follow wall edits)")
    }
    if (focusRegion != null && focusRegion.size >= 2) {
        val xs = focusRegion.map { it.x }; val ys = focusRegion.map { it.y }
        sb.appendLine(
            "VIBE SKETCH MARKED REGION: user drew around " +
                "x ${fmt(xs.min())}..${fmt(xs.max())}, y ${fmt(ys.min())}..${fmt(ys.max())}. " +
                "Apply the command to this area.")
        val insideRooms = p.rooms.filter { room ->
            room.polygon.any { it.x in xs.min()..xs.max() && it.y in ys.min()..ys.max() }
        }
        val insideWalls = p.walls.filter { w ->
            listOf(w.a, w.b).any { it.x in xs.min()..xs.max() && it.y in ys.min()..ys.max() }
        }
        sb.appendLine(
            "  elements in region: rooms=" +
                insideRooms.joinToString(", ") { "\"${clean(it.name)}\" (${it.id})" }.ifBlank { "none" } +
                "; walls=" + insideWalls.joinToString(", ") { it.id }.ifBlank { "none" })
    }
    val recent = log?.recent(12).orEmpty()
    if (recent.isNotEmpty()) {
        sb.appendLine("RECENT ACTIONS (oldest first):")
        recent.forEach { e ->
            sb.appendLine("  [${e.actor.name.lowercase()}] ${clean(e.description)}")
        }
    }
    return sb.toString().trimEnd()
}

private fun clean(s: String) =
    s.replace("\\", " ").replace("\"", "'").replace("\n", " ").take(120)
