package com.ohadapps.vibechitect.ai

import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.RoofType
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.addFloor
import com.ohadapps.vibechitect.core.addOpening
import com.ohadapps.vibechitect.core.addRoof
import com.ohadapps.vibechitect.core.addRoomRect
import com.ohadapps.vibechitect.core.addStair
import com.ohadapps.vibechitect.core.addWall
import com.ohadapps.vibechitect.core.bevelCorner
import com.ohadapps.vibechitect.core.deleteWall
import com.ohadapps.vibechitect.core.mergeRooms
import com.ohadapps.vibechitect.core.moveRoom
import com.ohadapps.vibechitect.core.moveWall
import com.ohadapps.vibechitect.core.validateProject
import com.ohadapps.vibechitect.core.wallLength
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One structured AI edit. [args] holds numeric parameters (metres, indices,
 * 0/1 flags), [text] holds string parameters (room name, wall id).
 * See [buildSystemPrompt] for the schema the model is told to emit and
 * [applyAiActions] for how actions are executed.
 */
data class AiAction(
    val action: String,
    val args: Map<String, Double> = emptyMap(),
    val text: Map<String, String> = emptyMap()
)

/** Actions the AI is allowed to request. Anything else is rejected. */
val SUPPORTED_ACTIONS: Set<String> = setOf(
    "create_room", "add_wall", "add_door", "add_window", "move_wall",
    "bevel", "add_floor", "add_roof", "add_stairs", "delete_wall",
    "merge_rooms", "move_room"
)

private val ALLOWED_ARGS: Map<String, Set<String>> = mapOf(
    "create_room" to setOf("x", "y", "w", "h"),
    "add_wall" to setOf("x1", "y1", "x2", "y2"),
    "add_door" to setOf("wall_index", "offset", "width"),
    "add_window" to setOf("wall_index", "offset", "width"),
    "move_wall" to setOf("wall_index", "dx", "dy"),
    "bevel" to setOf("x", "y", "size"),
    "add_floor" to setOf("copy"),
    "add_roof" to setOf("pitched"),
    "add_stairs" to setOf("x", "y"),
    "delete_wall" to setOf("wall_index"),
    "merge_rooms" to emptySet(),
    "move_room" to setOf("dx", "dy")
)

private val ALLOWED_TEXT: Map<String, Set<String>> = mapOf(
    "create_room" to setOf("name"),
    "add_door" to setOf("wall_id", "room", "direction"),
    "add_window" to setOf("wall_id", "room", "direction"),
    "move_wall" to setOf("wall_id", "room", "direction"),
    "delete_wall" to setOf("wall_id", "room", "direction"),
    "merge_rooms" to setOf("rooms"),
    "move_room" to setOf("room")
)

private const val MAX_ACTIONS = 50
private const val MAX_COORD = 200.0

/**
 * Parses raw model output into validated [AiAction]s.
 *
 * Accepts `{"actions":[...]}`, a bare JSON array, and either form wrapped in
 * a Markdown code fence (```json ... ```), with optional prose around it.
 * Unknown actions/keys, missing required args, non-finite numbers and
 * out-of-range values are rejected with a human-readable reason; nothing is
 * silently repaired.
 */
fun parseAiJson(raw: String): Result<List<AiAction>> {
    val json = extractJson(raw)
        ?: return failure("No JSON found in AI response")
    return try {
        val array: JSONArray = when {
            json.startsWith("[") -> JSONArray(json)
            else -> {
                val obj = JSONObject(json)
                obj.optJSONArray("actions")
                    ?: obj.optJSONArray("tool_calls")
                    ?: return failure("AI response has no \"actions\" array")
            }
        }
        if (array.length() == 0) return failure("AI response contains no actions")
        if (array.length() > MAX_ACTIONS) {
            return failure("Too many actions (${array.length()} > $MAX_ACTIONS)")
        }
        val actions = ArrayList<AiAction>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i)
                ?: return failure("Action #${i + 1} is not a JSON object")
            actions += parseAction(item, i) ?: return lastParseFailure
        }
        Result.success(actions)
    } catch (e: Exception) {
        failure("Invalid AI JSON: ${e.message}")
    }
}

// parseAction reports through this holder so parseAiJson can stay linear.
private var lastParseFailure: Result<List<AiAction>> =
    Result.failure(IllegalArgumentException("parse error"))

private fun parseAction(item: JSONObject, index: Int): AiAction? {
    fun fail(msg: String): AiAction? {
        lastParseFailure = failure("Action #${index + 1}: $msg")
        return null
    }
    val name = item.optString("action", item.optString("tool", "")).trim()
    if (name.isEmpty()) return fail("missing \"action\"")
    if (name !in SUPPORTED_ACTIONS) return fail("unknown action \"$name\"")

    val args = LinkedHashMap<String, Double>()
    val argsObj = item.optJSONObject("args")
    if (argsObj != null) {
        val keys = argsObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key !in (ALLOWED_ARGS[name] ?: emptySet())) {
                return fail("unknown arg \"$key\" for $name")
            }
            val v = argsObj.opt(key)
            val num = when (v) {
                is Number -> v.toDouble()
                is String -> v.trim().toDoubleOrNull()
                    ?: return fail("arg \"$key\" is not a number")
                else -> return fail("arg \"$key\" is not a number")
            }
            args[key] = num
        }
    }
    val text = LinkedHashMap<String, String>()
    val textObj = item.optJSONObject("text")
    if (textObj != null) {
        val keys = textObj.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (key !in (ALLOWED_TEXT[name] ?: emptySet())) {
                return fail("unknown text field \"$key\" for $name")
            }
            val v = textObj.opt(key)
            if (v !is String) return fail("text field \"$key\" is not a string")
            text[key] = v
        }
    }
    // Convenience: a top-level "name"/"wall_id" string is treated as text.
    for (key in listOf("name", "wall_id", "room", "direction", "rooms")) {
        val v = item.opt(key)
        if (v is String && key in (ALLOWED_TEXT[name] ?: emptySet()) && key !in text) {
            text[key] = v
        }
    }
    val action = AiAction(name, args, text)
    validateAction(action)?.let { return fail(it) }
    return action
}

/** Returns an error message if [a] is not executable, null if it is valid. */
internal fun validateAction(a: AiAction): String? {
    if (a.action !in SUPPORTED_ACTIONS) return "unknown action \"${a.action}\""
    for ((k, v) in a.args) {
        if (!v.isFinite()) return "arg \"$k\" is not finite"
        if (k !in (ALLOWED_ARGS[a.action] ?: emptySet())) {
            return "unknown arg \"$k\" for ${a.action}"
        }
    }
    for ((k, v) in a.text) {
        if (k !in (ALLOWED_TEXT[a.action] ?: emptySet())) {
            return "unknown text field \"$k\" for ${a.action}"
        }
        if (v.length > 80) return "text field \"$k\" is too long"
        if (v.any { it.code < 0x20 }) return "text field \"$k\" has control characters"
    }
    fun coord(key: String): String? {
        val v = a.args[key] ?: return null
        return if (abs(v) > MAX_COORD) "arg \"$key\"=$v is out of range" else null
    }
    fun size(key: String, min: Double, max: Double): String? {
        val v = a.args[key] ?: return null
        return if (v < min || v > max) "arg \"$key\"=$v is out of range [$min, $max]" else null
    }
    fun wallRef(): String? {
        val idx = a.args["wall_index"]
        val id = a.text["wall_id"]
        if (idx == null && id.isNullOrBlank() &&
            (a.text["room"].isNullOrBlank() || a.text["direction"].isNullOrBlank())) {
            return "${a.action} needs wall_index, wall_id, or room+direction"
        }
        if (idx != null && (idx < 0 || idx > 9999 || idx != idx.roundToInt().toDouble())) {
            return "wall_index must be a non-negative integer"
        }
        return null
    }
    return when (a.action) {
        "create_room" -> {
            if (a.args["w"] == null || a.args["h"] == null) "create_room needs w and h"
            else coord("x") ?: coord("y") ?: size("w", 0.3, 60.0) ?: size("h", 0.3, 60.0)
        }
        "add_wall" -> {
            val missing = listOf("x1", "y1", "x2", "y2").firstOrNull { a.args[it] == null }
            if (missing != null) "add_wall needs $missing"
            else coord("x1") ?: coord("y1") ?: coord("x2") ?: coord("y2")
        }
        "add_door", "add_window" ->
            wallRef() ?: size("width", 0.2, 10.0) ?: size("offset", 0.0, MAX_COORD)
        "move_wall" -> {
            if (a.args["dx"] == null && a.args["dy"] == null) "move_wall needs dx and/or dy"
            else wallRef() ?: size("dx", -60.0, 60.0) ?: size("dy", -60.0, 60.0)
        }
        "bevel" -> {
            if (a.args["x"] == null || a.args["y"] == null) "bevel needs x and y"
            else coord("x") ?: coord("y") ?: size("size", 0.05, 10.0)
        }
        "add_floor" -> flagError(a, "copy")
        "add_roof" -> flagError(a, "pitched")
        "add_stairs" -> coord("x") ?: coord("y")
        "delete_wall" -> wallRef()
        "merge_rooms" ->
            if (a.text["rooms"].isNullOrBlank()) "merge_rooms needs text.rooms (comma-separated room ids/names)" else null
        "move_room" ->
            if (a.text["room"].isNullOrBlank()) "move_room needs text.room"
            else if (a.args["dx"] == null && a.args["dy"] == null) "move_room needs dx and/or dy"
            else size("dx", -60.0, 60.0) ?: size("dy", -60.0, 60.0)
        else -> "unknown action \"${a.action}\""
    }
}

private fun flagError(a: AiAction, key: String): String? {
    val v = a.args[key] ?: return null
    return if (v == 0.0 || v == 1.0) null else "arg \"$key\" must be 0 or 1"
}

/** Strips code fences / surrounding prose, returning the JSON substring. */
private fun extractJson(raw: String): String? {
    var s = raw.trim()
    if (s.isEmpty()) return null
    val fence = Regex("```(?:json)?\\s*(.*?)```", RegexOption.DOT_MATCHES_ALL)
    fence.find(s)?.let { s = it.groupValues[1].trim() }
    val startObj = s.indexOf('{')
    val startArr = s.indexOf('[')
    val start = when {
        startObj < 0 -> startArr
        startArr < 0 -> startObj
        else -> minOf(startObj, startArr)
    }
    if (start < 0) return null
    val end = maxOf(s.lastIndexOf('}'), s.lastIndexOf(']'))
    if (end <= start) return null
    return s.substring(start, end + 1)
}

private fun failure(msg: String): Result<List<AiAction>> =
    Result.failure(IllegalArgumentException(msg))

/**
 * Applies [actions] to [p] as one transaction: the batch is simulated on a
 * copy through the core geometry operations and validated at the end.
 * If any action fails, the result is a failure and [p] is untouched
 * (the model is immutable, so the original can never be half-edited).
 *
 * `wall_index` refers to the active floor's walls, in list order, resolved
 * at the moment the action runs (so earlier actions in the batch count).
 * `wall_id` (in text) takes precedence when both are given.
 */
fun applyAiActions(p: Project, actions: List<AiAction>): Result<Project> {
    if (actions.isEmpty()) {
        return Result.failure(IllegalArgumentException("No actions to apply"))
    }
    var current = p
    for ((i, a) in actions.withIndex()) {
        validateAction(a)?.let {
            return Result.failure(
                IllegalArgumentException("Action #${i + 1} (${a.action}): $it")
            )
        }
        current = try {
            applyOne(current, a)
        } catch (e: Exception) {
            return Result.failure(
                IllegalArgumentException(
                    "Action #${i + 1} (${a.action}) failed: ${e.message}"
                )
            )
        }
    }
    val problems = validateProject(current)
    if (problems.isNotEmpty()) {
        return Result.failure(
            IllegalArgumentException("Result is invalid: ${problems.joinToString("; ")}")
        )
    }
    return Result.success(current)
}

private fun applyOne(p: Project, a: AiAction): Project {
    val args = a.args
    return when (a.action) {
        "create_room" -> addRoomRect(
            p, p.activeFloorId,
            args["x"] ?: 0.0, args["y"] ?: 0.0,
            args.getValue("w"), args.getValue("h"),
            a.text["name"]?.takeIf { it.isNotBlank() }
        )
        "add_wall" -> addWall(
            p, p.activeFloorId,
            Vec2(args.getValue("x1"), args.getValue("y1")),
            Vec2(args.getValue("x2"), args.getValue("y2"))
        )
        "add_door", "add_window" -> {
            val wall = resolveWall(p, a)
            val isDoor = a.action == "add_door"
            val width = args["width"] ?: if (isDoor) 0.9 else 1.2
            val len = wallLength(wall)
            if (width > len) {
                throw IllegalArgumentException(
                    "Opening ${fmt(width)} m does not fit wall of ${fmt(len)} m"
                )
            }
            // No offset given = centred on the wall.
            val offset = args["offset"] ?: (len - width) / 2.0
            addOpening(
                p, wall.id,
                if (isDoor) OpeningType.DOOR else OpeningType.WINDOW,
                offset, width
            )
        }
        "move_wall" -> moveWall(
            p, resolveWall(p, a).id, args["dx"] ?: 0.0, args["dy"] ?: 0.0
        )
        "bevel" -> bevelCorner(
            p, p.activeFloorId,
            Vec2(args.getValue("x"), args.getValue("y")), args["size"] ?: 0.5
        )
        "add_floor" -> addFloor(p, (args["copy"] ?: 1.0) == 1.0)
        "add_roof" -> addRoof(
            p,
            // A roof belongs on the top floor, even if another floor is active.
            p.floors.maxByOrNull { it.level }?.id ?: p.activeFloorId,
            if ((args["pitched"] ?: 0.0) == 1.0) RoofType.PITCHED else RoofType.FLAT
        )
        "add_stairs" -> addStair(
            p, p.activeFloorId, Vec2(args["x"] ?: 0.0, args["y"] ?: 0.0)
        )
        "delete_wall" -> deleteWall(p, resolveWall(p, a).id)
        "merge_rooms" -> {
            val refs = a.text.getValue("rooms").split(",").map { it.trim() }.filter { it.isNotEmpty() }
            require(refs.size >= 2) { "merge_rooms needs at least two rooms" }
            mergeRooms(p, refs.map { resolveRoom(p, it).id })
        }
        "move_room" -> moveRoom(
            p, resolveRoom(p, a.text.getValue("room")).id,
            args["dx"] ?: 0.0, args["dy"] ?: 0.0)
        else -> throw IllegalArgumentException("unknown action \"${a.action}\"")
    }
}

/** Resolves wall_id / wall_index against the active floor's walls. */
private fun resolveWall(p: Project, a: AiAction) =
    if (!a.text["room"].isNullOrBlank() && !a.text["direction"].isNullOrBlank()) {
        resolveCompassWall(p, a.text.getValue("room"), a.text.getValue("direction"))
    } else a.text["wall_id"]?.takeIf { it.isNotBlank() }?.let { id ->
        p.walls.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("No wall with id \"$id\"")
    } ?: run {
        val idx = a.args["wall_index"]?.roundToInt()
            ?: throw IllegalArgumentException("${a.action} needs wall_index or wall_id")
        val floorWalls = p.walls.filter { it.floorId == p.activeFloorId }
        floorWalls.getOrNull(idx)
            ?: throw IllegalArgumentException(
                "wall_index $idx out of range (active floor has ${floorWalls.size} walls)"
            )
    }

/** Human-readable preview lines, one per action. */
fun describeActions(actions: List<AiAction>): String =
    actions.joinToString("\n") { a ->
        val g = a.args
        when (a.action) {
            "create_room" -> {
                val name = a.text["name"]?.takeIf { it.isNotBlank() } ?: "Room"
                "Create room \"$name\" ${fmt(g["w"] ?: 0.0)}×${fmt(g["h"] ?: 0.0)} m " +
                    "at (${fmt(g["x"] ?: 0.0)}, ${fmt(g["y"] ?: 0.0)})"
            }
            "add_wall" ->
                "Add wall from (${fmt(g["x1"] ?: 0.0)}, ${fmt(g["y1"] ?: 0.0)}) " +
                    "to (${fmt(g["x2"] ?: 0.0)}, ${fmt(g["y2"] ?: 0.0)})"
            "add_door", "add_window" -> {
                val kind = if (a.action == "add_door") "door" else "window"
                val width = g["width"] ?: if (a.action == "add_door") 0.9 else 1.2
                val where = g["offset"]?.let { "at offset ${fmt(it)} m" } ?: "centred"
                "Add $kind ${fmt(width)} m wide, $where, on ${wallRefText(a)}"
            }
            "move_wall" ->
                "Move ${wallRefText(a)} by (${fmt(g["dx"] ?: 0.0)}, ${fmt(g["dy"] ?: 0.0)}) m"
            "bevel" ->
                "Bevel corner at (${fmt(g["x"] ?: 0.0)}, ${fmt(g["y"] ?: 0.0)}) " +
                    "by ${fmt(g["size"] ?: 0.5)} m"
            "add_floor" ->
                if ((g["copy"] ?: 1.0) == 1.0) "Add floor above (copy walls)"
                else "Add empty floor above"
            "add_roof" ->
                if ((g["pitched"] ?: 0.0) == 1.0) "Add pitched roof" else "Add flat roof"
            "add_stairs" ->
                "Add stairs at (${fmt(g["x"] ?: 0.0)}, ${fmt(g["y"] ?: 0.0)})"
            "delete_wall" -> "Delete ${wallRefText(a)}"
            "merge_rooms" -> "Merge rooms ${a.text["rooms"] ?: "?"} into one outline"
            "move_room" -> "Move room \"${a.text["room"] ?: "?"}\" by (${fmt(g["dx"] ?: 0.0)}, ${fmt(g["dy"] ?: 0.0)}) m"
            else -> "Unknown action \"${a.action}\""
        }
    }

private fun wallRefText(a: AiAction): String =
    if (!a.text["room"].isNullOrBlank() && !a.text["direction"].isNullOrBlank())
        "the ${a.text["direction"]} wall of \"${a.text["room"]}\""
    else a.text["wall_id"]?.takeIf { it.isNotBlank() }?.let { "wall \"$it\"" }
        ?: "wall #${a.args["wall_index"]?.roundToInt() ?: "?"}"

internal fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)
