package com.ohadapps.vibechitect

import com.ohadapps.vibechitect.core.CameraPreset
import com.ohadapps.vibechitect.core.EditorView
import com.ohadapps.vibechitect.core.HouseTemplate
import com.ohadapps.vibechitect.core.Opening
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.SketchStroke
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.Vec3
import com.ohadapps.vibechitect.core.elevationStrokeToPlan
import com.ohadapps.vibechitect.core.ensureFloorForElevation
import com.ohadapps.vibechitect.core.faceNormal
import com.ohadapps.vibechitect.core.floorForElevation
import com.ohadapps.vibechitect.core.groundShadow
import com.ohadapps.vibechitect.core.houseTemplate
import com.ohadapps.vibechitect.core.interpretAllFloors
import com.ohadapps.vibechitect.core.isBackFace
import com.ohadapps.vibechitect.core.newProject
import com.ohadapps.vibechitect.core.perspectiveScale
import com.ohadapps.vibechitect.core.setFloorHeight
import com.ohadapps.vibechitect.core.sunShadeFactor
import com.ohadapps.vibechitect.core.wallFaceRects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** Editor camera directions, floors, starter houses and the 3D engine. */
class EditorFloorsRender3DTest {

    @Test
    fun frontStrokeBecomesLengthWallOnSouthFace() {
        val (base, strokes) = houseTemplate(HouseTemplate.FAMILY)
        val project = interpretAllFloors(base, strokes).project
        // Drawn in Front: x from 2 to 8, height band of the ground floor.
        val result = elevationStrokeToPlan(
            project, EditorView.FRONT,
            listOf(Vec2(2.0, 0.2), Vec2(8.0, 0.2), Vec2(8.0, 3.0), Vec2(2.0, 3.0))
        )
        assertNotNull(result)
        val stroke = result!!.stroke
        assertEquals(project.floors.first().id, stroke.floorId)
        assertEquals(2.0, stroke.points.first().x, 1e-9)
        assertEquals(8.0, stroke.points.last().x, 1e-9)
        assertEquals(0.0, stroke.points.first().y, 1e-9)
        assertEquals(0.0, stroke.points.last().y, 1e-9)
    }

    @Test
    fun sideStrokeBecomesWidthWallOnWestFace() {
        val (base, strokes) = houseTemplate(HouseTemplate.FAMILY)
        val project = interpretAllFloors(base, strokes).project
        val result = elevationStrokeToPlan(
            project, EditorView.SIDE,
            listOf(Vec2(1.0, 0.2), Vec2(6.0, 0.2), Vec2(6.0, 2.9))
        )
        assertNotNull(result)
        val stroke = result!!.stroke
        assertEquals(0.0, stroke.points.first().x, 1e-9)
        assertEquals(1.0, stroke.points.first().y, 1e-9)
        assertEquals(6.0, stroke.points.last().y, 1e-9)
    }

    @Test
    fun drawingHigherBuildsTheNextFloor() {
        val project = newProject()
        assertEquals(1, project.floors.size)
        assertNull(floorForElevation(project, 4.5))
        val grown = ensureFloorForElevation(project, 4.5)
        assertEquals(2, grown.floors.size)
        assertEquals(1, grown.floors.maxOf { it.level })
        assertNotNull(floorForElevation(grown, 4.5))
        // Active floor is untouched by growing the building.
        assertEquals(project.activeFloorId, grown.activeFloorId)
        // Drawing in that band lands on the new floor.
        val result = elevationStrokeToPlan(
            grown, EditorView.FRONT,
            listOf(Vec2(0.0, 3.0), Vec2(6.0, 3.0), Vec2(6.0, 5.8))
        )
        assertEquals(grown.floors.maxByOrNull { it.level }!!.id, result!!.floorId)
    }

    @Test
    fun drawnTopEdgeSetsStoreyHeightAndShiftsFloorsAbove() {
        val (base, strokes) = houseTemplate(HouseTemplate.TWO_FLOORS)
        val project = interpretAllFloors(base, strokes).project
        val ground = project.floors.minByOrNull { it.level }!!
        val upperBefore = project.floors.maxByOrNull { it.level }!!
        val taller = setFloorHeight(project, ground.id, 3.5)
        assertEquals(3.5, taller.floors.first { it.id == ground.id }.heightM, 1e-9)
        assertEquals(
            upperBefore.elevationM + 0.5,
            taller.floors.maxByOrNull { it.level }!!.elevationM, 1e-9
        )
    }

    @Test
    fun twoFloorTemplateIsARealHouse() {
        val (base, strokes) = houseTemplate(HouseTemplate.TWO_FLOORS)
        val result = interpretAllFloors(base, strokes)
        val project = result.project
        assertEquals(2, project.floors.size)
        assertTrue("rooms on both floors", result.roomCount >= 6)
        assertTrue(result.totalAreaM2 > 120.0)
        assertTrue(project.openings.count { it.type == OpeningType.DOOR } >= 3)
        assertTrue(project.openings.count { it.type == OpeningType.WINDOW } >= 8)
        assertEquals(1, project.roofs.size)
        assertEquals(1, project.stairs.size)
        assertTrue(project.rooms.any { it.name == "Living" })
        assertTrue(project.rooms.any { it.name == "Kids" })
        // Every floor keeps its own walls after reinterpretation.
        for (floor in project.floors) {
            assertTrue(project.walls.count { it.floorId == floor.id } >= 6)
        }
    }

    @Test
    fun studioAndFamilyTemplatesBuild() {
        for (template in listOf(HouseTemplate.STUDIO, HouseTemplate.FAMILY)) {
            val (base, strokes) = houseTemplate(template)
            val result = interpretAllFloors(base, strokes)
            assertTrue(template.label, result.roomCount >= 2)
            assertTrue(template.label, result.project.openings.isNotEmpty())
            assertEquals(template.label, 1, result.project.roofs.size)
        }
    }

    @Test
    fun strokesStayOnTheirOwnFloor() {
        val (base, strokes) = houseTemplate(HouseTemplate.TWO_FLOORS)
        val ground = base.floors.minByOrNull { it.level }!!
        val upper = base.floors.maxByOrNull { it.level }!!
        // Clear the upper floor only: ground rooms survive.
        val groundOnly = strokes.filter { it.floorId == ground.id }
        val result = interpretAllFloors(base, groundOnly)
        assertTrue(result.project.rooms.any { it.floorId == ground.id })
        assertTrue(result.project.walls.none { it.floorId == upper.id })
    }

    @Test
    fun wallFaceIsCutAroundOpenings() {
        val door = Opening("o1", "w1", OpeningType.DOOR, 2.0, 0.9, 2.1)
        val window = Opening("o2", "w1", OpeningType.WINDOW, 4.5, 1.8, 1.4, sillM = 0.9)
        val rects = wallFaceRects(8.0, 3.0, listOf(door, window))
        // No solid rectangle may cover a hole.
        for (rect in rects) {
            val coversDoor = rect.fromM < 2.9 && rect.toM > 2.0 &&
                rect.bottomM < 2.1 && rect.topM > 0.0
            assertTrue("rect $rect covers the door", !coversDoor)
            val coversWindow = rect.fromM < 6.3 && rect.toM > 4.5 &&
                rect.bottomM < 2.3 && rect.topM > 0.9
            assertTrue("rect $rect covers the window", !coversWindow)
        }
        // Solid area = wall minus holes.
        val solid = rects.sumOf { (it.toM - it.fromM) * (it.topM - it.bottomM) }
        assertEquals(8.0 * 3.0 - 0.9 * 2.1 - 1.8 * 1.4, solid, 1e-6)
        // No openings: one full rectangle.
        assertEquals(1, wallFaceRects(8.0, 3.0, emptyList()).size)
    }

    @Test
    fun sunLightingAndShadowsBehave() {
        val up = Vec3(0.0, 0.0, 1.0)
        val south = Vec3(0.0, -1.0, 0.0)
        val north = Vec3(0.0, 1.0, 0.0)
        assertTrue(sunShadeFactor(up) > sunShadeFactor(north))
        assertTrue(sunShadeFactor(south) > sunShadeFactor(north))
        assertTrue(sunShadeFactor(north) >= 0.45)
        // A roof corner casts a shadow displaced away from the sun.
        val shadow = groundShadow(listOf(Vec3(5.0, 5.0, 6.0)))
        assertEquals(0.0, shadow.first().z, 1e-9)
        assertTrue(abs(shadow.first().x - 5.0) > 1.0)
        // Higher points cast longer shadows.
        val low = groundShadow(listOf(Vec3(5.0, 5.0, 3.0))).first()
        assertTrue(
            abs(shadow.first().x - 5.0) > abs(low.x - 5.0)
        )
    }

    @Test
    fun backFacesAreCulledAndPerspectiveIsGentle() {
        val front = CameraPreset.FRONT.state()
        // South face visible from the front camera, north face culled.
        assertTrue(!isBackFace(Vec3(0.0, -1.0, 0.0), front))
        assertTrue(isBackFace(Vec3(0.0, 1.0, 0.0), front))
        val top = CameraPreset.TOP.state()
        assertTrue(!isBackFace(Vec3(0.0, 0.0, 1.0), top))
        // Perspective: near points grow, far points shrink, 0 = flat.
        assertEquals(1.0, perspectiveScale(0.0, 5.0, 10.0), 1e-9)
        assertTrue(perspectiveScale(0.5, -4.0, 10.0) > 1.0)
        assertTrue(perspectiveScale(0.5, 4.0, 10.0) < 1.0)
        assertTrue(CameraPreset.EYE_LEVEL.state().perspective > 0.0)
        assertEquals(0.0, CameraPreset.TOP.state().perspective, 1e-9)
    }

    @Test
    fun faceNormalFollowsWinding() {
        val ccw = listOf(
            Vec3(0.0, 0.0, 0.0), Vec3(1.0, 0.0, 0.0),
            Vec3(1.0, 1.0, 0.0), Vec3(0.0, 1.0, 0.0)
        )
        assertTrue(faceNormal(ccw).z > 0.99)
        assertTrue(faceNormal(ccw.reversed()).z < -0.99)
    }

    @Test
    fun elevationTapIsIgnored() {
        val project = newProject()
        assertNull(
            elevationStrokeToPlan(
                project, EditorView.FRONT, listOf(Vec2(1.0, 1.0), Vec2(1.05, 1.05))
            )
        )
        val stroke = SketchStroke(listOf(Vec2(0.0, 0.0), Vec2(4.0, 0.0)))
        assertNull(stroke.floorId)
    }
}
