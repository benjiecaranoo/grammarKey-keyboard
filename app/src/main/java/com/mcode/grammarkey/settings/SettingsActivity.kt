package com.mcode.grammarkey.settings

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.mcode.grammarkey.R
import com.mcode.grammarkey.ai.AiClient

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs

    private lateinit var keyField: EditText
    private lateinit var urlField: EditText
    private lateinit var modelSpinner: Spinner
    private lateinit var modelCustomField: EditText
    private lateinit var modelStatus: TextView
    private lateinit var localRootField: EditText
    private lateinit var localStatus: TextView
    private lateinit var serverInstallStatus: TextView
    private lateinit var deviceInstallStatus: TextView
    private lateinit var deviceStatus: TextView
    private lateinit var deviceCatalog: LinearLayout
    private lateinit var deviceInstalled: LinearLayout
    private val modelManager by lazy { com.mcode.grammarkey.ondevice.LocalModelManager(this) }
    private val deviceEngine by lazy { com.mcode.grammarkey.ondevice.OnDeviceEngine() }

    private var suppressSpinner = false
    private val customItem = "Custom model…"
    private lateinit var versionStatus: TextView

    companion object {
        private const val PICK_MODEL_REQUEST = 4711
        private const val MIN_KEYBOARD_DP = 168
        private const val MAX_KEYBOARD_DP = 440
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16f), dp(12f), dp(16f), dp(20f))
        }
        val scroll = ScrollView(this)
        scroll.addView(root)

        root.addView(title("GrammarKey"))
        root.addView(body("An offline writing assistant built into the keyboard. Grammar, spelling and tone suggestions work with no account and no network."))

        root.addView(section("Grammar checking"))
        root.addView(switchRow("Check while typing", prefs.autoCheck) { prefs.autoCheck = it })
        root.addView(switchRow("Underline issues in the text", prefs.underlinesEnabled) { prefs.underlinesEnabled = it })
        root.addView(switchRow("Style and clarity suggestions", prefs.styleHints) { prefs.styleHints = it })
        root.addView(switchRow("Show reading level", prefs.showReadability) { prefs.showReadability = it })
        root.addView(switchRow("Show number row above letters", prefs.showNumberRow) { prefs.showNumberRow = it })

        root.addView(section("AI actions (optional)"))
        root.addView(body("Add an API key for any OpenAI-compatible endpoint to enable Rewrite, Shorten, Summarize and Reply. Leave it off to stay fully offline."))

        root.addView(switchRow("Enable AI actions", prefs.aiEnabled) { prefs.aiEnabled = it })

        keyField = field("API key", prefs.apiKey, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        root.addView(label("API key"))
        root.addView(keyField)

        urlField = field("Base URL", prefs.baseUrl, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        root.addView(label("Base URL"))
        root.addView(urlField)

        root.addView(button("Load models from provider") { fetchModels() })

        modelStatus = body("")
        root.addView(modelStatus)

        root.addView(label("Model"))
        modelSpinner = Spinner(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        root.addView(modelSpinner)

        modelCustomField = field("Custom model ID", prefs.model, InputType.TYPE_CLASS_TEXT)
        modelCustomField.visibility = View.GONE
        root.addView(modelCustomField)

        modelCustomField.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                prefs.model = s?.toString()?.trim() ?: ""
            }
        })

        modelSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (suppressSpinner) return
                val value = modelSpinner.selectedItem?.toString() ?: return
                if (value == customItem) {
                    modelCustomField.visibility = View.VISIBLE
                } else {
                    modelCustomField.visibility = View.GONE
                    prefs.model = value
                }
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        refreshModelList(cachedModelList())

        root.addView(button("Save settings") {
            prefs.apiKey = keyField.text.toString()
            prefs.baseUrl = urlField.text.toString()
            prefs.localServerRoot = localRootField.text.toString()
            prefs.model = modelCustomField.text.toString().ifBlank { prefs.model }
            Toast.makeText(this, "Saved", Toast.LENGTH_SHORT).show()
        })

        root.addView(button("Test AI connection") {
            val key = keyField.text.toString().trim()
            val url = urlField.text.toString().trim()
            val model = selectedModel()
            if (key.isEmpty()) {
                Toast.makeText(this, "Enter an API key first", Toast.LENGTH_SHORT).show()
                return@button
            }
            if (model.isEmpty()) {
                Toast.makeText(this, "Choose or type a model first", Toast.LENGTH_SHORT).show()
                return@button
            }
            Toast.makeText(this, "Testing…", Toast.LENGTH_SHORT).show()
            AiClient(url, key, model).complete(
                "Reply with the single word: ok",
                "ping"
            ) { result ->
                runOnUiThread {
                    result.onSuccess {
                        Toast.makeText(this, "Connected: " + it.take(40), Toast.LENGTH_LONG).show()
                    }.onFailure {
                        Toast.makeText(this, "Failed: " + (it.message ?: "error"), Toast.LENGTH_LONG).show()
                    }
                }
            }
        })


        root.addView(section("Local model server"))
        root.addView(body("Point the assistant at a model server on this phone (Ollama, llama.cpp) or on your computer over Wi-Fi. Nothing leaves your network."))
        root.addView(switchRow("Use a local model server", prefs.localMode) { prefs.localMode = it })

        localRootField = field("http://127.0.0.1:11434", prefs.localServerRoot, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        root.addView(label("Server address"))
        root.addView(localRootField)
        root.addView(button("Ollama on this device") { localRootField.setText("http://127.0.0.1:11434") })
        root.addView(button("LM Studio on this device") { localRootField.setText("http://127.0.0.1:1234") })
        root.addView(button("Connect and load models") { connectLocalServer() })
        localStatus = body("")
        root.addView(localStatus)

        root.addView(section("Install a local model"))
        root.addView(body("Pull a model into the local server. It downloads once and then works with no internet."))
        serverInstallStatus = body("")
        root.addView(serverInstallStatus)
        val serverCatalog = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (model in com.mcode.grammarkey.ai.LocalModelCatalog.MODELS) {
            serverCatalog.addView(catalogRow(model))
        }
        root.addView(ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(240f)
            )
            addView(serverCatalog)
        })

        root.addView(section("On-device model"))
        root.addView(body("Run the AI actions with a model installed on this phone. The text never leaves the device."))
        root.addView(switchRow("Use the on-device model", prefs.useOnDevice) { prefs.useOnDevice = it })
        deviceStatus = body("")
        root.addView(deviceStatus)
        deviceInstallStatus = body("")
        root.addView(deviceInstallStatus)

        root.addView(label("Download a model"))
        deviceCatalog = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(240f)
            )
            addView(deviceCatalog)
        })
        for (model in com.mcode.grammarkey.ondevice.OnDeviceCatalog.MODELS) {
            deviceCatalog.addView(deviceModelRow(model))
        }
        root.addView(button("Import a .gguf file from this phone") { pickModelFile() })

        root.addView(label("Installed models"))
        deviceInstalled = LinearLayout(this)
        root.addView(deviceInstalled)
        refreshDeviceModels()

        root.addView(section("Keyboard"))
        root.addView(label("Keyboard height"))
        val heightSeek = SeekBar(this).apply {
            max = MAX_KEYBOARD_DP - MIN_KEYBOARD_DP
            progress = (currentKeyboardHeightDp() - MIN_KEYBOARD_DP).coerceIn(0, max)
        }
        root.addView(heightSeek)
        root.addView(body("Drag the small bar above the suggestions while the keyboard is open, or use this slider. " +
            "Height: " + currentKeyboardHeightDp() + " dp."))
        heightSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) prefs.keyboardHeightDp = MIN_KEYBOARD_DP + progress
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        root.addView(button("Reset height to automatic") {
            prefs.keyboardHeightDp = 0
            Toast.makeText(this, "Keyboard height reset", Toast.LENGTH_SHORT).show()
        })
        root.addView(button("Open system keyboard settings") {
            try {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            } catch (t: Throwable) {
                Toast.makeText(this, "Could not open settings", Toast.LENGTH_SHORT).show()
            }
        })
        root.addView(body("Tip: in the keyboard, tap the globe icon to switch keyboards, and the wand icon to open the writing assistant. Long-press a letter for accented characters."))
        root.addView(section("App version"))
        versionStatus = body(currentVersionLine())
        root.addView(versionStatus)
        root.addView(button("Check for updates") { checkForUpdates() })
        root.addView(body("Version " + com.mcode.grammarkey.BuildConfig.VERSION_NAME + "  (code " + com.mcode.grammarkey.BuildConfig.VERSION_CODE + ")"))

        setContentView(scroll)
    }

    // ------------------------------------------------------------- models

    private fun cachedModelList(): List<String> =
        prefs.cachedModels.split("\n").map { it.trim() }.filter { it.isNotEmpty() }

    private fun selectedModel(): String {
        val spinnerValue = modelSpinner.selectedItem?.toString() ?: ""
        if (spinnerValue.isNotEmpty() && spinnerValue != customItem) return spinnerValue
        return modelCustomField.text.toString().trim()
    }

    /** Asks the provider which models it offers and fills the picker. */
    private fun fetchModels() {
        val key = keyField.text.toString().trim()
        val url = urlField.text.toString().trim()
        if (url.isEmpty()) {
            modelStatus.text = "Enter a base URL first."
            return
        }
        modelStatus.text = "Loading models…"
        AiClient(url, key, "").listModels { result ->
            runOnUiThread {
                result.onSuccess { list ->
                    if (list.isEmpty()) {
                        modelStatus.text =
                            "The provider returned no models. Pick \"Custom model…\" and type the model ID."
                        return@onSuccess
                    }
                    prefs.cachedModels = list.joinToString("\n")
                    modelStatus.text = list.size.toString() + " model(s) available."
                    refreshModelList(list)
                }.onFailure {
                    modelStatus.text = "Could not load models: " + (it.message ?: "error") +
                        "\nPick \"Custom model…\" and type the model ID."
                }
            }
        }
    }

    private fun refreshModelList(models: List<String>) {
        val items = ArrayList<String>()
        val saved = prefs.model
        if (saved.isNotBlank() && !models.contains(saved)) items.add(saved)
        for (m in models) if (!items.contains(m)) items.add(m)
        items.add(customItem)

        suppressSpinner = true
        val adapter = ArrayAdapter(this, android.R.layout.simple_spinner_item, items)
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        modelSpinner.adapter = adapter
        val index = items.indexOf(saved)
        modelSpinner.setSelection(if (index >= 0) index else 0)
        suppressSpinner = false

        if (saved.isNotBlank() && !models.contains(saved)) {
            modelCustomField.visibility = View.VISIBLE
            modelCustomField.setText(saved)
        }
    }

    // ------------------------------------------------------- local server

    private fun connectLocalServer() {
        val root = localRootField.text.toString().trim()
        if (root.isEmpty()) {
            localStatus.text = "Enter the server address first."
            return
        }
        prefs.localServerRoot = root
        localStatus.text = "Connecting to " + root + "\u2026"
        AiClient(prefs.effectiveBaseUrl(), prefs.apiKey, prefs.model).listModels { result ->
            runOnUiThread {
                result.onSuccess { list ->
                    if (list.isEmpty()) {
                        localStatus.text = "Connected, but the server reports no models yet. Pull one below."
                    } else {
                        localStatus.text = list.size.toString() + " model(s) on the server."
                        refreshModelList(list)
                    }
                }.onFailure { err ->
                    // servers that do not expose /v1/models still expose their own list
                    AiClient(root, "", "").listLocalTags(root) { tagResult ->
                        runOnUiThread {
                            tagResult.onSuccess { tags ->
                                if (tags.isEmpty()) {
                                    localStatus.text = "Could not reach the server: " + (err.message ?: "error")
                                } else {
                                    localStatus.text = tags.size.toString() + " model(s) on the server."
                                    refreshModelList(tags)
                                }
                            }.onFailure {
                                localStatus.text = "Could not reach the server: " + (err.message ?: "error")
                            }
                        }
                    }
                }
            }
        }
    }

    private fun installModel(model: com.mcode.grammarkey.ai.CatalogModel) {
        val root = prefs.localServerRoot.trimEnd('/')
        serverInstallStatus.text = "Pulling " + model.name + "\u2026"
        AiClient(root, "", "").pullModel(
            root,
            model.name,
            onProgress = { status, percent ->
                runOnUiThread {
                    val pct = if (percent >= 0) " (" + percent + "%)" else ""
                    serverInstallStatus.text = model.name + ": " + status + pct
                }
            },
            onDone = { result ->
                runOnUiThread {
                    result.onSuccess {
                        serverInstallStatus.text = model.name + " is ready on the server."
                        connectLocalServer()
                    }.onFailure { err ->
                        serverInstallStatus.text = "Install failed: " + (err.message ?: "error")
                    }
                }
            }
        )
    }

    private fun catalogRow(model: com.mcode.grammarkey.ai.CatalogModel): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6f), 0, dp(6f))
        }
        val text = TextView(this).apply {
            this.text = model.name + "\n" + model.size + " \u00b7 " + model.note
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.key_text))
            setLineSpacing(dp(2f).toFloat(), 1f)
        }
        row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val install = Button(this).apply {
            this.text = "Install"
            isAllCaps = false
            textSize = 13f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.key_text))
            setPadding(dp(10f), 0, dp(10f), 0)
            setOnClickListener { installModel(model) }
        }
        row.addView(install)
        return row
    }

    // ------------------------------------------------------- on-device model

    private fun refreshDeviceModels() {
        val native = com.mcode.grammarkey.ondevice.LlamaNative.available
        val installed = modelManager.installedModels()
        val free = modelManager.freeSpaceBytes() / (1024 * 1024)
        deviceStatus.text = if (native) {
            "Engine ready. " + installed.size + " model(s) installed, " + free + " MB free."
        } else {
            "The on-device engine is not available in this build."
        }

        deviceInstalled.removeAllViews()
        if (installed.isEmpty()) {
            deviceInstalled.addView(body("Nothing installed yet. Download a model below."))
            return
        }
        for (model in installed) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6f), 0, dp(6f))
            }
            val text = TextView(this).apply {
                this.text = model.name + "\n" + (model.sizeBytes / (1024 * 1024)) + " MB"
                textSize = 14f
                setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.key_text))
            }
            row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(smallButton("Use") {
                prefs.onDeviceModelId = model.name
                prefs.useOnDevice = true
                refreshDeviceModels()
            })
            row.addView(smallButton("Delete") {
                modelManager.delete(model) { runOnUiThread { refreshDeviceModels() } }
            })
            deviceInstalled.addView(row)
        }
    }

    private fun deviceModelRow(model: com.mcode.grammarkey.ondevice.OnDeviceModel): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6f), 0, dp(6f))
        }
        val text = TextView(this).apply {
            this.text = model.label + "\n" + (model.sizeBytes / (1024 * 1024)) + " MB \u00b7 " + model.note
            textSize = 14f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.key_text))
            setLineSpacing(dp(2f).toFloat(), 1f)
        }
        row.addView(text, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(smallButton(if (modelManager.isInstalled(model.id)) "Installed" else "Download") {
            if (!modelManager.isInstalled(model.id)) downloadModel(model)
        })
        return row
    }

    private fun downloadModel(model: com.mcode.grammarkey.ondevice.OnDeviceModel) {
        val free = modelManager.freeSpaceBytes()
        if (free < model.sizeBytes + 50L * 1024 * 1024) {
            deviceInstallStatus.text = "Not enough free space: " + (free / (1024 * 1024)) +
                " MB available, " + (model.sizeBytes / (1024 * 1024)) + " MB needed."
            return
        }
        deviceInstallStatus.text = "Downloading " + model.label + "\u2026"
        modelManager.download(
            model.url, model.fileName, model.id,
            onProgress = { done, total ->
                runOnUiThread {
                    val pct = if (total > 0) (done * 100 / total) else 0
                    deviceInstallStatus.text = model.label + ": " + pct + "% (" +
                        (done / (1024 * 1024)) + " MB" +
                        (if (total > 0) " of " + (total / (1024 * 1024)) + " MB" else "") + ")"
                }
            },
            onDone = { result ->
                runOnUiThread {
                    result.onSuccess {
                        deviceInstallStatus.text = model.label + " is installed."
                        prefs.onDeviceModelId = model.id
                        refreshDeviceModels()
                    }.onFailure { err ->
                        deviceInstallStatus.text = "Download failed: " + (err.message ?: "error")
                    }
                }
            }
        )
    }

    // ------------------------------------------------------ import a model

    private fun pickModelFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            startActivityForResult(intent, PICK_MODEL_REQUEST)
        } catch (e: Exception) {
            Toast.makeText(this, "No file picker is available on this device.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_MODEL_REQUEST || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val name = displayNameOf(uri)
        deviceInstallStatus.text = "Importing " + name + "\u2026"
        modelManager.importFromUri(uri, name) { result ->
            runOnUiThread {
                result.onSuccess {
                    deviceInstallStatus.text = name + " is installed."
                    prefs.onDeviceModelId = it.name
                    refreshDeviceModels()
                }.onFailure { err ->
                    deviceInstallStatus.text = "Import failed: " + (err.message ?: "error")
                }
            }
        }
    }

    private fun displayNameOf(uri: android.net.Uri): String {
        var name: String? = null
        runCatching {
            contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                    if (index >= 0 && cursor.moveToFirst()) name = cursor.getString(index)
                }
        }
        return name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "model.gguf"
    }

    private fun smallButton(label: String, action: () -> Unit): Button = Button(this).apply {
        this.text = label
        isAllCaps = false
        textSize = 13f
        setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.key_text))
        setPadding(dp(10f), 0, dp(10f), 0)
        setOnClickListener { action() }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.marginStart = dp(6f)
        layoutParams = lp
    }

    // --------------------------------------------------------------- views

    // ------------------------------------------------------- app version

    private fun currentVersion(): com.mcode.grammarkey.version.VersionInfo =
        com.mcode.grammarkey.version.VersionInfo.parse(
            com.mcode.grammarkey.BuildConfig.VERSION_NAME
        )

    private fun currentVersionLine(): String =
        "GrammarKey " + currentVersion().display + " · code " +
            com.mcode.grammarkey.BuildConfig.VERSION_CODE

    private fun checkForUpdates() {
        versionStatus.text = "Checking for a newer build…"
        com.mcode.grammarkey.version.UpdateChecker().check(currentVersion()) { result ->
            runOnUiThread {
                result.onSuccess { newer ->
                    versionStatus.text = if (newer == null) {
                        "You are on the latest build."
                    } else {
                        "A newer build is available: " + newer.display
                    }
                }.onFailure { err ->
                    versionStatus.text = "Could not check: " + (err.message ?: "error")
                }
            }
        }
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    /** Height the keyboard would pick by itself on this screen, in dp. */
    private fun currentKeyboardHeightDp(): Int {
        if (prefs.keyboardHeightDp > 0) return prefs.keyboardHeightDp
        val dm = resources.displayMetrics
        val portrait = dm.heightPixels >= dm.widthPixels
        val target = if (portrait) dm.heightPixels * 0.30f else dm.heightPixels * 0.46f
        val min = (if (portrait) 196f else 168f) * dm.density
        val max = (if (portrait) 330f else 240f) * dm.density
        return (target.coerceIn(min, max) / dm.density).toInt()
    }


    private fun title(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 22f
        setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.key_text))
        setPadding(0, dp(4f), 0, dp(2f))
    }

    private fun section(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 15f
        setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.key_accent_bg))
        setPadding(0, dp(14f), 0, dp(2f))
    }

    private fun body(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.key_secondary_text))
        setLineSpacing(dp(2f).toFloat(), 1f)
        setPadding(0, 0, 0, dp(4f))
    }

    private fun label(text: String): TextView = TextView(this).apply {
        this.text = text
        textSize = 13f
        setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.key_secondary_text))
        setPadding(0, dp(6f), 0, 0)
    }

    private fun field(hint: String, value: String, type: Int): EditText = EditText(this).apply {
        this.hint = hint
        setText(value)
        inputType = type
        textSize = 15f
        setSingleLine(true)
        setPadding(dp(12f), dp(10f), dp(12f), dp(10f))
    }

    private fun switchRow(text: String, initial: Boolean, onChange: (Boolean) -> Unit): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8f), 0, dp(8f))
        }
        val tv = TextView(this).apply {
            this.text = text
            textSize = 15f
            setTextColor(ContextCompat.getColor(this@SettingsActivity, R.color.key_text))
        }
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val sw = androidx.appcompat.widget.SwitchCompat(this).apply {
            isChecked = initial
            setOnCheckedChangeListener { _, checked -> onChange(checked) }
        }
        row.addView(sw, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return row
    }

    private fun button(text: String, action: () -> Unit): Button = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 15f
        setOnClickListener { action() }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        lp.topMargin = dp(10f)
        layoutParams = lp
    }
}
