package com.mcode.grammarkey.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal client for any OpenAI-compatible chat-completions endpoint.
 */
class AiClient(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String
) {

    /**
     * Lists the models the provider exposes on /models.
     * Works with any OpenAI-compatible endpoint (OpenAI, Anthropic, Gemini's
     * OpenAI-compatible path, Ollama, LM Studio, ...).
     */
    fun listModels(onResult: (Result<List<String>>) -> Unit) {
        Thread {
            try {
                val endpoint = baseUrl.trimEnd('/') + "/models"
                val conn = URL(endpoint).openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 15000
                conn.readTimeout = 30000
                if (apiKey.isNotBlank()) {
                    conn.setRequestProperty("Authorization", "Bearer " + apiKey)
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code !in 200..299) {
                    throw IOException("HTTP $code: " + raw.take(300))
                }
                onResult(Result.success(parseModels(raw)))
            } catch (t: Throwable) {
                onResult(Result.failure(t))
            }
        }.start()
    }

    /**
     * Lists the models a local server already has installed (Ollama-style
     * /api/tags). Returns an empty list for servers that do not expose it.
     */
    fun listLocalTags(root: String, onResult: (Result<List<String>>) -> Unit) {
        Thread {
            try {
                val conn = URL(root.trimEnd('/') + "/api/tags").openConnection() as HttpURLConnection
                conn.requestMethod = "GET"
                conn.connectTimeout = 10000
                conn.readTimeout = 20000
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code !in 200..299) throw IOException("HTTP $code: " + raw.take(200))
                val arr = JSONObject(raw).optJSONArray("models")
                val names = ArrayList<String>()
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val m = arr.optJSONObject(i)
                        val n = m?.optString("name")?.takeIf { it.isNotBlank() }
                            ?: m?.optString("model")?.takeIf { it.isNotBlank() }
                        if (n != null) names.add(n)
                    }
                }
                onResult(Result.success(names.sorted()))
            } catch (t: Throwable) {
                onResult(Result.failure(t))
            }
        }.start()
    }

    /**
     * Downloads a model into a local server and reports progress as it goes.
     * The server streams newline-delimited JSON, one object per status line.
     */
    fun pullModel(
        root: String,
        name: String,
        onProgress: (status: String, percent: Int) -> Unit,
        onDone: (Result<Unit>) -> Unit
    ) {
        Thread {
            try {
                val conn = URL(root.trimEnd('/') + "/api/pull").openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 15000
                conn.readTimeout = 600000
                conn.setRequestProperty("Content-Type", "application/json")
                val payload = JSONObject().apply {
                    put("name", name)
                    put("stream", true)
                }
                conn.outputStream.use { it.write(payload.toString().toByteArray()) }

                val code = conn.responseCode
                if (code !in 200..299) {
                    val err = conn.errorStream?.bufferedReader()?.use { it.readText() } ?: ""
                    throw IOException("HTTP $code: " + err.take(300))
                }

                var failed = false
                conn.inputStream.bufferedReader().useLines { lines ->
                    lines.forEach { line ->
                        if (line.isBlank()) return@forEach
                        try {
                            val obj = JSONObject(line)
                            val status = obj.optString("status")
                            val total = obj.optLong("total", 0L)
                            val completed = obj.optLong("completed", 0L)
                            val percent = if (total > 0) ((completed * 100) / total).toInt().coerceIn(0, 100) else -1
                            if (status.contains("error", ignoreCase = true)) failed = true
                            onProgress(status, percent)
                        } catch (t: Throwable) {
                            // ignore partial lines
                        }
                    }
                }
                if (failed) throw IOException("The server reported an error while pulling the model.")
                onDone(Result.success(Unit))
            } catch (t: Throwable) {
                onDone(Result.failure(t))
            }
        }.start()
    }

    fun complete(system: String, user: String, onResult: (Result<String>) -> Unit) {
        Thread {
            try {
                val endpoint = baseUrl.trimEnd('/') + "/chat/completions"
                val conn = URL(endpoint).openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.connectTimeout = 20000
                conn.readTimeout = 60000
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                if (apiKey.isNotBlank()) {
                    conn.setRequestProperty("Authorization", "Bearer " + apiKey)
                }

                val payload = JSONObject().apply {
                    put("model", model)
                    put("temperature", 0.4)
                    put("messages", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "system")
                            put("content", system)
                        })
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", user)
                        })
                    })
                }

                conn.outputStream.use { it.write(payload.toString().toByteArray()) }

                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() } ?: ""
                if (code !in 200..299) {
                    throw IOException("HTTP $code: " + raw.take(400))
                }

                val json = JSONObject(raw)
                val content = json.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                onResult(Result.success(content.trim()))
            } catch (t: Throwable) {
                onResult(Result.failure(t))
            }
        }.start()
    }

    companion object {
        /**
         * Pulls model ids out of a provider response. Understands the OpenAI
         * shape ({data:[{id}]}), the Ollama shape ({models:[{name}]}) and plain
         * string arrays.
         */
        fun parseModels(json: String): List<String> {
            val out = LinkedHashSet<String>()

            fun addObject(item: JSONObject?) {
                if (item == null) return
                val id = item.optString("id").takeIf { it.isNotBlank() }
                    ?: item.optString("name").takeIf { it.isNotBlank() }
                    ?: item.optString("model").takeIf { it.isNotBlank() }
                if (id != null) out.add(id)
            }

            fun addArray(arr: JSONArray) {
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i)
                    if (item != null) {
                        addObject(item)
                    } else {
                        val s = arr.optString(i).takeIf { it.isNotBlank() }
                        if (s != null) out.add(s)
                    }
                }
            }

            try {
                val trimmed = json.trim()
                if (trimmed.startsWith("[")) {
                    addArray(JSONArray(trimmed))
                } else {
                    val obj = JSONObject(trimmed)
                    val arr = obj.optJSONArray("data")
                        ?: obj.optJSONArray("models")
                        ?: obj.optJSONArray("result")
                    if (arr != null) addArray(arr)
                }
            } catch (t: Throwable) {
                // fall through to the regex fallback
            }
            if (out.isEmpty()) {
                val re = Regex("\"(id|name|model)\"\\s*:\\s*\"([^\"]{1,120})\"")
                for (m in re.findAll(json)) out.add(m.groupValues[2])
            }
            return out.sorted()
        }
    }
}
