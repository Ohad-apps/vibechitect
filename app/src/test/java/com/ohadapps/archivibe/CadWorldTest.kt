package com.ohadapps.vibechitect

import com.ohadapps.vibechitect.ai.ActionLog
import com.ohadapps.vibechitect.ai.Actor
import com.ohadapps.vibechitect.ai.applyAiActions
import com.ohadapps.vibechitect.ai.describeWorld
import com.ohadapps.vibechitect.ai.localParseCommand
import com.ohadapps.vibechitect.ai.resolveCompassWall
import com.ohadapps.vibechitect.core.Room
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.addRoomRect
import com.ohadapps.vibechitect.core.alignRooms
import com.ohadapps.vibechitect.core.AlignMode
import com.ohadapps.vibechitect.core.autoMergeHiddenWallIds
import com.ohadapps.vibechitect.core.demoProject
import com.ohadapps.vibechitect.core.mergeRooms
import com.ohadapps.vibechitect.core.moveRoom
import com.ohadapps.vibechitect.core.newProject
import com.ohadapps.vibechitect.core.offsetRoom
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.setAutoMerge
import com.ohadapps.vibechitect.core.snapPoint
import com.ohadapps.vibechitect.core.SnapKind
import com.ohadapps.vibechitect.core.splitRoom
import com.ohadapps.vibechitect.core.splitWall
import com.ohadapps.vibechitect.core.unionPolygons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CadWorldTest {

    @Test fun unionOfDifferentSizedNeighboursIsStepped() {
        val a = listOf(Vec2(0.0,0.0), Vec2(3.0,0.0), Vec2(3.0,3.0), Vec2(0.0,3.0))
        val b = listOf(Vec2(3.0,0.0), Vec2(7.0,0.0), Vec2(7.0,5.0), Vec2(3.0,5.0))
        val union = unionPolygons(listOf(a, b))!!
        val area = roomArea(Room("u", "f", "u", union))
        assertEquals(9.0 + 20.0, area, 1e-6)
        // Stepped outline: the notch corner (3,3) survives, shared border gone.
        assertTrue(union.any { it.x == 3.0 && it.y == 3.0 })
        assertEquals(6, union.size)
    }

    @Test fun mergeRoomsRemovesSharedWallAndKeepsArea() {
        val p = demoProject()
        val merged = mergeRooms(p, listOf("room-1", "room-2"))
        assertEquals(1, merged.rooms.size)
        assertEquals(29.0, roomArea(merged.rooms.first()), 1e-6)
        assertTrue(merged.walls.none { it.id == "wall-shared" })
        // Door was in the shared wall, so it is gone; window survives.
        assertEquals(1, merged.openings.size)
    }

    @Test fun mergeRejectsNonTouchingRooms() {
        var p = newProject()
        p = addRoomRect(p, p.activeFloorId, 0.0, 0.0, 3.0, 3.0)
        p = addRoomRect(p, p.activeFloorId, 10.0, 10.0, 3.0, 3.0)
        try {
            mergeRooms(p, p.rooms.map { it.id })
            fail("expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("do not touch"))
        }
    }

    @Test fun autoMergeHidesSharedWallAndRoomsStillMoveApart() {
        var p = setAutoMerge(demoProject(), true)
        assertTrue("wall-shared" in autoMergeHiddenWallIds(p, p.activeFloorId))
        p = moveRoom(p, "room-1", -2.0, 0.0)
        val room1 = p.rooms.first { it.id == "room-1" }
        assertEquals(-2.0, room1.polygon.minOf { it.x }, 1e-9)
        // Neighbour kept its shared wall; moved room got its own.
        assertTrue(p.walls.any { it.id == "wall-shared" })
        assertTrue(autoMergeHiddenWallIds(p, p.activeFloorId).isEmpty())
    }

    @Test fun compassWallResolution() {
        val p = demoProject()
        val north = resolveCompassWall(p, "Room 1", "north")
        assertEquals("wall-room1-top", north.id)
        val east = resolveCompassWall(p, "room1", "east")
        assertEquals("wall-shared", east.id)
        try {
            resolveCompassWall(p, "Room 9", "north")
            fail("expected rejection")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Room 1"))
        }
    }

    @Test fun localParseCompassHebrewAndEnglish() {
        val p = demoProject()
        val en = localParseCommand("add a window on the north wall of room 1", p)!!
        assertEquals("add_window", en.first().action)
        assertEquals("north", en.first().text["direction"])
        val he = localParseCommand("הוסף חלון בקיר הצפוני של חדר 1", p)!!
        assertEquals("north", he.first().text["direction"])
        val applied = applyAiActions(p, en)
        assertTrue(applied.isSuccess)
        assertTrue(applied.getOrThrow().openings.any { it.wallId == "wall-room1-top" })
    }

    @Test fun localParseMergeAndAiMerge() {
        val p = demoProject()
        val actions = localParseCommand("merge room 1 and room 2", p)!!
        assertEquals("merge_rooms", actions.first().action)
        val merged = applyAiActions(p, actions).getOrThrow()
        assertEquals(1, merged.rooms.size)
    }

    @Test fun worldSummaryHasCompassIdsAndLog() {
        val log = ActionLog()
        log.record(Actor.USER, "Room 3x3m")
        log.record(Actor.AGENT, "Proposed window")
        val world = describeWorld(demoProject(), log,
            listOf(Vec2(2.0, 4.0), Vec2(8.0, 6.0)))
        assertTrue(world.contains("north: wall id=wall-room1-top"))
        assertTrue(world.contains("RECENT ACTIONS"))
        assertTrue(world.contains("[user] Room 3x3m"))
        assertTrue(world.contains("VIBE SKETCH MARKED REGION"))
    }

    @Test fun cadOpsSplitOffsetAlignSnap() {
        var p = demoProject()
        p = splitRoom(p, "room-2")
        assertEquals(3, p.rooms.size)
        val room = p.rooms.first { it.id == "room-1" }
        val bigger = offsetRoom(p, "room-1", 0.5)
        assertEquals(16.0, roomArea(bigger.rooms.first { it.id == "room-1" }), 1e-6)
        assertEquals(9.0, roomArea(room), 1e-6)
        val aligned = alignRooms(demoProject(), listOf("room-1", "room-2"), AlignMode.TOP)
        assertEquals(5.0, aligned.rooms.first { it.id == "room-1" }.polygon.maxOf { it.y }, 1e-9)
        val split = splitWall(demoProject(), "wall-room2-right")
        assertEquals(9, split.walls.size)
        val snap = snapPoint(demoProject(), demoProject().activeFloorId, Vec2(3.05, 2.95))
        assertEquals(SnapKind.ENDPOINT, snap.kind)
    }
}
