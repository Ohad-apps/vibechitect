package com.ohadapps.vibechitect

import com.ohadapps.vibechitect.core.DimAnchor
import com.ohadapps.vibechitect.core.DimAnchorKind
import com.ohadapps.vibechitect.core.InferenceKind
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Units
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.addComponent
import com.ohadapps.vibechitect.core.addDimension
import com.ohadapps.vibechitect.core.addWallDimension
import com.ohadapps.vibechitect.core.autoGrids
import com.ohadapps.vibechitect.core.componentCorners
import com.ohadapps.vibechitect.core.compassWord
import com.ohadapps.vibechitect.core.demoProject
import com.ohadapps.vibechitect.core.dimensionLength
import com.ohadapps.vibechitect.core.duplicateComponent
import com.ohadapps.vibechitect.core.flipOpening
import com.ohadapps.vibechitect.core.gridLabel
import com.ohadapps.vibechitect.core.inferSnap
import com.ohadapps.vibechitect.core.moveOpening
import com.ohadapps.vibechitect.core.moveWall
import com.ohadapps.vibechitect.core.nearestDimAnchor
import com.ohadapps.vibechitect.core.orphanedDimensions
import com.ohadapps.vibechitect.core.paperMm
import com.ohadapps.vibechitect.core.projectFromJson
import com.ohadapps.vibechitect.core.quantities
import com.ohadapps.vibechitect.core.quantitiesCsv
import com.ohadapps.vibechitect.core.resizeOpening
import com.ohadapps.vibechitect.core.rotateComponent
import com.ohadapps.vibechitect.core.setNorth
import com.ohadapps.vibechitect.core.setWallLength
import com.ohadapps.vibechitect.core.setWallType
import com.ohadapps.vibechitect.core.sheetLayout
import com.ohadapps.vibechitect.core.toJson
import com.ohadapps.vibechitect.core.updateComponentType
import com.ohadapps.vibechitect.core.updateWallType
import com.ohadapps.vibechitect.core.validateProject
import com.ohadapps.vibechitect.core.wallGraph
import com.ohadapps.vibechitect.core.wallLength
import com.ohadapps.vibechitect.export.exportDxf
import com.ohadapps.vibechitect.export.exportIfc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs

/** Professional CAD foundations: types, grids, snap inference, units,
 *  associative dimensions, components, quantities, sheets, DXF/IFC depth. */
class ProCadTest {

    private fun close(expected: Double, actual: Double, eps: Double = 1e-6) {
        assertTrue("expected $expected got $actual", abs(expected - actual) < eps)
    }

    // ------------------------------------------------------------- units

    @Test fun unitParserMetric() {
        close(3.2, Units.parseLengthM("3.2m").getOrThrow())
        close(3.2, Units.parseLengthM("320cm").getOrThrow())
        close(3.2, Units.parseLengthM("3200mm").getOrThrow())
        close(3.2, Units.parseLengthM("3200").getOrThrow())   // bare >= 100 = mm
        close(3.2, Units.parseLengthM("3.2").getOrThrow())    // bare < 100 = m
        close(0.45, Units.parseLengthM("450").getOrThrow())
    }

    @Test fun unitParserImperial() {
        close(10 * 0.3048 + 6 * 0.0254, Units.parseLengthM("10'6\"").getOrThrow())
        close(10 * 0.3048 + 6 * 0.0254, Units.parseLengthM("10-6").getOrThrow())
        close(10 * 0.3048 + 6.5 * 0.0254, Units.parseLengthM("10' 6 1/2\"").getOrThrow())
        close(0.5 * 0.0254, Units.parseLengthM("1/2\"").getOrThrow())
        close(6 * 0.3048, Units.parseLengthM("6ft").getOrThrow())
    }

    @Test fun unitParserArithmeticAndRelative() {
        close(1.0, Units.parseLengthM("2*450+100").getOrThrow())
        close(1.2, Units.parseLengthM("3600/3").getOrThrow())
        close(1.5, Units.parseLengthM("1.2m+300mm").getOrThrow())
        close(3.4, Units.parseLengthM("+200", currentM = 3.2).getOrThrow())
        close(3.05, Units.parseLengthM("-150mm", currentM = 3.2).getOrThrow())
        close(3.4, Units.parseLengthM("+0.2", currentM = 3.2).getOrThrow())
    }

    @Test fun unitParserRejectsGarbage() {
        assertTrue(Units.parseLengthM("banana").isFailure)
        assertTrue(Units.parseLengthM("").isFailure)
        assertTrue(Units.parseLengthM("3.2 furlongs").isFailure)
        assertTrue(Units.parseLengthM("-5000", currentM = 3.2).isFailure)
    }

    // -------------------------------------------------------- wall types

    @Test fun wallTypeLayersSumAndAssign() {
        val p = demoProject()
        val ext = p.wallTypes.first { it.id == "wt-ext-300" }
        close(0.30, ext.thicknessM)
        assertEquals(4, ext.layers.size)
        val next = setWallType(p, "wall-shared", "wt-conc-200")
        val wall = next.walls.first { it.id == "wall-shared" }
        close(0.20, wall.thicknessM)
        assertEquals("wt-conc-200", wall.typeId)
    }

    @Test fun wallTypeEditUpdatesInstances() {
        val p = demoProject()
        val ext = p.wallTypes.first { it.id == "wt-ext-300" }
        val thicker = ext.copy(
            layers = ext.layers.map {
                if (it.name == "Insulation") it.copy(thicknessM = 0.10) else it
            }
        )
        val next = updateWallType(p, thicker)
        val instances = next.walls.filter { it.typeId == "wt-ext-300" }
        assertTrue(instances.isNotEmpty())
        instances.forEach { close(0.34, it.thicknessM) }
        // Partition wall untouched.
        close(0.10, next.walls.first { it.id == "wall-shared" }.thicknessM)
    }

    // ------------------------------------------------------------- grids

    @Test fun autoGridsFromPlan() {
        val p = demoProject().copy(gridAxes = emptyList())
        val next = autoGrids(p)
        val vertical = next.gridAxes.filter { it.vertical }
        val horizontal = next.gridAxes.filter { !it.vertical }
        assertEquals(listOf("A", "B", "C"), vertical.map { it.label })
        assertEquals(listOf(0.0, 3.0, 7.0), vertical.map { it.positionM })
        assertEquals(listOf("1", "2", "3"), horizontal.map { it.label })
        assertEquals("AA", gridLabel(26))
    }

    @Test fun northRotationAndCompass() {
        val p = setNorth(demoProject(), 370.0)
        close(10.0, p.northDeg)
        assertEquals("north", compassWord(0.0, 1.0))
        assertEquals("east", compassWord(1.0, 0.0))
        assertEquals("north-east", compassWord(1.0, 1.0))
    }

    // -------------------------------------------------------------- snap

    @Test fun snapEndpointBeatsNearest() {
        val p = demoProject()
        val inf = inferSnap(p, p.activeFloorId, Vec2(3.08, 3.05), radiusM = 0.35)
        assertEquals(InferenceKind.ENDPOINT, inf.kind)
        close(3.0, inf.point.x); close(3.0, inf.point.y)
        assertTrue(inf.reason.contains("junction"))
    }

    @Test fun snapMidpointAndCentre() {
        val p = demoProject()
        val mid = inferSnap(p, p.activeFloorId, Vec2(1.45, 0.06), radiusM = 0.35)
        assertEquals(InferenceKind.MIDPOINT, mid.kind)
        close(1.5, mid.point.x)
        val centre = inferSnap(p, p.activeFloorId, Vec2(1.55, 1.45), radiusM = 0.35)
        assertEquals(InferenceKind.CENTER, centre.kind)
        assertTrue(centre.reason.contains("Room 1"))
    }

    @Test fun snapGridAxisAndIntersection() {
        val p = demoProject()
        val axis = inferSnap(p, p.activeFloorId, Vec2(3.1, 4.4), radiusM = 0.35)
        assertEquals(InferenceKind.GRID_AXIS, axis.kind)
        assertTrue(axis.reason.contains("grid B"))
        val cross = inferSnap(p, p.activeFloorId, Vec2(6.9, 4.9), radiusM = 0.35)
        // Endpoint (7,5) outranks the C/3 grid crossing at the same point.
        assertEquals(InferenceKind.ENDPOINT, cross.kind)
    }

    @Test fun snapPerpendicularFromAnchor() {
        val p = demoProject()
        // Anchor above Room 2 top wall; raw near the foot of perpendicular.
        val inf = inferSnap(
            p, p.activeFloorId, Vec2(4.25, 5.15),
            anchor = Vec2(4.2, 6.5), radiusM = 0.35, polarIncrementDeg = null
        )
        assertEquals(InferenceKind.PERPENDICULAR, inf.kind)
        close(4.2, inf.point.x); close(5.0, inf.point.y)
        assertTrue(inf.reason.contains("Perpendicular"))
    }

    @Test fun snapAlignmentExplainsItself() {
        // Without datum grids, alignment to the room wall explains itself.
        val p = demoProject().copy(gridAxes = emptyList())
        // Level with Room 1's north wall (y=3), away from any endpoint.
        val inf = inferSnap(
            p, p.activeFloorId, Vec2(5.6, 3.08),
            anchor = Vec2(5.6, 1.0), radiusM = 0.35, polarIncrementDeg = null
        )
        assertEquals(InferenceKind.ALIGNMENT, inf.kind)
        close(3.0, inf.point.y)
        assertTrue("reason was: ${inf.reason}",
            inf.reason.contains("Aligned with Room 1 north wall") ||
                inf.reason.contains("Aligned with Room 2"))
    }

    @Test fun snapOrthoAndPolarLocks() {
        val p = demoProject().copy(gridAxes = emptyList())
        val ortho = inferSnap(
            p, p.activeFloorId, Vec2(9.0, 8.4),
            anchor = Vec2(8.0, 8.0), radiusM = 0.2, ortho = true
        )
        close(8.0, ortho.point.y)
        val polar = inferSnap(
            p, p.activeFloorId, Vec2(9.0, 9.1),
            anchor = Vec2(8.0, 8.0), radiusM = 0.2, polarIncrementDeg = 15.0
        )
        // 45 degrees is a 15-degree increment: angle locked, length kept.
        close(45.0, polar.angleDeg ?: -1.0, 0.5)
    }

    @Test fun wallGraphNodes() {
        val p = demoProject()
        val nodes = wallGraph(p, p.activeFloorId)
        val junction = nodes.first { abs(it.point.x - 3.0) < 1e-9 && abs(it.point.y - 3.0) < 1e-9 }
        assertTrue(junction.wallIds.size >= 3)
    }

    // -------------------------------------------------- hosted openings

    @Test fun openingMoveResizeFlipWithValidation() {
        val p = demoProject()
        val moved = moveOpening(p, "opening-door", 0.5)
        close(1.5, moved.openings.first { it.id == "opening-door" }.offsetM)
        val resized = resizeOpening(p, "opening-window", 1.8)
        val win = resized.openings.first { it.id == "opening-window" }
        close(1.8, win.widthM)
        close(2.1, win.offsetM + win.widthM / 2.0) // centre kept
        val flipped = flipOpening(p, "opening-door")
        assertEquals("inward_right", flipped.openings.first { it.id == "opening-door" }.swing)
        try {
            moveOpening(p, "opening-door", 5.0); fail("should refuse to strand door")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("host wall"))
        }
        try {
            resizeOpening(p, "opening-door", 9.0); fail("should refuse oversize")
        } catch (e: IllegalArgumentException) { /* expected */ }
    }

    @Test fun setWallLengthExact() {
        val p = demoProject()
        val next = setWallLength(p, "wall-room1-top", 3.6)
        close(3.6, wallLength(next.walls.first { it.id == "wall-room1-top" }))
        // Neighbour sharing the moved end follows (graph node move).
        val shared = next.walls.first { it.id == "wall-shared" }
        close(3.6, shared.b.x)
    }

    // ------------------------------------------------------- dimensions

    @Test fun associativeDimensionFollowsWallMove() {
        var p = demoProject()
        p = addWallDimension(p, "wall-room1-bottom")
        val dim = p.dimensions.last()
        close(3.0, dimensionLength(p, dim)!!)
        val moved = moveWall(p, "wall-shared", 1.0, 0.0)
        // Room 1 bottom wall stretched by the shared node move: 3 -> 4 m.
        close(4.0, dimensionLength(moved, dim)!!)
    }

    @Test fun gridDimensionAndOrphan() {
        val p = demoProject()
        val overall = p.dimensions.first { it.id == "dim-overall-x" }
        close(7.0, dimensionLength(p, overall)!!)
        try {
            addDimension(
                p, p.activeFloorId,
                DimAnchor(DimAnchorKind.WALL_END, wallId = "no-such-wall", end = 0),
                DimAnchor(DimAnchorKind.POINT, point = Vec2(0.0, 0.0))
            )
            fail("addDimension must refuse unresolvable anchors")
        } catch (e: IllegalArgumentException) { /* expected */ }
    }

    @Test fun orphanedDimensionDetected() {
        var p = demoProject()
        p = addWallDimension(p, "wall-room1-left")
        val stripped = p.copy(walls = p.walls.filter { it.id != "wall-room1-left" })
        assertEquals(1, orphanedDimensions(stripped).size)
    }

    @Test fun nearestDimAnchorPrefersWallEnd() {
        val p = demoProject()
        val anchor = nearestDimAnchor(p, p.activeFloorId, Vec2(0.08, 0.05))
        assertEquals(DimAnchorKind.WALL_END, anchor.kind)
    }

    // -------------------------------------------------------- components

    @Test fun componentInstancesAndTypeEdit() {
        var p = demoProject()
        val before = p.components.size
        p = addComponent(p, p.activeFloorId, "ct-bed", Vec2(1.2, 1.2))
        assertEquals(before + 1, p.components.size)
        val bed = p.components.last()
        p = duplicateComponent(p, bed.id)
        assertEquals(before + 2, p.components.size)
        p = rotateComponent(p, bed.id)
        close(90.0, p.components.first { it.id == bed.id }.rotationDeg)
        val type = p.componentTypes.first { it.id == "ct-bed" }
        val cornersBefore = componentCorners(type, bed)
        p = updateComponentType(p, type.copy(widthM = 1.8))
        val cornersAfter = componentCorners(
            p.componentTypes.first { it.id == "ct-bed" }, bed
        )
        assertTrue(cornersAfter != cornersBefore)
    }

    // -------------------------------------------------------- quantities

    @Test fun quantitiesWithRules() {
        val p = demoProject()
        val q = quantities(p)
        close(29.0, q.totalRoomAreaM2) // 3x3 + 4x5
        assertEquals(2, q.rooms.size)
        val doors = q.openings.first { it.kind == "Doors" }
        assertEquals(1, doors.count)
        close(1.0, doors.totalWidthM)
        val ext = q.wallsByType.first { it.typeId == "wt-ext-300" }
        val part = q.wallsByType.first { it.typeId == "wt-part-100" }
        close(3.0, part.lengthM)
        // Window deduction lands on the external type, door on partition.
        close(1.2 * 1.2, ext.openingDeductionM2)
        close(1.0 * 2.1, part.openingDeductionM2)
        assertTrue(ext.volumeM3 > 0.0)
        assertTrue(q.rules.any { it.contains("centreline") })
        val csv = quantitiesCsv(p)
        assertTrue(csv.contains("# Rule:"))
        assertTrue(csv.contains("Room 1"))
    }

    // ------------------------------------------------------------ sheets

    @Test fun sheetLayoutTrueScale() {
        val p = demoProject()
        val at50 = sheetLayout(p, 50)
        close(20.0, at50.mmPerMetre)
        assertTrue(at50.fits)
        close(140.0, paperMm(7.0, 50))  // 7 m plan = 140 mm at 1:50
        close(70.0, paperMm(7.0, 100))
        val at100 = sheetLayout(p, 100)
        close(10.0, at100.mmPerMetre)
        assertEquals("1:50", at50.scaleLabel)
        // A huge plan honestly reports it does not fit at 1:50.
        val big = p.copy(walls = p.walls.map {
            it.copy(a = Vec2(it.a.x * 10, it.a.y * 10), b = Vec2(it.b.x * 10, it.b.y * 10))
        })
        assertTrue(!sheetLayout(big, 50).fits)
    }

    // ------------------------------------------------------ serialisation

    @Test fun jsonRoundTripProFields() {
        val p = demoProject()
        val restored = projectFromJson(p.toJson())
        assertEquals(p.wallTypes.size, restored.wallTypes.size)
        assertEquals(p.gridAxes.size, restored.gridAxes.size)
        assertEquals(p.dimensions.size, restored.dimensions.size)
        assertEquals(p.components.size, restored.components.size)
        assertEquals("wt-part-100",
            restored.walls.first { it.id == "wall-shared" }.typeId)
        assertEquals("D-01", restored.openings.first { it.id == "opening-door" }.mark)
        assertTrue(validateProject(restored).isEmpty())
    }

    @Test fun jsonV1StillLoads() {
        val v1 = """{"version":1,"id":"old","name":"Old plan","activeFloorId":"f1",
            "floors":[{"id":"f1","name":"Ground","level":0,"elevationM":0}],
            "walls":[{"id":"w1","floorId":"f1","a":{"x":0,"y":0},"b":{"x":4,"y":0}}],
            "openings":[],"rooms":[],"stairs":[],"roofs":[]}"""
        val p = projectFromJson(v1)
        assertEquals(1, p.walls.size)
        assertTrue(p.wallTypes.isNotEmpty())       // defaults filled
        assertTrue(p.componentTypes.isNotEmpty())
        assertTrue(validateProject(p).isEmpty())
    }

    // ------------------------------------------------------------ export

    @Test fun dxfHasProLayers() {
        val dxf = exportDxf(demoProject())
        for (layer in listOf("WALLS", "GRIDS", "DIMENSIONS", "COMPONENTS", "NORTH")) {
            assertTrue("missing $layer", dxf.contains(layer))
        }
        assertTrue(dxf.contains("WALL-EXT-300") || dxf.contains("EXT-300"))
        assertTrue(dxf.contains("D-01"))
    }

    @Test fun ifcHasTypesQuantitiesAndSpaces() {
        val ifc = exportIfc(demoProject())
        assertTrue(ifc.contains("IFCWALLTYPE("))
        assertTrue(ifc.contains("IFCRELDEFINESBYTYPE("))
        assertTrue(ifc.contains("IFCSPACE("))
        assertTrue(ifc.contains("Qto_WallBaseQuantities"))
        assertTrue(ifc.contains("Pset_WallCommon"))
        assertTrue(ifc.contains("IFCDOOR("))
        assertTrue(ifc.contains("IFCWINDOW("))
        assertTrue(ifc.contains("IFCRELFILLSELEMENT("))
        assertTrue(ifc.contains("IFCMATERIAL("))
    }
}
