package com.mcode.grammarkey.ondevice

import android.content.Context
import android.net.Uri
import android.util.Log
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

data class InstalledModel(
    val file: File,
    val name: String,
    val sizeBytes: Long,
    val downloadedAt: Long
)

/**
 * Stores GGUF models inside the app's private storage and downloads new ones
 * with progress. Nothing is written outside the app sandbox.
 */
class LocalModelManager(context: Context) {

    private val appContext = context.applicationContext
    private val executor = Executors.newSingleThreadExecutor()

    val modelsDir: File by lazy {
        File(appContext.filesDir, "models").apply { if (!exists()) mkdirs() }
    }

    fun installedModels(): List<InstalledModel> {
        val files = modelsDir.listFiles { f -> f.isFile && f.name.endsWith(".gguf") } ?: return emptyList()
        return files
            .map { file ->
                val meta = File(modelsDir, file.name + ".json")
                val name = if (meta.exists()) {
                    runCatching {
                        val obj = org.json.JSONObject(meta.readText())
                        obj.optString("name").ifBlank { file.nameWithoutExtension }
                    }.getOrDefault(file.nameWithoutExtension)
                } else {
                    file.nameWithoutExtension
                }
                InstalledModel(file, name, file.length(), file.lastModified())
            }
            .sortedBy { it.name.lowercase() }
    }

    fun isInstalled(modelName: String): Boolean =
        installedModels().any { it.name.equals(modelName, ignoreCase = true) }

    fun modelFileFor(modelName: String): File? =
        installedModels().firstOrNull { it.name.equals(modelName, ignoreCase = true) }?.file

    /**
     * Downloads a model. The bytes land in a temporary file first, so an
     * interrupted download never leaves a broken model behind.
     */
    fun download(
        url: String,
        fileName: String,
        displayName: String,
        onProgress: (downloaded: Long, total: Long) -> Unit,
        onDone: (Result<InstalledModel>) -> Unit
    ) {
        executor.execute {
            var conn: HttpURLConnection? = null
            var partial: File? = null
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 30000
                    readTimeout = 120000
                    instanceFollowRedirects = true
                }
                val code = conn.responseCode
                if (code !in 200..299) throw IllegalStateException("HTTP $code from the model host")

                val total = conn.contentLengthLong
                val target = File(modelsDir, fileName)
                partial = File(modelsDir, fileName + ".part")

                var downloaded = 0L
                conn.inputStream.use { input ->
                    partial.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            onProgress(downloaded, total)
                        }
                        output.flush()
                    }
                }

                if (total > 0 && downloaded < total) {
                    throw IllegalStateException("Download ended early (" + downloaded + " of " + total + " bytes)")
                }
                if (!partial.renameTo(target)) {
                    partial.copyTo(target, overwrite = true)
                    partial.delete()
                }
                File(modelsDir, fileName + ".json").writeText(
                    org.json.JSONObject().apply {
                        put("name", displayName)
                        put("file", fileName)
                        put("downloadedAt", System.currentTimeMillis())
                    }.toString()
                )
                onDone(Result.success(InstalledModel(target, displayName, target.length(), System.currentTimeMillis())))
            } catch (t: Throwable) {
                Log.w("GrammarKey", "model download failed", t)
                partial?.delete()
                onDone(Result.failure(t))
            } finally {
                conn?.disconnect()
            }
        }
    }

    /**
     * Copies a model that is already on the phone into the app's model folder.
     * Used by the "import a file" button in the settings.
     */
    fun importFromUri(
        uri: Uri,
        displayName: String,
        onDone: (Result<InstalledModel>) -> Unit
    ) {
        executor.execute {
            var partial: File? = null
            try {
                val safeName = displayName.replace(Regex("[^A-Za-z0-9._-]"), "_").trim('_')
                if (safeName.isBlank()) throw IllegalStateException("The file has no usable name.")
                val fileName = if (safeName.endsWith(".gguf", ignoreCase = true)) safeName else safeName + ".gguf"
                val target = File(modelsDir, fileName)
                partial = File(modelsDir, fileName + ".part")

                val stream = appContext.contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("The selected file could not be opened.")
                stream.use { input ->
                    partial.outputStream().use { output ->
                        input.copyTo(output, 64 * 1024)
                    }
                }

                if (!partial.renameTo(target)) {
                    partial.copyTo(target, overwrite = true)
                    partial.delete()
                }
                File(modelsDir, fileName + ".json").writeText(
                    org.json.JSONObject().apply {
                        put("name", displayName)
                        put("file", fileName)
                        put("downloadedAt", System.currentTimeMillis())
                    }.toString()
                )
                onDone(Result.success(InstalledModel(target, displayName, target.length(), System.currentTimeMillis())))
            } catch (t: Throwable) {
                Log.w("GrammarKey", "model import failed", t)
                partial?.delete()
                onDone(Result.failure(t))
            }
        }
    }

    fun delete(model: InstalledModel, onDone: () -> Unit) {
        executor.execute {
            runCatching { model.file.delete() }
            runCatching { File(modelsDir, model.file.name + ".json").delete() }
            onDone()
        }
    }

    fun freeSpaceBytes(): Long = runCatching { modelsDir.usableSpace }.getOrDefault(0L)
}
