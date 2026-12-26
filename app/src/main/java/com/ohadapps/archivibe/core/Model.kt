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

/** A straight wall segment from [a] to [b] on one floor. [typeId] references a [WallType]. */
data class Wall(
    val id: String,
    val floorId: String,
    val a: Vec2,
    val b: Vec2,
    val thicknessM: Double = 0.15,
    val heightM: Double = 2.8,
    val layer: String = "Walls",
    val typeId: String? = null
)

/** One layer of a composite wall build-up (exterior to interior). */
data class WallLayer(
    val name: String,
    val material: String,
    val thicknessM: Double,
    val function: String = "structure" // structure|insulation|membrane|finish|air
)

/**
 * A wall type: ordered composite layers, total thickness, material, colour
 * and performance flags. Editing a type updates every wall instance.
 */
data class WallType(
    val id: String,
    val name: String,
    val layers: List<WallLayer>,
    val colorArgb: Long = 0xFF475569,
    val external: Boolean = false,
    val loadBearing: Boolean = false,
    val fireRating: String = ""
) {
    val thicknessM: Double get() = layers.sumOf { it.thicknessM }
    val materialSummary: String get() = layers.joinToString(" + ") { it.material }
}

/** A datum grid axis: vertical line x=[positionM] labelled A/B/C, or horizontal y labelled 1/2/3. */
data class GridAxis(
    val id: String,
    val label: String,
    val vertical: Boolean,
    val positionM: Double
)

enum class DimAnchorKind { WALL_END, WALL_MID, OPENING_CENTER, GRID, POINT }

/**
 * One end of an associative dimension, bound to model geometry so the
 * dimension follows edits. WALL_END uses [end] 0=a, 1=b. GRID resolves to
 * the axis line at the other anchor's coordinate. POINT is a free point.
 */
data class DimAnchor(
    val kind: DimAnchorKind,
    val wallId: String? = null,
    val end: Int = 0,
    val openingId: String? = null,
    val gridId: String? = null,
    val point: Vec2? = null
)

/** Associative linear dimension between two anchors, drawn [offsetM] to the left of a->b. */
data class Dimension(
    val id: String,
    val floorId: String,
    val anchorA: DimAnchor,
    val anchorB: DimAnchor,
    val offsetM: Double = 0.6,
    val arrows: Boolean = true
)

enum class ComponentKind { COLUMN, STAIR, TABLE, SOFA, BED, WC, SINK, DESK, SHELF }

/** A library component type (block definition) with footprint and height. */
data class ComponentType(
    val id: String,
    val name: String,
    val kind: ComponentKind,
    val widthM: Double,
    val depthM: Double,
    val heightM: Double = 0.9,
    val colorArgb: Long = 0xFF64748B
)

/** A placed instance of a [ComponentType]; editing the type updates all instances. */
data class ComponentInstance(
    val id: String,
    val typeId: String,
    val floorId: String,
    val at: Vec2,
    val rotationDeg: Double = 0.0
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
    val swing: String = "inward_left",
    val mark: String = "",
    val fireRating: String = ""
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
    val wallTypes: List<WallType> = defaultWallTypes(),
    val gridAxes: List<GridAxis> = emptyList(),
    val dimensions: List<Dimension> = emptyList(),
    val componentTypes: List<ComponentType> = defaultComponentTypes(),
    val components: List<ComponentInstance> = emptyList(),
    /** Project north rotation in degrees clockwise from plan +Y. */
    val northDeg: Double = 0.0,
    /** Sheet scale denominator for PDF sheets (50 = 1:50). */
    val sheetScale: Int = 50,
    val updatedAt: Long = System.currentTimeMillis()
)
