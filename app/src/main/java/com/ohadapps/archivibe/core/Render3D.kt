package com.ohadapps.vibechitect.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Local 3D rendering maths: sun lighting, ground shadows, real opening
 * cut-outs and perspective. Pure Kotlin, unit-tested on the JVM; the
 * Compose canvas in ui/Views3D.kt only paints what this computes.
 *
 * World axes match the plan: x east, y north, z up, metres.
 */
data class Vec3(val x: Double, val y: Double, val z: Double) {
    operator fun minus(other: Vec3) = Vec3(x - other.x, y - other.y, z - other.z)
    fun cross(other: Vec3) = Vec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x
    )
    fun dot(other: Vec3): Double = x * other.x + y * other.y + z * other.z
    fun length(): Double = sqrt(dot(this))
    fun normalized(): Vec3 {
        val len = length()
        return if (len < 1e-9) Vec3(0.0, 0.0, 1.0) else Vec3(x / len, y / len, z / len)
    }
}

/** Direction from a surface towards the sun (south-east, fairly high). */
val SUN_DIRECTION: Vec3 = Vec3(0.55, -0.45, 0.85).normalized()

/** Outward normal of a polygon face (Newell's method, winding-aware). */
fun faceNormal(points: List<Vec3>): Vec3 {
    var nx = 0.0; var ny = 0.0; var nz = 0.0
    for (i in points.indices) {
        val a = points[i]
        val b = points[(i + 1) % points.size]
        nx += (a.y - b.y) * (a.z + b.z)
        ny += (a.z - b.z) * (a.x + b.x)
        nz += (a.x - b.x) * (a.y + b.y)
    }
    return Vec3(nx, ny, nz).normalized()
}

/**
 * Diffuse sun factor for a face: 1.0 fully sunlit, down to a soft
 * ambient floor so shaded walls stay readable instead of going black.
 * Up-facing surfaces also pick up a little sky light.
 */
fun sunShadeFactor(normal: Vec3, sun: Vec3 = SUN_DIRECTION): Double {
    val diffuse = max(0.0, normal.normalized().dot(sun.normalized()))
    val sky = max(0.0, normal.normalized().z) * 0.12
    return (0.52 + 0.58 * diffuse + sky).coerceIn(0.45, 1.18)
}

/**
 * True when a face points away from the camera and can be culled.
 * [camera] yaw/pitch describe where the camera sits relative to the
 * model centre, matching [projectPoint].
 */
fun isBackFace(normal: Vec3, camera: CameraState): Boolean {
    // Unit vector from the model towards the camera.
    val toCamera = Vec3(
        -kotlin.math.sin(camera.yawRad) * kotlin.math.cos(camera.pitchRad),
        -kotlin.math.cos(camera.yawRad) * kotlin.math.cos(camera.pitchRad),
        kotlin.math.sin(camera.pitchRad)
    )
    return normal.normalized().dot(toCamera) < -0.02
}

/**
 * Ground shadow of a raised polygon: every point slides away from the
 * sun until it reaches z = [groundZ]. Higher points cast longer
 * shadows, which is what makes the model sit on the ground.
 */
fun groundShadow(points: List<Vec3>, groundZ: Double = 0.0, sun: Vec3 = SUN_DIRECTION): List<Vec3> =
    points.map { p ->
        val t = if (sun.z > 0.05) max(0.0, (p.z - groundZ) / sun.z) else 0.0
        Vec3(p.x - sun.x * t, p.y - sun.y * t, groundZ)
    }

/** A rectangle in wall-local coordinates: along the wall, and height. */
data class WallRect(val fromM: Double, val toM: Double, val bottomM: Double, val topM: Double)

/**
 * Splits one wall face into solid rectangles around its openings, so
 * doors and windows are real holes with glass/door panels inside them
 * instead of stickers on a solid wall. Openings are clamped to the
 * wall; overlapping openings merge.
 */
fun wallFaceRects(wallLengthM: Double, wallHeightM: Double, openings: List<Opening>): List<WallRect> {
    if (wallLengthM <= 0.0 || wallHeightM <= 0.0) return emptyList()
    val holes = openings
        .map {
            WallRect(
                fromM = it.offsetM.coerceIn(0.0, wallLengthM),
                toM = (it.offsetM + it.widthM).coerceIn(0.0, wallLengthM),
                bottomM = it.sillM.coerceIn(0.0, wallHeightM),
                topM = (it.sillM + it.heightM).coerceIn(0.0, wallHeightM)
            )
        }
        .filter { it.toM - it.fromM > 0.02 && it.topM - it.bottomM > 0.02 }
        .sortedBy { it.fromM }
    if (holes.isEmpty()) return listOf(WallRect(0.0, wallLengthM, 0.0, wallHeightM))

    val rects = mutableListOf<WallRect>()
    var cursor = 0.0
    for (hole in holes) {
        if (hole.fromM > cursor + 0.01) {
            rects += WallRect(cursor, hole.fromM, 0.0, wallHeightM)
        }
        val from = max(cursor, hole.fromM)
        if (hole.bottomM > 0.01) rects += WallRect(from, hole.toM, 0.0, hole.bottomM)
        if (hole.topM < wallHeightM - 0.01) {
            rects += WallRect(from, hole.toM, hole.topM, wallHeightM)
        }
        cursor = max(cursor, hole.toM)
    }
    if (cursor < wallLengthM - 0.01) {
        rects += WallRect(cursor, wallLengthM, 0.0, wallHeightM)
    }
    return rects.filter { it.toM - it.fromM > 0.01 && it.topM - it.bottomM > 0.01 }
}

/**
 * Perspective scale for a point at [depthM] (metres behind the model
 * centre, as returned by [projectPoint]). [strength] 0 is the old
 * orthographic camera; eye-level and corner views use a gentle value
 * so near walls read larger than far ones without distorting the plan.
 */
fun perspectiveScale(strength: Double, depthM: Double, spanM: Double): Double {
    if (strength <= 0.0 || spanM <= 0.0) return 1.0
    val denom = 1.0 + strength * depthM / spanM
    return (1.0 / denom.coerceAtLeast(0.45)).coerceIn(0.55, 1.9)
}

/** Clamps a value into a colour multiplier range used by the painter. */
fun clampShade(factor: Double): Float = min(1.25, max(0.35, factor)).toFloat()
