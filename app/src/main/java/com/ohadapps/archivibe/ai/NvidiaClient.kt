package com.ohadapps.vibechitect.ai

import com.ohadapps.vibechitect.core.Project
import com.ohadapps.vibechitect.core.Vec2
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** BYOK call to NVIDIA Build (OpenAI-compatible). Key comes from Keystore settings only. */
object NvidiaClient {
    internal val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun ask(apiKey: String, model: String, project: Project, command: String,
                    log: ActionLog? = null, focusRegion: List<Vec2>? = null): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject()
                    .put("model", model)
                    .put("temperature", 0.1)
                    .put("max_tokens", 1200)
                    .put("messages", JSONArray()
                        .put(JSONObject().put("role", "system").put("content", buildSystemPrompt(project, log, focusRegion)))
                        .put(JSONObject().put("role", "user").put("content", command)))
                val req = Request.Builder()
                    .url("https://integrate.api.nvidia.com/v1/chat/completions")
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json")
                    .post(body.toString().toRequestBody("application/json".toMediaType()))
                    .build()
                client.newCall(req).execute().use { resp ->
                    val text = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val hint = when (resp.code) {
                            401, 403 -> "API key rejected"
                            429 -> "Rate limited by NVIDIA, wait and retry"
                            in 500..599 -> "NVIDIA endpoint error, retry"
                            else -> "NVIDIA request failed"
                        }
                        error("$hint (HTTP ${resp.code})")
                    }
                    JSONObject(text).getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content")
                }
            }
        }
}

data class ModelProbe(val model: String, val alive: Boolean, val millis: Long, val note: String)

/** Life-check + speed probe for model picking. Never switches models silently. */
suspend fun NvidiaClient.probe(apiKey: String, model: String): ModelProbe =
    withContext(Dispatchers.IO) {
        val started = System.currentTimeMillis()
        val result = runCatching {
            val body = JSONObject()
                .put("model", model)
                .put("max_tokens", 4)
                .put("temperature", 0.0)
                .put("messages", JSONArray().put(
                    JSONObject().put("role", "user").put("content", "Reply with OK")))
            val req = Request.Builder()
                .url("https://integrate.api.nvidia.com/v1/chat/completions")
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            val probeClient = OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(25, TimeUnit.SECONDS)
                .build()
            probeClient.newCall(req).execute().use { resp ->
                resp.body?.string()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
            }
        }
        val ms = System.currentTimeMillis() - started
        ModelProbe(model, result.isSuccess, ms,
            if (result.isSuccess) "alive" else (result.exceptionOrNull()?.message ?: "no answer"))
    }

/** Fetch the account's model catalogue from NVIDIA Build. */
suspend fun NvidiaClient.listModels(apiKey: String): Result<List<String>> =
    withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://integrate.api.nvidia.com/v1/models")
                .header("Authorization", "Bearer $apiKey")
                .get().build()
            client.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                val data = JSONObject(text).getJSONArray("data")
                (0 until data.length()).map { data.getJSONObject(it).getString("id") }.sorted()
            }
        }
    }

val CURATED_MODELS = listOf(
    "nvidia/nemotron-3.5-super-vl-120b-a12b",
    "moonshotai/kimi-k3.1-pro",
    "z-ai/glm-5.3-flash",
    "stepfun-ai/step-5-preview",
    "minimaxai/minimax-m3.1-flash",
    "thinkingmachines/inkling-2-small"
)

/**
 * Vision call for sketch interpretation: the sketch image (PNG base64) plus
 * a text instruction go to a vision-language model (default Nemotron 3.5
 * Super VL). The model must answer with the same closed action JSON as
 * [NvidiaClient.ask]; the caller previews before applying. No fallback:
 * a text-only model or a down endpoint fails visibly with its reason.
 */
suspend fun NvidiaClient.askVision(
    apiKey: String,
    model: String,
    project: Project,
    instruction: String,
    sketchPngBase64: String,
    log: ActionLog? = null
): Result<String> = withContext(Dispatchers.IO) {
    runCatching {
        val userContent = JSONArray()
            .put(JSONObject().put("type", "text").put("text", instruction))
            .put(
                JSONObject().put("type", "image_url").put(
                    "image_url",
                    JSONObject().put("url", "data:image/png;base64,$sketchPngBase64")
                )
            )
        val body = JSONObject()
            .put("model", model)
            .put("temperature", 0.1)
            .put("max_tokens", 1200)
            .put(
                "messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", buildSystemPrompt(project, log)))
                    .put(JSONObject().put("role", "user").put("content", userContent))
            )
        val req = Request.Builder()
            .url("https://integrate.api.nvidia.com/v1/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(req).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                val hint = when (resp.code) {
                    401, 403 -> "API key rejected"
                    429 -> "Rate limited by NVIDIA, wait and retry"
                    in 500..599 -> "NVIDIA endpoint error, retry"
                    else -> "NVIDIA request failed"
                }
                error("$hint (HTTP ${resp.code}). The selected model may not accept images — Nemotron 3.5 Super VL does.")
            }
            JSONObject(text).getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").getString("content")
        }
    }
}

/** A finished render plus, when a retired model was switched, the notice. */
data class RenderOutcome(
    val bytes: ByteArray,
    val modelUsed: RenderModel,
    val switchNotice: String? = null
)

private class RenderHttpException(val code: Int, message: String) : Exception(message)

/**
 * AI render: sends [prompt] (built from the CAD model by [buildRenderPrompt])
 * to an NVIDIA FLUX image model and returns the image bytes. This is an
 * illustration, not a physical render — the UI labels it as such.
 *
 * Retirement handling: FLUX.1-dev/schnell reached end of life on
 * 2026-12-06 and answer HTTP 410 Gone. If the selected model answers
 * 410/404 (retired or not on the account), the next live model is tried
 * and the switch is reported in [RenderOutcome.switchNotice] so the UI
 * can show it and update the model choice — never a silent fallback.
 * Any other failure (key, rate limit, content filter, server error)
 * stops with its reason and no model switch.
 */
suspend fun NvidiaClient.renderImage(
    apiKey: String,
    renderModel: RenderModel,
    prompt: String
): Result<RenderOutcome> = withContext(Dispatchers.IO) {
    runCatching {
        val order = renderFallbackOrder(renderModel)
        var switchFrom: Pair<RenderModel, String>? = null
        var lastError: Exception? = null
        for (model in order) {
            try {
                val bytes = renderOnce(apiKey, model, prompt)
                val notice = switchFrom?.let { (from, reason) ->
                    if (reason == "filtered") {
                        "${from.label} was blocked by NVIDIA's content filter " +
                            "(CONTENT_FILTERED) — rendered with ${model.label} instead."
                    } else {
                        renderSwitchNotice(from, model, reason.toInt())
                    }
                }
                return@runCatching RenderOutcome(bytes, model, notice)
            } catch (e: RenderHttpException) {
                if (isRetiredImageModel(e.code) && model != order.last()) {
                    switchFrom = model to e.code.toString()
                    lastError = e
                    continue
                }
                throw e
            } catch (e: RenderContentFilteredException) {
                if (model != order.last()) {
                    switchFrom = model to "filtered"
                    lastError = e
                    continue
                }
                throw IllegalStateException(RENDER_FILTERED_MESSAGE)
            }
        }
        throw lastError ?: IllegalStateException("No image model available")
    }
}

private fun renderOnce(apiKey: String, model: RenderModel, prompt: String): ByteArray {
    val req = Request.Builder()
        .url("https://ai.api.nvidia.com/v1/genai/${model.id}")
        .header("Authorization", "Bearer $apiKey")
        .header("Accept", "application/json")
        .header("Content-Type", "application/json")
        .post(
            renderRequestBody(model, prompt).toString()
                .toRequestBody("application/json".toMediaType())
        )
        .build()
    val renderClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .build()
    renderClient.newCall(req).execute().use { resp ->
        val text = resp.body?.string().orEmpty()
        if (!resp.isSuccessful) {
            val hint = when (resp.code) {
                401, 403 -> "API key rejected for image models"
                404 -> "Image model ${model.id} not available on this account"
                410 -> "Image model ${model.id} is retired on NVIDIA (end of life)"
                422 -> "Image model ${model.id} rejected the request parameters"
                429 -> "Rate limited by NVIDIA, wait and retry"
                in 500..599 -> "NVIDIA image endpoint error, retry"
                else -> "NVIDIA image request failed"
            }
            throw RenderHttpException(resp.code, "$hint (HTTP ${resp.code})")
        }
        return android.util.Base64.decode(
            parseRenderResponse(text), android.util.Base64.DEFAULT
        )
    }
}
