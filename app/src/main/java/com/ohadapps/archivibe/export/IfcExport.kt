package com.ohadapps.vibechitect.export

import com.ohadapps.vibechitect.core.ComponentKind
import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.Vec2
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.wallLength
import com.ohadapps.vibechitect.core.wallTypeOf
import kotlin.math.max

/**
 * IFC4 STEP subset: IfcProject -> IfcSite -> IfcBuilding ->
 * IfcBuildingStorey per floor; typed walls (IfcWall + IfcWallType +
 * IfcMaterialLayerSet + Pset_WallCommon + Qto_WallBaseQuantities),
 * IfcSpace per room with Qto_SpaceBaseQuantities, IfcDoor/IfcWindow
 * filling IfcOpeningElement voids, components as IfcColumn /
 * IfcFurnishingElement. Stable deterministic GlobalIds. Units: metres.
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


    // Materials + wall types with composite layer sets.
    val materialIds = mutableMapOf<String, Int>()
    fun material(name: String): Int = materialIds.getOrPut(name) {
        step.add("IFCMATERIAL('${step.str(name)}',\$,\$)")
    }
    val wallTypeEntities = mutableMapOf<String, Int>()
    for (type in p.wallTypes) {
        val layerRefs = type.layers.map { layer ->
            val mat = material(layer.material)
            step.add(
                "IFCMATERIALLAYER(#$mat,${step.real(layer.thicknessM)},\$," +
                    "'${step.str(layer.name)}',\$,\$,\$)"
            )
        }
        val layerSet = step.add(
            "IFCMATERIALLAYERSET((${layerRefs.joinToString(",") { "#$it" }})," +
                "'${step.str(type.name)}',\$)"
        )
        val usage = step.add(
            "IFCMATERIALLAYERSETUSAGE(#$layerSet,.AXIS2.,.POSITIVE.," +
                "${step.real(-type.thicknessM / 2.0)},\$)"
        )
        val typeEntity = step.add(
            "IFCWALLTYPE('${step.guid("walltype:" + type.id)}',#$owner," +
                "'${step.str(type.name)}',\$,\$,\$,\$,\$,\$,.STANDARD.)"
        )
        wallTypeEntities[type.id] = typeEntity
        step.add(
            "IFCRELASSOCIATESMATERIAL('${step.guid("matassoc:" + type.id)}'," +
                "#$owner,\$,\$,(#$typeEntity),#$usage)"
        )
        // Pset_WallCommon on the type.
        val props = mutableListOf<Int>()
        props += step.add(
            "IFCPROPERTYSINGLEVALUE('IsExternal',\$," +
                "IFCBOOLEAN(${if (type.external) ".T." else ".F."}),\$)"
        )
        props += step.add(
            "IFCPROPERTYSINGLEVALUE('LoadBearing',\$," +
                "IFCBOOLEAN(${if (type.loadBearing) ".T." else ".F."}),\$)"
        )
        if (type.fireRating.isNotBlank()) {
            props += step.add(
                "IFCPROPERTYSINGLEVALUE('FireRating',\$," +
                    "IFCLABEL('${step.str(type.fireRating)}'),\$)"
            )
        }
        val pset = step.add(
            "IFCPROPERTYSET('${step.guid("pset:" + type.id)}',#$owner," +
                "'Pset_WallCommon',\$,(${props.joinToString(",") { "#$it" }}))"
        )
        step.add(
            "IFCRELDEFINESBYPROPERTIES('${step.guid("psetrel:" + type.id)}'," +
                "#$owner,\$,\$,(#$typeEntity),#$pset)"
        )
    }
    val wallEntitiesByType = mutableMapOf<String, MutableList<Int>>()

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
            w.typeId?.let { wallEntitiesByType.getOrPut(it) { mutableListOf() } += wall }
            // Qto_WallBaseQuantities: length, gross/net area, volume.
            val deduction = p.openings.filter { it.wallId == w.id }
                .sumOf { it.widthM * it.heightM }
            val netArea = max(0.0, len * w.heightM - deduction)
            val qLen = step.add(
                "IFCQUANTITYLENGTH('Length',\$,\$,${step.real(len)},\$)")
            val qArea = step.add(
                "IFCQUANTITYAREA('GrossSideArea',\$,\$," +
                    "${step.real(len * w.heightM)},\$)")
            val qNet = step.add(
                "IFCQUANTITYAREA('NetSideArea',\$,\$,${step.real(netArea)},\$)")
            val qVol = step.add(
                "IFCQUANTITYVOLUME('NetVolume',\$,\$," +
                    "${step.real(netArea * w.thicknessM)},\$)")
            val qto = step.add(
                "IFCELEMENTQUANTITY('${step.guid("qto:" + w.id)}',#$owner," +
                    "'Qto_WallBaseQuantities',\$,\$,(#$qLen,#$qArea,#$qNet,#$qVol))"
            )
            step.add(
                "IFCRELDEFINESBYPROPERTIES('${step.guid("qtorel:" + w.id)}'," +
                    "#$owner,\$,\$,(#$wall),#$qto)"
            )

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
                // The filling element: IfcDoor / IfcWindow with mark + size.
                val fillPlacement = localPlacement(
                    storeyPlacement,
                    Vec2(
                        w.a.x + dir.x * (o.offsetM + o.widthM / 2.0),
                        w.a.y + dir.y * (o.offsetM + o.widthM / 2.0)
                    ),
                    o.sillM, dir
                )
                val fillShape = boxShape(0.0, o.widthM, w.thicknessM, o.heightM)
                val fillName = o.mark.ifBlank { "$kind ${o.id}" }
                val fill = if (o.type == OpeningType.DOOR) {
                    step.add(
                        "IFCDOOR('${step.guid("door:" + o.id)}',#$owner," +
                            "'${step.str(fillName)}',\$,\$,#$fillPlacement," +
                            "#$fillShape,'${step.str(o.mark)}'," +
                            "${step.real(o.heightM)},${step.real(o.widthM)}," +
                            ".DOOR.,\$,\$)"
                    )
                } else {
                    step.add(
                        "IFCWINDOW('${step.guid("window:" + o.id)}',#$owner," +
                            "'${step.str(fillName)}',\$,\$,#$fillPlacement," +
                            "#$fillShape,'${step.str(o.mark)}'," +
                            "${step.real(o.heightM)},${step.real(o.widthM)}," +
                            ".WINDOW.,\$,\$)"
                    )
                }
                step.add(
                    "IFCRELFILLSELEMENT('${step.guid("fills:" + o.id)}',#$owner," +
                        "\$,\$,#$opening,#$fill)"
                )
                contained += fill
            }
        }
        // Spaces (rooms) with base quantities.
        val spaceIds = mutableListOf<Int>()
        for (room in p.rooms.filter { it.floorId == floor.id && it.polygon.size >= 3 }) {
            val pts = (room.polygon + room.polygon.first()).map { pt ->
                step.point2(pt.x, pt.y)
            }
            val polyline = step.add(
                "IFCPOLYLINE((${pts.joinToString(",") { "#$it" }}))")
            val profile = step.add(
                "IFCARBITRARYCLOSEDPROFILEDEF(.AREA.,\$,#$polyline)")
            val solid = step.add(
                "IFCEXTRUDEDAREASOLID(#$profile,#$worldPlacement,#$zDir," +
                    "${step.real(max(floor.heightM, 0.001))})"
            )
            val rep = step.add(
                "IFCSHAPEREPRESENTATION(#$context,'Body','SweptSolid',(#$solid))")
            val shape = step.add("IFCPRODUCTDEFINITIONSHAPE(\$,\$,(#$rep))")
            val spacePlacement = localPlacement(
                storeyPlacement, Vec2(0.0, 0.0), 0.0, Vec2(1.0, 0.0))
            val space = step.add(
                "IFCSPACE('${step.guid("space:" + room.id)}',#$owner," +
                    "'${step.str(room.name)}',\$,\$,#$spacePlacement,#$shape," +
                    "'${step.str(room.name)}',.ELEMENT.,.INTERNAL.,\$)"
            )
            spaceIds += space
            val perimeter = room.polygon.indices.sumOf { i ->
                val a = room.polygon[i]
                val b = room.polygon[(i + 1) % room.polygon.size]
                kotlin.math.hypot(b.x - a.x, b.y - a.y)
            }
            val qArea = step.add(
                "IFCQUANTITYAREA('GrossFloorArea',\$,\$," +
                    "${step.real(roomArea(room))},\$)")
            val qPer = step.add(
                "IFCQUANTITYLENGTH('NetPerimeter',\$,\$," +
                    "${step.real(perimeter)},\$)")
            val qto = step.add(
                "IFCELEMENTQUANTITY('${step.guid("spaceqto:" + room.id)}',#$owner," +
                    "'Qto_SpaceBaseQuantities',\$,\$,(#$qArea,#$qPer))"
            )
            step.add(
                "IFCRELDEFINESBYPROPERTIES('${step.guid("spaceqtorel:" + room.id)}'," +
                    "#$owner,\$,\$,(#$space),#$qto)"
            )
        }
        if (spaceIds.isNotEmpty()) {
            step.add(
                "IFCRELAGGREGATES('${step.guid("spaces:" + floor.id)}',#$owner," +
                    "\$,\$,#$storey,(${spaceIds.joinToString(",") { "#$it" }}))"
            )
        }
        // Components: columns and furnishings.
        for (inst in p.components.filter { it.floorId == floor.id }) {
            val type = p.componentTypes.firstOrNull { it.id == inst.typeId } ?: continue
            val rad = Math.toRadians(inst.rotationDeg)
            val dir = Vec2(kotlin.math.cos(rad), kotlin.math.sin(rad))
            val placement = localPlacement(storeyPlacement, inst.at, 0.0, dir)
            val shape = boxShape(0.0, type.widthM, type.depthM, type.heightM)
            val entity = if (type.kind == ComponentKind.COLUMN) {
                step.add(
                    "IFCCOLUMN('${step.guid("cmp:" + inst.id)}',#$owner," +
                        "'${step.str(type.name)}',\$,\$,#$placement,#$shape,\$,.COLUMN.)"
                )
            } else {
                step.add(
                    "IFCFURNISHINGELEMENT('${step.guid("cmp:" + inst.id)}',#$owner," +
                        "'${step.str(type.name)}',\$,\$,#$placement,#$shape,\$)"
                )
            }
            contained += entity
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
    for ((typeId, wallEntities) in wallEntitiesByType) {
        val typeEntity = wallTypeEntities[typeId] ?: continue
        step.add(
            "IFCRELDEFINESBYTYPE('${step.guid("typedef:" + typeId)}',#$owner," +
                "\$,\$,(${wallEntities.joinToString(",") { "#$it" }}),#$typeEntity)"
        )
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
