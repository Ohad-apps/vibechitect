package com.ohadapps.vibechitect.ai

import com.ohadapps.vibechitect.core.CameraPreset
import com.ohadapps.vibechitect.core.CameraState
import com.ohadapps.vibechitect.core.Opening
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.SKETCH_GRID_M
import com.ohadapps.vibechitect.core.SketchResult
import com.ohadapps.vibechitect.core.SketchStroke
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.polygonCentroid
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.wallLength
import com.ohadapps.vibechitect.core.wallTypeOf
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tan

/**
 * Structured spatial description of the sketch + local model, as JSON
 * text. This is what Improve sends by default — coordinates, walls,
 * rooms, openings, dimensions and compass directions — so Improve
 * works with ANY chat model the user picked in Settings, with no
 * dependence on the model being able to read images. A sketch image is
 * only an optional extra for verified vision models (see
 * [isVerifiedVisionModel]); if such a model rejects the image, the
 * call is retried text-only and the user is told.
 *
 * Pure and unit-tested. Numbers are rounded to centimetres to keep the
 * payload small and readable.
 */
fun buildSpatialDescription(
    project: Project,
    strokes: List<SketchStroke>,
    summary: SketchResult? = null,
    camera: CameraState? = null,
    cameraPreset: CameraPreset? = null
): String {
    val floorId = project.activeFloorId
    val walls = project.walls.filter { it.floorId == floorId }
    val rooms = project.rooms.filter { it.floorId == floorId }
    val root = JSONObject()
    root.put("units", "metres")
    root.put(
        "coordinate_system_xy", JSONObject()
            .put("type", "2D plan graph, XY, plus z up for heights")
            .put("origin", "[0, 0] is the sketch origin; all positions below " +
                "are absolute XY metres in this same graph")
            .put("x_axis", "+x is east (right on the clean plan), -x is west")
            .put("y_axis", "+y is north (up on the clean plan), -y is south")
            .put("z_axis", "+z is up (wall heights, sills)")
            .put("compass", "north = +y, south = -y, east = +x, west = -x; " +
                "a room's north wall is its boundary wall with the largest y")
            .put("grid_m", SKETCH_GRID_M)
    )
    root.put("sketch_grid_m", SKETCH_GRID_M)
    root.put(
        "local_interpretation", JSONObject()
            .put("room_count", rooms.size)
            .put("wall_count", walls.size)
            .put("total_room_area_m2", round2(rooms.sumOf { roomArea(it) }))
            .put(
                "notes",
                JSONArray(summary?.notes ?: emptyList<String>())
            )
    )
    if (walls.isNotEmpty()) {
        root.put(
            "overall_dimensions_m", JSONObject()
                .put("width_east_west", round2(
                    walls.maxOf { max(it.a.x, it.b.x) } - walls.minOf { min(it.a.x, it.b.x) }))
                .put("depth_north_south", round2(
                    walls.maxOf { max(it.a.y, it.b.y) } - walls.minOf { min(it.a.y, it.b.y) }))
                .put("bounds", JSONObject()
                    .put("min_x", round2(walls.minOf { min(it.a.x, it.b.x) }))
                    .put("max_x", round2(walls.maxOf { max(it.a.x, it.b.x) }))
                    .put("min_y", round2(walls.minOf { min(it.a.y, it.b.y) }))
                    .put("max_y", round2(walls.maxOf { max(it.a.y, it.b.y) })))
        )
    }

    val roomsJson = JSONArray()
    for (room in rooms) {
        val xs = room.polygon.map { it.x }; val ys = room.polygon.map { it.y }
        val centroid = polygonCentroid(room.polygon)
        val byCompass = roomWallsByCompass(project, room)
        val compassJson = JSONObject()
        for ((compass, compassWalls) in byCompass) {
            compassJson.put(
                compass.name.lowercase(),
                JSONArray(compassWalls.map { walls.indexOf(it) })
            )
        }
        roomsJson.put(
            JSONObject()
                .put("name", room.name)
                .put("id", room.id)
                .put("area_m2", round2(roomArea(room)))
                .put("size_m", JSONObject()
                    .put("width_east_west", round2(xs.max() - xs.min()))
                    .put("depth_north_south", round2(ys.max() - ys.min())))
                .put("centroid", pointJson(centroid))
                .put("polygon", JSONArray(room.polygon.map { pointJson(it) }))
                .put("boundary_wall_indexes_by_compass", compassJson)
        )
    }
    root.put("rooms", roomsJson)

    val wallsJson = JSONArray()
    walls.forEachIndexed { index, wall ->
        val openings = project.openings.filter { it.wallId == wall.id }
        wallsJson.put(
            JSONObject()
                .put("index", index)
                .put("id", wall.id)
                .put("from_xy", pointJson(wall.a))
                .put("to_xy", pointJson(wall.b))
                .put("midpoint_xy", pointJson(
                    Vec2((wall.a.x + wall.b.x) / 2, (wall.a.y + wall.b.y) / 2)
                ))
                .put("length_m", round2(wallLength(wall)))
                .put("runs", compassRun(wall.a, wall.b))
                .put("thickness_m", round2(wall.thicknessM))
                .put("height_m", round2(wall.heightM))
                .put("type", project.wallTypeOf(wall)?.name ?: "untyped")
                .put("openings", JSONArray(openings.map { o ->
                    JSONObject()
                        .put("type", if (o.type == OpeningType.DOOR) "door" else "window")
                        .put("centre_xy", pointJson(openingCentre(wall.a, wall.b, o)))
                        .put("mark", o.mark)
                        .put("offset_from_wall_start_m", round2(o.offsetM))
                        .put("width_m", round2(o.widthM))
                        .put("height_m", round2(o.heightM))
                        .put("sill_m", round2(o.sillM))
                }))
        )
    }
    root.put("walls", wallsJson)

    // The raw sketch itself, simplified: what the hand drew, before the
    // local engine straightened it. Capped so the payload stays small.
    val strokesJson = JSONArray()
    for (stroke in strokes.take(40)) {
        val pts = simplifyForDescription(stroke.points)
        strokesJson.put(JSONArray(pts.map { pointJson(it) }))
    }
    root.put("raw_sketch_strokes_xy", strokesJson)
    if (camera != null) {
        root.put("camera", cameraJson(project, walls, rooms, camera, cameraPreset))
    }
    root.put(
        "how_to_improve",
        "Add doors and windows where a person would expect them, complete " +
            "walls the sketch clearly intends, keep sizes realistic, do not " +
            "delete rooms. Prefer add_door/add_window with room+direction, " +
            "or wall_index from the walls list above. View-relative words " +
            "(left/right of screen, towards me, the wall facing me) resolve " +
            "through the camera section: screen_right_xy and " +
            "visible_facades say what the user currently sees."
    )
    return root.toString(1)
}

private fun pointJson(p: Vec2): JSONArray =
    JSONArray().put(round2(p.x)).put(round2(p.y))

private fun round2(v: Double): Double =
    String.format(Locale.US, "%.2f", v).toDouble()

/** Compass direction a wall runs in, e.g. "east-west" or "north-east". */
internal fun compassRun(a: Vec2, b: Vec2): String {
    val dx = b.x - a.x; val dy = b.y - a.y
    if (abs(dx) < 0.01 && abs(dy) < 0.01) return "point"
    val deg = (Math.toDegrees(atan2(abs(dy), abs(dx))))
    return when {
        deg < 15 -> "east-west"
        deg > 75 -> "north-south"
        dx * dy > 0 -> "south-west to north-east"
        else -> "north-west to south-east"
    }
}

/** Keeps at most ~24 points per stroke, endpoints always included. */
private fun simplifyForDescription(points: List<Vec2>): List<Vec2> {
    if (points.size <= 24) return points
    val step = points.size / 23.0
    val out = (0 until 23).map { points[(it * step).toInt()] } + points.last()
    return out
}

/**
 * Models verified to accept image input on NVIDIA's chat endpoint.
 * Improve only attaches the sketch image for these; every other model
 * the user picks gets the structured text description alone, so the
 * Settings model choice can never break Improve.
 */
val VERIFIED_VISION_MODELS = setOf(
    "nvidia/nemotron-3.5-super-vl-120b-a12b"
)

fun isVerifiedVisionModel(model: String): Boolean =
    model.trim().lowercase() in VERIFIED_VISION_MODELS ||
        model.contains("vision", ignoreCase = true) ||
        model.endsWith("-vl", ignoreCase = true) ||
        model.contains("-vl-", ignoreCase = true)

/**
 * True when an HTTP failure looks like "this model cannot read
 * images" (bad-request class), so retrying text-only is worthwhile.
 * Auth/rate-limit/server failures are not image rejections.
 */
fun isImageRejection(httpCode: Int, body: String): Boolean {
    if (httpCode != 400 && httpCode != 422) return false
    val text = body.lowercase()
    return listOf(
        "image", "vision", "multimodal", "modal", "media",
        "unsupported", "not support", "invalid content", "content type"
    ).any { it in text } || httpCode == 400
}

private fun openingCentre(a: Vec2, b: Vec2, o: Opening): Vec2 {
    val len = a.distanceTo(b)
    if (len < 1e-9) return a
    val t = (o.offsetM + o.widthM / 2) / len
    return Vec2(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t)
}

private fun Vec2.distanceTo(o: Vec2): Double =
    kotlin.math.hypot(x - o.x, y - o.y)

/**
 * The current 3D camera in the same XY graph: where it sits, which way
 * it looks (compass bearing), its elevation angle and orthographic
 * projection, which facades/walls face it, and the left-to-right /
 * near-to-far order of rooms on screen. This is what makes
 * view-relative commands ("the wall on the left", "towards me") work
 * from any angle, not only from the default isometric view.
 */
private fun cameraJson(
    project: Project,
    walls: List<com.ohadapps.vibechitect.core.Wall>,
    rooms: List<com.ohadapps.vibechitect.core.Room>,
    camera: CameraState,
    preset: CameraPreset?
): JSONObject {
    val yawDeg = Math.toDegrees(camera.yawRad)
    val pitchDeg = Math.toDegrees(camera.pitchRad)
    // Looking direction and screen-right as XY unit vectors.
    val viewDir = Vec2(sin(camera.yawRad), cos(camera.yawRad))
    val screenRight = Vec2(cos(camera.yawRad), -sin(camera.yawRad))
    val cx = if (walls.isEmpty()) 0.0
        else walls.flatMap { listOf(it.a.x, it.b.x) }.average()
    val cy = if (walls.isEmpty()) 0.0
        else walls.flatMap { listOf(it.a.y, it.b.y) }.average()
    val span = if (walls.isEmpty()) 4.0 else max(
        walls.maxOf { max(it.a.x, it.b.x) } - walls.minOf { min(it.a.x, it.b.x) },
        walls.maxOf { max(it.a.y, it.b.y) } - walls.minOf { min(it.a.y, it.b.y) }
    ).coerceAtLeast(4.0)
    // Nominal eye position for the orthographic camera: opposite the
    // looking direction from the building centre, height from pitch.
    val distanceM = span * 2.2 / camera.zoom.coerceAtLeast(0.1)
    val eyeXY = Vec2(cx - viewDir.x * distanceM, cy - viewDir.y * distanceM)
    val eyeHeightM = (tan(camera.pitchRad) * distanceM).coerceIn(0.0, 200.0)
    val bearingDeg = ((yawDeg % 360.0) + 360.0) % 360.0
    val lookingCompass = when {
        bearingDeg < 22.5 || bearingDeg >= 337.5 -> "north"
        bearingDeg < 67.5 -> "north-east"
        bearingDeg < 112.5 -> "east"
        bearingDeg < 157.5 -> "south-east"
        bearingDeg < 202.5 -> "south"
        bearingDeg < 247.5 -> "south-west"
        bearingDeg < 292.5 -> "west"
        else -> "north-west"
    }
    // Facades facing the camera: the camera sits on the opposite side
    // of the looking direction, so a south facade faces a camera that
    // looks north, etc. Both count at diagonal angles.
    val facades = mutableListOf<String>()
    if (viewDir.y > 0.25) facades += "south"
    if (viewDir.y < -0.25) facades += "north"
    if (viewDir.x > 0.25) facades += "west"
    if (viewDir.x < -0.25) facades += "east"
    if (pitchDeg > 75.0) facades.clear().also { facades += "roof/plan from above" }

    fun screenX(p: Vec2): Double =
        (p.x - cx) * screenRight.x + (p.y - cy) * screenRight.y
    fun depth(p: Vec2): Double =
        (p.x - cx) * viewDir.x + (p.y - cy) * viewDir.y

    val roomsLeftToRight = rooms
        .sortedBy { screenX(polygonCentroid(it.polygon)) }
        .map { it.name }
    val roomsNearToFar = rooms
        .sortedBy { depth(polygonCentroid(it.polygon)) }
        .map { it.name }
    val wallsFacingCamera = walls.indices.filter { i ->
        val w = walls[i]
        val mid = Vec2((w.a.x + w.b.x) / 2, (w.a.y + w.b.y) / 2)
        depth(mid) < 0.0
    }

    return JSONObject()
        .put("preset", preset?.label ?: "Free orbit")
        .put("projection", "orthographic (no perspective foreshortening); " +
            "screen x = dot(xy-centre, screen_right_xy), " +
            "screen y down = -depth*sin(pitch) - z*cos(pitch)")
        .put("building_centre_xy", JSONArray().put(round2(cx)).put(round2(cy)))
        .put("eye_position_xy", pointJson(eyeXY))
        .put("eye_height_m", round2(eyeHeightM))
        .put("distance_to_centre_m", round2(distanceM))
        .put("looking_direction_xy", JSONArray()
            .put(round2(viewDir.x)).put(round2(viewDir.y)))
        .put("looking_compass", lookingCompass)
        .put("bearing_deg_clockwise_from_north", round2(bearingDeg))
        .put("elevation_angle_deg", round2(pitchDeg))
        .put("zoom", round2(camera.zoom))
        .put("screen_right_xy", JSONArray()
            .put(round2(screenRight.x)).put(round2(screenRight.y)))
        .put("screen_left_xy", JSONArray()
            .put(round2(-screenRight.x)).put(round2(-screenRight.y)))
        .put("towards_viewer_xy", JSONArray()
            .put(round2(-viewDir.x)).put(round2(-viewDir.y)))
        .put("visible_facades", JSONArray(facades))
        .put("wall_indexes_on_camera_side", JSONArray(wallsFacingCamera))
        .put("rooms_left_to_right_on_screen", JSONArray(roomsLeftToRight))
        .put("rooms_near_to_far", JSONArray(roomsNearToFar))
        .put("view_relative_terms",
            "\"left\" = screen_left_xy direction in plan XY; " +
                "\"right\" = screen_right_xy; \"towards me / front\" = " +
                "towards_viewer_xy (smaller depth); \"back / far\" = " +
                "looking_direction_xy (larger depth). Resolve these to " +
                "absolute XY / compass before choosing wall_index or " +
                "room+direction.")
}
