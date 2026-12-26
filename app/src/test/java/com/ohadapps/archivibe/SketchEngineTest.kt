package com.ohadapps.vibechitect

import com.ohadapps.vibechitect.ai.RenderLight
import com.ohadapps.vibechitect.ai.RenderStyle
import com.ohadapps.vibechitect.ai.RenderView
import com.ohadapps.vibechitect.ai.buildRenderPrompt
import com.ohadapps.vibechitect.ai.parseRenderResponse
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.SketchStroke
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.demoProject
import com.ohadapps.vibechitect.core.demoStrokes
import com.ohadapps.vibechitect.core.interpretSketch
import com.ohadapps.vibechitect.core.newProject
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.validateProject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

/** Local sketch engine + render prompt: no key, no network, instant model. */
class SketchEngineTest {

    /** A hand-drawn line from a to b with wobble, like a real pen stroke. */
    private fun stroke(ax: Double, ay: Double, bx: Double, by: Double): SketchStroke {
        val pts = mutableListOf<Vec2>()
        val steps = maxOf(4, (hypot(bx - ax, by - ay) / 0.4).toInt())
        for (i in 0..steps) {
            val t = i.toDouble() / steps
            val wob = sin(t * 11.0) * 0.08
            val dx = bx - ax; val dy = by - ay
            val len = hypot(dx, dy).coerceAtLeast(0.001)
            pts += Vec2(ax + dx * t - dy / len * wob, ay + dy * t + dx / len * wob)
        }
        return SketchStroke(pts)
    }

    private fun rectStroke(x: Double, y: Double, w: Double, h: Double): List<SketchStroke> =
        listOf(
            stroke(x, y, x + w, y), stroke(x + w, y, x + w, y + h),
            stroke(x + w, y + h, x, y + h), stroke(x, y + h, x, y)
        )

    @Test
    fun wobblyRectangleBecomesOneRoomWithTypedWalls() {
        val result = interpretSketch(newProject(), rectStroke(0.1, 0.1, 4.0, 3.0))
        assertEquals(1, result.roomCount)
        assertEquals(4, result.wallCount)
        assertTrue("area ~12, was ${result.totalAreaM2}", abs(result.totalAreaM2 - 12.0) < 0.6)
        assertTrue(result.project.walls.all { it.typeId == "wt-ext-300" })
        assertTrue(validateProject(result.project).isEmpty())
    }

    @Test
    fun singleClosedStrokeBecomesRoom() {
        val loop = SketchStroke(
            stroke(0.0, 0.0, 5.0, 0.0).points + stroke(5.0, 0.0, 5.0, 4.0).points +
                stroke(5.0, 4.0, 0.0, 4.0).points + stroke(0.0, 4.0, 0.1, 0.1).points
        )
        val result = interpretSketch(newProject(), listOf(loop))
        assertEquals(1, result.roomCount)
        assertTrue(abs(result.totalAreaM2 - 20.0) < 1.0)
    }

    @Test
    fun twoRoomsSharingWallGetPartitionAndDoorTick() {
        val result = interpretSketch(newProject(), demoStrokes())
        assertEquals("rooms: ${result.project.rooms.map { it.name to roomArea(it) }}", 2, result.roomCount)
        assertTrue(result.project.walls.any { it.typeId == "wt-part-100" })
        assertTrue(result.project.walls.any { it.typeId == "wt-ext-300" })
        val doors = result.project.openings.filter { it.type == OpeningType.DOOR }
        assertEquals(1, doors.size)
        assertTrue(abs(doors.first().widthM - 0.9) < 0.01)
        assertTrue(validateProject(result.project).isEmpty())
    }

    @Test
    fun lShapedRoomIsOneFace() {
        val strokes = listOf(
            stroke(0.0, 0.0, 6.0, 0.0), stroke(6.0, 0.0, 6.0, 3.0),
            stroke(6.0, 3.0, 3.0, 3.0), stroke(3.0, 3.0, 3.0, 6.0),
            stroke(3.0, 6.0, 0.0, 6.0), stroke(0.0, 6.0, 0.0, 0.0)
        )
        val result = interpretSketch(newProject(), strokes)
        assertEquals(1, result.roomCount)
        assertTrue("L area ~27, was ${result.totalAreaM2}", abs(result.totalAreaM2 - 27.0) < 1.0)
    }

    @Test
    fun partitionStubSplitsRoomIntoTwo() {
        val strokes = rectStroke(0.0, 0.0, 8.0, 4.0) + stroke(4.0, 0.0, 4.0, 4.0)
        val result = interpretSketch(newProject(), strokes)
        assertEquals(2, result.roomCount)
        assertTrue(abs(result.totalAreaM2 - 32.0) < 1.0)
    }

    @Test
    fun openSketchMakesWallsButNoRoom() {
        val result = interpretSketch(newProject(), listOf(stroke(0.0, 0.0, 4.0, 0.0), stroke(4.0, 0.0, 4.0, 3.0)))
        assertEquals(0, result.roomCount)
        assertEquals(2, result.wallCount)
        assertTrue(result.notes.any { it.contains("close a loop") })
    }

    @Test
    fun diagonalWallSurvives() {
        val strokes = listOf(
            stroke(0.0, 0.0, 6.0, 0.0), stroke(6.0, 0.0, 6.0, 4.0),
            stroke(6.0, 4.0, 0.0, 4.0), stroke(0.0, 4.0, 0.0, 0.0),
            stroke(0.0, 0.0, 3.0, 2.0)
        )
        val result = interpretSketch(newProject(), strokes)
        assertTrue(result.wallCount >= 5)
        assertTrue(validateProject(result.project).isEmpty())
    }

    @Test
    fun emptySketchClearsWallsAndRooms() {
        val result = interpretSketch(demoProject(), emptyList())
        assertEquals(0, result.roomCount)
        assertEquals(0, result.wallCount)
    }

    @Test
    fun roomNamesSurviveReinterpretation() {
        val first = interpretSketch(newProject(), rectStroke(0.0, 0.0, 4.0, 3.0)).project
        val renamed = first.copy(rooms = first.rooms.map { it.copy(name = "Kitchen") })
        val second = interpretSketch(renamed, rectStroke(0.0, 0.0, 4.5, 3.0))
        assertEquals("Kitchen", second.project.rooms.first().name)
    }

    @Test
    fun endpointsSnapToHalfMetreGrid() {
        val result = interpretSketch(newProject(), rectStroke(0.2, 0.2, 4.1, 3.1))
        for (wall in result.project.walls) {
            for (p in listOf(wall.a, wall.b)) {
                assertTrue("x ${p.x} off grid", abs(p.x * 2 - Math.round(p.x * 2)) < 1e-6)
                assertTrue("y ${p.y} off grid", abs(p.y * 2 - Math.round(p.y * 2)) < 1e-6)
            }
        }
    }

    @Test
    fun renderPromptCarriesDimensionsMaterialsAndStyle() {
        val project = interpretSketch(newProject(), demoStrokes()).project
        val prompt = buildRenderPrompt(
            project, RenderStyle.MEDITERRANEAN, RenderView.AERIAL, RenderLight.DUSK
        )
        assertTrue(prompt.contains("footprint"))
        assertTrue(prompt.contains("8.5 by 4.0 metres"))
        assertTrue(prompt.contains("Room 1"))
        assertTrue(prompt.contains("limestone"))
        assertTrue(prompt.contains("aerial"))
        assertTrue(prompt.contains("blue-hour"))
        assertTrue(prompt.contains("No text, no watermark"))
        assertTrue(prompt.contains("1 doors"))
    }

    @Test
    fun renderResponseParsing() {
        assertEquals(
            "abc123",
            parseRenderResponse("""{"artifacts":[{"base64":"abc123","finishReason":"SUCCESS","seed":42}]}""")
        )
        assertEquals("xyz", parseRenderResponse("""{"image":"xyz"}"""))
        try {
            parseRenderResponse("""{"artifacts":[{"base64":"","finishReason":"CONTENT_FILTERED"}]}""")
            fail("filtered render must fail visibly")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("CONTENT_FILTERED"))
        }
        try {
            parseRenderResponse("""{"detail":"model not found"}""")
            fail("empty render must fail visibly")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("model not found"))
        }
    }
}
