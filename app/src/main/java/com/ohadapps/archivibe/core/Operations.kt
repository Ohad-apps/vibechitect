package com.ohadapps.vibechitect.core

import java.util.UUID
import kotlin.math.atan2
import kotlin.math.max

private fun newId(prefix: String): String = "$prefix-${UUID.randomUUID()}"

private fun Project.touched(): Project = copy(updatedAt = System.currentTimeMillis())

private fun Project.requireFloor(floorId: String): Floor =
    floors.firstOrNull { it.id == floorId }
        ?: throw IllegalArgumentException("Floor not found: $floorId")

private fun requireFinite(value: Double, what: String) {
    require(value.isFinite()) { "$what must be a finite number, was $value" }
}

private fun requireFinitePoint(point: Vec2, what: String) {
    require(point.isFinitePoint()) { "$what must have finite coordinates, was $point" }
}

/** A new project with a single empty ground floor. */
fun newProject(name: String = "Untitled plan"): Project {
    val floor = Floor(id = newId("floor"), name = "Ground floor", level = 0, elevationM = 0.0)
    return Project(
        id = newId("project"),
        name = name.ifBlank { "Untitled plan" },
        floors = listOf(floor),
        walls = emptyList(),
        openings = emptyList(),
        rooms = emptyList(),
        stairs = emptyList(),
        roofs = emptyList(),
        activeFloorId = floor.id
    )
}

/**
 * The demo plan from the mockup: "Room 1" is 3x3 m and "Room 2" is 4x5 m,
 * side by side sharing part of a wall, with a 1 m door in the shared wall
 * and a window in Room 2's far wall.
 *
 * Layout (metres): Room 1 spans (0,0)-(3,3); Room 2 spans (3,0)-(7,5).
 * The shared wall (3,0)-(3,3) is split from the rest of Room 2's left wall
 * (3,3)-(3,5) so no two walls overlap.
 */
fun demoProject(): Project {
    val floor = Floor(id = "floor-1", name = "Ground floor", level = 0, elevationM = 0.0)

    fun wall(id: String, ax: Double, ay: Double, bx: Double, by: Double) =
        Wall(
            id = id, floorId = floor.id, a = Vec2(ax, ay), b = Vec2(bx, by),
            thicknessM = 0.30, typeId = "wt-ext-300"
        )

    val sharedWall = wall("wall-shared", 3.0, 0.0, 3.0, 3.0)
        .copy(thicknessM = 0.10, typeId = "wt-part-100")
    val windowWall = wall("wall-room2-top", 3.0, 5.0, 7.0, 5.0)
    val walls = listOf(
        wall("wall-room1-bottom", 0.0, 0.0, 3.0, 0.0),
        wall("wall-room1-left", 0.0, 0.0, 0.0, 3.0),
        wall("wall-room1-top", 0.0, 3.0, 3.0, 3.0),
        sharedWall,
        wall("wall-room2-left-upper", 3.0, 3.0, 3.0, 5.0),
        wall("wall-room2-bottom", 3.0, 0.0, 7.0, 0.0),
        wall("wall-room2-right", 7.0, 0.0, 7.0, 5.0),
        windowWall
    )

    val rooms = listOf(
        Room(
            id = "room-1", floorId = floor.id, name = "Room 1",
            polygon = listOf(Vec2(0.0, 0.0), Vec2(3.0, 0.0), Vec2(3.0, 3.0), Vec2(0.0, 3.0))
        ),
        Room(
            id = "room-2", floorId = floor.id, name = "Room 2",
            polygon = listOf(Vec2(3.0, 0.0), Vec2(7.0, 0.0), Vec2(7.0, 5.0), Vec2(3.0, 5.0))
        )
    )

    val openings = listOf(
        Opening(
            id = "opening-door", wallId = sharedWall.id, type = OpeningType.DOOR,
            offsetM = 1.0, widthM = 1.0, heightM = 2.1, sillM = 0.0,
            mark = "D-01", fireRating = "EI 30"
        ),
        Opening(
            id = "opening-window", wallId = windowWall.id, type = OpeningType.WINDOW,
            offsetM = 1.5, widthM = 1.2, heightM = 1.2, sillM = 0.9, mark = "W-01"
        )
    )

    return Project(
        id = "demo",
        name = "Demo plan",
        floors = listOf(floor),
        walls = walls,
        openings = openings,
        rooms = rooms,
        stairs = emptyList(),
        roofs = emptyList(),
        activeFloorId = floor.id,
        gridAxes = listOf(
            GridAxis("grid-a", "A", vertical = true, positionM = 0.0),
            GridAxis("grid-b", "B", vertical = true, positionM = 3.0),
            GridAxis("grid-c", "C", vertical = true, positionM = 7.0),
            GridAxis("grid-1", "1", vertical = false, positionM = 0.0),
            GridAxis("grid-2", "2", vertical = false, positionM = 3.0),
            GridAxis("grid-3", "3", vertical = false, positionM = 5.0)
        ),
        dimensions = listOf(
            Dimension(
                "dim-overall-x", floor.id,
                DimAnchor(DimAnchorKind.GRID, gridId = "grid-a"),
                DimAnchor(DimAnchorKind.GRID, gridId = "grid-c"),
                offsetM = -0.9
            ),
            Dimension(
                "dim-room1-north", floor.id,
                DimAnchor(DimAnchorKind.WALL_END, wallId = "wall-room1-top", end = 0),
                DimAnchor(DimAnchorKind.WALL_END, wallId = "wall-room1-top", end = 1),
                offsetM = 0.55
            )
        ),
        components = listOf(
            ComponentInstance("cmp-table", "ct-table", floor.id, Vec2(5.2, 1.4)),
            ComponentInstance("cmp-sofa", "ct-sofa", floor.id, Vec2(5.0, 3.6)),
            ComponentInstance("cmp-column", "ct-column", floor.id, Vec2(6.65, 0.35))
        )
    )
}

/**
 * Adds a rectangular room with its four walls. ([x], [y]) is the corner with
 * the smallest coordinates; [w]/[h] are the width/height in metres. When
 * [name] is null (or blank) the room is named "Room N" with the smallest
 * unused N.
 */
fun addRoomRect(
    p: Project,
    floorId: String,
    x: Double,
    y: Double,
    w: Double,
    h: Double,
    name: String? = null
): Project {
    p.requireFloor(floorId)
    requireFinite(x, "Room x")
    requireFinite(y, "Room y")
    requireFinite(w, "Room width")
    requireFinite(h, "Room height")
    require(w > EPS) { "Room width must be positive, was $w" }
    require(h > EPS) { "Room height must be positive, was $h" }

    val corners = listOf(
        Vec2(x, y),
        Vec2(x + w, y),
        Vec2(x + w, y + h),
        Vec2(x, y + h)
    )
    // Reuse an existing wall when the new room shares that exact edge with a
    // neighbour, instead of stacking a duplicate wall on the same segment
    // (which would make openings and selection ambiguous).
    val newWalls = corners.indices.mapNotNull { i ->
        val candidate = Wall(
            id = newId("wall"),
            floorId = floorId,
            a = corners[i],
            b = corners[(i + 1) % corners.size]
        )
        if (p.walls.any { sameSegment(it, candidate) }) null else candidate
    }

    val roomName = name?.takeIf { it.isNotBlank() } ?: run {
        val usedNames = p.rooms.map { it.name }.toSet()
        var n = 1
        while ("Room $n" in usedNames) n++
        "Room $n"
    }
    val room = Room(id = newId("room"), floorId = floorId, name = roomName, polygon = corners)

    return p.copy(walls = p.walls + newWalls, rooms = p.rooms + room).touched()
}

/**
 * Adds a round room approximated by [segments] straight walls (16 by
 * default, matching the Circle tool). The room polygon is the same ring of
 * points, so its area is the inscribed polygon's area, slightly under the
 * true circle.
 */
fun addCircleRoom(
    p: Project,
    floorId: String,
    center: Vec2,
    radiusM: Double,
    segments: Int = 16
): Project {
    p.requireFloor(floorId)
    requireFinitePoint(center, "Circle centre")
    requireFinite(radiusM, "Circle radius")
    require(radiusM > EPS) { "Circle radius must be positive, was $radiusM" }
    require(segments >= 8) { "Circle needs at least 8 segments, was $segments" }

    val points = (0 until segments).map { i ->
        val angle = 2.0 * Math.PI * i / segments
        Vec2(
            center.x + kotlin.math.cos(angle) * radiusM,
            center.y + kotlin.math.sin(angle) * radiusM
        )
    }
    var next = p
    for (i in points.indices) {
        next = addWall(next, floorId, points[i], points[(i + 1) % segments])
    }
    val usedNames = p.rooms.map { it.name }.toSet()
    var n = 1
    while ("Room $n" in usedNames) n++
    val room = Room(id = newId("room"), floorId = floorId, name = "Room $n", polygon = points)
    return next.copy(rooms = next.rooms + room).touched()
}

/** Adds a single wall segment. Throws if the wall has (near) zero length. */
fun addWall(p: Project, floorId: String, a: Vec2, b: Vec2): Project {
    p.requireFloor(floorId)
    requireFinitePoint(a, "Wall start")
    requireFinitePoint(b, "Wall end")
    require(a.distanceTo(b) > EPS) { "Wall must have positive length, start and end are both $a" }
    val wall = Wall(id = newId("wall"), floorId = floorId, a = a, b = b)
    val duplicate = p.walls.firstOrNull { sameSegment(it, wall) }
    require(duplicate == null) {
        "A wall already exists on this exact segment: ${duplicate?.id}"
    }
    return p.copy(walls = p.walls + wall).touched()
}

/**
 * Adds a door/window to a wall. [offsetM] is measured from the wall's `a`
 * endpoint. Doors default to 2.1 m high with no sill; windows to 1.2 m high
 * on a 0.9 m sill.
 *
 * @throws IllegalArgumentException if the wall does not exist, the opening
 * does not fit inside the wall, or it overlaps an existing opening.
 */
fun addOpening(
    p: Project,
    wallId: String,
    type: OpeningType,
    offsetM: Double,
    widthM: Double
): Project {
    val wall = p.walls.firstOrNull { it.id == wallId }
        ?: throw IllegalArgumentException("Wall not found: $wallId")
    requireFinite(offsetM, "Opening offset")
    requireFinite(widthM, "Opening width")
    require(widthM > EPS) { "Opening width must be positive, was $widthM" }
    require(offsetM >= -EPS) { "Opening offset must not be negative, was $offsetM" }

    val length = wallLength(wall)
    require(offsetM + widthM <= length + EPS) {
        "Opening of width $widthM at offset $offsetM does not fit in wall " +
            "$wallId of length $length"
    }
    val clash = p.openings.firstOrNull { existing ->
        existing.wallId == wallId && intervalsOverlap(
            offsetM, offsetM + widthM,
            existing.offsetM, existing.offsetM + existing.widthM
        )
    }
    require(clash == null) {
        "Opening at offset $offsetM with width $widthM overlaps existing " +
            "opening ${clash?.id} at offset ${clash?.offsetM} with width ${clash?.widthM} " +
            "on wall $wallId"
    }

    val opening = when (type) {
        OpeningType.DOOR -> Opening(
            id = newId("opening"), wallId = wallId, type = type,
            offsetM = max(0.0, offsetM), widthM = widthM, heightM = 2.1, sillM = 0.0
        )
        OpeningType.WINDOW -> Opening(
            id = newId("opening"), wallId = wallId, type = type,
            offsetM = max(0.0, offsetM), widthM = widthM, heightM = 1.2, sillM = 0.9
        )
    }
    return p.copy(openings = p.openings + opening).touched()
}

/**
 * Moves a wall by ([dx], [dy]) — the SIZE/resize gesture. The wall itself is
 * translated; neighbouring walls on the same floor that share one of its
 * endpoints have that endpoint moved with it (so they stretch/rotate), and
 * room polygon vertices sitting on either endpoint move too. Openings stay
 * attached to their walls at the same offset.
 */
fun moveWall(p: Project, wallId: String, dx: Double, dy: Double): Project {
    val wall = p.walls.firstOrNull { it.id == wallId }
        ?: throw IllegalArgumentException("Wall not found: $wallId")
    requireFinite(dx, "Move dx")
    requireFinite(dy, "Move dy")

    val movedA = Vec2(wall.a.x + dx, wall.a.y + dy)
    val movedB = Vec2(wall.b.x + dx, wall.b.y + dy)

    fun movedPoint(point: Vec2): Vec2 = when {
        point.approxEquals(wall.a) -> movedA
        point.approxEquals(wall.b) -> movedB
        else -> point
    }

    val walls = p.walls.map { other ->
        when {
            other.id == wallId -> other.copy(a = movedA, b = movedB)
            other.floorId == wall.floorId ->
                other.copy(a = movedPoint(other.a), b = movedPoint(other.b))
            else -> other
        }
    }
    // Refuse a move that would collapse a neighbouring wall to zero length
    // or leave an opening hanging past the end of its (now shorter) wall.
    for (moved in walls) {
        if (moved.floorId != wall.floorId) continue
        require(wallLength(moved) > EPS) {
            "Moving wall $wallId by ($dx, $dy) would collapse wall ${moved.id} to zero length"
        }
        for (opening in p.openings) {
            if (opening.wallId != moved.id) continue
            require(opening.offsetM + opening.widthM <= wallLength(moved) + EPS) {
                "Moving wall $wallId by ($dx, $dy) would leave opening ${opening.id} " +
                    "past the end of wall ${moved.id} (now ${wallLength(moved)} m long)"
            }
        }
    }
    val rooms = p.rooms.map { room ->
        if (room.floorId != wall.floorId) room
        else room.copy(polygon = room.polygon.map { movedPoint(it) })
    }
    return p.copy(walls = walls, rooms = rooms).touched()
}

/**
 * Chamfers (bevels) a corner: every wall on [floorId] ending at [corner] is
 * shortened by [sizeM] measured from the corner, and the cut points are
 * joined with new diagonal wall(s). Room polygons that have a vertex at the
 * corner get that vertex replaced by the two cut points along their edges.
 *
 * @throws IllegalArgumentException if fewer than two walls meet at [corner],
 * if [sizeM] is not positive, if it would swallow a whole wall/room edge, or
 * if it would cut into an existing opening.
 */
fun bevelCorner(p: Project, floorId: String, corner: Vec2, sizeM: Double): Project {
    p.requireFloor(floorId)
    requireFinitePoint(corner, "Corner")
    requireFinite(sizeM, "Bevel size")
    require(sizeM > EPS) { "Bevel size must be positive, was $sizeM" }

    val incident = p.walls.filter { wall ->
        wall.floorId == floorId &&
            (wall.a.approxEquals(corner) || wall.b.approxEquals(corner))
    }
    require(incident.size >= 2) {
        "No corner with two meeting walls at $corner on floor $floorId " +
            "(found ${incident.size} wall end(s) there)"
    }

    // Shorten each incident wall and remember where it was cut.
    val shortenedById = mutableMapOf<String, Wall>()
    val cutPoints = mutableListOf<Vec2>()
    val adjustedOpenings = p.openings.toMutableList()

    for (wall in incident) {
        val atA = wall.a.approxEquals(corner)
        val atB = wall.b.approxEquals(corner)
        require(!(atA && atB)) { "Wall ${wall.id} has zero length at $corner" }
        val other = if (atA) wall.b else wall.a
        val length = corner.distanceTo(other)
        require(sizeM < length - EPS) {
            "Bevel size $sizeM must be smaller than wall ${wall.id} length $length"
        }
        val cut = Vec2(
            corner.x + (other.x - corner.x) / length * sizeM,
            corner.y + (other.y - corner.y) / length * sizeM
        )
        cutPoints += cut
        shortenedById[wall.id] = if (atA) wall.copy(a = cut) else wall.copy(b = cut)

        // Keep openings in place in absolute terms; refuse to cut into one.
        for (i in adjustedOpenings.indices) {
            val opening = adjustedOpenings[i]
            if (opening.wallId != wall.id) continue
            if (atA) {
                val newOffset = opening.offsetM - sizeM
                require(newOffset >= -EPS) {
                    "Bevel of $sizeM at $corner would cut into opening ${opening.id} " +
                        "on wall ${wall.id}"
                }
                adjustedOpenings[i] = opening.copy(offsetM = max(0.0, newOffset))
            } else {
                require(opening.offsetM + opening.widthM <= length - sizeM + EPS) {
                    "Bevel of $sizeM at $corner would cut into opening ${opening.id} " +
                        "on wall ${wall.id}"
                }
            }
        }
    }

    // Join the cut points with diagonal wall(s).
    val template = incident.first()
    fun diagonal(from: Vec2, to: Vec2) = Wall(
        id = newId("wall"), floorId = floorId, a = from, b = to,
        thicknessM = template.thicknessM, heightM = template.heightM
    )
    val diagonals: List<Wall> = if (cutPoints.size == 2) {
        require(cutPoints[0].distanceTo(cutPoints[1]) > EPS) {
            "Walls at $corner run in the same direction; there is no corner to bevel"
        }
        listOf(diagonal(cutPoints[0], cutPoints[1]))
    } else {
        // T-junction or similar: join cut points in angular order around the corner.
        val sorted = cutPoints.sortedBy { atan2(it.y - corner.y, it.x - corner.x) }
        sorted.indices.mapNotNull { i ->
            val from = sorted[i]
            val to = sorted[(i + 1) % sorted.size]
            if (from.distanceTo(to) > EPS) diagonal(from, to) else null
        }
    }

    // Update room polygons that have a vertex at the corner.
    fun cutTowards(target: Vec2): Vec2 {
        val tx = target.x - corner.x
        val ty = target.y - corner.y
        val tLen = corner.distanceTo(target)
        return cutPoints.maxByOrNull { cut ->
            val cx = cut.x - corner.x
            val cy = cut.y - corner.y
            val cLen = corner.distanceTo(cut)
            if (tLen <= EPS || cLen <= EPS) Double.NEGATIVE_INFINITY
            else (cx * tx + cy * ty) / (cLen * tLen)
        } ?: corner
    }

    val rooms = p.rooms.map { room ->
        if (room.floorId != floorId || room.polygon.none { it.approxEquals(corner) }) {
            room
        } else {
            val polygon = room.polygon
            val newPolygon = mutableListOf<Vec2>()
            for (i in polygon.indices) {
                val vertex = polygon[i]
                if (!vertex.approxEquals(corner)) {
                    newPolygon += vertex
                } else {
                    val prev = polygon[(i - 1 + polygon.size) % polygon.size]
                    val next = polygon[(i + 1) % polygon.size]
                    require(
                        sizeM < corner.distanceTo(prev) - EPS &&
                            sizeM < corner.distanceTo(next) - EPS
                    ) {
                        "Bevel size $sizeM is too large for room ${room.id} " +
                            "edges at $corner"
                    }
                    val cutPrev = cutTowards(prev)
                    val cutNext = cutTowards(next)
                    newPolygon += cutPrev
                    if (!cutPrev.approxEquals(cutNext)) newPolygon += cutNext
                }
            }
            room.copy(polygon = newPolygon)
        }
    }

    val walls = p.walls.map { shortenedById[it.id] ?: it } + diagonals
    return p.copy(walls = walls, openings = adjustedOpenings, rooms = rooms).touched()
}

/** Deletes a wall together with all openings in it. */
fun deleteWall(p: Project, wallId: String): Project {
    require(p.walls.any { it.id == wallId }) { "Wall not found: $wallId" }
    return p.copy(
        walls = p.walls.filterNot { it.id == wallId },
        openings = p.openings.filterNot { it.wallId == wallId }
    ).touched()
}

/**
 * Deletes a room outline. Its walls are left in place, since they may be
 * shared with neighbouring rooms.
 */
fun deleteRoom(p: Project, roomId: String): Project {
    require(p.rooms.any { it.id == roomId }) { "Room not found: $roomId" }
    return p.copy(rooms = p.rooms.filterNot { it.id == roomId }).touched()
}

/**
 * Adds a new floor on top of the existing ones and makes it active. When
 * [copyWalls] is true the active floor's walls (with their openings) are
 * copied onto the new floor as a starting shell; rooms, stairs and roofs
 * are not copied.
 */
fun addFloor(p: Project, copyWalls: Boolean = true): Project {
    if (p.floors.isEmpty()) {
        val floor = Floor(id = newId("floor"), name = "Ground floor", level = 0, elevationM = 0.0)
        return p.copy(floors = listOf(floor), activeFloorId = floor.id).touched()
    }
    val level = p.floors.maxOf { it.level } + 1
    val elevation = p.floors.maxOf { it.elevationM + it.heightM }
    val floor = Floor(
        id = newId("floor"),
        name = "Floor $level",
        level = level,
        elevationM = elevation
    )

    var walls = p.walls
    var openings = p.openings
    if (copyWalls) {
        val source = p.floors.firstOrNull { it.id == p.activeFloorId }
            ?: p.floors.maxByOrNull { it.level }
        if (source != null) {
            val idMap = mutableMapOf<String, String>()
            val copiedWalls = p.walls.filter { it.floorId == source.id }.map { wall ->
                val copy = wall.copy(id = newId("wall"), floorId = floor.id)
                idMap[wall.id] = copy.id
                copy
            }
            val copiedOpenings = p.openings
                .filter { it.wallId in idMap }
                .map { it.copy(id = newId("opening"), wallId = idMap.getValue(it.wallId)) }
            walls = walls + copiedWalls
            openings = openings + copiedOpenings
        }
    }

    return p.copy(
        floors = p.floors + floor,
        walls = walls,
        openings = openings,
        activeFloorId = floor.id
    ).touched()
}

/**
 * Adds a roof over a floor, replacing any roof that floor already has (one
 * roof per floor). Flat roofs get a 0° pitch, pitched roofs 30°.
 */
fun addRoof(p: Project, floorId: String, type: RoofType): Project {
    p.requireFloor(floorId)
    val roof = Roof(
        id = newId("roof"),
        floorId = floorId,
        type = type,
        pitchDeg = if (type == RoofType.PITCHED) 30.0 else 0.0
    )
    return p.copy(roofs = p.roofs.filterNot { it.floorId == floorId } + roof).touched()
}

/** Adds a stair flight starting at [origin] on [floorId], with default dimensions. */
fun addStair(p: Project, floorId: String, origin: Vec2): Project {
    p.requireFloor(floorId)
    requireFinitePoint(origin, "Stair origin")
    val stair = Stair(id = newId("stair"), floorId = floorId, origin = origin)
    return p.copy(stairs = p.stairs + stair).touched()
}

/**
 * Checks a project for structural problems and returns one human-readable
 * message per problem found. An empty list means the project is valid.
 */
fun validateProject(p: Project): List<String> {
    val problems = mutableListOf<String>()

    fun checkDuplicates(kind: String, ids: List<String>) {
        ids.groupBy { it }.filterValues { it.size > 1 }.keys.forEach { id ->
            problems += "Duplicate $kind id: $id"
        }
        if (ids.any { it.isBlank() }) problems += "A $kind has a blank id"
    }
    checkDuplicates("floor", p.floors.map { it.id })
    checkDuplicates("wall", p.walls.map { it.id })
    checkDuplicates("opening", p.openings.map { it.id })
    checkDuplicates("room", p.rooms.map { it.id })
    checkDuplicates("stair", p.stairs.map { it.id })
    checkDuplicates("roof", p.roofs.map { it.id })

    if (p.floors.isEmpty()) {
        problems += "Project has no floors"
    } else if (p.floors.none { it.id == p.activeFloorId }) {
        problems += "Active floor ${p.activeFloorId} does not exist"
    }
    if (p.gridM <= 0.0 || !p.gridM.isFinite()) {
        problems += "Grid size must be positive, was ${p.gridM}"
    }

    val floorIds = p.floors.map { it.id }.toSet()
    for (floor in p.floors) {
        if (floor.heightM <= 0.0 || !floor.heightM.isFinite()) {
            problems += "Floor ${floor.id} has non-positive height ${floor.heightM}"
        }
        if (!floor.elevationM.isFinite()) {
            problems += "Floor ${floor.id} has non-finite elevation ${floor.elevationM}"
        }
    }

    for (i in p.walls.indices) {
        for (j in i + 1 until p.walls.size) {
            if (sameSegment(p.walls[i], p.walls[j])) {
                problems += "Walls ${p.walls[i].id} and ${p.walls[j].id} " +
                    "occupy the same segment on floor ${p.walls[i].floorId}"
            }
        }
    }

    val wallsById = p.walls.associateBy { it.id }
    for (wall in p.walls) {
        if (wall.floorId !in floorIds) {
            problems += "Wall ${wall.id} is on missing floor ${wall.floorId}"
        }
        if (!wall.a.isFinitePoint() || !wall.b.isFinitePoint()) {
            problems += "Wall ${wall.id} has non-finite coordinates"
        } else if (wallLength(wall) <= EPS) {
            problems += "Wall ${wall.id} has zero length"
        }
        if (wall.thicknessM <= 0.0 || !wall.thicknessM.isFinite()) {
            problems += "Wall ${wall.id} has non-positive thickness ${wall.thicknessM}"
        }
        if (wall.heightM <= 0.0 || !wall.heightM.isFinite()) {
            problems += "Wall ${wall.id} has non-positive height ${wall.heightM}"
        }
    }

    for (opening in p.openings) {
        val wall = wallsById[opening.wallId]
        if (wall == null) {
            problems += "Opening ${opening.id} is on missing wall ${opening.wallId}"
            continue
        }
        if (opening.widthM <= EPS || !opening.widthM.isFinite()) {
            problems += "Opening ${opening.id} has non-positive width ${opening.widthM}"
        }
        if (opening.heightM <= EPS || !opening.heightM.isFinite()) {
            problems += "Opening ${opening.id} has non-positive height ${opening.heightM}"
        }
        if (opening.offsetM < -EPS || !opening.offsetM.isFinite()) {
            problems += "Opening ${opening.id} has negative offset ${opening.offsetM}"
        } else if (opening.offsetM + opening.widthM > wallLength(wall) + EPS) {
            problems += "Opening ${opening.id} extends past the end of wall ${wall.id} " +
                "(offset ${opening.offsetM} + width ${opening.widthM} > " +
                "length ${wallLength(wall)})"
        }
        if (opening.sillM < -EPS || !opening.sillM.isFinite()) {
            problems += "Opening ${opening.id} has negative sill height ${opening.sillM}"
        } else if (opening.sillM + opening.heightM > wall.heightM + EPS) {
            problems += "Opening ${opening.id} is taller than wall ${wall.id} " +
                "(sill ${opening.sillM} + height ${opening.heightM} > " +
                "wall height ${wall.heightM})"
        }
    }
    // Overlapping openings on the same wall.
    for ((wallId, wallOpenings) in p.openings.groupBy { it.wallId }) {
        val sorted = wallOpenings.sortedBy { it.offsetM }
        for (i in 0 until sorted.size - 1) {
            val first = sorted[i]
            val second = sorted[i + 1]
            if (intervalsOverlap(
                    first.offsetM, first.offsetM + first.widthM,
                    second.offsetM, second.offsetM + second.widthM
                )
            ) {
                problems += "Openings ${first.id} and ${second.id} overlap on wall $wallId"
            }
        }
    }

    for (room in p.rooms) {
        if (room.floorId !in floorIds) {
            problems += "Room ${room.id} is on missing floor ${room.floorId}"
        }
        if (room.polygon.size < 3) {
            problems += "Room ${room.id} polygon has fewer than 3 points"
        } else {
            if (room.polygon.any { !it.isFinitePoint() }) {
                problems += "Room ${room.id} polygon has non-finite coordinates"
            } else if (roomArea(room) <= EPS) {
                problems += "Room ${room.id} has zero area"
            }
            val hasDuplicatePoint = room.polygon.indices.any { i ->
                room.polygon[i].approxEquals(room.polygon[(i + 1) % room.polygon.size])
            }
            if (hasDuplicatePoint) {
                problems += "Room ${room.id} polygon has duplicate consecutive points"
            }
            if (polygonSelfIntersects(room.polygon)) {
                problems += "Room ${room.id} polygon intersects itself"
            }
        }
    }

    for (stair in p.stairs) {
        if (stair.floorId !in floorIds) {
            problems += "Stair ${stair.id} is on missing floor ${stair.floorId}"
        }
        if (!stair.origin.isFinitePoint()) {
            problems += "Stair ${stair.id} has non-finite origin"
        }
        if (stair.widthM <= 0.0 || stair.lengthM <= 0.0) {
            problems += "Stair ${stair.id} has non-positive dimensions " +
                "(${stair.widthM} x ${stair.lengthM})"
        }
        if (stair.risers <= 0) {
            problems += "Stair ${stair.id} has non-positive riser count ${stair.risers}"
        }
        if (!stair.directionDeg.isFinite()) {
            problems += "Stair ${stair.id} has non-finite direction ${stair.directionDeg}"
        }
    }

    for ((floorId, floorRoofs) in p.roofs.groupBy { it.floorId }) {
        if (floorRoofs.size > 1) {
            problems += "Floor $floorId has ${floorRoofs.size} roofs, expected at most one"
        }
    }
    for (roof in p.roofs) {
        if (roof.floorId !in floorIds) {
            problems += "Roof ${roof.id} is on missing floor ${roof.floorId}"
        }
        if (roof.type == RoofType.PITCHED &&
            (roof.pitchDeg <= 0.0 || roof.pitchDeg > 75.0 || !roof.pitchDeg.isFinite())
        ) {
            problems += "Roof ${roof.id} has invalid pitch ${roof.pitchDeg}"
        }
        if (roof.overhangM < 0.0 || !roof.overhangM.isFinite()) {
            problems += "Roof ${roof.id} has negative overhang ${roof.overhangM}"
        }
    }

    // Professional model integrity: types, grids, dimensions, components.
    val wallTypeIds = p.wallTypes.map { it.id }.toSet()
    for (type in p.wallTypes) {
        if (type.layers.isEmpty() || type.layers.any { it.thicknessM <= 0.0 }) {
            problems += "Wall type ${type.name} has a non-positive layer thickness"
        }
    }
    for (wall in p.walls) {
        if (wall.typeId != null && wall.typeId !in wallTypeIds) {
            problems += "Wall ${wall.id} references missing wall type ${wall.typeId}"
        }
        if (wallLength(wall) in 0.0..0.05 && wallLength(wall) > EPS) {
            problems += "Wall ${wall.id} is shorter than the 50 mm minimum"
        }
    }
    checkDuplicates("grid axis", p.gridAxes.map { it.id })
    checkDuplicates("dimension", p.dimensions.map { it.id })
    checkDuplicates("component", p.components.map { it.id })
    val componentTypeIds = p.componentTypes.map { it.id }.toSet()
    for (inst in p.components) {
        if (inst.typeId !in componentTypeIds) {
            problems += "Component ${inst.id} references missing type ${inst.typeId}"
        }
        if (inst.floorId !in floorIds) {
            problems += "Component ${inst.id} is on missing floor ${inst.floorId}"
        }
    }
    if (!p.northDeg.isFinite()) problems += "North angle is not finite"
    if (p.sheetScale !in 10..500) problems += "Sheet scale 1:${p.sheetScale} is out of range"

    return problems
}
