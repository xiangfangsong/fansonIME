package com.fanson.ime.ime

import android.content.Intent
import android.content.res.Configuration
import android.icu.text.BreakIterator
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.text.InputType
import android.os.Vibrator
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.*
import com.fanson.ime.R
import com.fanson.ime.voice.MicrophoneActivity
import com.fanson.ime.voice.VoiceController
import com.fanson.ime.voice.VoicePanel
import com.fanson.ime.voice.attachVoiceGesture
import com.fanson.ime.clipboard.CLIPBOARD_TTL_MINUTES
import com.fanson.ime.clipboard.ClipboardController
import com.fanson.ime.clipboard.ClipboardSnapshot
import com.fanson.ime.data.LocalStore
import com.fanson.ime.data.WubiRepository
import com.fanson.ime.data.PronunciationRepository
import com.fanson.ime.data.PinyinRepository
import com.fanson.ime.data.HanjaRepository
import com.fanson.ime.data.WubiFrequencyStore
import com.fanson.ime.engine.FrequencyPermit
import com.fanson.ime.emoji.Emoji
import com.fanson.ime.emoji.EmojiRepository
import com.fanson.ime.engine.Candidate
import com.fanson.ime.engine.EngineResult
import com.fanson.ime.engine.WubiEngine
import com.fanson.ime.engine.WubiEnterAction
import com.fanson.ime.engine.InputEngine
import com.fanson.ime.engine.EnglishCapitalization
import com.fanson.ime.engine.EnglishEngine
import com.fanson.ime.engine.EnglishLexicon
import com.fanson.ime.engine.TraditionalConverter
import com.fanson.ime.engine.InputLanguage
import com.fanson.ime.engine.KoreanEngine
import com.fanson.ime.engine.PinyinEngine
import com.fanson.ime.engine.ZhuyinEngine
import com.fanson.ime.keyboard.addZhuyinRows
import com.fanson.ime.handwriting.HandwritingBoard
import com.fanson.ime.handwriting.HandwritingController
import com.fanson.ime.handwriting.HandwritingEditorKeys
import com.fanson.ime.handwriting.HandwritingOutput
import com.fanson.ime.handwriting.addHandwritingKeyboard
import com.fanson.ime.keyboard.Palette
import com.fanson.ime.keyboard.KeyboardShortcuts
import com.fanson.ime.keyboard.HapticFeedback
import com.fanson.ime.keyboard.CodePopup
import com.fanson.ime.keyboard.CandidateStrip
import com.fanson.ime.keyboard.ExpandedCandidateList
import com.fanson.ime.keyboard.candidateButton
import com.fanson.ime.keyboard.EmojiCategoryStrip
import com.fanson.ime.keyboard.SymbolPanel
import com.fanson.ime.keyboard.WubiRootCard
import com.fanson.ime.keyboard.LanguagePopup
import com.fanson.ime.keyboard.Ui
import com.fanson.ime.keyboard.dp
import com.fanson.ime.settings.MainActivity
import com.fanson.ime.settings.LanguagePreferences
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

class FansonInputMethodService : InputMethodService() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val session = AtomicLong()
    private var destroyed = false
    private var switchingTarget = false
    private var ready = false
    private var koreanToggle: Button? = null
    private val startup = StartupKeys()
    private var startupConnection: InputConnection? = null
    private val startupTimeout = Runnable { cancelStartup(notify = true) }
    private var loadFailed = false
    private var engine: WubiEngine? = null // worker-confined
    private var zhuyinEngine: ZhuyinEngine? = null
    private var zhuyinTraditional = true
    private val zhuyin get() = language == InputLanguage.ZHUYIN
    private val outputTraditional get() = if (zhuyin) zhuyinTraditional else traditional
    private var pinyinEngine: PinyinEngine? = null // worker-confined
    private var pinyinRepository: PinyinRepository? = null
    private var englishEngine: EnglishEngine? = null // loaded on worker, then main-thread confined
    private val koreanEngine = KoreanEngine() // main-thread confined
    private var repository: WubiRepository? = null
    private var pronunciation: PronunciationRepository? = null
    private var frequency: WubiFrequencyStore? = null
    private var emoji: EmojiRepository? = null
    private lateinit var store: LocalStore
    private lateinit var languagePreferences: LanguagePreferences
    private lateinit var clipboard: ClipboardController
    private lateinit var handwriting: HandwritingController
    private val voice = VoiceController(this)
    private var handwritingBoard: HandwritingBoard? = null
    private lateinit var ui: Ui
    private var root: LinearLayout? = null
    private val codePopup = CodePopup()
    private val lookupAction: (View, Candidate) -> Unit = lookup@{ anchor, candidate ->
        val snapshot = displayedCandidates
        if (!canLookUp || !anchor.isAttachedToWindow || snapshot.none { it === candidate }) return@lookup
        val token = session.get()
        codePopup.show(ui, anchor, candidate) {
            session.get() == token && canLookUp && displayedCandidates === snapshot
        }
    }
    private val canLookUp get() = !destroyed && !privateField && panel == "keyboard" &&
        !emojiSearching && !hanja.active && (pinyin || zhuyin || showingHandwriting)
    private var candidateRow: CandidateStrip? = null
    private var toolbar: LinearLayout? = null
    private var calculatorButton: Button? = null
    private var calculatorSymbols: Button? = null
    private var body: LinearLayout? = null
    private var candidateSnapshot: List<Candidate> = emptyList()
    private var currentCode = ""
    private var showingReadings = false
    private var pronunciationStyle = -1
    private var pronunciationKey: Button? = null
    private var language = InputLanguage.WUBI
    private var temporaryPinyin = false
    private var temporaryPinyinToast: Toast? = null
    private val wubiKeyboard get() = language == InputLanguage.WUBI
    private val activeLanguage get() = if (wubiKeyboard && temporaryPinyin) InputLanguage.PINYIN else language
    private val InputLanguage.workerBacked get() = this == InputLanguage.WUBI || this == InputLanguage.PINYIN || this == InputLanguage.ZHUYIN
    private val chinese get() = language.workerBacked
    private val pinyin get() = activeLanguage == InputLanguage.PINYIN
    private val english get() = language == InputLanguage.ENGLISH
    private val korean get() = language == InputLanguage.KOREAN
    private val handwritingMode get() = language == InputLanguage.HANDWRITING
    private val showingHandwriting get() = handwritingMode && panel == "keyboard" && !password
    private var koreanShift = false
    private var languagePopup: LanguagePopup? = null
    private var globe: Button? = null
    private val englishCase = EnglishCapitalization()
    private val englishPosition = EnglishEditorPosition()
    private var englishAutoCapitalize = true
    private var traditional = false
    private var spelling = true
    private var privateField = false
    private var password = false
    private var keyHeight = 48
    private var haptics = false
    private val deviceVibrator by lazy { getSystemService(Vibrator::class.java) }
    private var hapticEffect: VibrationEffect? = null
    private var showRootHints = false
    private var showNumberRow = true
    private var symbolAutoReturn = true
    private var calculationCandidates = false
    private var wubiFrequencyEnabled = true
    private var rootCard: WubiRootCard? = null
    private var wubiEnterAction = WubiEnterAction.COMMIT_CODE
    private var panel = "keyboard"
    private var expanded = false
    private var emojiSearching = false
    private var emojiQuery = ""
    private var emojiCategory = "popular"
    private var emojiCategoryStrip: EmojiCategoryStrip? = null
    private var emojiCategoryScrollX = 0
    private var emojiPage = 0
    private var glyphCache = mutableMapOf<String, Boolean>()
    private var clipboardSnapshot: ClipboardSnapshot? = null
    private var clipboardRevealed = false
    private var clipboardExpanded = false
    private var clipPreview: TextView? = null
    private var lastVibration = 0L
    private var repeatAction: Runnable? = null
    private var hanjaRepository: HanjaRepository? = null // worker-confined, loaded on demand
    private val calculator: CalculatorPreview = CalculatorPreview(main, { currentInputConnection }, ::calculatorAllowed) {
        if (!destroyed) renderCandidates()
    }
    private val hanja by lazy {
        HanjaController(
            { currentInputConnection }, worker, { action -> main.post(action) }, { session.get() },
            { ready && !destroyed && korean && !password && !emojiSearching && panel == "keyboard" },
            { hanjaRepository ?: HanjaRepository(this).also { hanjaRepository = it } },
            {
                val finished = currentInputConnection?.finishComposingText() == true
                if (finished) { calculator.finishComposing(); koreanEngine.reset(); currentCode = ""; candidateSnapshot = emptyList() }
                finished
            }, ::commitText,
            { expanded = false; renderCandidates(); renderBody() }, ::hint
        )
    }
    private val displayedCandidates get() = when {
        showingHandwriting -> handwriting.candidates
        hanja.active -> hanja.candidates
        else -> candidateSnapshot
    }

    override fun onCreate() {
        super.onCreate()
        store = LocalStore(this)
        languagePreferences = LanguagePreferences(store)
        clipboard = ClipboardController(this)
        handwriting = HandwritingController(applicationContext, main) {
            if (!destroyed && showingHandwriting) {
                expanded = false
                handwritingBoard?.invalidate()
                renderCandidates()
            }
        }
        // Stay attached for the lifetime of the default IME service so copies
        // made while the keyboard/panel is hidden can enter the requested history.
        clipboard.observe {
            val latest = captureClipboard()
            if (panel == "clipboard" && isInputViewShown) {
                refreshClipboard(latest); renderCandidates(); renderBody()
            }
        }
        captureClipboard()
        worker.execute {
            try {
                repository = WubiRepository(this, store)
                val converter = assets.open("traditional.tsv").bufferedReader().use { TraditionalConverter.read(it.lineSequence()) }
                pronunciation = PronunciationRepository(this)
                // Learning failure must not prevent ordinary dictionary input.
                frequency = try { WubiFrequencyStore.get(this) } catch (_: Exception) { null }
                engine = WubiEngine(repository!!, converter, pronunciation, frequency?.model)
                pinyinRepository = PinyinRepository(this)
                pinyinEngine = PinyinEngine(pinyinRepository!!, converter)
                val simplified = assets.open("handwriting-scripts.tsv").bufferedReader().use { file ->
                    TraditionalConverter.read(file.lineSequence().filter { it.startsWith("SIMPLIFIED\t") }
                        .map { it.substringAfter('\t') })
                }
                zhuyinEngine = ZhuyinEngine(pinyinRepository!!::zhuyin, converter, simplified)
                val words = assets.open("english.txt").bufferedReader().use { it.readLines() }
                val english = EnglishEngine(EnglishLexicon(words))
                emoji = EmojiRepository(this)
                main.post {
                    if (!destroyed) {
                        englishEngine = english
                        completeStartup()
                    }
                }
            } catch (_: Exception) {
                main.post {
                    if (!destroyed) {
                        loadFailed = true
                        cancelStartup(notify = true)
                    }
                }
            }
        }
    }

    private fun cancelStartup(notify: Boolean = false) {
        main.removeCallbacks(startupTimeout)
        startupConnection = null
        if (startup.clear() && notify) hint("准备中的输入已取消，请重新输入")
    }

    // Only ordinary Wubi keys can wait. No closures, editor actions, passwords or cross-session replay.
    private fun deferStartup(key: Char): Boolean {
        if (ready || loadFailed || destroyed || activeLanguage != InputLanguage.WUBI ||
            privateField || panel != "keyboard" || !isInputViewShown) return false
        val connection = currentInputConnection ?: return false
        if (startupConnection == null) {
            startupConnection = connection
            main.postDelayed(startupTimeout, StartupKeys.TIMEOUT_MS)
        }
        if (startupConnection !== connection || !startup.offer(key, SystemClock.uptimeMillis())) {
            cancelStartup(notify = true)
        }
        return true
    }

    private fun completeStartup() {
        ready = true
        globe?.isEnabled = true
        koreanToggle?.isEnabled = !password || showNumberRow
        calculator.refresh()
        if (startupConnection == null) return
        if (startupConnection !== currentInputConnection || !isInputViewShown || privateField ||
            activeLanguage != InputLanguage.WUBI || panel != "keyboard" || startup.expired(SystemClock.uptimeMillis())) {
            cancelStartup(notify = true)
            return
        }
        val waiting = startup.take()
        cancelStartup()
        // Main-thread drain before another click can overtake. The normal worker still checks session twice.
        for (key in waiting) enqueue({ if (key == ' ') it.space() else it.letter(key) })
    }

    override fun onCreateInputView(): View {
        if (voice.active) voice.cancel()
        ui = Ui(this, Palette.of(this, store.get("theme", "system")))
        return ui.column().also { root = it; render() }
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        calculator.reset()
        invalidateSession()
        privateField = EditorPolicy.privateField(attribute)
        password = EditorPolicy.password(attribute.inputType)
        val preferred = languagePreferences.preferredLanguage
        language = EditorPolicy.initialLanguage(attribute.inputType, preferred)
        panel = if (EditorPolicy.numeric(attribute.inputType)) "numbers" else "keyboard"
        englishCase.reset(); koreanShift = false
        englishPosition.reset(attribute.initialSelStart, attribute.initialSelEnd)
        readSettings()
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        store.purgeExpiredClipboardHistory()
        clipboard.clearExpiredPrimaryClip()
        readSettings()
        if (english && currentCode.isEmpty()) resetEnglishPosition()
        refreshEnglishCase()
        render()
        calculator.start(calculationCandidates && EditorPolicy.calculation(info.inputType), info.initialSelStart, info.initialSelEnd)
    }

    private fun readSettings() {
        val settings = store.keyboardSettings()
        handwriting.setOutput(HandwritingOutput.fromPreference(settings.getOrDefault("handwriting_output", "ORIGINAL")))
        keyHeight = (settings.getOrDefault("key_height", "48").toIntOrNull() ?: 48).coerceIn(40, 64)
        haptics = settings.getOrDefault("haptic", "false").toBoolean()
        val hapticStrength = HapticFeedback.strength(settings.getOrDefault("haptic_strength", HapticFeedback.DEFAULT_STRENGTH.toString()))
        hapticEffect = if (haptics) HapticFeedback.effect(deviceVibrator, hapticStrength) else null
        showRootHints = settings.getOrDefault("roots", "false").toBoolean()
        zhuyinTraditional = settings.getOrDefault("zhuyin_traditional", "true").toBoolean()
        showNumberRow = settings.getOrDefault("number_row", "true").toBoolean()
        englishAutoCapitalize = settings.getOrDefault("english_auto_capitalize", "true").toBooleanStrictOrNull() ?: true
        symbolAutoReturn = settings.getOrDefault("symbol_auto_return", "true").toBoolean()
        calculationCandidates = settings.getOrDefault("calculation_candidates", "false") == "true"
        wubiFrequencyEnabled = settings.getOrDefault("wubi_frequency", "true").toBooleanStrictOrNull() ?: true
        rootCard?.dismiss(); rootCard = null
        languagePopup?.dismiss(); languagePopup = null
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) keyHeight = minOf(keyHeight, 40)
        ui = Ui(this, Palette.of(this, settings.getOrDefault("theme", "system")))
        val auto = settings.getOrDefault("auto_unique", "true").toBoolean()
        val fifth = settings.getOrDefault("fifth_commit", "true").toBoolean()
        val enterAction = WubiEnterAction.fromPreference(settings.getOrDefault("wubi_enter_action", "commit_code"))
        wubiEnterAction = enterAction
        val cacheAllowed = !privateField
        worker.execute {
            repository?.cachePrefixes = cacheAllowed
            engine?.let { it.autoCommitUnique = auto; it.commitOnFifth = fifth; it.enterAction = enterAction }
        }
    }

    private fun invalidateSession() {
        codePopup.dismiss()
        if (voice.active) voice.cancel()
        hanja.cancel(notify = false)
        handwriting.clear(notify = false)
        rootCard?.dismiss()
        languagePopup?.dismiss()
        session.incrementAndGet()
        switchingTarget = false
        cancelStartup()
        releaseClip()
        cancelRepeat()
        currentCode = ""; candidateSnapshot = emptyList(); expanded = false
        showingReadings = false
        temporaryPinyin = false
        temporaryPinyinToast?.cancel(); temporaryPinyinToast = null
        emojiQuery = ""; emojiSearching = false; emojiPage = 0
        emojiCategoryStrip = null; emojiCategoryScrollX = 0
        englishEngine?.reset()
        englishCase.reset()
        koreanEngine.reset(); koreanShift = false
        if (!destroyed && !worker.isShutdown) worker.execute { engine?.reset(); pinyinEngine?.reset(); zhuyinEngine?.reset() }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        finishComposing()
        calculator.reset()
        invalidateSession(); panel = "keyboard"
        render()
        super.onFinishInputView(finishingInput)
    }
    override fun onFinishInput() {
        calculator.reset()
        invalidateSession(); privateField = false; password = false
        super.onFinishInput()
    }
    override fun onWindowHidden() {
        if (voice.active) voice.cancel()
        cancelStartup()
        super.onWindowHidden()
        calculator.reset()
        frequency?.saveOnHidden()
    }

    private fun learningPermit(mode: InputLanguage, search: Boolean) = FrequencyPermit(
        mode == InputLanguage.WUBI && wubiFrequencyEnabled && !privateField && !search,
        frequency?.model?.epoch ?: -1L
    )
    private fun acceptLearning(result: EngineResult, index: Int, accepted: Boolean, permit: FrequencyPermit) {
        frequency?.model?.accept(result, index, accepted, permit, System.currentTimeMillis())
    }

    /** SQL-backed Chinese engines run on the worker. In-memory English mutates with its
     * composing edits on main, so cursor reports cannot split a queued word. */
    private fun inputTask(mode: InputLanguage, token: Long, operation: (InputEngine) -> Unit) {
        val task = Runnable {
            if (destroyed || token != session.get()) return@Runnable
            val e: InputEngine = when (mode) {
                InputLanguage.WUBI -> engine
                InputLanguage.PINYIN -> pinyinEngine
                InputLanguage.ZHUYIN -> zhuyinEngine
                InputLanguage.ENGLISH -> englishEngine
                InputLanguage.KOREAN -> koreanEngine
                InputLanguage.HANDWRITING -> HandwritingEditorKeys
            } ?: return@Runnable
            operation(e)
        }
        if (mode.workerBacked) worker.execute(task) else task.run()
    }

    private fun publishInput(mode: InputLanguage, token: Long, action: () -> Unit) {
        val task = Runnable { if (!destroyed && token == session.get()) action() }
        if (mode.workerBacked) main.post(task) else task.run()
    }

    private fun targetBusy(): Boolean {
        if (!switchingTarget) return false
        hint("正在切换，请稍后输入")
        return true
    }

    private fun enqueue(operation: (InputEngine) -> EngineResult, after: (() -> Unit)? = null, onCommitted: (() -> Unit)? = null) {
        if (destroyed) return
        hanja.cancel()
        if (!ready) { cancelStartup(); hint(if (loadFailed) "离线数据加载失败，请重新打开输入法" else "正在准备离线码表"); return }
        if (targetBusy()) return
        val calculationEdit = calculator.beginEdit()
        val token = session.get()
        val search = emojiSearching
        val mode = activeLanguage
        // Only resolve/Shift use after. Ordinary candidate selection never fences the next key.
        if (mode.workerBacked && after != null) switchingTarget = true
        val useTraditional = outputTraditional && !search
        val useSpelling = spelling && !password
        val permit = learningPermit(mode, search)
        inputTask(mode, token) { e ->
            if (e is WubiEngine) { e.frequencyEnabled = permit.allowed; e.traditionalMode = useTraditional }
            if (e is PinyinEngine) e.traditionalMode = useTraditional
            if (e is ZhuyinEngine) e.traditionalMode = useTraditional
            if (e is EnglishEngine) e.enabled = useSpelling
            val result = operation(e)
            val code = e.code
            val candidates = e.candidates.toList()
            val readings = (e as? WubiEngine)?.showingReadings == true
            publishInput(mode, token) {
                // A syllable boundary commits its prefix and composes the next
                // syllable together. Intermediate cursor callbacks must not reset it.
                val accepted = editorBatch(!search && (result.commits.isNotEmpty() || result.composing != null)) { connection ->
                    val ok = applyCommits(result, permit, search, token, connection)
                    if (ok) result.composing?.let { setComposing(it) }
                    if (session.get() != token) return@publishInput
                    currentCode = code; candidateSnapshot = candidates; expanded = false
                    showingReadings = readings
                    ok
                }
                if (session.get() != token) return@publishInput
                if (mode == InputLanguage.ENGLISH && code.isEmpty() && useSpelling && result.commits.isNotEmpty()) {
                    englishCase.boundary()
                    refreshEnglishCase()
                }
                renderCandidates()
                result.hint?.let { hint(it) }
                if (search && result.commits.isNotEmpty()) { emojiPage = 0; renderBody() }
                if (after != null) switchingTarget = false
                if (!accepted) hint("提交未完成，请核对输入内容")
                else if (code.isEmpty()) {
                    after?.invoke()
                    if (!search && result.commits.isNotEmpty()) onCommitted?.invoke()
                }
                calculator.endEdit(calculationEdit)
            }
        }
    }

    private fun resolveThen(action: () -> Unit) { enqueue({ it.resolve() }, {
        if (english) { englishCase.boundary(); refreshEnglishCase() }
        action()
    }) }
    private fun resetEnglishPosition() {
        val cursor = currentInputConnection?.getSurroundingText(0, 0, 0)
        if (cursor != null && cursor.offset >= 0) englishPosition.reset(cursor.offset + cursor.selectionStart, cursor.offset + cursor.selectionEnd)
        else englishPosition.reset(-1, -1)
    }
    private fun refreshEnglishCase() {
        if (!english) return
        val previous = englishCase.shift
        val allowed = englishAutoCapitalize && !emojiSearching &&
            currentInputEditorInfo?.let { EditorPolicy.englishAutoCapitalize(it.inputType) } == true
        val atStart = allowed && currentCode.isEmpty() &&
            EditorPolicy.sentenceStart(currentInputConnection?.getCursorCapsMode(InputType.TYPE_TEXT_FLAG_CAP_SENTENCES) ?: 0)
        englishCase.refresh(atStart)
        if (previous != englishCase.shift) renderBody()
    }
    private fun finishComposing() {
        if (currentInputConnection?.finishComposingText() == true) {
            if (english) englishPosition.finishComposing()
            calculator.finishComposing()
        }
    }
    private fun setComposing(text: String) {
        if (currentInputConnection?.setComposingText(text, 1) == true && !emojiSearching) {
            if (english) englishPosition.compose(text.length)
            calculator.composing(text)
        }
    }
    private fun englishBoundary() {
        if (english) { englishCase.boundary(); refreshEnglishCase() }
    }
    private fun applyCommits(
        result: EngineResult, permit: FrequencyPermit, search: Boolean, token: Long,
        connection: InputConnection?
    ): Boolean {
        for ((index, text) in result.commits.withIndex()) {
            if (session.get() != token) return false
            if (search) emojiQuery += text
            else {
                if (connection == null || connection !== currentInputConnection) return false
                val accepted = commitInsideBatch(connection, text)
                acceptLearning(result, index, accepted, permit)
                if (!accepted) return false
            }
        }
        return session.get() == token
    }

    private inline fun <T> editorBatch(required: Boolean, action: (InputConnection?) -> T): T {
        if (!required) return action(null)
        val connection = currentInputConnection
        connection?.beginBatchEdit()
        return try { action(connection) } finally { connection?.endBatchEdit() }
    }
    private fun commitText(text: String): Boolean {
        val connection = currentInputConnection ?: return false
        connection.beginBatchEdit()
        return try { commitInsideBatch(connection, text) } finally { connection.endBatchEdit() }
    }
    private fun commitInsideBatch(connection: InputConnection, text: String): Boolean {
        val token = session.get()
        return connection.commitText(text, 1).also { accepted ->
            if (accepted && session.get() == token) {
                if (english && !emojiSearching) englishPosition.commit(text.length)
                calculator.committed(text)
            }
        }
    }
    private fun letter(char: Char) {
        rootCard?.dismiss()
        languagePopup?.dismiss()
        vibrate()
        if (deferStartup(char)) return
        val resetShift = korean && koreanShift
        val oldShift = englishCase.shift
        val typed = when { english && ready -> englishCase.letter(char); resetShift -> char.uppercaseChar(); else -> char }
        enqueue({ it.letter(typed) })
        if (resetShift) { koreanShift = false; renderBody() }
        else if (english && oldShift != englishCase.shift) renderBody()
    }
    private fun punct(text: String) { punct(text, null) }
    private fun punct(text: String, onCommitted: (() -> Unit)?) {
        rootCard?.dismiss(); languagePopup?.dismiss(); vibrate()
        enqueue({ it.punctuation(text) }, onCommitted = onCommitted)
        if (english && currentCode.isEmpty() && (!spelling || password)) englishBoundary()
    }
    private fun keyboardPunctuation(text: String) {
        if (chinese && text == KeyboardShortcuts.QUOTE_PAIR) punct(text) {
            PairedQuoteCursor.moveInside(currentInputConnection)
        } else punct(text)
    }
    private fun insertSymbol(text: String) {
        punct(text) {
            if (symbolAutoReturn && panel == "symbols") {
                panel = "keyboard"
                renderCandidates(); renderBody()
            }
        }
    }
    private fun space() {
        rootCard?.dismiss(); languagePopup?.dismiss(); vibrate()
        if (deferStartup(' ')) return
        enqueue({ it.space() })
        if (english && (!spelling || password)) englishBoundary()
    }
    private fun deleteKey() {
        hanja.cancel()
        rootCard?.dismiss()
        languagePopup?.dismiss()
        vibrate()
        if (destroyed) return
        if (!ready) {
            cancelStartup()
            hint("输入法尚未就绪，请重新输入")
            return
        }
        if (targetBusy()) return
        val calculationEdit = calculator.beginEdit()
        val token = session.get()
        val search = emojiSearching
        val mode = activeLanguage
        val permit = learningPermit(mode, search)
        inputTask(mode, token) { e ->
            if (e is WubiEngine) e.frequencyEnabled = permit.allowed
            val removedCode = e.backspace()
            val code = e.code; val candidates = e.candidates.toList()
            val readings = (e as? WubiEngine)?.showingReadings == true
            publishInput(mode, token) {
                editorBatch(!search && (!removedCode || !mode.workerBacked)) {
                    if (!removedCode) {
                        if (search) { emojiQuery = dropLastCluster(emojiQuery); emojiPage = 0; renderBody() }
                        else deleteEditorCluster()
                    }
                    else if (!mode.workerBacked) {
                        setComposing(code)
                        if (code.isEmpty()) finishComposing()
                    }
                    currentCode = code; candidateSnapshot = candidates; showingReadings = readings
                }
                if (mode == InputLanguage.ENGLISH) refreshEnglishCase()
                expanded = false; renderCandidates()
                calculator.endEdit(calculationEdit, recheck = removedCode && code.isEmpty() && !search)
            }
        }
    }

    private fun dropLastCluster(text: String): String {
        if (text.isEmpty()) return text
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        iterator.last()
        val start = iterator.previous()
        return if (start == BreakIterator.DONE) "" else text.substring(0, start)
    }

    private fun deleteEditorCluster() {
        val ic = currentInputConnection ?: return
        if (!ic.getSelectedText(0).isNullOrEmpty()) { commitText(""); return }
        val before = ic.getTextBeforeCursor(512, 0)?.toString().orEmpty()
        if (before.isEmpty()) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
            calculator.deleted(null)
            return
        }
        // ICU handles grapheme clusters; the pinned table also handles newer emoji
        // sequences that older Android ICU builds may not recognise.
        val tableMatch = emoji?.all?.asSequence()?.map { it.text }?.filter { before.endsWith(it) }?.maxByOrNull { it.length }
        val removedByIcu = before.length - dropLastCluster(before).length
        val count = maxOf(removedByIcu, tableMatch?.length ?: 0)
        if (ic.deleteSurroundingText(count, 0)) {
            if (english) englishPosition.deleteBefore(count)
            calculator.deleted(count)
        }
    }

    private fun enter() {
        hanja.cancel()
        rootCard?.dismiss()
        languagePopup?.dismiss()
        if (destroyed) return
        if (!ready) {
            cancelStartup()
            hint("输入法尚未就绪，请重新输入")
            return
        }
        vibrate()
        if (targetBusy()) return
        val calculationEdit = calculator.beginEdit()
        val token = session.get()
        val search = emojiSearching
        val mode = activeLanguage
        val permit = learningPermit(mode, search)
        inputTask(mode, token) { e ->
            if (e is WubiEngine) e.frequencyEnabled = permit.allowed
            val hadCode = e.code.isNotEmpty()
            val result = e.enter()
            val code = e.code
            val candidates = e.candidates.toList()
            val readings = (e as? WubiEngine)?.showingReadings == true
            publishInput(mode, token) {
                val accepted = editorBatch(!search && result.commits.isNotEmpty()) { connection ->
                    val ok = applyCommits(result, permit, search, token, connection)
                    if (session.get() != token) return@publishInput
                    // endBatchEdit may report the final cursor synchronously. Do not expose the
                    // previous Korean syllable to that callback after it has been committed.
                    currentCode = code; candidateSnapshot = candidates
                    showingReadings = readings
                    ok
                }
                if (session.get() != token) return@publishInput
                val wasExpanded = expanded
                expanded = false; renderCandidates()
                result.hint?.let { hint(it) }
                if (wasExpanded) renderBody()
                if (search) { emojiPage = 0; renderBody() }
                else if (!accepted) hint("提交未完成，请核对输入内容")
                else if (mode == InputLanguage.KOREAN || !hadCode) {
                    val info = currentInputEditorInfo
                    val action = (info?.imeOptions ?: 0) and EditorInfo.IME_MASK_ACTION
                    val noAction = (info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0
                    if (!noAction && action !in setOf(EditorInfo.IME_ACTION_NONE, EditorInfo.IME_ACTION_UNSPECIFIED)) currentInputConnection?.performEditorAction(action)
                    else commitText("\n")
                }
                if (mode == InputLanguage.ENGLISH) englishBoundary()
                calculator.endEdit(calculationEdit)
            }
        }
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        hanja.validate()
        calculator.selectionChanged(newSelStart, newSelEnd)
        if (english) {
            if (englishPosition.matches(newSelStart, newSelEnd) &&
                (currentCode.isEmpty() || (newSelStart == candidatesEnd && newSelEnd == candidatesEnd))) return
            // Own edits can have older callbacks queued behind newer words.
            val cursor = currentInputConnection?.getSurroundingText(0, 0, 0)
            if (cursor != null && cursor.offset >= 0 &&
                (cursor.offset + cursor.selectionStart != newSelStart || cursor.offset + cursor.selectionEnd != newSelEnd)) return
            if (englishPosition.adoptUnknownComposing(newSelStart, newSelEnd, candidatesStart, candidatesEnd, currentCode.length)) return
            finishComposing()
            if (currentCode.isNotEmpty()) {
                session.incrementAndGet()
                currentCode = ""; candidateSnapshot = emptyList(); expanded = false
                englishEngine?.reset()
            }
            englishPosition.reset(newSelStart, newSelEnd)
            englishCase.positionChanged()
            refreshEnglishCase()
            if (!destroyed) { renderCandidates(); renderBody() }
        } else if (korean && currentCode.isNotEmpty() && (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)) {
            val cursor = currentInputConnection?.getSurroundingText(0, 0, 0)
            if (cursor != null && cursor.offset >= 0 && (cursor.offset + cursor.selectionStart != newSelStart ||
                    cursor.offset + cursor.selectionEnd != newSelEnd)) return
            finishComposing()
            session.incrementAndGet()
            currentCode = ""; candidateSnapshot = emptyList(); expanded = false
            koreanEngine.reset()
            if (!destroyed) { renderCandidates(); renderBody() }
        }
    }

    private fun render() {
        if (destroyed || voice.active) return
        rootCard?.dismiss(); rootCard = null
        languagePopup?.dismiss(); languagePopup = null
        val container = root ?: return
        if (!::ui.isInitialized) return
        rememberEmojiCategoryPosition()
        cancelRepeat()
        container.removeAllViews(); container.setBackgroundColor(ui.palette.background)
        container.setPadding(dp(3), dp(4), dp(3), dp(4))
        val header = ui.row().apply { contentDescription = "键盘顶部" }
        globe = ui.iconButton(R.drawable.ic_globe, "切换语言") {
            chooseLanguage(languagePreferences.quickSwitchTarget(language))
        }.apply {
            isEnabled = ready
            stateDescription = "${language.label}，短按切换到${languagePreferences.quickSwitchTarget(language).label}，长按选择语言" +
                if (privateField) "，隐私输入" else ""
            tooltipText = "短按切换语言，长按选择语言"
            setOnLongClickListener { showLanguages(); true }
        }.also { header.addView(it, LinearLayout.LayoutParams(dp(44), dp(40)).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }) }
        val tools = ui.row().apply { contentDescription = "功能按钮栏" }
        toolbar = tools
        fun icon(icon: Int, description: String, action: () -> Unit) {
            ui.addWeighted(tools, ui.iconButton(icon, description, action = action), height = 40)
        }
        icon(R.drawable.ic_clipboard, "剪贴板") { switchPanel("clipboard") }
        icon(R.drawable.ic_symbols, "符号") { switchPanel("symbols") }
        icon(R.drawable.ic_emoji, "表情") { if (password) hint("密码框不显示 emoji 推荐") else switchPanel("emoji") }
        icon(R.drawable.ic_settings, "设置") {
            resolveThen { requestHideSelf(0); startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        icon(R.drawable.ic_hide, "收起键盘") { requestHideSelf(0) }
        header.addView(tools, LinearLayout.LayoutParams(0, dp(44), 1f))
        if (calculationCandidates && currentInputEditorInfo?.let { EditorPolicy.calculation(it.inputType) } == true) {
            calculatorButton = ui.button("") {}.apply {
                isSingleLine = true
                ellipsize = android.text.TextUtils.TruncateAt.START
                textSize = 18f
                visibility = View.GONE
            }.also { header.addView(it, LinearLayout.LayoutParams(0, dp(40), 1f)) }
            calculatorSymbols = ui.iconButton(R.drawable.ic_symbols, "符号") { switchPanel("symbols") }.apply {
                visibility = View.GONE
            }.also { header.addView(it, LinearLayout.LayoutParams(dp(44), dp(40))) }
        } else {
            calculatorButton = null; calculatorSymbols = null
        }
        candidateRow = CandidateStrip(ui, ::select, { setCandidatesExpanded(true) }, { setCandidatesExpanded(false) }) { overflow ->
            if (!overflow && expanded) setCandidatesExpanded(false)
        }
        header.addView(candidateRow, LinearLayout.LayoutParams(0, dp(44), 1f))
        container.addView(header, LinearLayout.LayoutParams(-1, dp(44)))
        body = ui.column()
        container.addView(body)
        renderCandidates(); renderBody()
    }

    private fun renderCandidates() {
        codePopup.dismiss()
        if (!expanded) {
            (body?.getChildAt(0) as? ExpandedCandidateList)?.let { stale ->
                stale.invalidateSnapshot()
                // Selection/panel actions may already rebuild the body later in this turn.
                main.post {
                    if (!destroyed && !expanded && body?.getChildAt(0) === stale) renderBody()
                }
            }
        }
        val inputPanel = panel == "keyboard" || (panel == "emoji" && emojiSearching)
        val handwritingCandidates = showingHandwriting && handwriting.hasInk
        val showCandidates = inputPanel && !password && (handwritingCandidates || hanja.active || (currentCode.isNotEmpty() && (chinese || (english && spelling))))
        val calculation = calculator.suggestion?.takeIf { calculatorAllowed() }
        toolbar?.visibility = if (showCandidates || calculation != null) View.GONE else View.VISIBLE
        calculatorSymbols?.visibility = if (calculation == null) View.GONE else View.VISIBLE
        calculatorButton?.apply {
            visibility = if (calculation == null) View.GONE else View.VISIBLE
            text = calculation?.result?.label.orEmpty()
            contentDescription = text
            setOnClickListener(if (calculation == null) null else View.OnClickListener {
                vibrate()
                calculator.choose(calculation, ::commitText)
            })
        }
        candidateRow?.visibility = if (showCandidates) View.VISIBLE else View.GONE
        val row = candidateRow ?: return
        val composition = if (hanja.active) "${hanja.outputLabel}：${hanja.sourceText}" else if (showCandidates && !handwritingCandidates) "${if (!chinese) "英文" else if (emojiSearching) "搜索编码" else if (zhuyin) "注音" else if (pinyin) "拼音" else "编码"}：$currentCode" else ""
        val noMatch = when {
            handwritingCandidates -> when {
                handwriting.failed -> "离线手写数据加载失败"
                handwriting.isPending -> "正在识别笔迹"
                else -> "请继续书写或撤一笔"
            }
            hanja.active -> "正在查询${hanja.outputLabel}，再按 한/漢 取消"
            zhuyin -> "无匹配，退格修正 / 回车清空"
            pinyin -> "无匹配，退格修正 / 回车上屏拼音"
            chinese -> wubiEnterAction.noMatchHint
            else -> "无匹配，回车提交字母"
        }
        row.submit(displayedCandidates, expanded, noMatch, composition,
            readings = handwritingCandidates || zhuyin || (wubiKeyboard && showingReadings), fitReadings = handwritingCandidates || zhuyin,
            lookup = if (showCandidates && canLookUp) lookupAction else null)
        updatePronunciationKey()
    }

    private fun calculatorAllowed(): Boolean = ready && !destroyed && !emojiSearching && !hanja.active && currentCode.isEmpty() &&
        !(showingHandwriting && handwriting.hasInk) &&
        (panel == "keyboard" || panel == "numbers" || panel == "symbols")

    private fun updatePronunciationKey() {
        pronunciationKey?.let { key ->
            val active = temporaryPinyin || showingReadings
            val style = if (temporaryPinyin) 2 else if (active) 1 else 0
            if (pronunciationStyle == style) return
            pronunciationStyle = style
            key.stateDescription = when {
                temporaryPinyin -> "临时拼音已开启，长按退出；点按输入 z"
                showingReadings -> "读音已显示，再按恢复五笔提示；长按进入临时拼音"
                else -> "空闲输入 z，有候选时查读音；长按进入临时拼音"
            }
            key.isSelected = active
            // A dark logo on a light selection remains distinct in both themes.
            val background = if (temporaryPinyin) ui.round(0xFF91DAC2.toInt(), 9) else ui.buttonBackground(active)
            key.background = ui.letterBackground(background)
            key.foreground?.setTint(if (temporaryPinyin) 0xFF10372B.toInt() else if (active) ui.palette.accentInk else ui.palette.ink)
        }
    }

    private fun setCandidatesExpanded(value: Boolean) {
        if (destroyed || expanded == value) return
        expanded = value
        renderCandidates(); renderBody()
    }

    private fun select(candidate: Candidate) {
        vibrate()
        if (showingHandwriting) { handwriting.select(candidate, ::commitText); return }
        if (hanja.active) { hanja.select(candidate); return }
        enqueue({ e ->
            val index = e.candidates.indexOfFirst { it.text == candidate.text && it.code == candidate.code }
            if (index < 0) EngineResult(hint = "候选已更新，请重新选择") else e.select(index)
        }) // renderCandidates retires expanded lists. Keep ordinary keys attached through UP.
    }

    private fun renderBody() {
        rootCard?.dismiss()
        cancelRepeat()
        rememberEmojiCategoryPosition()
        val container = body ?: return
        handwritingBoard = null
        container.removeAllViews()
        if (expanded && displayedCandidates.isNotEmpty()) { renderExpanded(container); return }
        when (panel) {
            "clipboard" -> renderClipboard(container)
            "emoji" -> renderEmoji(container)
            "numbers" -> renderNumbers(container)
            "symbols" -> renderSymbols(container)
            else -> if (showingHandwriting) renderHandwriting(container) else renderKeyboard(container)
        }
    }

    private fun showLanguages() {
        val anchor = globe ?: return
        rootCard?.dismiss()
        val popup = languagePopup ?: LanguagePopup(ui).also { languagePopup = it }
        if (popup.isShowing) popup.dismiss() else popup.show(anchor, language, ::chooseLanguage)
    }

    private fun chooseLanguage(next: InputLanguage) {
        if (next == language) return
        if (password && next == InputLanguage.ZHUYIN) { hint("密码框不显示注音键盘"); return }
        if (password && next == InputLanguage.HANDWRITING) { hint("密码框不显示手写板"); return }
        resolveThen {
            invalidateSession()
            languagePreferences.recordSelection(language, next)
            language = next; englishCase.reset()
            if (english) resetEnglishPosition()
            refreshEnglishCase()
            leaveClipboard(); panel = "keyboard"; render()
        }
    }

    private fun toggleTemporaryPinyin() {
        if (destroyed || !ready || !wubiKeyboard || targetBusy()) return
        vibrate()
        rootCard?.dismiss(); languagePopup?.dismiss()
        temporaryPinyin = !temporaryPinyin
        val token = session.get()
        currentCode = ""; candidateSnapshot = emptyList(); showingReadings = false; expanded = false
        renderCandidates(); renderBody()
        temporaryPinyinToast?.cancel()
        temporaryPinyinToast = Toast.makeText(this, if (temporaryPinyin) "临时进入拼音输入" else "已退出临时拼音输入", Toast.LENGTH_SHORT).also { it.show() }
        // Keep the session: earlier tasks may already contain body commits. The
        // FIFO barrier clears only preedit, before subsequent keys use the new engine.
        worker.execute {
            if (destroyed || token != session.get()) return@execute
            engine?.reset(); pinyinEngine?.reset(); zhuyinEngine?.reset()
            main.post {
                if (!destroyed && token == session.get()) {
                    currentCode = ""; candidateSnapshot = emptyList(); showingReadings = false; expanded = false
                    renderCandidates(); renderBody()
                }
            }
        }
    }
    private fun shift() {
        vibrate()
        languagePopup?.dismiss()
        if (korean) {
            koreanShift = !koreanShift; renderBody()
        } else if (chinese) {
            enqueue({ if (it is WubiEngine) it.enter(WubiEnterAction.COMMIT_CODE) else it.enter() }, after = {
                languagePreferences.recordSelection(language, InputLanguage.ENGLISH)
                temporaryPinyin = false
                language = InputLanguage.ENGLISH; englishCase.reset(locked = true)
                resetEnglishPosition()
                render()
            })
        } else {
            englishCase.toggle()
            render()
        }
    }
    private fun switchPanel(next: String) {
        resolveThen {
            handwriting.clear(notify = false)
            leaveClipboard()
            emojiSearching = false; emojiQuery = ""; emojiPage = 0; expanded = false
            panel = if (panel == next) "keyboard" else next
            emojiCategoryStrip = null; emojiCategoryScrollX = 0
            if (panel == "clipboard") {
                refreshClipboard()
            }
            render()
        }
    }
    private fun leaveClipboard() { releaseClip() }

    private fun renderHandwriting(container: LinearLayout) {
        handwritingBoard = addHandwritingKeyboard(
            ui, container, keyHeight, handwriting, { ready && showingHandwriting },
            { mode -> store.put("handwriting_output", mode.name); handwriting.setOutput(mode) },
            voiceSpace(ui.iconButton(R.drawable.ic_space, "空格", action = ::space)),
            deleteButton(icon = true), ui.iconButton(R.drawable.ic_enter, enterLabel(), true, action = ::enter)
        )
    }
    private fun releaseClip() {
        clipPreview?.text = ""; clipPreview = null
        clipboardSnapshot = null; clipboardRevealed = false; clipboardExpanded = false
    }

    private fun renderKeyboard(container: LinearLayout) {
        pronunciationKey = null
        pronunciationStyle = -1
        if (zhuyin) addZhuyinRows(ui, container, keyHeight, deleteButton(), ::letter, ::punct)
        else renderLetterRows(container)
        renderInputBottom(container)
    }

    private fun renderLetterRows(container: LinearLayout) {
        val rootHints = mapOf('q' to "金", 'w' to "人", 'e' to "月", 'r' to "白", 't' to "禾", 'y' to "言", 'u' to "立", 'i' to "水", 'o' to "火", 'p' to "之", 'a' to "工", 's' to "木", 'd' to "大", 'f' to "土", 'g' to "王", 'h' to "目", 'j' to "日", 'k' to "口", 'l' to "田", 'x' to "纟", 'c' to "又", 'v' to "女", 'b' to "子", 'n' to "已", 'm' to "山")
        val showRoots = wubiKeyboard && showRootHints && !password
        if (showNumberRow) {
            val numberRow = ui.row().apply { contentDescription = "数字行" }
            "1234567890".forEach { digit ->
                ui.addWeighted(numberRow, ui.cornerHintButton(digit.toString(), KeyboardShortcuts.number(digit, chinese)!!, insert = ::punct).apply { textSize = 18f }, height = keyHeight)
            }
            container.addView(numberRow)
        }
        listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { index, chars ->
            val row = ui.row()
            if (index == 1) row.setPadding(dp(14), 0, dp(14), 0)
            if (index == 2) ui.addWeighted(row, ui.iconButton(
                when {
                    english && englishCase.shift == EnglishCapitalization.Shift.AUTO -> R.drawable.ic_shift_auto
                    (english && englishCase.shift == EnglishCapitalization.Shift.CAPS) || (korean && koreanShift) -> R.drawable.ic_caps
                    else -> R.drawable.ic_shift
                },
                if (korean) "韩语上档" else "切换大小写", accent = korean && koreanShift, action = { shift() }
            ).apply {
                isSelected = korean && koreanShift
                if (english) stateDescription = when (englishCase.shift) {
                    EnglishCapitalization.Shift.AUTO -> "句首自动大写，点按取消本次大写"
                    EnglishCapitalization.Shift.CAPS -> "持续大写，点按切换小写"
                    EnglishCapitalization.Shift.LOWER -> "小写，点按开启持续大写"
                }
            }, 1.25f, keyHeight)
            chars.forEach { char ->
                val label = if (korean) KoreanEngine.keyLabel(if (koreanShift) char.uppercaseChar() else char).toString()
                    else if (chinese || (english && englishCase.uppercase)) char.uppercase() else char.toString()
                val key = if (wubiKeyboard && char == 'z') ui.iconButton(R.drawable.ic_pronunciation_lookup, "Z / 查读音", showingReadings) {
                    letter('z')
                }.also { pronunciationKey = it }
                else if ((english || language == InputLanguage.PINYIN) && char == 'l') ui.cornerHintButton(label, "'") { value ->
                    if (value == "'") punct(value) else letter(char)
                }
                else ui.button(label + if (showRoots && rootHints[char] != null) "\n${rootHints[char]}" else "") { letter(char) }
                key.textSize = if (showRoots) 14f else 20f
                key.tag = char.toString()
                if (!wubiKeyboard || char != 'z') key.contentDescription = if (korean) label else char.toString()
                if (wubiKeyboard && char == 'z') key.setOnLongClickListener { toggleTemporaryPinyin(); true }
                else if (pinyin && char == 'l') {
                    key.stateDescription = "长按输入'"
                    key.setOnLongClickListener { punct("'"); true }
                }
                else if (showRoots && char in 'a'..'y') key.setOnLongClickListener {
                    vibrate()
                    (rootCard ?: WubiRootCard(ui).also { rootCard = it }).show(key, char)
                    true
                }
                else if (!(english && char == 'l')) key.isLongClickable = false
                if (wubiKeyboard) ui.addWubiLetter(row, key, keyHeight)
                else ui.addWeighted(row, key, height = keyHeight)
            }
            if (index == 2) ui.addWeighted(row, deleteButton(), 1.25f, keyHeight)
            container.addView(row)
        }
    }

    private fun renderInputBottom(container: LinearLayout) {
        val bottom = ui.row()
        ui.addWeighted(bottom, ui.button("123") { switchPanel("numbers") }, 1.1f, keyHeight)
        koreanToggle = null
        val languageKey = if (korean) (if (showNumberRow) ui.cornerHintButton("한/漢", "\"") { text ->
            if (text == "\"") keyboardPunctuation(text) else hanja.toggle()
        } else ui.button("한/漢") { hanja.toggle() }).apply {
            koreanToggle = this
            isEnabled = ready && (!password || showNumberRow)
            contentDescription = "한/漢"
        } else if (chinese) ui.cornerHintButton(if (outputTraditional && !emojiSearching) "繁" else "简", KeyboardShortcuts.QUOTE_PAIR) { text ->
            if (text == KeyboardShortcuts.QUOTE_PAIR) keyboardPunctuation(text)
            else if (emojiSearching) hint("表情搜索使用简体关键词")
            else if (!targetBusy()) {
                if (zhuyin) {
                    zhuyinTraditional = !zhuyinTraditional
                    store.put("zhuyin_traditional", zhuyinTraditional.toString())
                } else traditional = !traditional
                enqueue({ EngineResult() })
                renderBody()
            }
        }.apply { contentDescription = if (outputTraditional && !emojiSearching) "繁体输出，点击切换简体" else "简体输出，点击切换繁体" }
        else ui.iconButton(
            if (spelling && !password) R.drawable.ic_spelling_on else R.drawable.ic_spelling_off,
            if (spelling && !password) "自动拼写已开启" else "自动拼写已关闭", spelling && !password,
            alternate = if (showNumberRow) "\"" else null, insert = ::keyboardPunctuation
        ) {
            if (password) hint("密码框不启用自动拼写")
            else resolveThen { spelling = !spelling; renderBody(); renderCandidates() }
        }.apply { isSelected = spelling && !password; isEnabled = !password || showNumberRow }
        ui.addWeighted(bottom, languageKey, 1.2f, keyHeight)
        ui.addWeighted(bottom, ui.punctuationButton(if (chinese) "，" else ",", KeyboardShortcuts.comma(chinese, showNumberRow && !zhuyin), ::keyboardPunctuation), .8f, keyHeight)
        val space = voiceSpace(spaceButton(showLanguage = true))
        ui.addWeighted(bottom, space, 3.3f, keyHeight)
        ui.addWeighted(bottom, ui.punctuationButton(if (chinese) "。" else ".", KeyboardShortcuts.period(chinese), ::keyboardPunctuation), .8f, keyHeight)
        ui.addWeighted(bottom, enterButton(), 1.4f, keyHeight)
        container.addView(bottom)
        updatePronunciationKey()
    }

    private fun enterButton(): Button = if (enterLabel() == "换行") {
        ui.iconButton(R.drawable.ic_enter, "换行", true) { enter() }
    } else ui.button(enterLabel(), true) { enter() }.apply { textSize = 14f }

    private fun enterLabel(): String {
        if (emojiSearching) return "搜索"
        val info = currentInputEditorInfo ?: return "换行"
        if (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "换行"
        return when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEND -> "发送"
            EditorInfo.IME_ACTION_SEARCH -> "搜索"
            EditorInfo.IME_ACTION_DONE -> "完成"
            EditorInfo.IME_ACTION_NEXT -> "下一项"
            EditorInfo.IME_ACTION_GO -> "前往"
            else -> "换行"
        }
    }

    // Return false from the observer so Button keeps its normal, accessible
    // performClick path. The observer only adds repeat-on-hold behaviour.
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun deleteButton(icon: Boolean = false): Button = (
        if (icon) ui.iconButton(R.drawable.ic_backspace, "退格", action = ::deleteKey) else ui.button("⌫", action = ::deleteKey)
    ).apply {
        contentDescription = "退格"
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelRepeat()
                    repeatAction = object : Runnable {
                        override fun run() {
                            if (repeatAction !== this) return
                            deleteKey()
                            // Deleting can rebuild the keyboard and cancel this very
                            // callback. Never resurrect it after cancellation.
                            if (repeatAction === this) main.postDelayed(this, 85)
                        }
                    }.also { main.postDelayed(it, 420) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> cancelRepeat()
            }
            false
        }
    }
    private fun cancelRepeat() { repeatAction?.let { main.removeCallbacks(it) }; repeatAction = null }

    private fun renderNumbers(container: LinearLayout) {
        listOf(listOf("1", "2", "3", "+"), listOf("4", "5", "6", "-"), listOf("7", "8", "9", "*"), listOf(".", "0", "@", "/")).forEach { values ->
            val row = ui.row(); values.forEach { value -> ui.addWeighted(row, ui.button(value) { punct(value) }, height = keyHeight) }; container.addView(row)
        }
        val row = ui.row()
        ui.addWeighted(row, ui.button("返回") { switchPanel("numbers") }, height = 44)
        ui.addWeighted(row, ui.button("_") { punct("_") }, height = 44)
        ui.addWeighted(row, deleteButton(), height = 44)
        ui.addWeighted(row, enterButton(), height = 44)
        container.addView(row)
    }
    private fun renderSymbols(container: LinearLayout) {
        val token = session.get()
        val connection = currentInputConnection
        fun current() = !destroyed && !privateField && isInputViewShown && panel == "symbols" &&
            token == session.get() && connection != null && currentInputConnection === connection
        val symbols = SymbolPanel(ui, keyHeight, ::insertSymbol,
            loadPhrases = if (privateField) null else { publish ->
                worker.execute {
                    val items = try { store.phrases() } catch (_: Exception) { null }
                    main.post { if (current()) publish(items) }
                }
            },
            insertPhrase = { item ->
                if (current()) {
                    val exists = try { store.hasPhrase(item) } catch (_: Exception) { false }
                    if (!exists) hint("短语已更新，请重新打开")
                    else if (!commitText(item.text)) hint("未能插入短语，请核对正文")
                    else if (current() && symbolAutoReturn) {
                        panel = "keyboard"
                        renderCandidates(); renderBody()
                    }
                }
            })
        container.addView(symbols, LinearLayout.LayoutParams(-1, dp((keyHeight + 4) * 4)))
        val row = ui.row()
        ui.addWeighted(row, ui.button("返回键盘") { switchPanel("symbols") }, height = 44)
        ui.addWeighted(row, deleteButton(), height = 44)
        ui.addWeighted(row, spaceButton(showLanguage = false), height = 44)
        ui.addWeighted(row, enterButton(), height = 44)
        container.addView(row)
    }
    private fun renderExpanded(container: LinearLayout) {
        container.addView(ExpandedCandidateList(ui, displayedCandidates, zhuyin || showingHandwriting || (chinese && showingReadings), if (canLookUp) lookupAction else null, ::select), LinearLayout.LayoutParams(-1, dp(keyHeight * 4)))
        container.addView(ui.button("返回键盘") { setCandidatesExpanded(false) }, LinearLayout.LayoutParams(-1, dp(44)))
    }

    private fun rememberEmojiCategoryPosition() {
        emojiCategoryStrip?.let { emojiCategoryScrollX = it.retainedScrollX }
        emojiCategoryStrip = null
    }

    private fun renderEmoji(container: LinearLayout) {
        val repo = emoji ?: return
        val header = ui.row()
        ui.addWeighted(header, ui.button("‹ 键盘") { switchPanel("emoji") }.apply { textSize = 12f }, 1f, 40)
        if (chinese) ui.addWeighted(header, ui.button(if (emojiSearching) "关键词：${emojiQuery.ifEmpty { "输入中文" }}" else if (zhuyin) "注音搜索 emoji" else if (pinyin) "拼音搜索 emoji" else "五笔搜索 emoji") {
            resolveThen { emojiSearching = !emojiSearching; renderBody(); renderCandidates() }
        }.apply { textSize = 13f }, 3f, 40)
        if (emojiQuery.isNotEmpty()) ui.addWeighted(header, ui.button("清空") { resolveThen { emojiQuery = ""; emojiPage = 0; renderBody() } }.apply { textSize = 12f }, 1f, 40)
        container.addView(header)
        if (!emojiSearching) {
            val categoryScroll = EmojiCategoryStrip(this, emojiCategoryScrollX) { source, x ->
                if (emojiCategoryStrip === source) emojiCategoryScrollX = x
            }
            emojiCategoryStrip = categoryScroll
            val tabs = ui.row()
            repo.categories.forEach { (label, value) ->
                tabs.addView(ui.button(label, emojiCategory == value) { emojiCategory = value; emojiPage = 0; emojiQuery = ""; renderBody() }.apply { textSize = 12f }, LinearLayout.LayoutParams(dp(52), dp(36)))
            }
            categoryScroll.addView(tabs); container.addView(categoryScroll)
        }
        val paint = android.text.TextPaint().apply { textSize = 30f }
        val commonPage = !emojiSearching && emojiCategory == "popular" && emojiQuery.isBlank()
        val filtered = if (emojiSearching && emojiQuery.isBlank()) emptyList() else repo.filter(emojiCategory, emojiQuery, store.emojiUsage()) {
            glyphCache.getOrPut(it.text) { paint.hasGlyph(it.text) }
        }
        val pageSize = if (emojiSearching) 12 else 30
        val pages = if (commonPage) 1 else maxOf(1, (filtered.size + pageSize - 1) / pageSize)
        emojiPage = emojiPage.coerceIn(0, pages - 1)
        val grid = GridLayout(this).apply { columnCount = 6 }
        filtered.drop(emojiPage * pageSize).take(pageSize).forEach { item ->
            val key = ui.button(item.text) { insertEmoji(item) }.apply { textSize = 27f; contentDescription = item.name }
            key.isLongClickable = false
            grid.addView(key, GridLayout.LayoutParams().apply {
                width = 0; height = dp(if (emojiSearching) 42 else 44)
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f); setMargins(dp(2), dp(2), dp(2), dp(2))
            })
        }
        if (filtered.isEmpty()) container.addView(ui.text(if (emojiSearching && emojiQuery.isBlank()) "输入关键词查找表情" else "没有匹配或设备暂不支持这些表情", 13f, ui.palette.muted))
        container.addView(grid)
        if (!commonPage && pages > 1) {
            val navigation = ui.row()
            ui.addWeighted(navigation, ui.button("‹") { emojiPage = maxOf(0, emojiPage - 1); renderBody() }, height = 32)
            ui.addWeighted(navigation, ui.text("${emojiPage + 1} / $pages", 12f).apply { gravity = Gravity.CENTER }, 2f, 32)
            ui.addWeighted(navigation, ui.button("›") { emojiPage = minOf(pages - 1, emojiPage + 1); renderBody() }, height = 32)
            container.addView(navigation)
        }
        if (emojiSearching) renderKeyboard(container)
        else {
            val row = ui.row()
            ui.addWeighted(row, ui.text(if (commonPage) "常用按本地使用次数排序" else "点击输入表情", 12f, ui.palette.muted), 3f, 40)
            ui.addWeighted(row, deleteButton(), height = 40)
            container.addView(row)
        }
    }

    private fun insertEmoji(item: Emoji) {
        if (targetBusy()) return
        // Search preedit belongs to the private panel; only the explicitly chosen
        // emoji is inserted into the host editor.
        val token = session.get()
        worker.execute {
            engine?.reset(); pinyinEngine?.reset(); zhuyinEngine?.reset()
            main.post {
                if (token != session.get() || destroyed) return@post
                if (commitText(item.text) && !privateField) store.recordEmojiUsage(item.text)
                // Keep this grid instance/order stable until the user navigates.
                currentCode = ""; candidateSnapshot = emptyList(); renderCandidates()
            }
        }
    }

    private fun spaceButton(showLanguage: Boolean) = ui.button(if (showLanguage) "␣ ${language.label}" else "␣") { space() }.apply {
        contentDescription = "空格"; stateDescription = if (showLanguage) language.label else null
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK && voice.active) {
            dismissVoice()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && languagePopup?.isShowing == true) {
            languagePopup?.dismiss(); return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun captureClipboard(): ClipboardSnapshot? {
        if (getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) return null
        val latest = clipboard.read()
        if (!privateField && latest.kind == ClipboardSnapshot.Kind.TEXT) {
            latest.text?.let { store.recordClipboard(it, latest.sensitive, latest.copiedAt) }
        }
        return latest
    }
    private fun refreshClipboard(latest: ClipboardSnapshot? = clipboard.readCurrent()) {
        if (latest != clipboardSnapshot) { clipboardRevealed = false; clipboardExpanded = false }
        clipboardSnapshot = latest
    }
    private fun pasteClipboardHistory(id: Long) = resolveThen {
        val entry = store.clipboardHistory().firstOrNull { it.id == id }
        if (entry == null) {
            renderBody()
            hint("这条剪贴板历史已失效")
        } else commitText(entry.text)
    }
    private fun renderClipboard(container: LinearLayout) {
        val snapshot = clipboardSnapshot ?: clipboard.readCurrent().also { clipboardSnapshot = it }
        val row = ui.row()
        ui.addWeighted(row, ui.button("‹ 返回键盘") { switchPanel("clipboard") }.apply { textSize = 13f }, 2f, 42)
        ui.addWeighted(row, ui.button("一键清空", true) {
            val success = clipboard.clear()
            store.clearClipboardHistory()
            releaseClip(); refreshClipboard(); renderBody()
            hint(if (success) "当前剪贴板与历史已清空" else "历史已清空；系统当前剪贴板清空失败")
        }.apply { textSize = 13f }, 2f, 42)
        container.addView(row)
        val hidden = (snapshot.sensitive || privateField) && !clipboardRevealed
        val preview = when (snapshot.kind) {
            ClipboardSnapshot.Kind.TEXT -> if (hidden) "••••••\n敏感内容已遮挡" else if (clipboardExpanded) snapshot.text.orEmpty().take(100000) else snapshot.text.orEmpty().take(1500)
            ClipboardSnapshot.Kind.EMPTY -> "剪贴板为空"
            ClipboardSnapshot.Kind.NON_TEXT -> "当前为图片或文件，首版支持查看与粘贴文本；仍可一键清空。"
            ClipboardSnapshot.Kind.UNAVAILABLE -> "当前无法访问剪贴板，请确认已选中放松输入法。"
        }
        val scroll = ScrollView(this).apply { background = ui.round(ui.palette.surface, border = true) }
        val contents = ui.column()
        contents.addView(ui.text("当前内容", 12f, ui.palette.muted))
        clipPreview?.text = ""
        clipPreview = ui.text(preview, 15f).apply { setPadding(dp(12), dp(12), dp(12), dp(12)); isSaveEnabled = false }
        contents.addView(clipPreview)
        if (hidden) contents.addView(ui.button("显示内容") { clipboardRevealed = true; renderBody() }, LinearLayout.LayoutParams(-1, dp(36)))
        else if (snapshot.kind == ClipboardSnapshot.Kind.TEXT && snapshot.text.orEmpty().length > 1500) {
            contents.addView(ui.button(if (clipboardExpanded) "收起长文本" else "展开长文本（最多显示 10 万字符，粘贴使用全文）") { clipboardExpanded = !clipboardExpanded; renderBody() }.apply { textSize = 12f }, LinearLayout.LayoutParams(-1, dp(36)))
        }
        val paste = ui.button("粘贴到输入框", true) {
            resolveThen {
                val latest = clipboard.readCurrent()
                if (latest != snapshot || latest != clipboardSnapshot) {
                    refreshClipboard(latest)
                    renderBody()
                    hint("剪贴板已更新，请重新选择粘贴")
                } else latest.text?.let(::commitText)
            }
        }.apply { isEnabled = snapshot.kind == ClipboardSnapshot.Kind.TEXT }
        contents.addView(paste, LinearLayout.LayoutParams(-1, dp(44)))
        val history = store.clipboardHistory()
        contents.addView(ui.text("剪贴板历史 ${history.size} / 10 项", 12f, ui.palette.muted))
        val historyHidden = privateField && !clipboardRevealed
        if (historyHidden && history.isNotEmpty()) {
            contents.addView(ui.text("历史内容已遮挡", 14f))
            if (!hidden) contents.addView(ui.button("显示历史") { clipboardRevealed = true; renderBody() }, LinearLayout.LayoutParams(-1, dp(36)))
        } else {
            val older = history.filterNot { snapshot.kind == ClipboardSnapshot.Kind.TEXT && it.text == snapshot.text }
            older.forEachIndexed { index, entry ->
                val item = ui.row().apply { background = ui.round(ui.palette.key, border = true) }
                val text = ui.text(entry.text.take(1000), 14f).apply {
                    maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END
                    isSaveEnabled = false
                    setOnClickListener { pasteClipboardHistory(entry.id) }
                    contentDescription = "粘贴历史第${index + 1}项"
                }
                item.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
                item.addView(ui.button("粘贴") { pasteClipboardHistory(entry.id) }.apply {
                    textSize = 12f; contentDescription = "粘贴历史第${index + 1}项"
                }, LinearLayout.LayoutParams(dp(48), dp(44)))
                item.addView(ui.button("删除") { store.deleteClipboardEntry(entry.id); renderBody() }.apply {
                    textSize = 12f; contentDescription = "删除历史第${index + 1}项"
                }, LinearLayout.LayoutParams(dp(48), dp(44)))
                contents.addView(item, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            }
            // The current value is shown only once, with its own history deletion.
            history.firstOrNull { it.text == snapshot.text }?.let { currentEntry ->
                contents.addView(ui.button("删除当前项") {
                    clipboard.clear(); store.deleteClipboardEntry(currentEntry.id)
                    releaseClip(); refreshClipboard(); renderBody()
                }.apply { textSize = 12f }, LinearLayout.LayoutParams(-1, dp(36)))
            }
            if (history.isEmpty()) contents.addView(ui.text("暂无历史，复制普通文本后会自动记录", 12f, ui.palette.muted))
        }
        scroll.addView(contents)
        container.addView(scroll, LinearLayout.LayoutParams(-1, dp(keyHeight * 4)).apply { setMargins(dp(3), dp(6), dp(3), dp(6)) })
        container.addView(ui.text("当前内容与历史均在 $CLIPBOARD_TTL_MINUTES 分钟后过期 · 敏感内容不入历史", 11f, ui.palette.muted))
    }

    private fun dismissVoice() {
        voice.cancel()
        render()
    }

    private fun voiceSpace(key: Button): Button = key.apply {
        if (password || emojiSearching || panel != "keyboard") {
            setOnLongClickListener { showCursorControls(); true }
        } else attachVoiceGesture(::showCursorControls) {
            if (!isAttachedToWindow || !isInputViewShown || password || emojiSearching) return@attachVoiceGesture
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                startActivity(Intent(this@FansonInputMethodService, MicrophoneActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } else resolveThen {
                if (isAttachedToWindow && isInputViewShown && panel == "keyboard" && !voice.active &&
                    !password && !emojiSearching) beginVoice()
            }
        }
    }

    private fun beginVoice() {
        val container = root ?: return
        val token = session.get()
        cancelRepeat()
        rootCard?.dismiss()
        languagePopup?.dismiss()
        val view = VoicePanel(ui, container, ::dismissVoice) { sentence ->
            val accepted = voice.active && token == session.get() && isInputViewShown &&
                !password && !emojiSearching && commitText(sentence)
            if (accepted) dismissVoice()
            accepted
        }
        voice.start(view)
    }

    private fun showCursorControls() {
        resolveThen {
            body?.removeAllViews()
            val row = ui.row()
            listOf("←" to KeyEvent.KEYCODE_DPAD_LEFT, "↑" to KeyEvent.KEYCODE_DPAD_UP, "↓" to KeyEvent.KEYCODE_DPAD_DOWN, "→" to KeyEvent.KEYCODE_DPAD_RIGHT).forEach { (label, key) ->
                ui.addWeighted(row, ui.button(label) {
                    currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
                    currentInputConnection?.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
                }, height = 52)
            }
            body?.addView(row)
            body?.addView(ui.button("返回键盘") { renderBody() }, LinearLayout.LayoutParams(-1, dp(44)))
        }
    }
    private fun vibrate() {
        val effect = hapticEffect ?: return
        if (SystemClock.uptimeMillis() - lastVibration < 30) return
        lastVibration = SystemClock.uptimeMillis()
        deviceVibrator?.vibrate(effect)
    }
    private fun hint(text: String) {
        if (candidateRow?.visibility == View.VISIBLE && candidateRow?.showHint(text) == true) return
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        destroyed = true
        voice.close()
        calculator.reset()
        invalidateSession()
        handwriting.close()
        clipboard.stop()
        // The platform's onDestroy invokes onFinishInput. Keep the worker open
        // until those callbacks have finished, and reject further UI work.
        super.onDestroy()
        worker.execute { repository?.close(); pinyinRepository?.close(); pronunciation?.close(); hanjaRepository?.close(); store.close() }
        worker.shutdown()
        main.removeCallbacksAndMessages(null)
    }
}
