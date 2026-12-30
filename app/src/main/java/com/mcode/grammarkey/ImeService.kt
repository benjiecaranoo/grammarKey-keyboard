package com.mcode.grammarkey

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.view.inputmethod.InputConnection
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import android.text.SpannableString
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.core.content.ContextCompat
import com.mcode.grammarkey.ai.AiClient
import com.mcode.grammarkey.engine.Analysis
import com.mcode.grammarkey.engine.Analyzer
import com.mcode.grammarkey.engine.Category
import com.mcode.grammarkey.engine.Dictionary
import com.mcode.grammarkey.engine.Issue
import com.mcode.grammarkey.engine.Tone
import com.mcode.grammarkey.engine.ToneRewriter
import com.mcode.grammarkey.settings.Prefs
import com.mcode.grammarkey.settings.SettingsActivity
import com.mcode.grammarkey.ui.ActionPanelView
import com.mcode.grammarkey.ui.KeyDef
import com.mcode.grammarkey.ui.KeyType
import com.mcode.grammarkey.ui.KeyboardPage
import com.mcode.grammarkey.ui.KeyboardView
import com.mcode.grammarkey.ui.ShiftState
import com.mcode.grammarkey.ui.SuggestionBarView
import com.mcode.grammarkey.util.GrammarUnderlineSpan
import java.util.concurrent.Executors

class ImeService : InputMethodService() {

    private lateinit var keyboardView: KeyboardView
    private lateinit var suggestionBar: SuggestionBarView
    private var inputRoot: View? = null
    private lateinit var actionPanel: ActionPanelView
    private lateinit var prefs: Prefs
    private lateinit var analyzer: Analyzer

    private val handler = Handler(Looper.getMainLooper())
    private val executor = Executors.newSingleThreadExecutor()

    private var analysis: Analysis? = null
    private var analysisToken = 0
    private var analysisCursor = 0
    private var chipIssues: List<Issue> = emptyList()
    private var applyingFix = false
    private var lastShiftTap = 0L
    private var lastResultText = ""
    private var lastUnderlineSignature = ""
    private val undoStack = ArrayList<UndoAction>()
    private var backspaceRepeating = false
    private val clipboardHistory = ArrayList<String>()
    private val deviceEngine by lazy { com.mcode.grammarkey.ondevice.OnDeviceEngine() }
    private val modelManager by lazy { com.mcode.grammarkey.ondevice.LocalModelManager(this) }

    private data class UndoAction(val start: Int, val end: Int, val restore: String)

    private val backspaceRunnable = object : Runnable {
        override fun run() {
            if (!backspaceRepeating) return
            performDelete()
            handler.postDelayed(this, 55)
        }
    }

    /** Runs the grammar check once typing has paused. */
    private val analysisRunnable = Runnable { startAnalysis() }

    /** Paints underlines only after a longer pause so they never fight typing. */
    private val underlineRunnable = Runnable {
        val current = analysis ?: return@Runnable
        if (prefs.underlinesEnabled) applyUnderlines(current)
    }

    private val panelActions = listOf(
        "fix_all" to "Fix all",
        "formal" to "Formal",
        "friendly" to "Friendly",
        "confident" to "Confident",
        "concise" to "Concise",
        "empathetic" to "Empathetic",
        "rewrite" to "Rewrite",
        "shorten" to "Shorten",
        "summarize" to "Summarize",
        "reply" to "Reply"
    )

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        analyzer = Analyzer(Dictionary.get(this))
    }

    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.ime_view, null)
        keyboardView = view.findViewById(R.id.keyboard_view)
        suggestionBar = view.findViewById(R.id.suggestion_bar)
        actionPanel = view.findViewById(R.id.action_panel)

        keyboardView.onKeyDown = { handleKeyDown(it) }
        keyboardView.onKeyUp = { handleKeyUp(it) }
        keyboardView.onAccentChosen = { ch -> typeChar(ch.toString()) }
        keyboardView.onShiftTapped = { toggleShift() }
        keyboardView.onSpaceDoubleTap = { insertPeriod() }

        suggestionBar.onSuggestionClick = { index ->
            val issue = chipIssues.getOrNull(index)
            val replacement = issue?.replacements?.firstOrNull()
            if (issue != null && replacement != null) applyIssue(issue, replacement)
        }
        suggestionBar.onGlobe = {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.showInputMethodPicker()
        }
        suggestionBar.onSettings = { openSettings() }
        suggestionBar.onClipboard = { openClipboardPanel() }
        suggestionBar.onUndo = { undo() }
        suggestionBar.onTool = { openPanel() }

        actionPanel.onAction = { id -> runAction(id) }
        actionPanel.onClose = { closePanel() }
        actionPanel.onReplace = { replaceAllWithResult() }
        actionPanel.onInsert = { insertResult() }
        actionPanel.onCopy = { copyResult() }
        actionPanel.setActions(panelActions)

        applyResponsiveHeight(view)
        setupResizeHandle(view)
        return view
    }

    /**
     * The bar above the suggestions can be dragged to make the keyboard taller
     * or shorter; the choice is remembered for the next time it opens.
     */
    private fun setupResizeHandle(view: View) {
        inputRoot = view
        val handle = view.findViewById<View>(R.id.resize_handle) ?: return
        handle.setOnTouchListener(object : View.OnTouchListener {
            private var startY = 0f
            private var startHeight = 0

            override fun onTouch(v: View, event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        startY = event.rawY
                        startHeight = keyboardView.layoutParams.height
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val delta = startY - event.rawY
                        setKeyboardHeight((startHeight + delta).toInt())
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        prefs.keyboardHeightDp =
                            (keyboardView.layoutParams.height / resources.displayMetrics.density).toInt()
                        return true
                    }
                }
                return false
            }
        })
    }

    /** Sets the keyboard and panel height, clamped to something usable. */
    private fun setKeyboardHeight(height: Int) {
        val clamped = height.coerceIn(dp(168f), dp(440f))
        val root = inputRoot ?: return
        for (id in intArrayOf(R.id.keyboard_view, R.id.action_panel)) {
            val v = root.findViewById<View>(id) ?: continue
            val lp = v.layoutParams
            lp.height = clamped
            v.layoutParams = lp
        }
    }

    /**
     * Sizes the keyboard from the screen instead of a fixed height, so it fills
     * the same share of the display on small phones, tablets and in landscape.
     */
    private fun applyResponsiveHeight(view: View) {
        val metrics = resources.displayMetrics
        val tall = metrics.heightPixels.toFloat()
        val portrait = tall >= metrics.widthPixels
        val target = if (portrait) tall * 0.30f else tall * 0.46f
        val min = (if (portrait) dp(196f) else dp(168f)).toFloat()
        val max = (if (portrait) dp(330f) else dp(240f)).toFloat()
        val height = target.coerceIn(min, max).toInt()

        // A height chosen with the drag handle wins over the automatic one.
        val chosen = if (prefs.keyboardHeightDp > 0) dp(prefs.keyboardHeightDp.toFloat()) else height
        for (id in intArrayOf(R.id.keyboard_view, R.id.action_panel)) {
            val v = view.findViewById<View>(id)
            val lp = v.layoutParams
            lp.height = chosen
            v.layoutParams = lp
        }
    }

    private fun dp(v: Float): Int = (v * resources.displayMetrics.density).toInt()

    override fun onStartInput(info: EditorInfo?, restarting: Boolean) {
        super.onStartInput(info, restarting)
        handler.removeCallbacks(analysisRunnable)
        handler.removeCallbacks(underlineRunnable)
        analysisToken++
        analysis = null
        undoStack.clear()
        lastUnderlineSignature = ""
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        keyboardView.enterLabel = when (action) {
            EditorInfo.IME_ACTION_SEND -> "SEND"
            EditorInfo.IME_ACTION_GO -> "GO"
            EditorInfo.IME_ACTION_SEARCH -> "SEARCH"
            EditorInfo.IME_ACTION_NEXT -> "NEXT"
            EditorInfo.IME_ACTION_DONE -> "DONE"
            EditorInfo.IME_ACTION_PREVIOUS -> "PREV"
            else -> ""
        }
        keyboardView.refreshTheme()
        keyboardView.showNumberRow = prefs.showNumberRow
        suggestionBar.refreshTheme()
        scheduleAnalysis()
    }

    override fun onUpdateSelection(
        oldSelStart: Int, oldSelEnd: Int,
        newSelStart: Int, newSelEnd: Int,
        candidatesStart: Int, candidatesEnd: Int
    ) {
        super.onUpdateSelection(
            oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd
        )
        scheduleAnalysis()
    }

    // ------------------------------------------------------------------ input

    /** Keys that act on touch-down. */
    private fun handleKeyDown(def: KeyDef) {
        when (def.type) {
            KeyType.SPACE -> typeChar(" ")
            KeyType.BACKSPACE -> startBackspace()
            KeyType.ENTER -> pressEnter()
            KeyType.SYMBOLS -> keyboardView.page = KeyboardPage.SYMBOLS
            KeyType.LETTERS -> keyboardView.page = KeyboardPage.LETTERS
            else -> {}
        }
    }

    /** Character keys commit on release so a long press can replace them. */
    private fun handleKeyUp(def: KeyDef) {
        when (def.type) {
            KeyType.CHAR -> typeChar(def.output)
            KeyType.BACKSPACE -> stopBackspace()
            else -> {}
        }
    }

    private fun typeChar(raw: String) {
        val ic = currentInputConnection ?: return
        val shifted = keyboardView.shiftState != ShiftState.OFF
        val out = if (shifted && raw.length == 1 && raw[0].isLetter()) raw.uppercase() else raw

        // Nothing is read back from the editor here: the commit is the only
        // call on the hot path, so a key press does not wait on the app.
        ic.beginBatchEdit()
        replaceSelection(ic, out)
        ic.endBatchEdit()

        if (shifted && raw.length == 1 && raw[0].isLetter() &&
            keyboardView.shiftState == ShiftState.ON
        ) {
            keyboardView.shiftState = ShiftState.OFF
        }

        if (raw == " " || raw == "\n" || raw == "." || raw == "!" || raw == "?") {
            val before = textBeforeCursor()
            finishWord(before)
            maybeAutoShift(before)
        }
        scheduleAnalysis()
    }

    /** Remembers the word (plus trailing space/punctuation) that was just finished. */
    private fun finishWord(before: String) {
        if (before.isEmpty()) return
        var wordEnd = before.length
        while (wordEnd > 0 && before[wordEnd - 1].isWhitespace()) wordEnd--
        var start = wordEnd
        while (start > 0 && !before[start - 1].isWhitespace()) start--
        if (before.length > start) {
            undoStack.add(UndoAction(start, before.length, ""))
        }
    }

    private fun insertPeriod() {
        val ic = currentInputConnection ?: return
        val tail = ic.getTextBeforeCursor(2, 0)?.toString() ?: ""
        if (tail.endsWith(" ")) {
            ic.beginBatchEdit()
            ic.deleteSurroundingText(1, 0)
            replaceSelection(ic, ". ")
            ic.endBatchEdit()
        } else {
            typeChar(". ")
        }
        keyboardView.shiftState = ShiftState.ON
        scheduleAnalysis()
    }

    private fun performDelete() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        ic.beginBatchEdit()
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
        ic.endBatchEdit()
        scheduleAnalysis()
    }

    /**
     * Replaces the current selection with [text].
     *
     * newCursorPosition is relative to the inserted text: 1 means "after it",
     * but for an empty replacement 0 is what keeps the cursor exactly where
     * the character was removed. Passing 1 there leaves the cursor one
     * character to the right, so every second backspace swallows the wrong
     * character in the middle of a word.
     */
    private fun replaceSelection(ic: InputConnection, text: String) {
        ic.commitText(text, cursorOffsetAfterReplace(text))
    }

    private fun startBackspace() {
        performDelete()
        backspaceRepeating = true
        handler.removeCallbacks(backspaceRunnable)
        handler.postDelayed(backspaceRunnable, 400)
    }

    private fun stopBackspace() {
        backspaceRepeating = false
        handler.removeCallbacks(backspaceRunnable)
    }

    private fun pressEnter() {
        val info = currentInputEditorInfo
        val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
        val ic = currentInputConnection
        if (ic != null && action != EditorInfo.IME_ACTION_NONE &&
            action != EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
            ic.performEditorAction(action)
        } else {
            typeChar("\n")
        }
        scheduleAnalysis()
    }

    private fun toggleShift() {
        val now = System.currentTimeMillis()
        keyboardView.shiftState = when {
            keyboardView.shiftState == ShiftState.LOCKED -> ShiftState.OFF
            now - lastShiftTap < 320 -> ShiftState.LOCKED
            else -> ShiftState.ON
        }
        lastShiftTap = now
    }

    private fun maybeAutoShift(before: String) {
        if (before.length >= 2) {
            val c = before[before.length - 1]
            val p = before[before.length - 2]
            if ((c == ' ' || c == '\n') && (p == '.' || p == '!' || p == '?')) {
                keyboardView.shiftState = ShiftState.ON
            }
        }
    }

    // -------------------------------------------------------------- analysis

    /**
     * Schedules a grammar check once typing pauses. Called on every keystroke,
     * so it stays cheap: one pending runnable and no editor reads until it fires.
     */
    private fun scheduleAnalysis() {
        handler.removeCallbacks(underlineRunnable)
        if (!prefs.autoCheck) return
        handler.removeCallbacks(analysisRunnable)
        handler.postDelayed(analysisRunnable, ANALYSIS_DELAY_MS)
    }

    private fun startAnalysis() {
        if (!prefs.autoCheck) return
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(MAX_TEXT, 0)?.toString() ?: ""
        val after = ic.getTextAfterCursor(MAX_TEXT, 0)?.toString() ?: ""
        val text = before + after
        val cursor = before.length
        val token = ++analysisToken
        analysisCursor = cursor
        executor.execute {
            val result = analyzer.analyze(text, cursor)
            handler.post { if (token == analysisToken && !applyingFix) onAnalysis(result) }
        }
    }

    private fun onAnalysis(result: Analysis) {
        analysis = result
        updateChips(result)
        if (prefs.underlinesEnabled) {
            handler.removeCallbacks(underlineRunnable)
            handler.postDelayed(underlineRunnable, UNDERLINE_DELAY_MS)
        }
        if (actionPanel.visibility == View.VISIBLE) refreshPanel()
    }

    private fun updateChips(result: Analysis) {
        val sorted = result.issues.sortedWith(
            compareBy(
                { if (it.start >= result.wordStart && it.start < result.wordEnd) 0 else 1 },
                { it.start }
            )
        )
        val picked = ArrayList<Issue>()
        for (i in sorted) {
            if (i.replacements.isEmpty()) continue
            picked.add(i)
            if (picked.size == 3) break
        }
        chipIssues = picked
        if (picked.isEmpty()) {
            val count = result.issues.size
            suggestionBar.showStatus(if (result.hasIssues) count.toString() + " note(s)" else "No issues")
        } else {
            suggestionBar.show(picked.map { it.replacements.first().ifEmpty { "Delete" } })
        }
    }

    private fun colorFor(issue: Issue): Int = when (issue.category) {
        Category.SPELLING -> ContextCompat.getColor(this, R.color.issue_spelling)
        Category.GRAMMAR, Category.PUNCTUATION ->
            ContextCompat.getColor(this, R.color.issue_grammar)
        else -> ContextCompat.getColor(this, R.color.issue_style)
    }

    /** Paints wavy underlines under the current sentence. */
    private fun applyUnderlines(result: Analysis) {
        val ic = currentInputConnection ?: return
        val cursor = analysisCursor.coerceIn(0, result.text.length)
        val start = result.sentenceStart
        val end = minOf(result.sentenceEnd, cursor)
        if (end <= start) return

        val head = result.text.substring(0, minOf(cursor, result.text.length))
        if (head.isNotEmpty() && head.last().isLetterOrDigit()) return

        val issues = result.issuesIn(start, end).filter { it.length > 0 }
        val signature = buildString {
            append(start).append('-').append(end).append('|')
            for (i in issues) append(i.ruleId).append(':').append(i.start).append(',')
        }
        if (signature == lastUnderlineSignature) return
        lastUnderlineSignature = signature

        val beforeText = ic.getTextBeforeCursor(cursor, 0)?.toString() ?: return
        if (end > beforeText.length) return
        val region = beforeText.substring(start, end)
        val sp = SpannableString(region)
        val old = sp.getSpans(0, sp.length, GrammarUnderlineSpan::class.java)
        for (s in old) sp.removeSpan(s)
        for (issue in issues) {
            val s = (issue.start - start).coerceIn(0, sp.length)
            val e = (issue.end - start).coerceIn(s, sp.length)
            if (e > s) {
                sp.setSpan(
                    GrammarUnderlineSpan(colorFor(issue)),
                    s, e, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }

        applyingFix = true
        try {
            ic.beginBatchEdit()
            ic.setSelection(start, end)
            ic.commitText(sp, sp.length)
            ic.setSelection(cursor, cursor)
            ic.endBatchEdit()
        } finally {
            applyingFix = false
        }
    }

    // ----------------------------------------------------------------- fixes

    private fun applyIssue(issue: Issue, replacement: String) {
        val ic = currentInputConnection ?: return
        val text = currentText()
        if (issue.start > text.length) return
        val end = minOf(issue.end, text.length)
        val original = text.substring(issue.start, end)
        applyingFix = true
        try {
            ic.beginBatchEdit()
            ic.setSelection(issue.start, end)
            replaceSelection(ic, replacement)
            ic.endBatchEdit()
        } finally {
            applyingFix = false
        }
        undoStack.add(UndoAction(issue.start, issue.start + replacement.length, original))
        scheduleAnalysis()
    }

    /** Applies every available correction to the whole text in one edit. */
    private fun fixAll() {
        val a = analysis ?: return
        val issues = a.issues.filter { it.replacements.isNotEmpty() }.sortedBy { it.start }
        if (issues.isEmpty()) {
            actionPanel.showMessage("No automatic fixes available for this text.")
            return
        }
        val sb = StringBuilder()
        var last = 0
        var count = 0
        for (i in issues) {
            if (i.start < last) continue
            sb.append(a.text, last, i.start)
            sb.append(i.replacements.first())
            last = i.end
            count++
        }
        sb.append(a.text, last, a.text.length)
        replaceAllText(sb.toString())
        actionPanel.showMessage("Fixed " + count + " issue(s).")
        scheduleAnalysis()
    }

    private fun replaceAllText(newText: String) {
        val ic = currentInputConnection ?: return
        val old = currentText()
        applyingFix = true
        try {
            ic.beginBatchEdit()
            ic.setSelection(0, old.length)
            replaceSelection(ic, newText)
            ic.endBatchEdit()
        } finally {
            applyingFix = false
        }
        undoStack.add(UndoAction(0, newText.length, old))
    }

    // ----------------------------------------------------------------- panel

    private fun openPanel() {
        actionPanel.visibility = View.VISIBLE
        keyboardView.visibility = View.GONE
        actionPanel.setActions(panelActions)
        refreshPanel()
    }

    /** Shows the clipboard history; tapping an entry pastes it. */
    private fun openClipboardPanel() {
        actionPanel.visibility = View.VISIBLE
        keyboardView.visibility = View.GONE
        actionPanel.setActions(emptyList())
        val entries = clipboardHistory.toList()
        if (entries.isEmpty()) {
            actionPanel.setNote("Clipboard")
            actionPanel.showIssues(emptyList(), "Nothing copied yet. Use the copy button in the assistant panel.")
            return
        }
        actionPanel.setNote("Clipboard • " + entries.size + " item(s)")
        val rows = entries.map { entry ->
            val preview = if (entry.length > 90) entry.take(90) + "…" else entry
            val action: () -> Unit = {
                val ic = currentInputConnection
                if (ic != null) {
                    ic.beginBatchEdit()
                    replaceSelection(ic, entry)
                    ic.endBatchEdit()
                    closePanel()
                    scheduleAnalysis()
                }
            }
            preview.replace("\n", " ") to action
        }
        actionPanel.showIssues(rows, "Nothing copied yet.")
    }

    /** Restores the last change (an applied fix or the last typed word). */
    private fun undo() {
        val ic = currentInputConnection ?: return
        val text = currentText()
        val action = undoStack.removeLastOrNull()
        if (action == null) {
            // fall back to removing the word currently being typed
            val before = textBeforeCursor()
            val trimmed = before.trimEnd()
            val start = trimmed.lastIndexOf(' ') + 1
            if (start >= trimmed.length) {
                toast("Nothing to undo")
                return
            }
            applyingFix = true
            try {
                ic.beginBatchEdit()
                ic.setSelection(start, trimmed.length)
                replaceSelection(ic, "")
                ic.endBatchEdit()
            } finally {
                applyingFix = false
            }
            scheduleAnalysis()
            return
        }
        if (action.start > text.length) {
            toast("Nothing to undo")
            return
        }
        val end = minOf(action.end, text.length)
        applyingFix = true
        try {
            ic.beginBatchEdit()
            ic.setSelection(action.start, end)
            replaceSelection(ic, action.restore)
            ic.endBatchEdit()
        } finally {
            applyingFix = false
        }
        scheduleAnalysis()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun closePanel() {
        actionPanel.visibility = View.GONE
        keyboardView.visibility = View.VISIBLE
    }

    private fun refreshPanel() {
        val a = analysis
        val note = buildString {
            if (a != null && prefs.showReadability) {
                val r = a.readability
                append("Grade ").append(String.format(java.util.Locale.US, "%.0f", r.grade))
                append(" • ").append(r.words).append(" words")
            } else if (a != null) {
                append(a.issues.size).append(" issue(s)")
            }
        }
        actionPanel.setNote(note)
        if (a == null) {
            actionPanel.showIssues(emptyList(), "Type something first.")
            return
        }
        val rows = a.issues.map { issue ->
            val label = if (issue.replacements.isNotEmpty()) {
                issue.category.label + ": " + issue.message + "  →  " + issue.replacements.first()
            } else {
                issue.category.label + ": " + issue.message
            }
            val action: () -> Unit = if (issue.replacements.isNotEmpty()) {
                { applyIssue(issue, issue.replacements.first()) }
            } else {
                { }
            }
            label to action
        }
        actionPanel.showIssues(rows, "No issues found. Nice writing.")
    }

    private fun runAction(id: String) {
        val text = currentText().trim()
        if (text.isEmpty()) {
            actionPanel.showMessage("Type something first.")
            return
        }

        when (id) {
            "fix_all" -> fixAll()
            "formal", "friendly", "confident", "concise", "empathetic" -> {
                val tone = when (id) {
                    "formal" -> Tone.FORMAL
                    "friendly" -> Tone.FRIENDLY
                    "confident" -> Tone.CONFIDENT
                    "concise" -> Tone.CONCISE
                    else -> Tone.EMPATHETIC
                }
                if (prefs.aiEnabled && prefs.apiKey.isNotBlank()) {
                    runAi(tone.aiPrompt, text, "AI rewrite")
                } else {
                    val rewritten = ToneRewriter.rewrite(text, tone)
                    if (rewritten == text) {
                        actionPanel.showMessage("No tone changes were needed for this text.")
                    } else {
                        lastResultText = rewritten
                        actionPanel.showResult(rewritten, "Offline · " + tone.label + " tone")
                    }
                }
            }
            "rewrite" -> runAi("Rewrite the text so it is clearer and better written.", text, "AI rewrite")
            "shorten" -> runAi("Shorten the text while keeping the meaning.", text, "AI shortened")
            "summarize" -> runAi("Summarise the text in one short sentence.", text, "AI summary")
            "reply" -> runAi(
                "Write a reply to the message below. Return only the reply.",
                text, "AI draft reply"
            )
        }
    }

    private fun runAi(instruction: String, userText: String, label: String) {
        if (prefs.useOnDevice) {
            runOnDevice(instruction, userText, label)
            return
        }
        if (!prefs.aiEnabled || prefs.apiKey.isBlank()) {
            actionPanel.showMessage(
                "AI actions need an API key. Add one in GrammarKey Settings and switch AI on."
            )
            return
        }
        actionPanel.showMessage("Working on it…")
        val client = AiClient(prefs.baseUrl, prefs.apiKey, prefs.model)
        client.complete(
            "You are a precise writing assistant. Keep the author's meaning and voice. " +
                "Reply with the rewritten text only, no preamble and no quotes.",
            instruction + "\n\n" + userText
        ) { result ->
            handler.post {
                result.onSuccess {
                    lastResultText = it
                    actionPanel.showResult(it, label)
                }.onFailure {
                    actionPanel.showMessage(
                        "AI request failed: " + (it.message ?: "unknown error") +
                            "\nCheck the key, URL and model in Settings."
                    )
                }
            }
        }
    }

    /** Runs the action with the model installed on the phone. */
    private fun runOnDevice(instruction: String, userText: String, label: String) {
        if (!com.mcode.grammarkey.ondevice.LlamaNative.available) {
            actionPanel.showMessage("The on-device engine is not available in this build.")
            return
        }
        val modelName = prefs.onDeviceModelId
        val file = modelManager.modelFileFor(modelName)
        if (file == null || !file.exists()) {
            actionPanel.showMessage("Install an on-device model in the settings first.")
            return
        }

        val system = "You are a precise writing assistant. Keep the author's meaning. " +
            "Reply with the rewritten text only, no preamble and no quotes."
        val prompt = instruction + "\n\n" + userText

        val generate: () -> Unit = {
            deviceEngine.generate(system, prompt, onResult = { result ->
                handler.post {
                    result.onSuccess {
                        lastResultText = it
                        actionPanel.showResult(it, label + " \u00b7 on-device")
                    }.onFailure { err ->
                        actionPanel.showMessage("The on-device model failed: " + (err.message ?: "error"))
                    }
                }
            })
        }

        if (deviceEngine.isLoaded) {
            actionPanel.showMessage("Running on the phone\u2026")
            generate()
        } else {
            actionPanel.showMessage("Loading the model\u2026")
            deviceEngine.load(file.absolutePath) { loadResult ->
                handler.post {
                    loadResult.onSuccess {
                        actionPanel.showMessage("Running on the phone\u2026")
                        generate()
                    }.onFailure { err ->
                        actionPanel.showMessage("Could not load the model: " + (err.message ?: "error"))
                    }
                }
            }
        }
    }

    private fun replaceAllWithResult() {
        if (lastResultText.isEmpty()) return
        replaceAllText(lastResultText)
        closePanel()
        scheduleAnalysis()
    }

    private fun insertResult() {
        if (lastResultText.isEmpty()) return
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        replaceSelection(ic, lastResultText)
        ic.endBatchEdit()
        closePanel()
        scheduleAnalysis()
    }

    private fun copyResult() {
        if (lastResultText.isEmpty()) return
        val cm = getSystemService(ClipboardManager::class.java)
        cm?.setPrimaryClip(ClipData.newPlainText("GrammarKey", lastResultText))
        rememberClipboard(lastResultText)
        actionPanel.showMessage("Copied to the clipboard.")
    }

    private fun rememberClipboard(text: String) {
        if (text.isBlank()) return
        clipboardHistory.remove(text)
        clipboardHistory.add(0, text)
        while (clipboardHistory.size > 20) clipboardHistory.removeAt(clipboardHistory.size - 1)
    }

    private fun pasteClipboard() {
        val cm = getSystemService(ClipboardManager::class.java)
        val clip = cm?.primaryClip ?: return
        if (clip.itemCount == 0) return
        val text = clip.getItemAt(0).text?.toString() ?: return
        if (text.isEmpty()) return
        rememberClipboard(text)
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        replaceSelection(ic, text)
        ic.endBatchEdit()
        scheduleAnalysis()
    }

    private fun openSettings() {
        val intent = Intent(this, SettingsActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(intent)
        } catch (t: Throwable) {
            val fallback = Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { startActivity(fallback) } catch (t2: Throwable) { }
        }
    }

    // --------------------------------------------------------------- helpers

    private fun currentText(): String {
        val ic = currentInputConnection ?: return ""
        val before = ic.getTextBeforeCursor(MAX_TEXT, 0)?.toString() ?: ""
        val after = ic.getTextAfterCursor(MAX_TEXT, 0)?.toString() ?: ""
        return before + after
    }

    private fun textBeforeCursor(): String {
        val ic = currentInputConnection ?: return ""
        return ic.getTextBeforeCursor(MAX_TEXT, 0)?.toString() ?: ""
    }

    companion object {
        private const val MAX_TEXT = 100000
        private const val ANALYSIS_DELAY_MS = 140L
        private const val UNDERLINE_DELAY_MS = 420L
    }
}
