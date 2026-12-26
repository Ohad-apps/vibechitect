package com.ohadapps.vibechitect.core

/**
 * Core data model for Vibechitect.
 *
 * All lengths, coordinates and elevations are in metres. Coordinates are
 * plan-view (2D) positions on a floor; a floor's [Floor.elevationM] lifts
 * that plan in 3D. This module is pure Kotlin (plus org.json for
 * serialisation) so it can be unit-tested on the JVM without Android.
 */

/** A 2D point/vector in plan coordinates, in metres. */
data class Vec2(val x: Double, val y: Double)

/** A storey of the building. [level] 0 is the ground floor. */
data class Floor(
    val id: String,
    val name: String,
    val level: Int,
    val elevationM: Double,
    val heightM: Double = 2.8
)

/** A straight wall segment from [a] to [b] on one floor. */
data class Wall(
    val id: String,
    val floorId: String,
    val a: Vec2,
    val b: Vec2,
    val thicknessM: Double = 0.15,
    val heightM: Double = 2.8,
    val layer: String = "Walls"
)

enum class OpeningType { DOOR, WINDOW }

/**
 * A door or window cut into a wall. [offsetM] is the distance from the
 * wall's `a` endpoint to the start of the opening, measured along the wall.
 * [sillM] is the height of the bottom of the opening above the floor
 * (0 for doors). [swing] describes door handing, e.g. "inward_left".
 */
data class Opening(
    val id: String,
    val wallId: String,
    val type: OpeningType,
    val offsetM: Double,
    val widthM: Double,
    val heightM: Double,
    val sillM: Double = 0.0,
    val swing: String = "inward_left"
)

/** A named room outline. [polygon] vertices are in order (either winding). */
data class Room(
    val id: String,
    val floorId: String,
    val name: String,
    val polygon: List<Vec2>,
    val layer: String = "Rooms",
    val groupId: String? = null
)

/**
 * A straight stair flight starting at [origin] on [floorId], rising towards
 * [directionDeg] (0 = +x axis, counter-clockwise). It climbs to the floor
 * above; [risers] is the number of risers in the flight.
 */
data class Stair(
    val id: String,
    val floorId: String,
    val origin: Vec2,
    val widthM: Double = 1.0,
    val lengthM: Double = 3.6,
    val directionDeg: Double = 0.0,
    val risers: Int = 16
)

enum class RoofType { FLAT, PITCHED }

/** A roof over one floor. At most one roof per floor (see [addRoof]). */
data class Roof(
    val id: String,
    val floorId: String,
    val type: RoofType,
    val pitchDeg: Double = 30.0,
    val overhangM: Double = 0.4
)

/**
 * A whole plan. Immutable: every editing operation returns a new [Project]
 * with a refreshed [updatedAt]. [gridM]/[snap] are the editor's grid size
 * (metres) and whether snapping is on.
 */
data class Project(
    val id: String,
    val name: String,
    val floors: List<Floor>,
    val walls: List<Wall>,
    val openings: List<Opening>,
    val rooms: List<Room>,
    val stairs: List<Stair>,
    val roofs: List<Roof>,
    val activeFloorId: String,
    val gridM: Double = 1.0,
    val snap: Boolean = true,
    val autoMerge: Boolean = false,
    val hiddenLayers: Set<String> = emptySet(),
    val lockedLayers: Set<String> = emptySet(),
    val updatedAt: Long = System.currentTimeMillis()
)
