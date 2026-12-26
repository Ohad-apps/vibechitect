package com.ohadapps.vibechitect.export

import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.RoofType
import com.ohadapps.vibechitect.core.wallLength
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.tan

/**
 * glTF 2.0 JSON (single embedded base64 buffer): walls as elongated boxes
 * with opening voids cut as sub-boxes (sill + lintel), roof as slab or
 * pitched prism over the floor footprint, stairs as stacked step boxes.
 * Plan (x east, y north, z up) maps to glTF Y-up as (x, z, -y).
 */
fun exportGltf(p: Project): String {
    val wallMesh = MeshBuilder()
    val roofMesh = MeshBuilder()
    val stairMesh = MeshBuilder()

    for (floor in sortedFloors(p)) {
        val baseZ = floor.elevationM
        for (w in wallsOn(p, floor)) {
            val len = wallLength(w)
            if (len < 1e-6) continue
            val (u, n) = wallDir(w)
            // Solid spans along the wall, split around openings.
            val openings = p.openings.filter { it.wallId == w.id }
                .sortedBy { it.offsetM }
            var cursor = 0.0
            fun solidBox(from: Double, to: Double, z0: Double, z1: Double) {
                if (to - from < 1e-6 || z1 - z0 < 1e-6) return
                val mid = wallPoint(w, (from + to) / 2.0)
                wallMesh.addBox(
                    center = Vec3(mid.x, baseZ + (z0 + z1) / 2.0, -mid.y),
                    u = Vec3(u.x, 0.0, -u.y) * ((to - from) / 2.0),
                    v = Vec3(n.x, 0.0, -n.y) * (w.thicknessM / 2.0),
                    wAxis = Vec3(0.0, (z1 - z0) / 2.0, 0.0)
                )
            }
            for (o in openings) {
                val oStart = o.offsetM.coerceIn(0.0, len)
                val oEnd = (o.offsetM + o.widthM).coerceIn(oStart, len)
                solidBox(cursor, oStart, 0.0, w.heightM)
                if (o.sillM > 0.0) solidBox(oStart, oEnd, 0.0, o.sillM)
                val head = o.sillM + o.heightM
                if (head < w.heightM) solidBox(oStart, oEnd, head, w.heightM)
                cursor = max(cursor, oEnd)
            }
            solidBox(cursor, len, 0.0, w.heightM)
        }

        // Stairs: solid steps rising towards directionDeg.
        for (st in p.stairs.filter { it.floorId == floor.id }) {
            val rad = Math.toRadians(st.directionDeg)
            val ux = cos(rad); val uy = sin(rad)
            val nx = -uy; val ny = ux
            val risers = max(st.risers, 1)
            val tread = st.lengthM / risers
            val rise = floor.heightM / risers
            for (i in 0 until risers) {
                val alongMid = (i + 0.5) * tread
                val cx = st.origin.x + ux * alongMid + nx * st.widthM / 2.0
                val cy = st.origin.y + uy * alongMid + ny * st.widthM / 2.0
                val topZ = (i + 1) * rise
                stairMesh.addBox(
                    center = Vec3(cx, baseZ + topZ / 2.0, -cy),
                    u = Vec3(ux, 0.0, -uy) * (tread / 2.0),
                    v = Vec3(nx, 0.0, -ny) * (st.widthM / 2.0),
                    wAxis = Vec3(0.0, topZ / 2.0, 0.0)
                )
            }
        }

        // Roof over this floor's footprint.
        val roof = p.roofs.firstOrNull { it.floorId == floor.id }
        val bounds = floorBounds(p, floor)
        if (roof != null && bounds != null) {
            val b = bounds.expanded(roof.overhangM)
            val roofBaseZ = baseZ + floor.heightM
            if (roof.type == RoofType.FLAT) {
                roofMesh.addBox(
                    center = Vec3(b.center.x, roofBaseZ + 0.075, -b.center.y),
                    u = Vec3(b.width / 2.0, 0.0, 0.0),
                    v = Vec3(0.0, 0.0, b.height / 2.0),
                    wAxis = Vec3(0.0, 0.075, 0.0)
                )
            } else {
                val pitch = roof.pitchDeg.coerceIn(5.0, 60.0)
                // Ridge runs along the longer axis.
                if (b.width >= b.height) {
                    val rise = tan(Math.toRadians(pitch)) * b.height / 2.0
                    val ridgeY = b.center.y
                    val sw = Vec3(b.minX, roofBaseZ, -b.minY)
                    val se = Vec3(b.maxX, roofBaseZ, -b.minY)
                    val ne = Vec3(b.maxX, roofBaseZ, -b.maxY)
                    val nw = Vec3(b.minX, roofBaseZ, -b.maxY)
                    val rw = Vec3(b.minX, roofBaseZ + rise, -ridgeY)
                    val re = Vec3(b.maxX, roofBaseZ + rise, -ridgeY)
                    roofMesh.addQuad(sw, se, re, rw)   // south slope
                    roofMesh.addQuad(ne, nw, rw, re)   // north slope
                    roofMesh.addTriangle(nw, sw, rw)   // west gable
                    roofMesh.addTriangle(se, ne, re)   // east gable
                } else {
                    val rise = tan(Math.toRadians(pitch)) * b.width / 2.0
                    val ridgeX = b.center.x
                    val sw = Vec3(b.minX, roofBaseZ, -b.minY)
                    val se = Vec3(b.maxX, roofBaseZ, -b.minY)
                    val ne = Vec3(b.maxX, roofBaseZ, -b.maxY)
                    val nw = Vec3(b.minX, roofBaseZ, -b.maxY)
                    val rs = Vec3(ridgeX, roofBaseZ + rise, -b.minY)
                    val rn = Vec3(ridgeX, roofBaseZ + rise, -b.maxY)
                    roofMesh.addQuad(se, ne, rn, rs)   // east slope
                    roofMesh.addQuad(nw, sw, rs, rn)   // west slope
                    roofMesh.addTriangle(sw, se, rs)   // south gable
                    roofMesh.addTriangle(ne, nw, rn)   // north gable
                }
            }
        }
    }

    return GltfWriter(p.name).apply {
        addMesh("Walls", wallMesh, doubleArrayOf(0.92, 0.90, 0.86, 1.0))
        addMesh("Roof", roofMesh, doubleArrayOf(0.65, 0.30, 0.22, 1.0))
        addMesh("Stairs", stairMesh, doubleArrayOf(0.60, 0.60, 0.62, 1.0))
    }.toJson()
}

private data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Double) = Vec3(x * s, y * s, z * s)
    fun cross(o: Vec3) = Vec3(
        y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x
    )
    fun normalized(): Vec3 {
        val l = kotlin.math.sqrt(x * x + y * y + z * z)
        return if (l < 1e-12) Vec3(0.0, 1.0, 0.0) else Vec3(x / l, y / l, z / l)
    }
}

private class MeshBuilder {
    val positions = mutableListOf<Float>()
    val normals = mutableListOf<Float>()
    val indices = mutableListOf<Int>()
    val isEmpty: Boolean get() = indices.isEmpty()

    private fun vertex(p: Vec3, n: Vec3): Int {
        positions += p.x.toFloat(); positions += p.y.toFloat(); positions += p.z.toFloat()
        normals += n.x.toFloat(); normals += n.y.toFloat(); normals += n.z.toFloat()
        return positions.size / 3 - 1
    }

    /** Quad a-b-c-d (counter-clockwise seen from outside). */
    fun addQuad(a: Vec3, b: Vec3, c: Vec3, d: Vec3) {
        val n = (b - a).cross(d - a).normalized()
        val ia = vertex(a, n); val ib = vertex(b, n)
        val ic = vertex(c, n); val id = vertex(d, n)
        indices += listOf(ia, ib, ic, ia, ic, id)
    }

    fun addTriangle(a: Vec3, b: Vec3, c: Vec3) {
        val n = (b - a).cross(c - a).normalized()
        val ia = vertex(a, n); val ib = vertex(b, n); val ic = vertex(c, n)
        indices += listOf(ia, ib, ic)
    }

    /** Box from centre + three half-extent axis vectors. */
    fun addBox(center: Vec3, u: Vec3, v: Vec3, wAxis: Vec3) {
        // 8 corners: sign combinations of (u, v, w).
        fun corner(su: Double, sv: Double, sw: Double) =
            center + u * su + v * sv + wAxis * sw
        val c000 = corner(-1.0, -1.0, -1.0)
        val c100 = corner(1.0, -1.0, -1.0)
        val c110 = corner(1.0, 1.0, -1.0)
        val c010 = corner(-1.0, 1.0, -1.0)
        val c001 = corner(-1.0, -1.0, 1.0)
        val c101 = corner(1.0, -1.0, 1.0)
        val c111 = corner(1.0, 1.0, 1.0)
        val c011 = corner(-1.0, 1.0, 1.0)
        addQuad(c001, c101, c111, c011) // top (+w)
        addQuad(c100, c000, c010, c110) // bottom (-w)
        addQuad(c100, c110, c111, c101) // +u
        addQuad(c000, c001, c011, c010) // -u
        addQuad(c010, c011, c111, c110) // +v
        addQuad(c000, c100, c101, c001) // -v
    }
}

private class GltfWriter(private val name: String) {
    private data class Part(val meshName: String, val mesh: MeshBuilder, val color: DoubleArray)
    private val parts = mutableListOf<Part>()

    fun addMesh(meshName: String, mesh: MeshBuilder, color: DoubleArray) {
        if (!mesh.isEmpty) parts += Part(meshName, mesh, color)
    }

    fun toJson(): String {
        val bufferViews = JSONArray()
        val accessors = JSONArray()
        val meshes = JSONArray()
        val materials = JSONArray()
        val nodes = JSONArray()
        val chunks = mutableListOf<ByteArray>()
        var byteOffset = 0

        fun addView(bytes: ByteArray, target: Int): Int {
            // glTF requires 4-byte alignment.
            val padded = if (bytes.size % 4 == 0) bytes
                else bytes + ByteArray(4 - bytes.size % 4)
            chunks += padded
            bufferViews.put(
                JSONObject()
                    .put("buffer", 0)
                    .put("byteOffset", byteOffset)
                    .put("byteLength", bytes.size)
                    .put("target", target)
            )
            byteOffset += padded.size
            return bufferViews.length() - 1
        }

        fun floatBytes(values: List<Float>): ByteArray {
            val buf = ByteBuffer.allocate(values.size * 4)
                .order(ByteOrder.LITTLE_ENDIAN)
            values.forEach { buf.putFloat(it) }
            return buf.array()
        }

        parts.forEachIndexed { i, part ->
            val mesh = part.mesh
            val posView = addView(floatBytes(mesh.positions), 34962)
            val normView = addView(floatBytes(mesh.normals), 34962)
            val idxBuf = ByteBuffer.allocate(mesh.indices.size * 4)
                .order(ByteOrder.LITTLE_ENDIAN)
            mesh.indices.forEach { idxBuf.putInt(it) }
            val idxView = addView(idxBuf.array(), 34963)

            val vertexCount = mesh.positions.size / 3
            val mins = DoubleArray(3) { Double.MAX_VALUE }
            val maxs = DoubleArray(3) { -Double.MAX_VALUE }
            for (v in 0 until vertexCount) {
                for (axis in 0..2) {
                    val value = mesh.positions[v * 3 + axis].toDouble()
                    if (value < mins[axis]) mins[axis] = value
                    if (value > maxs[axis]) maxs[axis] = value
                }
            }
            val posAccessor = accessors.length()
            accessors.put(
                JSONObject().put("bufferView", posView).put("componentType", 5126)
                    .put("count", vertexCount).put("type", "VEC3")
                    .put("min", JSONArray(mins.toList()))
                    .put("max", JSONArray(maxs.toList()))
            )
            val normAccessor = accessors.length()
            accessors.put(
                JSONObject().put("bufferView", normView).put("componentType", 5126)
                    .put("count", vertexCount).put("type", "VEC3")
            )
            val idxAccessor = accessors.length()
            accessors.put(
                JSONObject().put("bufferView", idxView).put("componentType", 5125)
                    .put("count", mesh.indices.size).put("type", "SCALAR")
            )

            materials.put(
                JSONObject()
                    .put("name", part.meshName)
                    .put("doubleSided", true)
                    .put(
                        "pbrMetallicRoughness", JSONObject()
                            .put("baseColorFactor", JSONArray(part.color.toList()))
                            .put("metallicFactor", 0.0)
                            .put("roughnessFactor", 0.9)
                    )
            )
            meshes.put(
                JSONObject().put("name", part.meshName).put(
                    "primitives", JSONArray().put(
                        JSONObject()
                            .put("attributes", JSONObject()
                                .put("POSITION", posAccessor)
                                .put("NORMAL", normAccessor))
                            .put("indices", idxAccessor)
                            .put("material", i)
                    )
                )
            )
            nodes.put(JSONObject().put("name", part.meshName).put("mesh", i))
        }

        val total = chunks.sumOf { it.size }
        val buffer = ByteArray(total)
        var pos = 0
        for (chunk in chunks) {
            chunk.copyInto(buffer, pos)
            pos += chunk.size
        }
        val root = JSONObject()
            .put("asset", JSONObject().put("version", "2.0")
                .put("generator", "Vibechitect"))
            .put("scene", 0)
            .put("scenes", JSONArray().put(
                JSONObject().put("name", name)
                    .put("nodes", JSONArray((0 until nodes.length()).toList()))
            ))
            .put("nodes", nodes)
            .put("meshes", meshes)
            .put("materials", materials)
            .put("accessors", accessors)
            .put("bufferViews", bufferViews)
            .put("buffers", JSONArray().put(
                JSONObject()
                    .put("byteLength", total)
                    .put(
                        "uri",
                        "data:application/octet-stream;base64," +
                            Base64.getEncoder().encodeToString(buffer)
                    )
            ))
        return root.toString()
    }
}
