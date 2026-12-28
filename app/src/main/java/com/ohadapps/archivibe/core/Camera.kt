package com.ohadapps.vibechitect.core

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Camera for the live 3D panel — pure math, unit-tested on the JVM.
 *
 * Coordinates match the plan: x east, y north, z up (metres).
 * [CameraState.yawRad] is the compass direction the camera *looks*
 * (0 = looking north, i.e. the camera sits south of the house: the
 * Front view; -90° = looking west, camera in the east: the Side view).
 * [CameraState.pitchRad] is how high the camera sits: 0 = eye level,
 * ~90° = straight down (Top). [CameraState.zoom] multiplies the
 * fit-to-panel scale.
 *
 * The projection is a true orthographic camera (no mirroring): in Top
 * view north is up and east is right, exactly like the clean plan.
 */
data class CameraState(
    val yawRad: Double,
    val pitchRad: Double,
    val zoom: Double,
    /** 0 = orthographic; eye-level views use a gentle perspective. */
    val perspective: Double = 0.0
)

const val CAMERA_MIN_PITCH_RAD = 0.02
const val CAMERA_MAX_PITCH_RAD = 1.55
const val CAMERA_MIN_ZOOM = 0.35
const val CAMERA_MAX_ZOOM = 4.0

/** Named viewpoints offered as chips above the live 3D model. */
enum class CameraPreset(
    val label: String,
    val yawDeg: Double,
    val pitchDeg: Double,
    val zoom: Double,
    val perspective: Double = 0.0
) {
    TOP("Top", yawDeg = 0.0, pitchDeg = 88.5, zoom = 1.45),
    FRONT("Front", yawDeg = 0.0, pitchDeg = 10.0, zoom = 1.25, perspective = 0.10),
    SIDE("Side", yawDeg = -90.0, pitchDeg = 10.0, zoom = 1.25, perspective = 0.10),
    ISOMETRIC("Isometric", yawDeg = -45.0, pitchDeg = 35.3, zoom = 1.0, perspective = 0.16),
    CORNER("Corner", yawDeg = -28.0, pitchDeg = 18.0, zoom = 1.25, perspective = 0.42),
    EYE_LEVEL("Eye-level", yawDeg = -15.0, pitchDeg = 4.0, zoom = 1.2, perspective = 0.55);

    fun state(): CameraState = CameraState(
        yawRad = Math.toRadians(yawDeg),
        pitchRad = Math.toRadians(pitchDeg),
        zoom = zoom,
        perspective = perspective
    )
}

/** The view the panel opens with, and double-tap returns to. */
val DEFAULT_CAMERA: CameraState = CameraPreset.ISOMETRIC.state()

fun clampCamera(camera: CameraState): CameraState = CameraState(
    yawRad = camera.yawRad,
    pitchRad = camera.pitchRad.coerceIn(CAMERA_MIN_PITCH_RAD, CAMERA_MAX_PITCH_RAD),
    zoom = camera.zoom.coerceIn(CAMERA_MIN_ZOOM, CAMERA_MAX_ZOOM),
    perspective = camera.perspective.coerceIn(0.0, 0.8)
)

/**
 * Signed shortest turn from [fromRad] to [toRad], in (-π, π]. Preset
 * changes animate along this, so going from Side (-90°) to Front (0°)
 * never spins the long way around.
 */
fun shortestYawDelta(fromRad: Double, toRad: Double): Double {
    var delta = (toRad - fromRad) % (2 * PI)
    if (delta > PI) delta -= 2 * PI
    if (delta <= -PI) delta += 2 * PI
    return delta
}

/** Interpolates between two cameras; yaw takes the shortest turn. */
fun lerpCamera(from: CameraState, to: CameraState, t: Double): CameraState {
    val k = t.coerceIn(0.0, 1.0)
    return clampCamera(
        CameraState(
            yawRad = from.yawRad + shortestYawDelta(from.yawRad, to.yawRad) * k,
            pitchRad = from.pitchRad + (to.pitchRad - from.pitchRad) * k,
            zoom = from.zoom + (to.zoom - from.zoom) * k,
            perspective = from.perspective + (to.perspective - from.perspective) * k
        )
    )
}

/** Smooth ease for preset flights: slow-fast-slow, no overshoot. */
fun easeInOutCubic(t: Double): Double {
    val k = t.coerceIn(0.0, 1.0)
    return if (k < 0.5) 4 * k * k * k else 1 - (-2 * k + 2).let { it * it * it } / 2
}

/** A projected point: screen-plane metres (x right, y down) + depth. */
data class ProjectedPoint(val x: Double, val y: Double, val depth: Double)

/**
 * Orthographic projection of a world point around centre ([cx], [cy]).
 * Larger [ProjectedPoint.depth] is farther from the camera, so faces
 * sort by descending depth (painter's algorithm).
 */
fun projectPoint(
    camera: CameraState,
    cx: Double, cy: Double,
    x: Double, y: Double, z: Double
): ProjectedPoint {
    val dx = x - cx
    val dy = y - cy
    // Screen-right and into-the-screen directions for this yaw.
    val screenX = dx * cos(camera.yawRad) - dy * sin(camera.yawRad)
    val depth = dx * sin(camera.yawRad) + dy * cos(camera.yawRad)
    val screenY = -depth * sin(camera.pitchRad) - z * cos(camera.pitchRad)
    return ProjectedPoint(screenX, screenY, depth)
}
