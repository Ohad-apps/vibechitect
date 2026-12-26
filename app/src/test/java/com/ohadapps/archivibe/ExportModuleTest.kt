package com.ohadapps.vibechitect

import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.RoofType
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.addFloor
import com.ohadapps.vibechitect.core.addRoof
import com.ohadapps.vibechitect.core.addStair
import com.ohadapps.vibechitect.core.demoProject
import com.ohadapps.vibechitect.export.exportDxf
import com.ohadapps.vibechitect.export.exportGltf
import com.ohadapps.vibechitect.export.exportIfc
import com.ohadapps.vibechitect.export.exportSvg
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportModuleTest {

    /** Demo plan + second floor + pitched roof + stairs. */
    private fun fullProject(): Project {
        var p = demoProject()
        p = addStair(p, p.activeFloorId, Vec2(0.5, 0.5))
        p = addFloor(p, copyWalls = true)
        val top = p.floors.maxByOrNull { it.level }!!
        p = addRoof(p, top.id, RoofType.PITCHED)
        return p
    }

    @Test
    fun svgContainsRoomsWallsAndDimensions() {
        val svg = exportSvg(fullProject())
        assertTrue(svg.startsWith("<?xml"))
        assertTrue(svg.contains("<svg"))
        assertTrue(svg.contains("Room 1"))
        assertTrue(svg.contains("Room 2"))
        assertTrue(svg.contains("20.00 m²")) // Room 2 is 4x5
        assertTrue(svg.contains("class=\"wall\""))
        assertTrue(svg.contains(" m</text>")) // a wall dimension
        assertTrue(svg.trimEnd().endsWith("</svg>"))
    }

    @Test
    fun dxfHasLayersAndEntities() {
        val dxf = exportDxf(fullProject())
        for (layer in listOf("WALLS", "DOORS", "WINDOWS", "DIMENSIONS")) {
            assertTrue("missing layer $layer", dxf.contains(layer))
        }
        assertTrue(dxf.contains("LINE"))
        assertTrue(dxf.contains("Room 2"))
        assertTrue(dxf.trimEnd().endsWith("EOF"))
    }

    @Test
    fun ifcHasProjectStoreysAndWalls() {
        val p = fullProject()
        val ifc = exportIfc(p)
        assertTrue(ifc.contains("FILE_SCHEMA(('IFC4'))"))
        assertEquals(1, ifc.split("IFCPROJECT(").size - 1)
        assertEquals(
            p.floors.size, ifc.split("IFCBUILDINGSTOREY(").size - 1
        )
        assertEquals(p.walls.size, ifc.split("IFCWALL(").size - 1)
        assertEquals(
            p.openings.size, ifc.split("IFCOPENINGELEMENT(").size - 1
        )
        assertTrue(ifc.contains("IFCRELVOIDSELEMENT("))
        assertTrue(ifc.trimEnd().endsWith("END-ISO-10303-21;"))
    }

    @Test
    fun gltfIsValidJsonWithMeshes() {
        val json = JSONObject(exportGltf(fullProject()))
        assertEquals("2.0", json.getJSONObject("asset").getString("version"))
        val meshes = json.getJSONArray("meshes")
        assertTrue(meshes.length() >= 3) // walls, roof, stairs
        val names = (0 until meshes.length()).map {
            meshes.getJSONObject(it).getString("name")
        }
        assertTrue(names.containsAll(listOf("Walls", "Roof", "Stairs")))
        val buffer = json.getJSONArray("buffers").getJSONObject(0)
        assertTrue(buffer.getInt("byteLength") > 0)
        assertTrue(
            buffer.getString("uri").startsWith("data:application/octet-stream;base64,")
        )
        // Every accessor references an existing bufferView.
        val views = json.getJSONArray("bufferViews").length()
        val accessors = json.getJSONArray("accessors")
        for (i in 0 until accessors.length()) {
            assertTrue(accessors.getJSONObject(i).getInt("bufferView") < views)
        }
    }

    @Test
    fun exportsSurviveEmptyProject() {
        val p = com.ohadapps.vibechitect.core.newProject("Empty")
        assertTrue(exportSvg(p).contains("</svg>"))
        assertTrue(exportDxf(p).contains("EOF"))
        assertTrue(exportIfc(p).contains("IFCPROJECT("))
        val gltf = JSONObject(exportGltf(p))
        assertEquals(0, gltf.getJSONArray("meshes").length())
    }
}
