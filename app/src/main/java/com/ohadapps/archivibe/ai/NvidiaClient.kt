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

/**
 * AI render: sends [prompt] (built from the CAD model by [buildRenderPrompt])
 * to an NVIDIA FLUX image model and returns the JPEG bytes. This is an
 * illustration, not a physical render — the UI labels it as such. Failures
 * surface with their HTTP reason; there is no silent fallback model.
 */
suspend fun NvidiaClient.renderImage(
    apiKey: String,
    renderModel: RenderModel,
    prompt: String,
    seed: Int = 42
): Result<ByteArray> = withContext(Dispatchers.IO) {
    runCatching {
        val body = JSONObject()
            .put("prompt", prompt)
            .put("width", 1344)
            .put("height", 768)
            .put("steps", renderModel.steps)
            .put("seed", seed)
        val req = Request.Builder()
            .url("https://ai.api.nvidia.com/v1/genai/${renderModel.id}")
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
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
                    404 -> "Image model ${renderModel.id} not available on this account"
                    422 -> "Image model rejected the request parameters"
                    429 -> "Rate limited by NVIDIA, wait and retry"
                    in 500..599 -> "NVIDIA image endpoint error, retry"
                    else -> "NVIDIA image request failed"
                }
                error("$hint (HTTP ${resp.code})")
            }
            android.util.Base64.decode(parseRenderResponse(text), android.util.Base64.DEFAULT)
        }
    }
}
