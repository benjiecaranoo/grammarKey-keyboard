package com.mcode.grammarkey.settings

import android.content.Context
import android.content.SharedPreferences

class Prefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("grammarkey", Context.MODE_PRIVATE)

    var apiKey: String
        get() = sp.getString("api_key", "") ?: ""
        set(v) = sp.edit().putString("api_key", v.trim()).apply()

    var baseUrl: String
        get() = sp.getString("base_url", "https://api.openai.com/v1") ?: "https://api.openai.com/v1"
        set(v) = sp.edit().putString("base_url", v.trim()).apply()

    var model: String
        get() = sp.getString("model", "gpt-4o-mini") ?: "gpt-4o-mini"
        set(v) = sp.edit().putString("model", v.trim()).apply()

    /** Last model list fetched from the provider, newline separated. */
    var cachedModels: String
        get() = sp.getString("cached_models", "") ?: ""
        set(v) = sp.edit().putString("cached_models", v).apply()

    /** Talk to a model server running locally instead of a cloud API. */
    var localMode: Boolean
        get() = sp.getBoolean("local_mode", false)
        set(v) = sp.edit().putBoolean("local_mode", v).apply()

    /** Root address of the local server, e.g. http://127.0.0.1:11434 */
    var localServerRoot: String
        get() = sp.getString("local_root", "http://127.0.0.1:11434") ?: "http://127.0.0.1:11434"
        set(v) = sp.edit().putString("local_root", v.trim()).apply()

    /** Base URL actually used for requests, honouring the local-server mode. */
    fun effectiveBaseUrl(): String {
        if (!localMode) return baseUrl
        val root = localServerRoot.trimEnd('/')
        return if (root.endsWith("/v1")) root else root + "/v1"
    }

    /** Prefer the model installed on this phone over a cloud API. */
    var useOnDevice: Boolean
        get() = sp.getBoolean("use_on_device", false)
        set(v) = sp.edit().putBoolean("use_on_device", v).apply()

    /** Catalog id of the installed model to use. */
    var onDeviceModelId: String
        get() = sp.getString("on_device_model", "") ?: ""
        set(v) = sp.edit().putString("on_device_model", v).apply()

    var aiEnabled: Boolean
        get() = sp.getBoolean("ai_enabled", false)
        set(v) = sp.edit().putBoolean("ai_enabled", v).apply()

    var underlinesEnabled: Boolean
        get() = sp.getBoolean("underlines", true)
        set(v) = sp.edit().putBoolean("underlines", v).apply()

    var autoCheck: Boolean
        get() = sp.getBoolean("auto_check", true)
        set(v) = sp.edit().putBoolean("auto_check", v).apply()

    var styleHints: Boolean
        get() = sp.getBoolean("style_hints", true)
        set(v) = sp.edit().putBoolean("style_hints", v).apply()

    var showNumberRow: Boolean
        get() = sp.getBoolean("number_row", false)
        set(v) = sp.edit().putBoolean("number_row", v).apply()

    var showReadability: Boolean
        get() = sp.getBoolean("readability", true)
        set(v) = sp.edit().putBoolean("readability", v).apply()

    /** Keyboard height in dp; 0 means "pick a sensible height for this screen". */
    var keyboardHeightDp: Int
        get() = sp.getInt("keyboard_height_dp", 0)
        set(v) = sp.edit().putInt("keyboard_height_dp", v).apply()
}
