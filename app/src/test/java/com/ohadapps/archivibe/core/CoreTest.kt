package com.ohadapps.vibechitect.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.sqrt

class CoreTest {

    private fun assertIllegalArgument(block: () -> Unit) {
        try {
            block()
            fail("Expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue("Exception message should be clear", !e.message.isNullOrBlank())
        }
    }

    @Test
    fun newProjectHasOneEmptyGroundFloor() {
        val p = newProject("My house")
        assertEquals("My house", p.name)
        assertEquals(1, p.floors.size)
        assertEquals(0, p.floors[0].level)
        assertEquals(0.0, p.floors[0].elevationM, 1e-9)
        assertEquals(p.floors[0].id, p.activeFloorId)
        assertTrue(p.walls.isEmpty())
        assertTrue(p.rooms.isEmpty())
        assertTrue(validateProject(p).isEmpty())
    }

    @Test
    fun addRoomRectCreatesFourWallsAndRoomWithCorrectArea() {
        val base = newProject()
        val floorId = base.activeFloorId
        val p = addRoomRect(base, floorId, x = 1.0, y = 2.0, w = 3.0, h = 4.0)

        assertEquals(4, p.walls.size)
        assertEquals(1, p.rooms.size)
        val room = p.rooms[0]
        assertEquals("Room 1", room.name)
        assertEquals(12.0, roomArea(room), 1e-9)
        // Wall lengths are the room's sides: 3, 4, 3, 4.
        assertEquals(
            listOf(3.0, 4.0, 3.0, 4.0),
            p.walls.map { wallLength(it) }
        )
        assertTrue(p.walls.all { it.floorId == floorId })
        assertTrue(validateProject(p).isEmpty())

        // A second unnamed room gets the next automatic name.
        val p2 = addRoomRect(p, floorId, x = 10.0, y = 0.0, w = 2.0, h = 2.0)
        assertEquals("Room 2", p2.rooms[1].name)
        assertEquals(4.0, roomArea(p2.rooms[1]), 1e-9)
    }

    @Test
    fun addRoomRectRejectsBadDimensionsAndMissingFloor() {
        val base = newProject()
        assertIllegalArgument {
            addRoomRect(base, base.activeFloorId, x = 0.0, y = 0.0, w = 0.0, h = 3.0)
        }
        assertIllegalArgument {
            addRoomRect(base, "no-such-floor", x = 0.0, y = 0.0, w = 3.0, h = 3.0)
        }
    }

    @Test
    fun demoProjectMatchesMockupAndIsValid() {
        val p = demoProject()
        assertEquals(1, p.floors.size)
        assertEquals(2, p.rooms.size)

        val room1 = p.rooms.first { it.name == "Room 1" }
        val room2 = p.rooms.first { it.name == "Room 2" }
        assertEquals(9.0, roomArea(room1), 1e-9)   // 3 x 3
        assertEquals(20.0, roomArea(room2), 1e-9)  // 4 x 5

        val door = p.openings.first { it.type == OpeningType.DOOR }
        assertEquals(1.0, door.widthM, 1e-9)
        // The door is in the wall shared by both rooms (x = 3).
        val doorWall = p.walls.first { it.id == door.wallId }
        assertEquals(3.0, doorWall.a.x, 1e-9)
        assertEquals(3.0, doorWall.b.x, 1e-9)

        assertEquals(1, p.openings.count { it.type == OpeningType.WINDOW })
        assertTrue("Demo should be valid: ${validateProject(p)}", validateProject(p).isEmpty())
    }

    @Test
    fun jsonRoundTripPreservesEverything() {
        var p = demoProject()
        p = addStair(p, p.activeFloorId, Vec2(0.5, 0.5))
        p = addRoof(p, p.activeFloorId, RoofType.PITCHED)
        p = addFloor(p, copyWalls = true)

        val restored = projectFromJson(p.toJson())
        assertEquals(p, restored)
        assertTrue(validateProject(restored).isEmpty())
    }

    @Test
    fun projectFromJsonRejectsGarbageAndFillsDefaults() {
        assertIllegalArgument { projectFromJson("not json") }
        assertIllegalArgument { projectFromJson("""{"openings":[{"id":"o","wallId":"w","type":"PORTAL","offsetM":0,"widthM":1}]}""") }

        val minimal = projectFromJson(
            """{"id":"x","name":"P","activeFloorId":"f1","floors":[{"id":"f1","name":"Ground","level":0,"elevationM":0}]}"""
        )
        assertEquals(1, minimal.floors.size)
        assertEquals(2.8, minimal.floors[0].heightM, 1e-9)
        assertTrue(minimal.walls.isEmpty())
        assertEquals(1.0, minimal.gridM, 1e-9)
        assertTrue(minimal.snap)
    }

    @Test
    fun addOpeningAppliesDoorAndWindowDefaults() {
        val base = newProject()
        var p = addRoomRect(base, base.activeFloorId, 0.0, 0.0, 4.0, 3.0)
        val bottomWall = p.walls.first { it.a.y == 0.0 && it.b.y == 0.0 }

        p = addOpening(p, bottomWall.id, OpeningType.DOOR, offsetM = 0.5, widthM = 0.9)
        val door = p.openings.single()
        assertEquals(2.1, door.heightM, 1e-9)
        assertEquals(0.0, door.sillM, 1e-9)

        val topWall = p.walls.first { it.a.y == 3.0 && it.b.y == 3.0 }
        p = addOpening(p, topWall.id, OpeningType.WINDOW, offsetM = 1.0, widthM = 1.2)
        val window = p.openings.first { it.type == OpeningType.WINDOW }
        assertEquals(1.2, window.heightM, 1e-9)
        assertEquals(0.9, window.sillM, 1e-9)
        assertTrue(validateProject(p).isEmpty())
    }

    @Test
    fun addOpeningRejectsOpeningThatDoesNotFitInWall() {
        val base = newProject()
        val p = addRoomRect(base, base.activeFloorId, 0.0, 0.0, 3.0, 3.0)
        val wall = p.walls[0] // 3 m long

        // Runs past the end of the wall.
        assertIllegalArgument {
            addOpening(p, wall.id, OpeningType.DOOR, offsetM = 2.5, widthM = 1.0)
        }
        // Negative offset / non-positive width / missing wall.
        assertIllegalArgument {
            addOpening(p, wall.id, OpeningType.DOOR, offsetM = -0.1, widthM = 1.0)
        }
        assertIllegalArgument {
            addOpening(p, wall.id, OpeningType.DOOR, offsetM = 0.0, widthM = 0.0)
        }
        assertIllegalArgument {
            addOpening(p, "no-such-wall", OpeningType.DOOR, offsetM = 0.0, widthM = 1.0)
        }
        // Exactly filling the wall is allowed.
        val filled = addOpening(p, wall.id, OpeningType.WINDOW, offsetM = 0.0, widthM = 3.0)
        assertEquals(1, filled.openings.size)
    }

    @Test
    fun addOpeningRejectsOverlapButAllowsTouching() {
        val base = newProject()
        var p = addRoomRect(base, base.activeFloorId, 0.0, 0.0, 4.0, 3.0)
        val wall = p.walls[0] // bottom wall, 4 m
        p = addOpening(p, wall.id, OpeningType.DOOR, offsetM = 1.0, widthM = 1.0)

        assertIllegalArgument {
            addOpening(p, wall.id, OpeningType.WINDOW, offsetM = 1.5, widthM = 1.0)
        }
        assertIllegalArgument {
            addOpening(p, wall.id, OpeningType.WINDOW, offsetM = 0.5, widthM = 1.0)
        }
        // Touching the existing opening's edge is fine.
        val p2 = addOpening(p, wall.id, OpeningType.WINDOW, offsetM = 2.0, widthM = 1.0)
        assertEquals(2, p2.openings.size)
        assertTrue(validateProject(p2).isEmpty())
    }

    @Test
    fun moveWallStretchesNeighbourWallsAndRoom() {
        val base = newProject()
        val p = addRoomRect(base, base.activeFloorId, 0.0, 0.0, 3.0, 3.0)
        val topWall = p.walls.first { it.a.y == 3.0 && it.b.y == 3.0 }

        // SIZE gesture: pull the top wall 1 m up; the room becomes 3 x 4.
        val moved = moveWall(p, topWall.id, dx = 0.0, dy = 1.0)

        val movedTop = moved.walls.first { it.id == topWall.id }
        assertEquals(4.0, movedTop.a.y, 1e-9)
        assertEquals(4.0, movedTop.b.y, 1e-9)

        // Side walls stretched from 3 m to 4 m, bottom wall untouched.
        val sideLengths = moved.walls
            .filter { it.id != topWall.id }
            .map { wallLength(it) }
            .sorted()
        assertEquals(listOf(3.0, 4.0, 4.0), sideLengths)

        assertEquals(12.0, roomArea(moved.rooms.single()), 1e-9)
        assertTrue(moved.rooms.single().polygon.contains(Vec2(3.0, 4.0)))
        assertTrue(moved.rooms.single().polygon.contains(Vec2(0.0, 4.0)))
        assertTrue(validateProject(moved).isEmpty())
    }

    @Test
    fun moveWallSidewaysResizesRoomWidth() {
        val base = newProject()
        val p = addRoomRect(base, base.activeFloorId, 0.0, 0.0, 3.0, 3.0)
        val rightWall = p.walls.first { it.a.x == 3.0 && it.b.x == 3.0 }

        val moved = moveWall(p, rightWall.id, dx = -1.0, dy = 0.0)
        assertEquals(6.0, roomArea(moved.rooms.single()), 1e-9) // 2 x 3
        assertTrue(validateProject(moved).isEmpty())

        assertIllegalArgument { moveWall(p, "no-such-wall", 1.0, 0.0) }
    }

    @Test
    fun bevelCornerChamfersWallsAndRoomPolygon() {
        val base = newProject()
        val p = addRoomRect(base, base.activeFloorId, 0.0, 0.0, 4.0, 4.0)

        val bevelled = bevelCorner(p, base.activeFloorId, Vec2(4.0, 4.0), sizeM = 1.0)

        // 4 original walls (2 shortened) + 1 diagonal.
        assertEquals(5, bevelled.walls.size)
        val diagonal = bevelled.walls.first {
            (it.a == Vec2(4.0, 3.0) && it.b == Vec2(3.0, 4.0)) ||
                (it.a == Vec2(3.0, 4.0) && it.b == Vec2(4.0, 3.0))
        }
        assertEquals(sqrt(2.0), wallLength(diagonal), 1e-9)
        // No wall end remains at the old corner.
        assertTrue(bevelled.walls.none { it.a == Vec2(4.0, 4.0) || it.b == Vec2(4.0, 4.0) })

        val room = bevelled.rooms.single()
        assertEquals(5, room.polygon.size)
        assertTrue(room.polygon.contains(Vec2(4.0, 3.0)))
        assertTrue(room.polygon.contains(Vec2(3.0, 4.0)))
        assertEquals(15.5, roomArea(room), 1e-9) // 16 - 0.5 chamfer triangle
        assertTrue(validateProject(bevelled).isEmpty())
    }

    @Test
    fun bevelCornerRejectsMissingCornerAndOversize() {
        val base = newProject()
        val p = addRoomRect(base, base.activeFloorId, 0.0, 0.0, 4.0, 4.0)

        assertIllegalArgument {
            bevelCorner(p, base.activeFloorId, Vec2(2.0, 2.0), sizeM = 1.0)
        }
        assertIllegalArgument {
            bevelCorner(p, base.activeFloorId, Vec2(4.0, 4.0), sizeM = 4.0)
        }
        assertIllegalArgument {
            bevelCorner(p, base.activeFloorId, Vec2(4.0, 4.0), sizeM = 0.0)
        }
    }

    @Test
    fun addFloorCopiesWallsAndOpeningsAndBecomesActive() {
        val demo = demoProject()
        val p = addFloor(demo, copyWalls = true)

        assertEquals(2, p.floors.size)
        val newFloor = p.floors[1]
        assertEquals(1, newFloor.level)
        assertEquals(2.8, newFloor.elevationM, 1e-9)
        assertEquals(newFloor.id, p.activeFloorId)

        assertEquals(demo.walls.size * 2, p.walls.size)
        assertEquals(demo.openings.size * 2, p.openings.size)
        val copiedWalls = p.walls.filter { it.floorId == newFloor.id }
        assertEquals(demo.walls.size, copiedWalls.size)
        // Copies get fresh ids.
        assertTrue(copiedWalls.none { copy -> demo.walls.any { it.id == copy.id } })
        assertTrue(validateProject(p).isEmpty())

        // Without copying, the new floor starts empty.
        val p2 = addFloor(p, copyWalls = false)
        assertEquals(3, p2.floors.size)
        assertEquals(2, p2.floors[2].level)
        assertEquals(5.6, p2.floors[2].elevationM, 1e-9)
        assertEquals(p.walls.size, p2.walls.size)
        assertTrue(p2.walls.none { it.floorId == p2.activeFloorId })
    }

    @Test
    fun addRoofReplacesExistingAndAddStairUsesDefaults() {
        var p = demoProject()
        p = addRoof(p, p.activeFloorId, RoofType.FLAT)
        assertEquals(1, p.roofs.size)
        assertEquals(0.0, p.roofs[0].pitchDeg, 1e-9)

        p = addRoof(p, p.activeFloorId, RoofType.PITCHED)
        assertEquals(1, p.roofs.size)
        assertEquals(RoofType.PITCHED, p.roofs[0].type)
        assertEquals(30.0, p.roofs[0].pitchDeg, 1e-9)

        p = addStair(p, p.activeFloorId, Vec2(1.0, 1.0))
        assertEquals(1, p.stairs.size)
        assertEquals(Vec2(1.0, 1.0), p.stairs[0].origin)
        assertEquals(16, p.stairs[0].risers)
        assertTrue(validateProject(p).isEmpty())

        assertIllegalArgument { addRoof(p, "no-such-floor", RoofType.FLAT) }
        assertIllegalArgument { addStair(p, "no-such-floor", Vec2(0.0, 0.0)) }
    }

    @Test
    fun deleteWallAlsoDeletesItsOpeningsAndDeleteRoomKeepsWalls() {
        val demo = demoProject()
        val doorWallId = demo.openings.first { it.type == OpeningType.DOOR }.wallId

        val withoutWall = deleteWall(demo, doorWallId)
        assertEquals(demo.walls.size - 1, withoutWall.walls.size)
        assertTrue(withoutWall.openings.none { it.wallId == doorWallId })
        assertEquals(1, withoutWall.openings.size) // the window remains

        val withoutRoom = deleteRoom(demo, demo.rooms[0].id)
        assertEquals(1, withoutRoom.rooms.size)
        assertEquals(demo.walls.size, withoutRoom.walls.size)

        assertIllegalArgument { deleteWall(demo, "no-such-wall") }
        assertIllegalArgument { deleteRoom(demo, "no-such-room") }
    }

    @Test
    fun validateProjectCatchesZeroLengthWall() {
        val base = newProject()
        val broken = base.copy(
            walls = listOf(
                Wall(
                    id = "w-zero", floorId = base.activeFloorId,
                    a = Vec2(1.0, 1.0), b = Vec2(1.0, 1.0)
                )
            )
        )
        val problems = validateProject(broken)
        assertTrue(
            "Expected a zero-length problem, got: $problems",
            problems.any { it.contains("zero length") }
        )
    }

    @Test
    fun validateProjectCatchesDanglingReferencesAndBadOpenings() {
        val base = newProject()
        val wall = Wall(
            id = "w1", floorId = base.activeFloorId,
            a = Vec2(0.0, 0.0), b = Vec2(2.0, 0.0)
        )
        val broken = base.copy(
            walls = listOf(wall),
            openings = listOf(
                Opening(
                    id = "o-past-end", wallId = "w1", type = OpeningType.DOOR,
                    offsetM = 1.5, widthM = 1.0, heightM = 2.1
                ),
                Opening(
                    id = "o-no-wall", wallId = "missing", type = OpeningType.WINDOW,
                    offsetM = 0.0, widthM = 1.0, heightM = 1.2, sillM = 0.9
                )
            ),
            rooms = listOf(
                Room(
                    id = "r1", floorId = "missing-floor", name = "Nowhere",
                    polygon = listOf(Vec2(0.0, 0.0), Vec2(1.0, 0.0), Vec2(1.0, 1.0))
                )
            )
        )
        val problems = validateProject(broken)
        assertTrue(problems.any { it.contains("o-past-end") })
        assertTrue(problems.any { it.contains("o-no-wall") })
        assertTrue(problems.any { it.contains("r1") })
    }

    @Test
    fun snapValueSnapsOnlyWhenEnabled() {
        assertEquals(2.0, snapValue(1.6, gridM = 1.0, enabled = true), 1e-9)
        assertEquals(1.5, snapValue(1.4, gridM = 0.5, enabled = true), 1e-9)
        assertEquals(-1.0, snapValue(-1.4, gridM = 1.0, enabled = true), 1e-9)
        assertEquals(1.6, snapValue(1.6, gridM = 1.0, enabled = false), 1e-9)
        assertEquals(1.6, snapValue(1.6, gridM = 0.0, enabled = true), 1e-9)
    }

    @Test
    fun nearestWallAndCornerRespectFloorAndMaxDistance() {
        val demo = demoProject()
        val floorId = demo.activeFloorId

        // Just above Room 1's bottom wall.
        val wall = nearestWall(demo, floorId, Vec2(1.5, 0.2), maxDistM = 0.5)
        assertNotNull(wall)
        assertEquals(0.0, wall!!.a.y, 1e-9)
        assertEquals(0.0, wall.b.y, 1e-9)

        // Too far from every wall, and wrong floor.
        assertNull(nearestWall(demo, floorId, Vec2(1.5, 1.5), maxDistM = 0.5))
        assertNull(nearestWall(demo, "no-such-floor", Vec2(1.5, 0.2), maxDistM = 0.5))

        val corner = nearestCorner(demo, floorId, Vec2(3.1, 2.9), maxDistM = 0.5)
        assertEquals(Vec2(3.0, 3.0), corner)
        assertNull(nearestCorner(demo, floorId, Vec2(1.5, 1.5), maxDistM = 0.5))
    }

    @Test
    fun addWallRejectsZeroLength() {
        val base = newProject()
        assertIllegalArgument {
            addWall(base, base.activeFloorId, Vec2(1.0, 1.0), Vec2(1.0, 1.0))
        }
        val p = addWall(base, base.activeFloorId, Vec2(0.0, 0.0), Vec2(3.0, 4.0))
        assertEquals(5.0, wallLength(p.walls.single()), 1e-9)
    }

    @Test
    fun addRoomRectReusesSharedWallInsteadOfDuplicating() {
        var p = newProject()
        p = addRoomRect(p, p.activeFloorId, 0.0, 0.0, 3.0, 3.0)
        assertEquals(4, p.walls.size)
        // Second room directly to the right shares the x=3 edge exactly.
        p = addRoomRect(p, p.activeFloorId, 3.0, 0.0, 4.0, 3.0)
        assertEquals(2, p.rooms.size)
        assertEquals(7, p.walls.size)
        assertTrue(validateProject(p).isEmpty())
    }

    @Test
    fun addWallRejectsExactDuplicateEitherDirection() {
        var p = newProject()
        p = addWall(p, p.activeFloorId, Vec2(0.0, 0.0), Vec2(3.0, 0.0))
        assertIllegalArgument {
            addWall(p, p.activeFloorId, Vec2(0.0, 0.0), Vec2(3.0, 0.0))
        }
        assertIllegalArgument {
            addWall(p, p.activeFloorId, Vec2(3.0, 0.0), Vec2(0.0, 0.0))
        }
    }

    @Test
    fun moveWallRejectsCollapsingNeighbour() {
        var p = newProject()
        p = addRoomRect(p, p.activeFloorId, 0.0, 0.0, 3.0, 3.0)
        val right = p.walls.first { it.a == Vec2(3.0, 0.0) && it.b == Vec2(3.0, 3.0) }
        // Dragging the right wall onto the left wall collapses top/bottom.
        assertIllegalArgument { moveWall(p, right.id, -3.0, 0.0) }
        // A sane move still works.
        val moved = moveWall(p, right.id, 1.0, 0.0)
        assertTrue(validateProject(moved).isEmpty())
    }

    @Test
    fun moveWallRejectsLeavingOpeningPastWallEnd() {
        var p = newProject()
        p = addRoomRect(p, p.activeFloorId, 0.0, 0.0, 3.0, 3.0)
        val bottom = p.walls.first { it.a == Vec2(0.0, 0.0) && it.b == Vec2(3.0, 0.0) }
        p = addOpening(p, bottom.id, OpeningType.DOOR, offsetM = 2.0, widthM = 1.0)
        val right = p.walls.first { it.a == Vec2(3.0, 0.0) && it.b == Vec2(3.0, 3.0) }
        // Shrinking the room to 2 m wide strands the door past the wall end.
        assertIllegalArgument { moveWall(p, right.id, -1.0, 0.0) }
    }

    @Test
    fun validateProjectCatchesDuplicateWallsAndBowTieRoom() {
        val demo = demoProject()
        val duplicated = demo.copy(walls = demo.walls + demo.walls.first().copy(id = "wall-dup"))
        assertTrue(validateProject(duplicated).any { it.contains("same segment") })

        val bowTie = demo.copy(
            rooms = listOf(
                Room(
                    id = "room-bowtie", floorId = demo.activeFloorId, name = "Bow tie",
                    polygon = listOf(
                        Vec2(0.0, 0.0), Vec2(2.0, 2.0), Vec2(2.0, 0.0), Vec2(0.0, 2.0)
                    )
                )
            )
        )
        assertTrue(validateProject(bowTie).any { it.contains("intersects itself") })
        // The untouched demo stays valid (adjacent edges are not crossings).
        assertTrue(validateProject(demo).isEmpty())
    }

    @Test
    fun addCircleRoomBuildsRingWallsAndValidRoom() {
        var p = newProject()
        p = addRoomRect(p, p.activeFloorId, 0.0, 0.0, 3.0, 3.0)
        p = addCircleRoom(p, p.activeFloorId, Vec2(8.0, 4.0), radiusM = 2.0)
        assertEquals(2, p.rooms.size)
        assertEquals("Room 2", p.rooms.last().name)
        assertEquals(4 + 16, p.walls.size)
        // Inscribed 16-gon area is just under pi*r^2 = 12.57.
        val area = roomArea(p.rooms.last())
        assertTrue(area in 12.0..12.57)
        assertTrue(validateProject(p).isEmpty())
        assertIllegalArgument {
            addCircleRoom(p, p.activeFloorId, Vec2(0.0, 0.0), radiusM = 0.0)
        }
        assertIllegalArgument {
            addCircleRoom(p, p.activeFloorId, Vec2(0.0, 0.0), radiusM = 1.0, segments = 4)
        }
    }
}
