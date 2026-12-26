package com.ohadapps.vibechitect.core

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * JSON serialisation for [Project] using org.json (the only non-Kotlin
 * dependency of the core module). The format is versioned ("version": 1)
 * and tolerant on read: optional fields fall back to the data-class
 * defaults, so older/partial files still load.
 */

private fun Vec2.toJsonObject(): JSONObject =
    JSONObject().put("x", x).put("y", y)

private fun JSONObject.toVec2(): Vec2 =
    Vec2(x = getDouble("x"), y = getDouble("y"))

private fun <T> JSONArray.mapObjects(transform: (JSONObject) -> T): List<T> =
    (0 until length()).map { transform(getJSONObject(it)) }

private fun <T> List<T>.toJsonArray(transform: (T) -> JSONObject): JSONArray {
    val array = JSONArray()
    forEach { array.put(transform(it)) }
    return array
}

/** Serialises the whole project to a JSON string. */
fun Project.toJson(): String {
    val root = JSONObject()
    root.put("version", 2)
    root.put("id", id)
    root.put("name", name)
    root.put("activeFloorId", activeFloorId)
    root.put("gridM", gridM)
    root.put("snap", snap)
    root.put("autoMerge", autoMerge)
    root.put("hiddenLayers", JSONArray(hiddenLayers.toList()))
    root.put("lockedLayers", JSONArray(lockedLayers.toList()))
    root.put("updatedAt", updatedAt)

    root.put("floors", floors.toJsonArray { floor ->
        JSONObject()
            .put("id", floor.id)
            .put("name", floor.name)
            .put("level", floor.level)
            .put("elevationM", floor.elevationM)
            .put("heightM", floor.heightM)
    })
    root.put("walls", walls.toJsonArray { wall ->
        JSONObject()
            .put("id", wall.id)
            .put("floorId", wall.floorId)
            .put("a", wall.a.toJsonObject())
            .put("b", wall.b.toJsonObject())
            .put("thicknessM", wall.thicknessM)
            .put("heightM", wall.heightM)
            .put("layer", wall.layer)
            .put("typeId", wall.typeId ?: JSONObject.NULL)
    })
    root.put("openings", openings.toJsonArray { opening ->
        JSONObject()
            .put("id", opening.id)
            .put("wallId", opening.wallId)
            .put("type", opening.type.name)
            .put("offsetM", opening.offsetM)
            .put("widthM", opening.widthM)
            .put("heightM", opening.heightM)
            .put("sillM", opening.sillM)
            .put("swing", opening.swing)
            .put("mark", opening.mark)
            .put("fireRating", opening.fireRating)
    })
    root.put("rooms", rooms.toJsonArray { room ->
        val polygon = JSONArray()
        room.polygon.forEach { polygon.put(it.toJsonObject()) }
        JSONObject()
            .put("id", room.id)
            .put("floorId", room.floorId)
            .put("name", room.name)
            .put("polygon", polygon)
            .put("layer", room.layer)
            .put("groupId", room.groupId ?: JSONObject.NULL)
    })
    root.put("stairs", stairs.toJsonArray { stair ->
        JSONObject()
            .put("id", stair.id)
            .put("floorId", stair.floorId)
            .put("origin", stair.origin.toJsonObject())
            .put("widthM", stair.widthM)
            .put("lengthM", stair.lengthM)
            .put("directionDeg", stair.directionDeg)
            .put("risers", stair.risers)
    })
    root.put("roofs", roofs.toJsonArray { roof ->
        JSONObject()
            .put("id", roof.id)
            .put("floorId", roof.floorId)
            .put("type", roof.type.name)
            .put("pitchDeg", roof.pitchDeg)
            .put("overhangM", roof.overhangM)
    })

    root.put("northDeg", northDeg)
    root.put("sheetScale", sheetScale)
    root.put("wallTypes", wallTypes.toJsonArray { t ->
        val layers = JSONArray()
        t.layers.forEach { l ->
            layers.put(JSONObject().put("name", l.name).put("material", l.material)
                .put("thicknessM", l.thicknessM).put("function", l.function))
        }
        JSONObject().put("id", t.id).put("name", t.name).put("layers", layers)
            .put("colorArgb", t.colorArgb).put("external", t.external)
            .put("loadBearing", t.loadBearing).put("fireRating", t.fireRating)
    })
    root.put("gridAxes", gridAxes.toJsonArray { g ->
        JSONObject().put("id", g.id).put("label", g.label)
            .put("vertical", g.vertical).put("positionM", g.positionM)
    })
    fun anchorJson(a: DimAnchor) = JSONObject()
        .put("kind", a.kind.name).put("wallId", a.wallId ?: JSONObject.NULL)
        .put("end", a.end).put("openingId", a.openingId ?: JSONObject.NULL)
        .put("gridId", a.gridId ?: JSONObject.NULL)
        .put("point", a.point?.toJsonObject() ?: JSONObject.NULL)
    root.put("dimensions", dimensions.toJsonArray { d ->
        JSONObject().put("id", d.id).put("floorId", d.floorId)
            .put("anchorA", anchorJson(d.anchorA)).put("anchorB", anchorJson(d.anchorB))
            .put("offsetM", d.offsetM).put("arrows", d.arrows)
    })
    root.put("componentTypes", componentTypes.toJsonArray { t ->
        JSONObject().put("id", t.id).put("name", t.name).put("kind", t.kind.name)
            .put("widthM", t.widthM).put("depthM", t.depthM)
            .put("heightM", t.heightM).put("colorArgb", t.colorArgb)
    })
    root.put("components", components.toJsonArray { c ->
        JSONObject().put("id", c.id).put("typeId", c.typeId)
            .put("floorId", c.floorId).put("at", c.at.toJsonObject())
            .put("rotationDeg", c.rotationDeg)
    })

    return root.toString()
}

/**
 * Parses a project written by [Project.toJson].
 *
 * @throws IllegalArgumentException if the text is not valid project JSON.
 */
fun projectFromJson(json: String): Project {
    try {
        val root = JSONObject(json)

        val floors = root.optJSONArray("floors")?.mapObjects { obj ->
            Floor(
                id = obj.getString("id"),
                name = obj.optString("name", "Floor"),
                level = obj.optInt("level", 0),
                elevationM = obj.optDouble("elevationM", 0.0),
                heightM = obj.optDouble("heightM", 2.8)
            )
        } ?: emptyList()

        val walls = root.optJSONArray("walls")?.mapObjects { obj ->
            Wall(
                id = obj.getString("id"),
                floorId = obj.getString("floorId"),
                a = obj.getJSONObject("a").toVec2(),
                b = obj.getJSONObject("b").toVec2(),
                thicknessM = obj.optDouble("thicknessM", 0.15),
                heightM = obj.optDouble("heightM", 2.8),
                layer = obj.optString("layer", "Walls"),
                typeId = obj.optString("typeId").ifBlank { null }
            )
        } ?: emptyList()

        val openings = root.optJSONArray("openings")?.mapObjects { obj ->
            Opening(
                id = obj.getString("id"),
                wallId = obj.getString("wallId"),
                type = OpeningType.valueOf(obj.getString("type")),
                offsetM = obj.getDouble("offsetM"),
                widthM = obj.getDouble("widthM"),
                heightM = obj.optDouble("heightM", 2.1),
                sillM = obj.optDouble("sillM", 0.0),
                swing = obj.optString("swing", "inward_left"),
                mark = obj.optString("mark", ""),
                fireRating = obj.optString("fireRating", "")
            )
        } ?: emptyList()

        val rooms = root.optJSONArray("rooms")?.mapObjects { obj ->
            Room(
                id = obj.getString("id"),
                floorId = obj.getString("floorId"),
                name = obj.optString("name", "Room"),
                polygon = obj.optJSONArray("polygon")
                    ?.mapObjects { it.toVec2() }
                    ?: emptyList(),
                layer = obj.optString("layer", "Rooms"),
                groupId = obj.optString("groupId").ifBlank { null }
            )
        } ?: emptyList()

        val stairs = root.optJSONArray("stairs")?.mapObjects { obj ->
            Stair(
                id = obj.getString("id"),
                floorId = obj.getString("floorId"),
                origin = obj.getJSONObject("origin").toVec2(),
                widthM = obj.optDouble("widthM", 1.0),
                lengthM = obj.optDouble("lengthM", 3.6),
                directionDeg = obj.optDouble("directionDeg", 0.0),
                risers = obj.optInt("risers", 16)
            )
        } ?: emptyList()

        val roofs = root.optJSONArray("roofs")?.mapObjects { obj ->
            Roof(
                id = obj.getString("id"),
                floorId = obj.getString("floorId"),
                type = RoofType.valueOf(obj.getString("type")),
                pitchDeg = obj.optDouble("pitchDeg", 30.0),
                overhangM = obj.optDouble("overhangM", 0.4)
            )
        } ?: emptyList()

        fun parseAnchor(obj: JSONObject?): DimAnchor {
            if (obj == null) return DimAnchor(DimAnchorKind.POINT, point = Vec2(0.0, 0.0))
            return DimAnchor(
                kind = runCatching { DimAnchorKind.valueOf(obj.optString("kind")) }
                    .getOrDefault(DimAnchorKind.POINT),
                wallId = obj.optString("wallId").ifBlank { null },
                end = obj.optInt("end", 0),
                openingId = obj.optString("openingId").ifBlank { null },
                gridId = obj.optString("gridId").ifBlank { null },
                point = obj.optJSONObject("point")?.toVec2()
            )
        }
        val wallTypes = root.optJSONArray("wallTypes")?.mapObjects { obj ->
            WallType(
                id = obj.getString("id"),
                name = obj.optString("name", "Wall type"),
                layers = obj.optJSONArray("layers")?.mapObjects { l ->
                    WallLayer(
                        name = l.optString("name", "Layer"),
                        material = l.optString("material", "Masonry"),
                        thicknessM = l.optDouble("thicknessM", 0.15),
                        function = l.optString("function", "structure")
                    )
                } ?: listOf(WallLayer("Core", "Masonry", 0.15)),
                colorArgb = obj.optLong("colorArgb", 0xFF475569),
                external = obj.optBoolean("external", false),
                loadBearing = obj.optBoolean("loadBearing", false),
                fireRating = obj.optString("fireRating", "")
            )
        } ?: defaultWallTypes()
        val gridAxes = root.optJSONArray("gridAxes")?.mapObjects { obj ->
            GridAxis(
                id = obj.getString("id"),
                label = obj.optString("label", "?"),
                vertical = obj.optBoolean("vertical", true),
                positionM = obj.optDouble("positionM", 0.0)
            )
        } ?: emptyList()
        val dimensions = root.optJSONArray("dimensions")?.mapObjects { obj ->
            Dimension(
                id = obj.getString("id"),
                floorId = obj.optString("floorId", ""),
                anchorA = parseAnchor(obj.optJSONObject("anchorA")),
                anchorB = parseAnchor(obj.optJSONObject("anchorB")),
                offsetM = obj.optDouble("offsetM", 0.6),
                arrows = obj.optBoolean("arrows", true)
            )
        } ?: emptyList()
        val componentTypes = root.optJSONArray("componentTypes")?.mapObjects { obj ->
            ComponentType(
                id = obj.getString("id"),
                name = obj.optString("name", "Component"),
                kind = runCatching { ComponentKind.valueOf(obj.optString("kind")) }
                    .getOrDefault(ComponentKind.TABLE),
                widthM = obj.optDouble("widthM", 1.0),
                depthM = obj.optDouble("depthM", 1.0),
                heightM = obj.optDouble("heightM", 0.9),
                colorArgb = obj.optLong("colorArgb", 0xFF64748B)
            )
        } ?: defaultComponentTypes()
        val components = root.optJSONArray("components")?.mapObjects { obj ->
            ComponentInstance(
                id = obj.getString("id"),
                typeId = obj.getString("typeId"),
                floorId = obj.optString("floorId", ""),
                at = obj.optJSONObject("at")?.toVec2() ?: Vec2(0.0, 0.0),
                rotationDeg = obj.optDouble("rotationDeg", 0.0)
            )
        } ?: emptyList()

        return Project(
            id = root.optString("id", "project"),
            name = root.optString("name", "Untitled plan"),
            floors = floors,
            walls = walls,
            openings = openings,
            rooms = rooms,
            stairs = stairs,
            roofs = roofs,
            activeFloorId = root.optString("activeFloorId", floors.firstOrNull()?.id ?: ""),
            gridM = root.optDouble("gridM", 1.0),
            snap = root.optBoolean("snap", true),
            autoMerge = root.optBoolean("autoMerge", false),
            hiddenLayers = root.optJSONArray("hiddenLayers")?.let { a ->
                (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.toSet()
            } ?: emptySet(),
            lockedLayers = root.optJSONArray("lockedLayers")?.let { a ->
                (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.toSet()
            } ?: emptySet(),
            wallTypes = wallTypes,
            gridAxes = gridAxes,
            dimensions = dimensions,
            componentTypes = componentTypes,
            components = components,
            northDeg = root.optDouble("northDeg", 0.0),
            sheetScale = root.optInt("sheetScale", 50),
            updatedAt = root.optLong("updatedAt", System.currentTimeMillis())
        )
    } catch (e: JSONException) {
        throw IllegalArgumentException("Invalid project JSON: ${e.message}", e)
    } catch (e: IllegalArgumentException) {
        // e.g. unknown enum value from OpeningType/RoofType.valueOf
        throw IllegalArgumentException("Invalid project JSON: ${e.message}", e)
    }
}
