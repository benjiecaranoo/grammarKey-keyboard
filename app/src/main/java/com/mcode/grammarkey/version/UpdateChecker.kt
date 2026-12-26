package com.mcode.grammarkey.version

import android.util.Log
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Checks the published version file for a newer build.
 *
 * The file lives at the top of the repository and holds a single line with the
 * version name, for example:
 *
 *     1.0.0-build-20261226-090507Z
 */
class UpdateChecker(private val versionUrl: String = DEFAULT_URL) {

    private val executor = Executors.newSingleThreadExecutor()

    /**
     * Fetches the published version. [onResult] gets the newer version when one
     * exists, or null when the app is already up to date.
     */
    fun check(current: VersionInfo, onResult: (Result<VersionInfo?>) -> Unit) {
        executor.execute {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(versionUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                }
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("HTTP " + conn.responseCode + " from the version server")
                }
                val body = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8).trim() }
                val published = VersionInfo.parse(body.lineSequence().firstOrNull { it.isNotBlank() } ?: "")
                onResult(Result.success(if (published.isNewerThan(current)) published else null))
            } catch (t: Throwable) {
                Log.w("GrammarKey", "update check failed", t)
                onResult(Result.failure(t))
            } finally {
                conn?.disconnect()
            }
        }
    }

    companion object {
        const val DEFAULT_URL =
            "https://raw.githubusercontent.com/benjiecaranoo/grammarKey-keyboard/main/VERSION"
    }
}
