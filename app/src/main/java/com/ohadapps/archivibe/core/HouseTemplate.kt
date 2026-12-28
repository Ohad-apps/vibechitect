package com.ohadapps.vibechitect.core

import java.util.UUID

/**
 * Designed starter houses, generated locally from plain geometry.
 *
 * A template is just a base [Project] (named rooms, hosted openings,
 * roof, stairs, furniture) plus the sketch strokes that reproduce its
 * walls, so after loading one the user keeps editing with the same one
 * tool: sketch, erase, switch floor, draw in Front or Side. Nothing
 * here needs a network or a key.
 */
enum class HouseTemplate(val label: String, val blurb: String) {
    STUDIO("Studio", "One open floor, 7 × 5 m, bath corner"),
    FAMILY("Family house", "Living, kitchen and bedroom, 10 × 7 m"),
    TWO_FLOORS("Two floors", "Family house with a full upper floor and stairs")
}

private fun tplId(prefix: String) = "$prefix-${UUID.randomUUID()}"

private fun line(floorId: String, ax: Double, ay: Double, bx: Double, by: Double) =
    SketchStroke(listOf(Vec2(ax, ay), Vec2(bx, by)), floorId)

private fun tick(floorId: String, ax: Double, ay: Double, bx: Double, by: Double) =
    line(floorId, ax, ay, bx, by)

/**
 * Builds [template] as (base project, strokes). Feed both through
 * [interpretAllFloors] to get the finished parametric model.
 */
fun houseTemplate(template: HouseTemplate): Pair<Project, List<SketchStroke>> =
    when (template) {
        HouseTemplate.STUDIO -> studio()
        HouseTemplate.FAMILY -> family(twoFloors = false)
        HouseTemplate.TWO_FLOORS -> family(twoFloors = true)
    }

private fun studio(): Pair<Project, List<SketchStroke>> {
    val floor = Floor(tplId("floor"), "Ground floor", 0, 0.0, 2.9)
    val strokes = listOf(
        line(floor.id, 0.0, 0.0, 7.0, 0.0),
        line(floor.id, 7.0, 0.0, 7.0, 5.0),
        line(floor.id, 7.0, 5.0, 0.0, 5.0),
        line(floor.id, 0.0, 5.0, 0.0, 0.0),
        line(floor.id, 4.5, 2.5, 7.0, 2.5),
        line(floor.id, 4.5, 2.5, 4.5, 5.0),
        tick(floor.id, 4.1, 3.5, 4.9, 3.5)
    )
    val rooms = listOf(
        Room(
            tplId("room"), floor.id, "Studio",
            listOf(
                Vec2(0.0, 0.0), Vec2(7.0, 0.0), Vec2(7.0, 2.5),
                Vec2(4.5, 2.5), Vec2(4.5, 5.0), Vec2(0.0, 5.0)
            )
        ),
        Room(
            tplId("room"), floor.id, "Bath",
            listOf(Vec2(4.5, 2.5), Vec2(7.0, 2.5), Vec2(7.0, 5.0), Vec2(4.5, 5.0))
        )
    )
    val seedWalls = listOf(
        Wall("seed-south", floor.id, Vec2(0.0, 0.0), Vec2(7.0, 0.0)),
        Wall("seed-north", floor.id, Vec2(7.0, 5.0), Vec2(0.0, 5.0)),
        Wall("seed-east", floor.id, Vec2(7.0, 0.0), Vec2(7.0, 5.0))
    )
    val openings = listOf(
        Opening(tplId("op"), "seed-south", OpeningType.DOOR, 0.8, 0.95, 2.15, mark = "D-01"),
        Opening(tplId("op"), "seed-south", OpeningType.WINDOW, 3.4, 2.4, 1.5, sillM = 0.7, mark = "W-01"),
        Opening(tplId("op"), "seed-north", OpeningType.WINDOW, 4.4, 1.8, 1.3, sillM = 0.9, mark = "W-02"),
        Opening(tplId("op"), "seed-east", OpeningType.WINDOW, 1.0, 1.2, 1.2, sillM = 1.0, mark = "W-03")
    )
    val project = Project(
        id = tplId("project"), name = "Studio house",
        floors = listOf(floor), walls = seedWalls, openings = openings,
        rooms = rooms, stairs = emptyList(),
        roofs = listOf(Roof(tplId("roof"), floor.id, RoofType.PITCHED, 28.0, 0.45)),
        activeFloorId = floor.id,
        components = listOf(
            ComponentInstance(tplId("cmp"), "ct-sofa", floor.id, Vec2(2.2, 0.9)),
            ComponentInstance(tplId("cmp"), "ct-table", floor.id, Vec2(5.6, 1.1)),
            ComponentInstance(tplId("cmp"), "ct-bed", floor.id, Vec2(1.2, 4.1)),
            ComponentInstance(tplId("cmp"), "ct-wc", floor.id, Vec2(6.5, 4.5)),
            ComponentInstance(tplId("cmp"), "ct-sink", floor.id, Vec2(5.4, 4.6))
        )
    )
    return project to strokes
}

private fun family(twoFloors: Boolean): Pair<Project, List<SketchStroke>> {
    val ground = Floor(tplId("floor"), "Ground floor", 0, 0.0, 3.0)
    val upper = Floor(tplId("floor"), "Floor 1", 1, 3.0, 2.9)
    val floors = if (twoFloors) listOf(ground, upper) else listOf(ground)

    val groundStrokes = listOf(
        line(ground.id, 0.0, 0.0, 10.0, 0.0),
        line(ground.id, 10.0, 0.0, 10.0, 7.0),
        line(ground.id, 10.0, 7.0, 0.0, 7.0),
        line(ground.id, 0.0, 7.0, 0.0, 0.0),
        line(ground.id, 6.0, 0.0, 6.0, 7.0),
        line(ground.id, 6.0, 3.5, 10.0, 3.5),
        tick(ground.id, 5.6, 1.8, 6.4, 1.8),
        tick(ground.id, 5.6, 5.2, 6.4, 5.2)
    )
    val upperStrokes = if (!twoFloors) emptyList() else listOf(
        line(upper.id, 0.0, 0.0, 10.0, 0.0),
        line(upper.id, 10.0, 0.0, 10.0, 7.0),
        line(upper.id, 10.0, 7.0, 0.0, 7.0),
        line(upper.id, 0.0, 7.0, 0.0, 0.0),
        line(upper.id, 5.0, 0.0, 5.0, 7.0),
        line(upper.id, 5.0, 3.5, 10.0, 3.5),
        tick(upper.id, 4.6, 1.8, 5.4, 1.8),
        tick(upper.id, 4.6, 5.2, 5.4, 5.2)
    )

    val rooms = mutableListOf(
        Room(
            tplId("room"), ground.id, "Living",
            listOf(Vec2(0.0, 0.0), Vec2(6.0, 0.0), Vec2(6.0, 7.0), Vec2(0.0, 7.0))
        ),
        Room(
            tplId("room"), ground.id, "Kitchen",
            listOf(Vec2(6.0, 0.0), Vec2(10.0, 0.0), Vec2(10.0, 3.5), Vec2(6.0, 3.5))
        ),
        Room(
            tplId("room"), ground.id, "Bedroom",
            listOf(Vec2(6.0, 3.5), Vec2(10.0, 3.5), Vec2(10.0, 7.0), Vec2(6.0, 7.0))
        )
    )
    if (twoFloors) {
        rooms += Room(
            tplId("room"), upper.id, "Family",
            listOf(Vec2(0.0, 0.0), Vec2(5.0, 0.0), Vec2(5.0, 7.0), Vec2(0.0, 7.0))
        )
        rooms += Room(
            tplId("room"), upper.id, "Bedroom",
            listOf(Vec2(5.0, 0.0), Vec2(10.0, 0.0), Vec2(10.0, 3.5), Vec2(5.0, 3.5))
        )
        rooms += Room(
            tplId("room"), upper.id, "Kids",
            listOf(Vec2(5.0, 3.5), Vec2(10.0, 3.5), Vec2(10.0, 7.0), Vec2(5.0, 7.0))
        )
    }

    fun seedWalls(floor: Floor, tag: String) = listOf(
        Wall("seed-$tag-south", floor.id, Vec2(0.0, 0.0), Vec2(10.0, 0.0)),
        Wall("seed-$tag-north", floor.id, Vec2(10.0, 7.0), Vec2(0.0, 7.0)),
        Wall("seed-$tag-east", floor.id, Vec2(10.0, 0.0), Vec2(10.0, 7.0)),
        Wall("seed-$tag-west", floor.id, Vec2(0.0, 7.0), Vec2(0.0, 0.0))
    )

    fun openingsFor(floor: Floor, tag: String, withDoor: Boolean): List<Opening> {
        val out = mutableListOf<Opening>()
        if (withDoor) {
            out += Opening(
                tplId("op"), "seed-$tag-south", OpeningType.DOOR,
                1.0, 1.0, 2.2, mark = "D-01"
            )
        }
        out += Opening(
            tplId("op"), "seed-$tag-south", OpeningType.WINDOW,
            3.2, 2.6, 1.6, sillM = 0.6, mark = "W-01"
        )
        out += Opening(
            tplId("op"), "seed-$tag-south", OpeningType.WINDOW,
            7.2, 1.8, 1.3, sillM = 0.9, mark = "W-02"
        )
        out += Opening(
            tplId("op"), "seed-$tag-north", OpeningType.WINDOW,
            2.0, 2.2, 1.4, sillM = 0.8, mark = "W-03"
        )
        out += Opening(
            tplId("op"), "seed-$tag-north", OpeningType.WINDOW,
            6.8, 1.6, 1.3, sillM = 0.9, mark = "W-04"
        )
        out += Opening(
            tplId("op"), "seed-$tag-east", OpeningType.WINDOW,
            1.4, 1.4, 1.3, sillM = 0.9, mark = "W-05"
        )
        out += Opening(
            tplId("op"), "seed-$tag-west", OpeningType.WINDOW,
            4.6, 1.6, 1.4, sillM = 0.8, mark = "W-06"
        )
        return out
    }

    val topFloor = floors.last()
    val project = Project(
        id = tplId("project"),
        name = if (twoFloors) "Two-floor house" else "Family house",
        floors = floors,
        walls = seedWalls(ground, "g") +
            if (twoFloors) seedWalls(upper, "u") else emptyList(),
        openings = openingsFor(ground, "g", withDoor = true) +
            if (twoFloors) openingsFor(upper, "u", withDoor = false) else emptyList(),
        rooms = rooms,
        stairs = if (twoFloors) listOf(
            Stair(tplId("stair"), ground.id, Vec2(0.6, 0.6), 1.0, 3.8, 90.0, 17)
        ) else emptyList(),
        roofs = listOf(Roof(tplId("roof"), topFloor.id, RoofType.PITCHED, 30.0, 0.5)),
        activeFloorId = ground.id,
        components = listOf(
            ComponentInstance(tplId("cmp"), "ct-sofa", ground.id, Vec2(2.8, 1.2)),
            ComponentInstance(tplId("cmp"), "ct-table", ground.id, Vec2(8.0, 1.6)),
            ComponentInstance(tplId("cmp"), "ct-bed", ground.id, Vec2(8.0, 5.6)),
            ComponentInstance(tplId("cmp"), "ct-shelf", ground.id, Vec2(0.7, 6.3))
        ) + if (twoFloors) listOf(
            ComponentInstance(tplId("cmp"), "ct-sofa", upper.id, Vec2(2.4, 1.2)),
            ComponentInstance(tplId("cmp"), "ct-bed", upper.id, Vec2(7.6, 1.8)),
            ComponentInstance(tplId("cmp"), "ct-desk", upper.id, Vec2(7.4, 5.8))
        ) else emptyList()
    )
    return project to (groundStrokes + upperStrokes)
}
