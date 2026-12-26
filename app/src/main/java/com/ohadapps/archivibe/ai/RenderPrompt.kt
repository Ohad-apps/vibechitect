package com.ohadapps.vibechitect.ai

import com.ohadapps.vibechitect.core.OpeningType
import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.RoofType
import com.ohadapps.vibechitect.core.roomArea
import com.ohadapps.vibechitect.core.wallLength
import com.ohadapps.vibechitect.core.wallTypeOf
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

/**
 * "Render" in Vibechitect is an honest simulation: an NVIDIA image model
 * (FLUX) paints a photorealistic impression from a detailed prompt built
 * out of the parametric CAD model — dimensions, rooms, materials, openings,
 * view and style. It is labelled in the UI as an AI illustration, never as
 * a physically accurate render. This file builds that prompt and parses
 * the image response; both are pure and unit-tested.
 */

enum class RenderStyle(val label: String, val prompt: String) {
    MODERN_WARM(
        "Modern warm",
        "warm modern architecture, white render and natural oak accents, " +
            "large black-framed glazing, soft landscaping, olive tree"
    ),
    MINIMAL_WHITE(
        "Minimal white",
        "minimalist white architecture, clean flat planes, frameless glass, " +
            "pale gravel garden, one sculptural pine"
    ),
    MEDITERRANEAN(
        "Mediterranean",
        "Mediterranean stone house, local limestone walls, terracotta roof tiles, " +
            "arched openings, cypress trees, warm evening light"
    ),
    SCANDINAVIAN(
        "Scandinavian",
        "Scandinavian timber architecture, vertical cedar cladding, " +
            "steep dark roof, cosy warm window light, green lawn"
    )
}

enum class RenderView(val label: String, val prompt: String) {
    EXTERIOR(
        "Exterior",
        "exterior three-quarter view from the south-east at eye level, " +
            "35mm architectural photography"
    ),
    AERIAL(
        "Aerial",
        "aerial drone view at 45 degrees showing the roof and the full " +
            "footprint in its plot, architectural visualisation"
    ),
    INTERIOR(
        "Interior",
        "interior view of the main living space looking towards the largest " +
            "windows, furnished, 24mm architectural interior photography"
    )
}

enum class RenderLight(val label: String, val prompt: String) {
    GOLDEN("Golden hour", "golden hour sunlight, long soft shadows, warm sky"),
    DAY("Daylight", "bright midday daylight, clear blue sky, crisp shadows"),
    DUSK("Dusk", "blue-hour dusk, warm light glowing from the windows")
}

/**
 * Image models offered for Render. Endpoint path is per-model on NVIDIA.
 *
 * Only models verified live on the account are listed (probed in CI with
 * the org secret, status-only: scripts/probe_render_models.py).
 * FLUX.1-dev/schnell reached end of life on 2026-12-06 and answer
 * HTTP 410 Gone, so they are gone from this list; the default is
 * FLUX.2-klein-4b, which answers in seconds. Its endpoint rejects
 * steps > 4, cfg_scale > 1 and any `seed` field (422), so the request
 * body is built per model by [renderRequestBody].
 */
data class RenderModel(
    val id: String,
    val label: String,
    val steps: Int,
    val cfgScale: Double,
    val width: Int = 1344,
    val height: Int = 768,
    /** FLUX.2-klein-4b hard-caps prompts at 800 chars; stay under it. */
    val maxPromptChars: Int = 780
)

val RENDER_MODELS = listOf(
    RenderModel(
        "black-forest-labs/flux.2-klein-4b", "FLUX.2-klein-4b · fast",
        steps = 4, cfgScale = 1.0
    ),
    RenderModel(
        "black-forest-labs/flux-3-image-klein", "FLUX.3-image-klein · quality",
        steps = 20, cfgScale = 3.5, maxPromptChars = 1400
    )
)

/** HTTP codes that mean "this image model is retired / not on the account". */
fun isRetiredImageModel(httpCode: Int): Boolean = httpCode == 410 || httpCode == 404

/**
 * Try order for a render: the selected model first, then the other live
 * models. A switch only happens on 410/404 and is always reported to
 * the user (see [renderSwitchNotice]) — never a silent fallback.
 */
fun renderFallbackOrder(selected: RenderModel): List<RenderModel> =
    listOf(selected) + RENDER_MODELS.filter { it.id != selected.id }

/** User-facing explanation when a retired model is switched visibly. */
fun renderSwitchNotice(from: RenderModel, to: RenderModel, httpCode: Int): String =
    "${from.label} is retired on NVIDIA (HTTP $httpCode) — " +
        "rendered with ${to.label} instead. The model choice above now shows ${to.label}."

/**
 * Trims [prompt] to [maxChars] at a sentence boundary when possible, so
 * the model never rejects the render for prompt length alone.
 */
fun truncateRenderPrompt(prompt: String, maxChars: Int): String {
    if (prompt.length <= maxChars) return prompt
    val cut = prompt.take(maxChars)
    val sentenceEnd = cut.lastIndexOf(". ")
    return if (sentenceEnd > maxChars / 2) cut.take(sentenceEnd + 1) else cut.trim()
}

/** Per-model request body. No `seed`: klein endpoints reject it (422). */
fun renderRequestBody(model: RenderModel, prompt: String): JSONObject =
    JSONObject()
        .put("prompt", truncateRenderPrompt(prompt, model.maxPromptChars))
        .put("width", model.width)
        .put("height", model.height)
        .put("steps", model.steps)
        .put("cfg_scale", model.cfgScale)

const val RENDER_DISCLAIMER =
    "AI render for illustration — generated by an NVIDIA image model from " +
        "your plan, not a physically accurate render. Proportions follow " +
        "the prompt, not the CAD geometry, so check dimensions in the plan."

/**
 * Builds the detailed image prompt from the parametric model. Everything
 * measurable in the plan is stated in metres so the image model has the
 * best chance of respecting the design; style/view/light are the user's
 * choices in the Render dialog.
 */
fun buildRenderPrompt(
    project: Project,
    style: RenderStyle = RenderStyle.MODERN_WARM,
    view: RenderView = RenderView.EXTERIOR,
    light: RenderLight = RenderLight.GOLDEN
): String {
    val walls = project.walls
    val rooms = project.rooms
    val sb = StringBuilder()
    sb.append("Photorealistic architectural render, ")
    sb.append(view.prompt).append(", ").append(light.prompt).append(". ")

    if (walls.isNotEmpty()) {
        val minX = walls.minOf { min(it.a.x, it.b.x) }
        val maxX = walls.maxOf { max(it.a.x, it.b.x) }
        val minY = walls.minOf { min(it.a.y, it.b.y) }
        val maxY = walls.maxOf { max(it.a.y, it.b.y) }
        val floors = project.floors.size
        val height = project.floors.sumOf { it.heightM }
        sb.append(
            "A ${if (floors == 1) "single-storey" else "$floors-storey"} house, " +
                "footprint ${fmt1(maxX - minX)} by ${fmt1(maxY - minY)} metres, " +
                "wall height ${fmt1(height)} metres. "
        )
    }
    if (rooms.isNotEmpty()) {
        val roomText = rooms.joinToString(", ") { room ->
            val xs = room.polygon.map { it.x }; val ys = room.polygon.map { it.y }
            "${room.name} ${fmt1(xs.max() - xs.min())}x${fmt1(ys.max() - ys.min())} m " +
                "(${fmt1(roomArea(room))} m²)"
        }
        sb.append("Floor plan with ${rooms.size} rooms: $roomText. ")
    }
    val materials = walls.mapNotNull { project.wallTypeOf(it) }
        .distinctBy { it.id }
        .joinToString(", ") { "${it.name.lowercase()} (${it.materialSummary.lowercase()})" }
    if (materials.isNotBlank()) sb.append("Wall construction: $materials. ")

    val doors = project.openings.count { it.type == OpeningType.DOOR }
    val windows = project.openings.count { it.type == OpeningType.WINDOW }
    if (doors + windows > 0) {
        sb.append("Openings: $doors doors, $windows windows, placed as in the plan. ")
    }
    project.roofs.firstOrNull()?.let { roof ->
        sb.append(
            if (roof.type == RoofType.PITCHED)
                "Pitched roof at ${roof.pitchDeg.toInt()} degrees with ${fmt1(roof.overhangM)} m overhang. "
            else "Flat roof with a clean parapet. "
        )
    }
    val totalWall = walls.sumOf { wallLength(it) }
    if (totalWall > 0) sb.append("Total wall length ${fmt1(totalWall)} metres. ")

    sb.append("Style: ").append(style.prompt).append(". ")
    sb.append(
        "Keep the proportions and room layout faithful to the dimensions above. " +
            "No text, no watermark, no people, no cars, no distorted geometry, " +
            "ultra detailed, sharp focus, professional architectural visualisation."
    )
    return sb.toString()
}

/**
 * Parses an NVIDIA GenAI image response. Returns the base64 image payload,
 * or throws with an honest reason (content filtered, empty artifacts...).
 * Accepts the documented `artifacts[0].base64` shape plus the `image` /
 * `b64_json` variants some endpoints return.
 */
fun parseRenderResponse(json: String): String {
    val root = JSONObject(json)
    val artifacts = root.optJSONArray("artifacts")
    if (artifacts != null && artifacts.length() > 0) {
        val first = artifacts.getJSONObject(0)
        val finish = first.optString("finishReason", "")
        if (finish.equals("CONTENT_FILTERED", ignoreCase = true)) {
            throw RenderContentFilteredException()
        }
        if (finish.isNotBlank() && !finish.equals("SUCCESS", ignoreCase = true)) {
            throw IllegalStateException("Image model returned $finish")
        }
        val base64 = first.optString("base64", "")
        if (base64.isNotBlank()) return base64
    }
    val direct = root.optString("image", "").ifBlank { root.optString("b64_json", "") }
    if (direct.isNotBlank()) return direct
    val detail = root.optString("detail", "").ifBlank { root.optString("message", "") }
    throw IllegalStateException(
        if (detail.isNotBlank()) "Image model: $detail"
        else "Image model returned no image"
    )
}

private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)

/**
 * NVIDIA answered HTTP 200 with finishReason CONTENT_FILTERED and a
 * black placeholder image. Since 2026-12-19 NVIDIA's safety filter on
 * both klein models has been false-flagging harmless prompts (reported
 * on NVIDIA's developer forums, still open on 2026-12-26); the app
 * tries the other live model visibly, then explains honestly.
 */
class RenderContentFilteredException :
    IllegalStateException("NVIDIA content filter returned a black placeholder (CONTENT_FILTERED)")

/** Honest user message when every live image model is filter-blocked. */
const val RENDER_FILTERED_MESSAGE =
    "NVIDIA's image safety filter is currently rejecting every prompt " +
        "(CONTENT_FILTERED on both FLUX.2-klein-4b and FLUX.3-image-klein — " +
        "a known NVIDIA issue since 2026-12-19, not your plan or prompt). " +
        "Copy the prompt below into any image model, or retry later."
