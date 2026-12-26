package com.ohadapps.vibechitect

import com.ohadapps.vibechitect.ai.buildSpatialDescription
import com.ohadapps.vibechitect.ai.isImageRejection
import com.ohadapps.vibechitect.ai.isVerifiedVisionModel
import com.ohadapps.vibechitect.core.CameraPreset
import com.ohadapps.vibechitect.core.demoStrokes
import com.ohadapps.vibechitect.core.interpretSketch
import com.ohadapps.vibechitect.core.newProject
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Improve must not depend on the model reading images: the default
 * payload is a structured spatial description, and only verified
 * vision models ever get the sketch image attached.
 */
class ImproveSpatialTest {

    @Test
    fun spatialDescriptionCarriesCoordinatesWallsRoomsOpeningsCompass() {
        val strokes = demoStrokes()
        val result = interpretSketch(newProject("Demo plan"), strokes)
        val json = JSONObject(
            buildSpatialDescription(result.project, strokes, result)
        )
        assertEquals("metres", json.getString("units"))
        assertTrue(json.getJSONObject("coordinate_system_xy")
            .getString("y_axis").contains("north"))

        val local = json.getJSONObject("local_interpretation")
        assertEquals(2, local.getInt("room_count"))
        assertTrue(local.getInt("wall_count") >= 6)
        assertTrue(local.getDouble("total_room_area_m2") > 25.0)

        val dims = json.getJSONObject("overall_dimensions_m")
        assertTrue(dims.getDouble("width_east_west") in 8.0..9.0)
        assertTrue(dims.getDouble("depth_north_south") in 3.5..4.5)

        val rooms = json.getJSONArray("rooms")
        assertEquals(2, rooms.length())
        val room0 = rooms.getJSONObject(0)
        assertTrue(room0.getString("name").isNotBlank())
        assertTrue(room0.getDouble("area_m2") > 5.0)
        assertEquals(2, room0.getJSONArray("centroid").length())
        assertTrue(room0.getJSONArray("polygon").length() >= 4)
        val compass = room0.getJSONObject("boundary_wall_indexes_by_compass")
        assertTrue(
            "room walls grouped by compass: $compass",
            compass.has("north") && compass.has("south")
        )

        val walls = json.getJSONArray("walls")
        assertTrue(walls.length() >= 6)
        var doors = 0
        var sawRuns = false
        for (i in 0 until walls.length()) {
            val wall = walls.getJSONObject(i)
            assertEquals(i, wall.getInt("index"))
            assertEquals(2, wall.getJSONArray("from_xy").length())
            assertTrue(wall.getDouble("length_m") > 0.0)
            if (wall.getString("runs") in setOf("east-west", "north-south")) {
                sawRuns = true
            }
            val openings = wall.getJSONArray("openings")
            for (j in 0 until openings.length()) {
                if (openings.getJSONObject(j).getString("type") == "door") doors++
            }
        }
        assertTrue("door tick is in the description", doors >= 1)
        assertTrue(sawRuns)

        val raw = json.getJSONArray("raw_sketch_strokes_xy")
        assertEquals(strokes.size, raw.length())
        assertTrue(json.getString("how_to_improve").contains("room+direction"))
    }

    @Test
    fun cameraSectionDescribesViewFromAnyAngle() {
        val strokes = demoStrokes()
        val result = interpretSketch(newProject("Demo plan"), strokes)

        fun cameraFor(preset: CameraPreset): JSONObject {
            val json = JSONObject(
                buildSpatialDescription(
                    result.project, strokes, result, preset.state(), preset
                )
            )
            // XY graph is explicit.
            val axes = json.getJSONObject("coordinate_system_xy")
            assertTrue(axes.getString("x_axis").contains("east"))
            assertTrue(axes.getString("y_axis").contains("north"))
            assertTrue(axes.getString("origin").contains("[0, 0]"))
            // Walls/openings carry XY positions.
            val wall0 = json.getJSONArray("walls").getJSONObject(0)
            assertEquals(2, wall0.getJSONArray("from_xy").length())
            assertEquals(2, wall0.getJSONArray("midpoint_xy").length())
            return json.getJSONObject("camera")
        }

        val front = cameraFor(CameraPreset.FRONT)
        assertEquals("Front", front.getString("preset"))
        assertEquals("north", front.getString("looking_compass"))
        assertEquals(0.0, front.getDouble("bearing_deg_clockwise_from_north"), 0.01)
        assertTrue(front.getJSONArray("visible_facades").toString().contains("south"))
        // Eye sits south of the building centre, looking north.
        assertTrue(
            front.getJSONArray("eye_position_xy").getDouble(1) <
                front.getJSONArray("building_centre_xy").getDouble(1)
        )
        assertEquals(1.0, front.getJSONArray("screen_right_xy").getDouble(0), 0.01)
        assertEquals(2, front.getJSONArray("rooms_left_to_right_on_screen").length())
        assertTrue(front.getString("view_relative_terms").contains("screen_left_xy"))
        assertTrue(front.getString("projection").contains("orthographic"))

        val side = cameraFor(CameraPreset.SIDE)
        assertEquals("west", side.getString("looking_compass"))
        assertEquals(270.0, side.getDouble("bearing_deg_clockwise_from_north"), 0.01)
        assertTrue(side.getJSONArray("visible_facades").toString().contains("east"))
        // From the east, screen-right is north (+y).
        assertEquals(1.0, side.getJSONArray("screen_right_xy").getDouble(1), 0.01)
        // Eye sits east of centre.
        assertTrue(
            side.getJSONArray("eye_position_xy").getDouble(0) >
                side.getJSONArray("building_centre_xy").getDouble(0)
        )

        val top = cameraFor(CameraPreset.TOP)
        assertTrue(top.getDouble("elevation_angle_deg") > 80.0)
        assertTrue(
            top.getJSONArray("visible_facades").toString().contains("above")
        )
        val eye = cameraFor(CameraPreset.EYE_LEVEL)
        assertTrue(eye.getDouble("elevation_angle_deg") < 8.0)
        assertTrue(eye.getDouble("eye_height_m") < top.getDouble("eye_height_m"))
    }

    @Test
    fun emptySketchStillDescribesCleanly() {
        val project = newProject()
        val json = JSONObject(buildSpatialDescription(project, emptyList()))
        assertEquals(0, json.getJSONArray("rooms").length())
        assertEquals(0, json.getJSONArray("walls").length())
    }

    @Test
    fun onlyVerifiedVisionModelsGetTheImage() {
        assertTrue(isVerifiedVisionModel("nvidia/nemotron-3.5-super-vl-120b-a12b"))
        // Text models a user might pick in Settings: text-only Improve.
        assertFalse(isVerifiedVisionModel("moonshotai/kimi-k3.1-pro"))
        assertFalse(isVerifiedVisionModel("z-ai/glm-5.3-flash"))
        assertFalse(isVerifiedVisionModel("stepfun-ai/step-5-preview"))
        assertFalse(isVerifiedVisionModel("minimaxai/minimax-m3.1-flash"))
        assertFalse(isVerifiedVisionModel("thinkingmachines/inkling-2-small"))
    }

    @Test
    fun imageRejectionClassification() {
        assertTrue(isImageRejection(400, "model does not support image input"))
        assertTrue(isImageRejection(422, "unsupported content type: image_url"))
        assertTrue(isImageRejection(400, "invalid request"))
        // Not image problems: no pointless text-only retry.
        assertFalse(isImageRejection(401, "invalid api key"))
        assertFalse(isImageRejection(429, "rate limited"))
        assertFalse(isImageRejection(503, "service unavailable"))
        assertFalse(isImageRejection(404, "model not found"))
    }
}
