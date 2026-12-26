package com.ohadapps.archivibe.ai

import com.ohadapps.archivibe.core.Project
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
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun ask(apiKey: String, model: String, project: Project, command: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = JSONObject()
                    .put("model", model)
                    .put("temperature", 0.1)
                    .put("max_tokens", 1200)
                    .put("messages", JSONArray()
                        .put(JSONObject().put("role", "system").put("content", buildSystemPrompt(project)))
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
