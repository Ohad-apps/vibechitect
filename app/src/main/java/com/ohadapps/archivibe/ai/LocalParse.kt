package com.ohadapps.vibechitect.ai

import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.wallLength

/**
 * Deterministic offline command parser (Hebrew + English) for the common
 * commands, so basic edits work without an API key. Returns null when the
 * command is not understood — the caller may then offer the AI route.
 * Never guesses geometry it cannot derive from the command + model.
 *
 * Supported, e.g.:
 *  - "create a square 4x5 meters" / "צור חדר 3 על 4" / "חדר 4x4"
 *  - "cut 1m in the middle for door" / "הוסף דלת" / "add window 1.2"
 *  - "add floor" / "הוסף קומה", "pitched roof" / "גג משופע",
 *    "stairs" / "מדרגות" (these three may combine in one sentence)
 */
fun localParseCommand(command: String, p: Project): List<AiAction>? {
    val s = command.trim().lowercase()
    if (s.isEmpty()) return null
    val hebrew = s.any { it in '֐'..'׿' }

    // Merge: "merge room 1 and room 2" / "מזג את החדרים"
    if (containsAny(s, "merge", "מזג", "אחד את", "pathfinder", "union")) {
        val nums = Regex("\\d+").findAll(s).map { it.value }.toList()
        val rooms = if (nums.size >= 2) nums.map { "Room $it" }
            else p.rooms.filter { it.floorId == p.activeFloorId }.map { it.name }
        if (rooms.size >= 2) {
            return listOf(AiAction("merge_rooms", text = mapOf("rooms" to rooms.joinToString(","))))
        }
        return null
    }
    val wantsDoor = containsAny(s, "door", "דלת")
    val wantsWindow = containsAny(s, "window", "חלון")
    val wantsRoom = containsAny(
        s, "room", "square", "rectangle", "חדר", "ריבוע", "מלבן"
    )

    // Openings first: "cut 1m in the middle for door" mentions no room,
    // but "add a door to the room" must not become create_room.
    if (wantsDoor || wantsWindow) {
        return openingAction(s, p, door = wantsDoor)?.let { listOf(it) }
    }
    if (wantsRoom) {
        return listOf(roomAction(s, p, hebrew))
    }

    // Building-level ops may combine: "הוסף קומה עם גג משופע ומדרגות".
    val ops = mutableListOf<AiAction>()
    if (containsAny(s, "floor", "storey", "story", "קומה")) {
        ops += AiAction("add_floor", mapOf("copy" to 1.0))
    }
    if (containsAny(s, "roof", "גג")) {
        val flat = containsAny(s, "flat", "שטוח")
        ops += AiAction("add_roof", mapOf("pitched" to if (flat) 0.0 else 1.0))
    }
    if (containsAny(s, "stair", "מדרגות", "גרם")) {
        val (x, y) = stairOrigin(p)
        ops += AiAction("add_stairs", mapOf("x" to x, "y" to y))
    }
    return ops.ifEmpty { null }
}

private fun containsAny(s: String, vararg needles: String): Boolean =
    needles.any { s.contains(it) }

private val NUMBER = Regex("""-?\d+(?:[.,]\d+)?""")

private fun numbers(s: String): List<Double> =
    NUMBER.findAll(s).mapNotNull { it.value.replace(',', '.').toDoubleOrNull() }
        .filter { it.isFinite() }.toList()

/** "4x5" / "4×5" / "4 על 5" / "4 by 5" / single number = square. */
private fun roomAction(s: String, p: Project, hebrew: Boolean): AiAction {
    val dims = Regex(
        """(\d+(?:[.,]\d+)?)\s*(?:x|×|\*|על|by)\s*(\d+(?:[.,]\d+)?)"""
    ).find(s)
    var w = 4.0
    var h = 4.0
    if (dims != null) {
        w = dims.groupValues[1].replace(',', '.').toDouble()
        h = dims.groupValues[2].replace(',', '.').toDouble()
    } else {
        numbers(s).firstOrNull { it in 0.3..60.0 }?.let { w = it; h = it }
    }
    w = w.coerceIn(0.3, 60.0)
    h = h.coerceIn(0.3, 60.0)

    // Place attached to the right of the existing plan, else at origin.
    val floorWalls = p.walls.filter { it.floorId == p.activeFloorId }
    val x: Double
    val y: Double
    if (floorWalls.isEmpty()) {
        x = 0.0; y = 0.0
    } else {
        x = floorWalls.maxOf { maxOf(it.a.x, it.b.x) }
        y = floorWalls.minOf { minOf(it.a.y, it.b.y) }
    }
    val n = p.rooms.count { it.floorId == p.activeFloorId } + 1
    val name = if (hebrew) "חדר $n" else "Room $n"
    return AiAction(
        "create_room",
        mapOf("x" to x, "y" to y, "w" to w, "h" to h),
        mapOf("name" to name)
    )
}

/**
 * Door/window on the longest wall of the active floor (most likely to fit),
 * centred unless an explicit offset is stated. Width comes from the first
 * plausible number in the command ("cut 1m ... for door" -> 1.0).
 */
private fun openingAction(s: String, p: Project, door: Boolean): AiAction? {
    // Compass reference: "window on the north wall of room 1" / "חלון בקיר הצפוני של חדר 1"
    val direction = listOf(
        "north" to "north", "south" to "south", "east" to "east", "west" to "west",
        "צפוני" to "north", "צפונית" to "north", "צפון" to "north",
        "דרומי" to "south", "דרומית" to "south", "דרום" to "south",
        "מזרחי" to "east", "מזרחית" to "east", "מזרח" to "east",
        "מערבי" to "west", "מערבית" to "west", "מערב" to "west",
        "עליון" to "north", "עליונה" to "north", "תחתון" to "south", "תחתונה" to "south"
    ).firstOrNull { s.contains(it.first) }?.second
    if (direction != null) {
        val roomNum = Regex("(?:room|חדר)\\s*(\\d+)").find(s)?.groupValues?.get(1)
        val roomRef = if (roomNum != null) "Room $roomNum"
            else p.rooms.firstOrNull { it.floorId == p.activeFloorId }?.name
        if (roomRef != null) {
            val width = numbers(s).firstOrNull { it in 0.2..10.0 } ?: if (door) 0.9 else 1.2
            return AiAction(
                if (door) "add_door" else "add_window",
                mapOf("width" to width),
                mapOf("room" to roomRef, "direction" to direction))
        }
    }
    val floorWalls = p.walls.filter { it.floorId == p.activeFloorId }
    if (floorWalls.isEmpty()) return null
    val idx = floorWalls.indices.maxByOrNull { wallLength(floorWalls[it]) } ?: return null
    val wallLen = wallLength(floorWalls[idx])

    val stated = numbers(s).firstOrNull { it in 0.2..10.0 }
    var width = stated ?: if (door) 0.9 else 1.2
    if (width > wallLen) width = wallLen // applyAiActions would reject; shrink to fit
    if (width < 0.2) return null

    val args = mutableMapOf(
        "wall_index" to idx.toDouble(),
        "width" to width
    )
    // "offset 1.5" / "במרחק 1.5" pins the position; otherwise centred
    // (offset omitted = centred, see applyAiActions).
    val offsetMatch = Regex("""(?:offset|במרחק|מרחק)\s*(-?\d+(?:[.,]\d+)?)""").find(s)
    if (offsetMatch != null) {
        val off = offsetMatch.groupValues[1].replace(',', '.').toDouble()
        if (off >= 0.0 && off + width <= wallLen) args["offset"] = off
    }
    return AiAction(if (door) "add_door" else "add_window", args)
}

/** Stairs start just inside the plan's min corner, else at the origin. */
private fun stairOrigin(p: Project): Pair<Double, Double> {
    val floorWalls = p.walls.filter { it.floorId == p.activeFloorId }
    if (floorWalls.isEmpty()) return 0.0 to 0.0
    val minX = floorWalls.minOf { minOf(it.a.x, it.b.x) }
    val minY = floorWalls.minOf { minOf(it.a.y, it.b.y) }
    return (minX + 0.5) to (minY + 0.5)
}
