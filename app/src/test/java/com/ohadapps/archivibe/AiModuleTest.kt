package com.ohadapps.vibechitect

import com.ohadapps.vibechitect.ai.AiAction
import com.ohadapps.vibechitect.ai.applyAiActions
import com.ohadapps.vibechitect.ai.buildSystemPrompt
import com.ohadapps.vibechitect.ai.describeActions
import com.ohadapps.vibechitect.ai.localParseCommand
import com.ohadapps.vibechitect.ai.parseAiJson
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.RoofType
import com.ohadapps.vibechitect.core.addRoomRect
import com.ohadapps.vibechitect.core.demoProject
import com.ohadapps.vibechitect.core.newProject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiModuleTest {

    private fun emptyPlan(): Project = newProject("Test")

    private fun planWithRoom(): Project {
        val p = emptyPlan()
        return addRoomRect(p, p.activeFloorId, 0.0, 0.0, 4.0, 5.0, "Room 1")
    }

    @Test
    fun parseEnvelope() {
        val result = parseAiJson(
            """{"actions":[{"action":"create_room","args":{"x":0,"y":0,"w":4,"h":5},""" +
                """"text":{"name":"Room 2"}}]}"""
        )
        val actions = result.getOrThrow()
        assertEquals(1, actions.size)
        assertEquals("create_room", actions[0].action)
        assertEquals(4.0, actions[0].args.getValue("w"), 0.0)
        assertEquals("Room 2", actions[0].text["name"])
    }

    @Test
    fun parseBareArrayAndCodeFence() {
        val bare = parseAiJson("""[{"action":"add_floor","args":{"copy":1}}]""")
        assertEquals("add_floor", bare.getOrThrow()[0].action)

        val fenced = parseAiJson(
            "Here you go:\n```json\n{\"actions\":[{\"action\":\"add_roof\"," +
                "\"args\":{\"pitched\":1}}]}\n```"
        )
        assertEquals("add_roof", fenced.getOrThrow()[0].action)
    }

    @Test
    fun parseRejectsUnknownActionAndBadValues() {
        assertTrue(parseAiJson("""{"actions":[{"action":"fly"}]}""").isFailure)
        assertTrue(
            parseAiJson(
                """{"actions":[{"action":"create_room","args":{"w":-4,"h":5}}]}"""
            ).isFailure
        )
        assertTrue(
            parseAiJson(
                """{"actions":[{"action":"create_room","args":{"w":4000,"h":5}}]}"""
            ).isFailure
        )
        assertTrue(parseAiJson("not json at all").isFailure)
        assertTrue(parseAiJson("""{"actions":[]}""").isFailure)
    }

    @Test
    fun applyCreateRoomAndCentredDoor() {
        val p = planWithRoom()
        val actions = listOf(
            AiAction(
                "create_room",
                mapOf("x" to 4.0, "y" to 0.0, "w" to 3.0, "h" to 3.0),
                mapOf("name" to "Room 2")
            ),
            // Wall #0 of the active floor is Room 1's bottom wall, 4 m long.
            AiAction("add_door", mapOf("wall_index" to 0.0, "width" to 1.0))
        )
        val result = applyAiActions(p, actions).getOrThrow()
        assertEquals(2, result.rooms.size)
        val door = result.openings.single { it.type == OpeningType.DOOR }
        assertEquals(1.5, door.offsetM, 1e-9) // centred: (4 - 1) / 2
    }

    @Test
    fun applyIsTransactionalOnFailure() {
        val p = planWithRoom()
        val actions = listOf(
            AiAction("add_floor", mapOf("copy" to 1.0)),
            AiAction("delete_wall", mapOf("wall_index" to 999.0))
        )
        val result = applyAiActions(p, actions)
        assertTrue(result.isFailure)
        // Original untouched: still one floor, four walls.
        assertEquals(1, p.floors.size)
        assertEquals(4, p.walls.size)
    }

    @Test
    fun applyFloorRoofStairs() {
        val p = planWithRoom()
        val result = applyAiActions(
            p,
            listOf(
                AiAction("add_floor", mapOf("copy" to 1.0)),
                AiAction("add_roof", mapOf("pitched" to 1.0)),
                AiAction("add_stairs", mapOf("x" to 0.5, "y" to 0.5))
            )
        ).getOrThrow()
        assertEquals(2, result.floors.size)
        assertEquals(RoofType.PITCHED, result.roofs.single().type)
        assertEquals(1, result.stairs.size)
    }

    @Test
    fun describeActionsIsReadable() {
        val text = describeActions(
            listOf(
                AiAction(
                    "create_room",
                    mapOf("x" to 0.0, "y" to 0.0, "w" to 4.0, "h" to 5.0),
                    mapOf("name" to "Room 2")
                ),
                AiAction("add_roof", mapOf("pitched" to 1.0))
            )
        )
        assertTrue(text.contains("Room 2"))
        assertTrue(text.contains("4.00×5.00"))
        assertTrue(text.contains("pitched roof"))
    }

    @Test
    fun localParseEnglishRoom() {
        val actions = localParseCommand("create a square 4x5 meters", emptyPlan())
        assertNotNull(actions)
        val a = actions!!.single()
        assertEquals("create_room", a.action)
        assertEquals(4.0, a.args.getValue("w"), 0.0)
        assertEquals(5.0, a.args.getValue("h"), 0.0)
    }

    @Test
    fun localParseHebrewRoom() {
        val actions = localParseCommand("צור חדר 3 על 4", emptyPlan())
        val a = actions!!.single()
        assertEquals("create_room", a.action)
        assertEquals(3.0, a.args.getValue("w"), 0.0)
        assertEquals(4.0, a.args.getValue("h"), 0.0)
        assertTrue(a.text.getValue("name").startsWith("חדר"))
    }

    @Test
    fun localParseDoorCutAndHebrewDoor() {
        val p = planWithRoom()
        val en = localParseCommand("cut 1m in the middle for door", p)!!.single()
        assertEquals("add_door", en.action)
        assertEquals(1.0, en.args.getValue("width"), 0.0)
        assertNull(en.args["offset"]) // centred

        val he = localParseCommand("הוסף דלת", p)!!.single()
        assertEquals("add_door", he.action)

        val win = localParseCommand("add window", p)!!.single()
        assertEquals("add_window", win.action)
    }

    @Test
    fun localParseBuildingOpsHebrewAndEnglish() {
        val p = planWithRoom()
        val he = localParseCommand("הוסף קומה עם גג משופע ומדרגות", p)!!
        assertEquals(
            listOf("add_floor", "add_roof", "add_stairs"), he.map { it.action }
        )
        assertEquals(1.0, he[1].args.getValue("pitched"), 0.0)

        val en = localParseCommand("add floor", p)!!.single()
        assertEquals("add_floor", en.action)

        // And the parsed batch actually applies.
        assertTrue(applyAiActions(p, he).isSuccess)
    }

    @Test
    fun localParseUnknownReturnsNull() {
        assertNull(localParseCommand("what is the meaning of life", planWithRoom()))
        assertNull(localParseCommand("", planWithRoom()))
        // Door with no walls to cut into: not understood, not guessed.
        assertNull(localParseCommand("הוסף דלת", emptyPlan()))
    }

    @Test
    fun systemPromptDescribesModelAndSchema() {
        val prompt = buildSystemPrompt(demoProject())
        assertTrue(prompt.contains("create_room"))
        assertTrue(prompt.contains("JSON ONLY"))
        assertTrue(prompt.contains("Room 2"))
        assertTrue(prompt.contains("north: wall id="))
        assertTrue(prompt.contains("len="))
    }
}
