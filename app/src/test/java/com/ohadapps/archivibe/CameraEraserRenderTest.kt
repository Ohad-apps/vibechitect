package com.ohadapps.vibechitect

import com.ohadapps.vibechitect.ai.RENDER_MODELS
import com.ohadapps.vibechitect.ai.isRetiredImageModel
import com.ohadapps.vibechitect.ai.renderFallbackOrder
import com.ohadapps.vibechitect.ai.renderRequestBody
import com.ohadapps.vibechitect.ai.RenderContentFilteredException
import com.ohadapps.vibechitect.ai.parseRenderResponse
import com.ohadapps.vibechitect.ai.renderSwitchNotice
import com.ohadapps.vibechitect.ai.truncateRenderPrompt
import com.ohadapps.vibechitect.core.CameraPreset
import com.ohadapps.vibechitect.core.CameraState
import com.ohadapps.vibechitect.core.EraserSize
import com.ohadapps.vibechitect.core.SketchStroke
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.clampCamera
import com.ohadapps.vibechitect.core.easeInOutCubic
import com.ohadapps.vibechitect.core.eraseFromStrokes
import com.ohadapps.vibechitect.core.interpretSketch
import com.ohadapps.vibechitect.core.lerpCamera
import com.ohadapps.vibechitect.core.newProject
import com.ohadapps.vibechitect.core.projectPoint
import com.ohadapps.vibechitect.core.shortestYawDelta
import com.ohadapps.vibechitect.core.strokeLengthM
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

/**
 * Camera presets, partial eraser and Render model retirement handling.
 * All pure JVM: no Android, no network.
 */
class CameraEraserRenderTest {

    // ---- Camera presets ---------------------------------------------------

    @Test
    fun allSixPresetsExistWithSaneAngles() {
        assertEquals(
            listOf("Top", "Front", "Side", "Isometric", "Corner", "Eye-level"),
            CameraPreset.entries.map { it.label }
        )
        for (preset in CameraPreset.entries) {
            val state = preset.state()
            assertEquals(state, clampCamera(state))
            assertTrue(preset.zoom in 0.35..4.0)
        }
    }

    @Test
    fun topViewIsAPlanNorthUpEastRight() {
        val top = CameraPreset.TOP.state()
        val east = projectPoint(top, 0.0, 0.0, 2.0, 0.0, 0.0)
        val north = projectPoint(top, 0.0, 0.0, 0.0, 2.0, 0.0)
        assertTrue("east is right", east.x > 1.9 && abs(east.y) < 0.1)
        assertTrue("north is up (screen y down)", north.y < -1.9 && abs(north.x) < 0.1)
        // Height barely matters from straight above.
        val roof = projectPoint(top, 0.0, 0.0, 0.0, 0.0, 3.0)
        assertTrue(abs(roof.y) < 0.2)
    }

    @Test
    fun frontAndSideViewsFaceTheRightWalls() {
        val front = CameraPreset.FRONT.state()
        // Looking north: east right, north wall farther, roof above ground.
        assertTrue(projectPoint(front, 0.0, 0.0, 2.0, 0.0, 0.0).x > 1.9)
        assertTrue(
            projectPoint(front, 0.0, 0.0, 0.0, 2.0, 0.0).depth >
                projectPoint(front, 0.0, 0.0, 0.0, -2.0, 0.0).depth
        )
        assertTrue(projectPoint(front, 0.0, 0.0, 0.0, 0.0, 3.0).y < -2.5)

        val side = CameraPreset.SIDE.state()
        // Camera in the east looking west: north is right, east is near.
        assertTrue(projectPoint(side, 0.0, 0.0, 0.0, 2.0, 0.0).x > 1.9)
        assertTrue(
            projectPoint(side, 0.0, 0.0, 2.0, 0.0, 0.0).depth <
                projectPoint(side, 0.0, 0.0, -2.0, 0.0, 0.0).depth
        )
    }

    @Test
    fun eyeLevelIsNearlyHorizontalAndIsometricIsClassic() {
        assertTrue(CameraPreset.EYE_LEVEL.pitchDeg < 8.0)
        assertEquals(35.3, CameraPreset.ISOMETRIC.pitchDeg, 0.01)
        assertEquals(-45.0, CameraPreset.ISOMETRIC.yawDeg, 0.01)
        // Corner is closer and lower than isometric.
        assertTrue(CameraPreset.CORNER.zoom > CameraPreset.ISOMETRIC.zoom)
        assertTrue(CameraPreset.CORNER.pitchDeg < CameraPreset.ISOMETRIC.pitchDeg)
    }

    @Test
    fun presetFlightTakesShortestTurnAndEases() {
        // From 170° to -170° is a 20° turn, not 340°.
        val delta = shortestYawDelta(Math.toRadians(170.0), Math.toRadians(-170.0))
        assertEquals(Math.toRadians(20.0), delta, 1e-9)
        val from = CameraState(Math.toRadians(170.0), 0.2, 1.0)
        val to = CameraState(Math.toRadians(-170.0), 1.0, 2.0)
        val mid = lerpCamera(from, to, 0.5)
        assertEquals(PI, abs(mid.yawRad), 1e-9)
        assertEquals(0.6, mid.pitchRad, 1e-9)
        assertEquals(1.5, mid.zoom, 1e-9)
        assertEquals(from.yawRad, lerpCamera(from, to, 0.0).yawRad, 1e-9)
        assertEquals(0.0, easeInOutCubic(0.0), 1e-9)
        assertEquals(0.5, easeInOutCubic(0.5), 1e-9)
        assertEquals(1.0, easeInOutCubic(1.0), 1e-9)
        // Clamps hold under wild drags / pinches.
        val wild = clampCamera(CameraState(0.0, 9.0, 99.0))
        assertTrue(wild.pitchRad <= 1.55 && wild.zoom <= 4.0)
    }

    // ---- Partial eraser ---------------------------------------------------

    private fun line(ax: Double, ay: Double, bx: Double, by: Double) =
        SketchStroke(listOf(Vec2(ax, ay), Vec2(bx, by)))

    @Test
    fun crossingEraserCutsWallIntoTwoPiecesNotWhole() {
        val wall = line(0.0, 0.0, 6.0, 0.0)
        // Fine eraser (0.5 m) dragged across the middle.
        val result = eraseFromStrokes(
            listOf(wall), listOf(Vec2(3.0, -1.0), Vec2(3.0, 1.0)),
            EraserSize.FINE.radiusM
        )
        assertTrue(result.changed)
        assertEquals("both pieces survive", 2, result.strokes.size)
        val kept = result.strokes.sumOf { strokeLengthM(it) }
        assertTrue("kept ~5.5 m of 6 m, was $kept", kept in 5.2..5.7)
        assertTrue("removed ~0.5 m, was ${result.removedLengthM}",
            result.removedLengthM in 0.35..0.75)
        // The gap is real: no ink within the eraser disc.
        val allX = result.strokes.flatMap { it.points }.map { it.x }
        assertTrue(allX.none { it in 2.76..3.24 })
    }

    @Test
    fun thickerEraserCutsAWiderGap() {
        val wall = line(0.0, 0.0, 8.0, 0.0)
        fun gap(size: EraserSize): Double {
            val r = eraseFromStrokes(
                listOf(wall), listOf(Vec2(4.0, -1.0), Vec2(4.0, 1.0)), size.radiusM
            )
            assertEquals(2, r.strokes.size)
            val leftEnd = r.strokes[0].points.maxOf { it.x }
            val rightStart = r.strokes[1].points.minOf { it.x }
            return rightStart - leftEnd
        }
        assertTrue(gap(EraserSize.FINE) in 0.4..0.65)
        assertTrue(gap(EraserSize.MEDIUM) in 0.9..1.15)
        assertTrue(gap(EraserSize.LARGE) in 1.4..1.65)
        assertTrue(gap(EraserSize.XL) in 2.4..2.65)
    }

    @Test
    fun rubbingAlongAWallRemovesOnlyTheRubbedLength() {
        val wall = line(0.0, 0.0, 6.0, 0.0)
        // Medium eraser rubbed along x=1..2 on the wall itself.
        val result = eraseFromStrokes(
            listOf(wall), listOf(Vec2(1.0, 0.0), Vec2(2.0, 0.0)),
            EraserSize.MEDIUM.radiusM
        )
        assertEquals(2, result.strokes.size)
        assertTrue(result.strokes[0].points.maxOf { it.x } < 0.65)
        assertTrue(result.strokes[1].points.minOf { it.x } > 2.35)
        assertTrue(result.strokes[1].points.maxOf { it.x } > 5.9)
    }

    @Test
    fun untouchedStrokesSurviveExactlyAndTapCuts() {
        val far = SketchStroke(listOf(Vec2(0.0, 5.0), Vec2(2.0, 5.2), Vec2(4.0, 5.0)))
        val wall = line(0.0, 0.0, 6.0, 0.0)
        val result = eraseFromStrokes(
            listOf(far, wall), listOf(Vec2(3.0, 0.0)), EraserSize.FINE.radiusM
        )
        assertEquals(far, result.strokes.first())
        assertEquals(3, result.strokes.size)
        // Erasing empty space changes nothing.
        val none = eraseFromStrokes(
            listOf(wall), listOf(Vec2(3.0, 3.0)), EraserSize.FINE.radiusM
        )
        assertFalse(none.changed)
        assertEquals(listOf(wall), none.strokes)
        // Fully covered stroke is gone, neighbours are not.
        val small = line(2.8, 0.0, 3.2, 0.0)
        val gone = eraseFromStrokes(
            listOf(small, far), listOf(Vec2(3.0, 0.0)), EraserSize.XL.radiusM
        )
        assertEquals(listOf(far), gone.strokes)
    }

    @Test
    fun cutWallUpdatesTheModelRoomOpens() {
        val rect = listOf(
            line(0.0, 0.0, 4.0, 0.0), line(4.0, 0.0, 4.0, 3.0),
            line(4.0, 3.0, 0.0, 3.0), line(0.0, 3.0, 0.0, 0.0)
        )
        val before = interpretSketch(newProject(), rect)
        assertEquals(1, before.roomCount)
        assertEquals(4, before.wallCount)

        // Fine eraser across the middle of the south wall.
        val erased = eraseFromStrokes(
            rect, listOf(Vec2(2.0, -0.8), Vec2(2.0, 0.8)), EraserSize.FINE.radiusM
        )
        val after = interpretSketch(newProject(), erased.strokes)
        assertEquals("cut opens the room", 0, after.roomCount)
        assertEquals("south wall is now two pieces", 5, after.wallCount)
        // The other three walls are untouched.
        assertTrue(after.project.walls.any {
            abs(it.a.x - 4.0) < 0.01 && abs(it.b.x - 4.0) < 0.01
        })
    }

    @Test
    fun eraserSizesAreOrderedAndGridHonest() {
        val diameters = EraserSize.entries.map { it.diameterM }
        assertEquals(diameters.sorted(), diameters)
        // Finest cut must beat the engine's 0.45 m healing tolerance.
        assertTrue(EraserSize.FINE.diameterM > 0.45)
    }

    // ---- Render models / HTTP 410 -----------------------------------------

    @Test
    fun renderModelsAreOnlyLiveOnesKleinFirst() {
        assertEquals("black-forest-labs/flux.2-klein-4b", RENDER_MODELS.first().id)
        assertTrue(RENDER_MODELS.none { it.id.contains("flux.1") })
        assertTrue(RENDER_MODELS.none { it.id.contains("flux.3") })
        // Klein endpoint limits: steps <= 4, cfg_scale <= 1, no seed.
        val klein = RENDER_MODELS.first()
        assertTrue(klein.steps <= 4 && klein.cfgScale <= 1.0)
        val body = renderRequestBody(klein, "a house")
        assertFalse("seed is rejected by klein (422)", body.has("seed"))
        assertEquals(4, body.getInt("steps"))
        assertEquals(1.0, body.getDouble("cfg_scale"), 1e-9)
        assertTrue(body.getInt("width") in 768..1344)
    }

    @Test
    fun retiredModelSwitchesVisiblyToNextAvailable() {
        assertTrue(isRetiredImageModel(410))
        assertTrue(isRetiredImageModel(404))
        assertFalse(isRetiredImageModel(429))
        assertFalse(isRetiredImageModel(500))
        val order = renderFallbackOrder(RENDER_MODELS.last())
        assertEquals(RENDER_MODELS.last(), order.first())
        assertEquals(RENDER_MODELS.first(), order[1])
        val notice = renderSwitchNotice(RENDER_MODELS.last(), RENDER_MODELS.first(), 410)
        assertTrue(notice.contains("410"))
        assertTrue(notice.contains(RENDER_MODELS.first().label))
        assertTrue(notice.contains("retired", ignoreCase = true))
    }

    @Test
    fun kleinPromptIsTrimmedUnderIts800CharCap() {
        val long = "A modern house. ".repeat(80) // 1280 chars
        val trimmed = truncateRenderPrompt(long, RENDER_MODELS.first().maxPromptChars)
        assertTrue(trimmed.length <= 780)
        assertTrue(trimmed.endsWith("."))
        assertEquals("short", truncateRenderPrompt("short", 780))
        val body = renderRequestBody(RENDER_MODELS.first(), long)
        assertTrue(body.getString("prompt").length <= 780)
    }

    @Test
    fun contentFilteredPlaceholderIsNotAnImage() {
        val json = "{\"artifacts\":[{\"base64\":\"AAAA\"," +
            "\"finishReason\":\"CONTENT_FILTERED\"}]}"
        try {
            parseRenderResponse(json)
            org.junit.Assert.fail("filtered placeholder must throw")
        } catch (expected: RenderContentFilteredException) {
            // honest failure, black placeholder never shown as a render
        }
    }
}
