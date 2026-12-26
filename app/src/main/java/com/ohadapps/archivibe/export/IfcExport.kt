package com.ohadapps.vibechitect.export

import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.wallLength
import kotlin.math.max

/**
 * Minimal but self-consistent IFC4 STEP file: IfcProject -> IfcSite ->
 * IfcBuilding -> IfcBuildingStorey per floor, each wall an IfcWall with an
 * extruded rectangle solid (length x thickness, extruded to wall height),
 * openings as IfcOpeningElement voiding their host wall. Units: metres.
 * Roofs/stairs are not exported to IFC in this version.
 */
fun exportIfc(p: Project): String {
    val step = StepWriter()
    val ts = (p.updatedAt / 1000L).coerceAtLeast(0L)

    // Owner history.
    val org = step.add("IFCORGANIZATION(\$,'Vibechitect',\$,\$,\$)")
    val person = step.add("IFCPERSON(\$,\$,'Vibechitect User',\$,\$,\$,\$,\$)")
    val personOrg = step.add("IFCPERSONANDORGANIZATION(#$person,#$org,\$)")
    val app = step.add("IFCAPPLICATION(#$org,'1.0','Vibechitect','VibechitectAI')")
    val owner = step.add(
        "IFCOWNERHISTORY(#$personOrg,#$app,\$,.ADDED.,\$,\$,\$,$ts)"
    )

    // Units (SI, metres).
    val lenUnit = step.add("IFCSIUNIT(*,.LENGTHUNIT.,\$,.METRE.)")
    val areaUnit = step.add("IFCSIUNIT(*,.AREAUNIT.,\$,.SQUARE_METRE.)")
    val volUnit = step.add("IFCSIUNIT(*,.VOLUMEUNIT.,\$,.CUBIC_METRE.)")
    val angUnit = step.add("IFCSIUNIT(*,.PLANEANGLEUNIT.,\$,.RADIAN.)")
    val units = step.add(
        "IFCUNITASSIGNMENT((#$lenUnit,#$areaUnit,#$volUnit,#$angUnit))"
    )

    // World coordinate system + representation context.
    val origin = step.point3(0.0, 0.0, 0.0)
    val zDir = step.direction3(0.0, 0.0, 1.0)
    val xDir = step.direction3(1.0, 0.0, 0.0)
    val worldPlacement = step.add("IFCAXIS2PLACEMENT3D(#$origin,#$zDir,#$xDir)")
    val context = step.add(
        "IFCGEOMETRICREPRESENTATIONCONTEXT(\$,'Model',3,1.0E-5,#$worldPlacement,\$)"
    )

    val project = step.add(
        "IFCPROJECT('${step.guid("project:" + p.id)}',#$owner," +
            "'${step.str(p.name)}',\$,\$,\$,\$,(#$context),#$units)"
    )

    fun localPlacement(parent: Int?, at: Vec2, z: Double, dir: Vec2): Int {
        val loc = step.point3(at.x, at.y, z)
        val axis = step.add(
            "IFCAXIS2PLACEMENT3D(#$loc,#$zDir,#${step.direction3(dir.x, dir.y, 0.0)})"
        )
        val parentRef = if (parent == null) "\$" else "#$parent"
        return step.add("IFCLOCALPLACEMENT($parentRef,#$axis)")
    }

    val sitePlacement = localPlacement(null, Vec2(0.0, 0.0), 0.0, Vec2(1.0, 0.0))
    val site = step.add(
        "IFCSITE('${step.guid("site:" + p.id)}',#$owner,'Site',\$,\$," +
            "#$sitePlacement,\$,\$,.ELEMENT.,\$,\$,\$,\$,\$)"
    )
    val buildingPlacement = localPlacement(sitePlacement, Vec2(0.0, 0.0), 0.0, Vec2(1.0, 0.0))
    val building = step.add(
        "IFCBUILDING('${step.guid("building:" + p.id)}',#$owner," +
            "'${step.str(p.name)}',\$,\$,#$buildingPlacement,\$,\$,.ELEMENT.,\$,\$,\$)"
    )
    step.add(
        "IFCRELAGGREGATES('${step.guid("agg:project")}',#$owner,\$,\$,#$project,(#$site))"
    )
    step.add(
        "IFCRELAGGREGATES('${step.guid("agg:site")}',#$owner,\$,\$,#$site,(#$building))"
    )

    // Extruded box shape: profile (dx x dy, centred at cx,0) extruded +Z by depth.
    fun boxShape(cx: Double, dx: Double, dy: Double, depth: Double): Int {
        val profileLoc = step.point2(cx, 0.0)
        val profileDir = step.direction2(1.0, 0.0)
        val profilePlacement = step.add("IFCAXIS2PLACEMENT2D(#$profileLoc,#$profileDir)")
        val profile = step.add(
            "IFCRECTANGLEPROFILEDEF(.AREA.,\$,#$profilePlacement," +
                "${step.real(max(dx, 0.001))},${step.real(max(dy, 0.001))})"
        )
        val solid = step.add(
            "IFCEXTRUDEDAREASOLID(#$profile,#$worldPlacement,#$zDir," +
                "${step.real(max(depth, 0.001))})"
        )
        val rep = step.add(
            "IFCSHAPEREPRESENTATION(#$context,'Body','SweptSolid',(#$solid))"
        )
        return step.add("IFCPRODUCTDEFINITIONSHAPE(\$,\$,(#$rep))")
    }

    val storeyIds = mutableListOf<Int>()
    for (floor in sortedFloors(p)) {
        val storeyPlacement = localPlacement(
            buildingPlacement, Vec2(0.0, 0.0), floor.elevationM, Vec2(1.0, 0.0)
        )
        val storey = step.add(
            "IFCBUILDINGSTOREY('${step.guid("floor:" + floor.id)}',#$owner," +
                "'${step.str(floor.name)}',\$,\$,#$storeyPlacement,\$,\$,.ELEMENT.," +
                "${step.real(floor.elevationM)})"
        )
        storeyIds += storey

        val contained = mutableListOf<Int>()
        for (w in wallsOn(p, floor)) {
            val len = max(wallLength(w), 0.001)
            val (dir, _) = wallDir(w)
            val wallPlacement = localPlacement(storeyPlacement, w.a, 0.0, dir)
            // Profile spans x 0..len in wall-local coordinates.
            val shape = boxShape(len / 2.0, len, w.thicknessM, w.heightM)
            val wall = step.add(
                "IFCWALL('${step.guid("wall:" + w.id)}',#$owner," +
                    "'Wall ${step.str(w.id)}',\$,\$,#$wallPlacement,#$shape,\$,.STANDARD.)"
            )
            contained += wall

            for (o in p.openings.filter { it.wallId == w.id }) {
                val openingPlacement = localPlacement(
                    wallPlacement,
                    Vec2(o.offsetM + o.widthM / 2.0, 0.0), o.sillM, Vec2(1.0, 0.0)
                )
                val openingShape = boxShape(
                    0.0, o.widthM, w.thicknessM + 0.02, o.heightM
                )
                val kind = if (o.type == OpeningType.DOOR) "Door" else "Window"
                val opening = step.add(
                    "IFCOPENINGELEMENT('${step.guid("opening:" + o.id)}',#$owner," +
                        "'$kind ${step.str(o.id)}',\$,\$,#$openingPlacement," +
                        "#$openingShape,\$,.OPENING.)"
                )
                step.add(
                    "IFCRELVOIDSELEMENT('${step.guid("void:" + o.id)}',#$owner," +
                        "\$,\$,#$wall,#$opening)"
                )
            }
        }
        if (contained.isNotEmpty()) {
            val refs = contained.joinToString(",") { "#$it" }
            step.add(
                "IFCRELCONTAINEDINSPATIALSTRUCTURE(" +
                    "'${step.guid("contained:" + floor.id)}',#$owner,\$,\$," +
                    "($refs),#$storey)"
            )
        }
    }
    if (storeyIds.isNotEmpty()) {
        val refs = storeyIds.joinToString(",") { "#$it" }
        step.add(
            "IFCRELAGGREGATES('${step.guid("agg:building")}',#$owner,\$,\$," +
                "#$building,($refs))"
        )
    }

    return buildString {
        appendLine("ISO-10303-21;")
        appendLine("HEADER;")
        appendLine("FILE_DESCRIPTION(('ViewDefinition [ReferenceView]'),'2;1');")
        appendLine(
            "FILE_NAME('${step.str(p.name)}.ifc','2026-01-01T00:00:00'," +
                "('Vibechitect'),('Vibechitect'),'Vibechitect','Vibechitect','');"
        )
        appendLine("FILE_SCHEMA(('IFC4'));")
        appendLine("ENDSEC;")
        appendLine("DATA;")
        append(step.body())
        appendLine("ENDSEC;")
        appendLine("END-ISO-10303-21;")
    }
}

/** Sequential STEP entity writer with deterministic IFC GUIDs. */
private class StepWriter {
    private var next = 1
    private val lines = StringBuilder()

    fun add(entity: String): Int {
        val id = next++
        lines.appendLine("#$id=$entity;")
        return id
    }

    fun body(): String = lines.toString()

    fun point3(x: Double, y: Double, z: Double): Int =
        add("IFCCARTESIANPOINT((${real(x)},${real(y)},${real(z)}))")

    fun point2(x: Double, y: Double): Int =
        add("IFCCARTESIANPOINT((${real(x)},${real(y)}))")

    fun direction3(x: Double, y: Double, z: Double): Int =
        add("IFCDIRECTION((${real(x)},${real(y)},${real(z)}))")

    fun direction2(x: Double, y: Double): Int =
        add("IFCDIRECTION((${real(x)},${real(y)}))")

    /** STEP reals must contain a decimal point. */
    fun real(v: Double): String {
        val s = num(v)
        return if (s.contains('.') || s.contains('E')) s else "$s."
    }

    fun str(s: String): String =
        s.replace("'", "''").replace(Regex("[\\r\\n]"), " ").take(120)

    /** 22-char IFC compressed GUID, deterministic from [seed]. */
    fun guid(seed: String): String {
        val alphabet =
            "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz_\$"
        var h1 = seed.hashCode().toLong() and 0xFFFFFFFFL
        var h2 = (seed.reversed().hashCode().toLong() and 0xFFFFFFFFL) xor 0x9E3779B9L
        val sb = StringBuilder(22)
        // First char encodes only 2 bits in real IFC GUIDs; keep it 0-3.
        sb.append(alphabet[(h1 and 3).toInt()])
        repeat(21) {
            h1 = h1 * 6364136223846793005L + 1442695040888963407L
            h2 = h2 xor (h1 ushr 33)
            sb.append(alphabet[((h1 xor h2) and 63).toInt()])
        }
        return sb.toString()
    }
}
