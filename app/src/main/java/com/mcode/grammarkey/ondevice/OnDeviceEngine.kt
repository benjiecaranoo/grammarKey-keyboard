package com.mcode.grammarkey.ondevice

import android.util.Log
import java.util.concurrent.Executors

/**
 * Thin wrapper around the llama.cpp native library that ships inside the APK.
 */
object LlamaNative {

    init {
        try {
            System.loadLibrary("grammarkey-llama")
        } catch (t: Throwable) {
            Log.e("GrammarKey", "native llama library failed to load", t)
        }
    }

    @Volatile
    var available: Boolean = false
        private set

    init {
        available = try {
            nativeVersion().isNotEmpty()
        } catch (t: Throwable) {
            false
        }
    }

    /** Loads a GGUF file and returns a native handle, or 0 on failure. */
    external fun nativeLoadModel(path: String): Long
    external fun nativeFreeModel(handle: Long)
    external fun nativeGenerate(
        handle: Long,
        system: String,
        prompt: String,
        maxTokens: Int,
        temperature: Float
    ): String
    external fun nativeVersion(): String
}

/**
 * Runs prompts on a model installed on the phone. Loading a model takes a
 * second or two, so the engine keeps it loaded between actions and unloads
 * it when the app goes to the background.
 */
class OnDeviceEngine {

    private val executor = Executors.newSingleThreadExecutor()
    private var handle: Long = 0L
    private var loadedPath: String = ""

    val isLoaded: Boolean get() = handle != 0L

    fun load(path: String, onResult: (Result<Boolean>) -> Unit) {
        executor.execute {
            try {
                unloadBlocking()
                val h = LlamaNative.nativeLoadModel(path)
                if (h == 0L) {
                    onResult(Result.failure(IllegalStateException("The model could not be loaded.")))
                    return@execute
                }
                handle = h
                loadedPath = path
                onResult(Result.success(true))
            } catch (t: Throwable) {
                Log.w("GrammarKey", "model load failed", t)
                onResult(Result.failure(t))
            }
        }
    }

    fun generate(
        system: String,
        prompt: String,
        maxTokens: Int = 512,
        temperature: Float = 0.3f,
        onResult: (Result<String>) -> Unit
    ) {
        executor.execute {
            try {
                if (handle == 0L) {
                    onResult(Result.failure(IllegalStateException("No model is loaded.")))
                    return@execute
                }
                val text = LlamaNative.nativeGenerate(handle, system, prompt, maxTokens, temperature)
                onResult(Result.success(text.trim()))
            } catch (t: Throwable) {
                Log.w("GrammarKey", "generation failed", t)
                onResult(Result.failure(t))
            }
        }
    }

    fun unload() {
        executor.execute { unloadBlocking() }
    }

    private fun unloadBlocking() {
        if (handle != 0L) {
            LlamaNative.nativeFreeModel(handle)
            handle = 0L
            loadedPath = ""
        }
    }
}
