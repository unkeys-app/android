package com.unkeys.ime

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.VibratorManager
import android.text.InputType
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.unkeys.R
import com.unkeys.UnkeysApp
import com.unkeys.data.ImeKeyType
import com.unkeys.data.ImeLayoutConfig
import com.unkeys.data.LocaleHelper
import com.unkeys.data.ModelCatalog
import com.unkeys.data.ModelFamily
import com.unkeys.data.ModelSpec
import com.unkeys.data.SpeechLanguages
import com.unkeys.data.TextPostProcessor
import com.unkeys.data.UnkeysSettings
import com.unkeys.stt.AudioRecorder
import com.unkeys.stt.SherpaOnnxEngine
import com.unkeys.stt.SttLoadConfig
import com.unkeys.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Pure, minimalist 100% offline voice input IME powered by sherpa-onnx.
 *
 * Theme/shape helpers live in [ImeTheme], pure editing & audio heuristics in [ImeTextEditing],
 * touch gestures in [ImeTouchGestures], and overlay panel builders in [ImePanels].
 */
class UnkeysImeService : InputMethodService() {
    private enum class ImeState { IDLE, RECORDING, TRANSCRIBING }
    private enum class VoicePanel { MAIN, MENU, CLIPBOARD, HISTORY }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var app: UnkeysApp
    private lateinit var recorder: AudioRecorder
    private lateinit var gestures: ImeTouchGestures
    private lateinit var palette: ImePalette
    private lateinit var locContext: Context

    private var rootView: View? = null
    private var bodyFrame: FrameLayout? = null
    private var floatingStatusBar: LinearLayout? = null
    private var menuButton: ImageButton? = null
    private var mainPanel: FrameLayout? = null
    private var menuPanel: LinearLayout? = null
    private var clipboardPanel: LinearLayout? = null
    private var historyPanel: LinearLayout? = null
    private var switchButton: ImageButton? = null
    private var spaceButton: ImageButton? = null
    private var backspaceButton: ImageButton? = null
    private var enterButton: ImageButton? = null
    private var micButton: ImageButton? = null
    private var cancelRecordButton: ImageButton? = null
    private var undoDictationButton: TextView? = null
    private var micRing: View? = null
    private var micProgress: ProgressBar? = null
    private var statusText: TextView? = null
    private var recoveryBanner: View? = null
    private var recoveryPreview: TextView? = null
    private var recoveryInsert: TextView? = null
    private var recoveryCopy: TextView? = null
    private var recoveryDismiss: ImageButton? = null
    private var activeDialog: AlertDialog? = null

    private var state: ImeState = ImeState.IDLE
    private var panelState: VoicePanel = VoicePanel.MAIN
    private var isPasswordField = false
    private var settings = UnkeysSettings()
    private var preloadJob: Job? = null
    private var unloadTimerJob: Job? = null
    private var statusResetJob: Job? = null
    private var autoSwitchBackJob: Job? = null
    private var lastUncommittedText: String? = null
    private var lastCommittedDictation: String? = null
    private var currentDurationSec = 0
    private var holdDownX = 0f
    private var holdDownY = 0f
    private var holdDragCancel = false
    private var holdSessionStarted = false
    private var lastGridSignature = ""
    private var lastGridW = 0
    private var lastGridH = 0

    override fun onCreate() {
        super.onCreate()
        app = application as UnkeysApp
        app.clipboardStore.onChanged = {
            mainHandler.post {
                if (panelState == VoicePanel.CLIPBOARD) {
                    rebuildClipboardPanel()
                }
            }
        }
        locContext = this
        palette = ImeTheme.resolveSystemPalette(this)
        gestures = ImeTouchGestures(
            mainHandler = mainHandler,
            inputConnectionProvider = { currentInputConnection },
            hapticTick = ::hapticTick,
            hapticCursorTick = ::hapticCursorTick,
            moveCursorBy = ::moveCursorBy,
            sendBackspace = ::sendBackspace,
            deleteWordBeforeCursor = ::deleteWordBeforeCursor,
        )
        recorder = AudioRecorder(
            context = this,
            onAmplitude = { amp ->
                mainHandler.post { updateMicRing(amp) }
            },
            onDurationTick = { sec ->
                mainHandler.post {
                    currentDurationSec = sec
                    if (state == ImeState.RECORDING && !holdDragCancel) {
                        statusText?.text = listeningStatusText(sec)
                    }
                }
            },
            onMaxDurationReached = {
                mainHandler.post {
                    if (state == ImeState.RECORDING) {
                        stopAndTranscribe()
                    }
                }
            },
        )

        serviceScope.launch {
            app.settingsStore.settingsFlow.collect { latest ->
                val layoutChanged = ImeLayoutConfig.encode(latest.imeLayout) != lastGridSignature
                settings = latest
                app.clipboardStore.enabled = latest.clipboardHistoryEnabled
                if (latest.clipboardHistoryEnabled) {
                    app.clipboardStore.startListening()
                } else {
                    app.clipboardStore.stopListening()
                }
                locContext = LocaleHelper.wrapContext(this@UnkeysImeService, latest.appLanguage)
                applyLocalizedStaticTexts()
                if (layoutChanged) {
                    applyPanelHeight()
                    rebuildMainGrid()
                }
                if (panelState == VoicePanel.MENU) rebuildMenuPanel()
                if (panelState == VoicePanel.CLIPBOARD) rebuildClipboardPanel()
                if (state == ImeState.IDLE) renderState()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        locContext = LocaleHelper.wrapContext(this, settings.appLanguage)
        palette = ImeTheme.resolveSystemPalette(this)
        applyPalette()
        applyLocalizedStaticTexts()
        renderState()
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    override fun onCreateInputView(): View {
        val view = layoutInflater.inflate(R.layout.ime_view, null)
        rootView = view
        bodyFrame = view.findViewById(R.id.voice_body_frame)
        floatingStatusBar = view.findViewById(R.id.floating_status_bar)
        mainPanel = view.findViewById(R.id.voice_main_panel)
        menuPanel = view.findViewById(R.id.voice_menu_panel)
        clipboardPanel = view.findViewById(R.id.voice_clipboard_panel)
        historyPanel = view.findViewById(R.id.voice_history_panel)
        cancelRecordButton = view.findViewById(R.id.btn_cancel_recording)
        undoDictationButton = view.findViewById(R.id.btn_undo_dictation)
        statusText = view.findViewById(R.id.tv_status)
        recoveryBanner = view.findViewById(R.id.recovery_banner)
        recoveryPreview = view.findViewById(R.id.tv_recovery_preview)
        recoveryInsert = view.findViewById(R.id.btn_recovery_insert)
        recoveryCopy = view.findViewById(R.id.btn_recovery_copy)
        recoveryDismiss = view.findViewById(R.id.btn_recovery_dismiss)

        panelState = VoicePanel.MAIN
        applyPanelHeight()
        cancelRecordButton?.setOnClickListener {
            hapticTick()
            if (state == ImeState.RECORDING) {
                cancelRecording()
                showTransientStatus(locContext.getString(R.string.ime_status_cancelled), 1200L)
            }
        }
        undoDictationButton?.setOnClickListener {
            hapticTick()
            undoLastDictation()
        }
        recoveryInsert?.setOnClickListener {
            hapticTick()
            val pending = lastUncommittedText ?: return@setOnClickListener
            val committed = commitSmartText(pending)
            if (committed != null) {
                lastUncommittedText = null
                lastCommittedDictation = committed
                updateRecoveryBanner()
            }
        }
        recoveryCopy?.setOnClickListener {
            hapticTick()
            val pending = lastUncommittedText ?: return@setOnClickListener
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("unKeys", pending))
            lastUncommittedText = null
            updateRecoveryBanner()
            showTransientStatus(locContext.getString(R.string.ime_status_copied))
        }
        recoveryDismiss?.setOnClickListener {
            hapticTick()
            lastUncommittedText = null
            updateRecoveryBanner()
        }

        mainPanel?.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val w = right - left
            val h = bottom - top
            if (w > 0 && h > 0 && (w != lastGridW || h != lastGridH)) {
                lastGridW = w
                lastGridH = h
                rebuildMainGrid()
            }
        }

        attachBottomInsets(view)
        palette = ImeTheme.resolveSystemPalette(this)
        applyPalette()
        rebuildMainGrid()
        applyLocalizedStaticTexts()
        updateRecoveryBanner()
        renderState()
        ViewCompat.requestApplyInsets(view)
        return view
    }

    private fun applyPanelHeight() {
        val frame = bodyFrame ?: return
        val targetH = (settings.imeLayout.heightDp * resources.displayMetrics.density).toInt()
        val lp = frame.layoutParams
        if (lp != null && lp.height != targetH) {
            lp.height = targetH
            frame.layoutParams = lp
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun rebuildMainGrid() {
        val container = mainPanel ?: return
        val w = if (container.width > 0) container.width else lastGridW
        val h = if (container.height > 0) container.height else lastGridH
        if (w <= 0 || h <= 0) {
            container.post { rebuildMainGrid() }
            return
        }

        val layoutData = settings.imeLayout
        lastGridSignature = ImeLayoutConfig.encode(layoutData)
        gestures.clearRepeatRunnables()
        container.removeAllViews()
        menuButton = null
        switchButton = null
        spaceButton = null
        backspaceButton = null
        enterButton = null
        micButton = null
        micRing = null
        micProgress = null

        val p = palette
        val d = resources.displayMetrics.density
        fun px(v: Float) = (v * d).toInt()
        val gap = px(6f)
        val cols = layoutData.cols
        val rows = layoutData.rows
        val cellW = (w - gap * (cols - 1)) / cols.toFloat()
        val cellH = (h - gap * (rows - 1)) / rows.toFloat()
        val keyRadius = 14f
        val fontMedium = ResourcesCompat.getFont(this, R.font.geist_medium)

        // Draw MIC first so its unclipped pulsing voice ring expands smoothly behind surrounding keys
        val orderedItems = layoutData.items.sortedBy { if (it.type == ImeKeyType.MIC) 0 else 1 }
        for (item in orderedItems) {
            val itemW = (item.colSpan * cellW + (item.colSpan - 1) * gap).toInt()
            val itemH = (item.rowSpan * cellH + (item.rowSpan - 1) * gap).toInt()
            val lp = FrameLayout.LayoutParams(itemW, itemH).apply {
                leftMargin = (item.col * (cellW + gap)).toInt()
                topMargin = (item.row * (cellH + gap)).toInt()
            }

            val view: View = when (item.type) {
                ImeKeyType.MIC -> buildMicCell(itemW, itemH, d)

                ImeKeyType.MENU -> makeIconKey(R.drawable.ic_ui_menu, R.string.cd_settings, keyRadius) {
                    hapticTick()
                    setPanel(if (panelState == VoicePanel.MAIN) VoicePanel.MENU else VoicePanel.MAIN)
                }.also { menuButton = it }

                ImeKeyType.MODEL -> makeIconKey(R.drawable.ic_ui_memory, R.string.ime_menu_model, keyRadius) {
                    hapticTick()
                    showModelPickerDialog()
                }

                ImeKeyType.LANGUAGE -> makeIconKey(R.drawable.ic_ui_language, R.string.cd_language, keyRadius) {
                    hapticTick()
                    showLanguagePickerDialog()
                }

                ImeKeyType.CLIPBOARD -> makeIconKey(R.drawable.ic_ui_clipboard, R.string.ime_menu_clipboard, keyRadius) {
                    hapticTick()
                    setPanel(VoicePanel.CLIPBOARD)
                }

                ImeKeyType.HISTORY -> makeIconKey(R.drawable.ic_ui_history, R.string.tab_history, keyRadius) {
                    hapticTick()
                    setPanel(VoicePanel.HISTORY)
                }

                ImeKeyType.SETTINGS -> makeIconKey(R.drawable.ic_settings, R.string.ime_menu_settings, keyRadius) {
                    hapticTick()
                    openSettingsActivity()
                }

                ImeKeyType.SWITCH -> makeIconKey(R.drawable.ic_keyboard, R.string.cd_prev_keyboard, keyRadius) {
                    hapticTick()
                    if (state == ImeState.RECORDING) cancelRecording()
                    switchBackToOtherKeyboard()
                }.also { switchButton = it }

                ImeKeyType.SPACE -> ImageButton(this).apply {
                    setImageResource(R.drawable.ic_space)
                    imageTintList = ColorStateList.valueOf(p.textPrimary)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(px(13f), px(12f), px(13f), px(12f))
                    background = ImeTheme.rippleRounded(this@UnkeysImeService, p.keyBg, p.ripple, keyRadius)
                    contentDescription = locContext.getString(R.string.cd_space)
                    gestures.attachSpaceTouchListener(this)
                }.also { spaceButton = it }

                ImeKeyType.BACKSPACE -> ImageButton(this).apply {
                    setImageResource(R.drawable.ic_backspace)
                    imageTintList = ColorStateList.valueOf(p.textPrimary)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(px(13f), px(12f), px(13f), px(12f))
                    background = ImeTheme.rippleRounded(this@UnkeysImeService, p.keyBg, p.ripple, keyRadius)
                    contentDescription = locContext.getString(R.string.cd_backspace)
                    gestures.attachBackspaceTouchListener(this)
                }.also { backspaceButton = it }

                ImeKeyType.ENTER -> makeIconKey(R.drawable.ic_enter, R.string.cd_enter, keyRadius) {
                    hapticTick()
                    sendEnter()
                }.also { enterButton = it }

                ImeKeyType.UNDO -> makeIconKey(R.drawable.ic_ui_undo, R.string.ime_action_undo, keyRadius) {
                    hapticTick()
                    undoLastDictation()
                }

                ImeKeyType.COMMA,
                ImeKeyType.PERIOD,
                ImeKeyType.QUESTION,
                ImeKeyType.EXCLAMATION,
                ImeKeyType.COLON,
                ImeKeyType.SEMICOLON,
                ImeKeyType.HYPHEN,
                ImeKeyType.QUOTE,
                -> {
                    val text = item.type.commitText.orEmpty()
                    TextView(this).apply {
                        this.text = text
                        typeface = fontMedium
                        textSize = when (item.type) {
                            ImeKeyType.COMMA,
                            ImeKeyType.PERIOD,
                            ImeKeyType.COLON,
                            ImeKeyType.SEMICOLON,
                            ImeKeyType.HYPHEN,
                            -> 28f
                            ImeKeyType.QUESTION,
                            ImeKeyType.EXCLAMATION,
                            -> 24f
                            ImeKeyType.QUOTE -> 23f
                            else -> 22f
                        }
                        setTextColor(p.textPrimary)
                        gravity = Gravity.CENTER
                        background = ImeTheme.rippleRounded(this@UnkeysImeService, p.keyBg, p.ripple, keyRadius)
                        gestures.attachRepeatTouchListener(this) {
                            currentInputConnection?.commitText(text, 1)
                        }
                    }
                }
            }
            container.addView(view, lp)
        }
        renderState()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildMicCell(itemW: Int, itemH: Int, d: Float): View {
        fun px(v: Float) = (v * d).toInt()
        val p = palette
        val frame = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }
        val maxDiameter = minOf(itemW, itemH)
        val micSize = (maxDiameter - px(12f)).coerceIn(px(36f), px(94f))
        val ringSize = micSize + px(8f)
        val progressSize = micSize + px(14f)

        val ring = View(this).apply {
            alpha = 0f
            background = ImeTheme.ovalShape(p.recordingSoft)
            layoutParams = FrameLayout.LayoutParams(ringSize, ringSize, Gravity.CENTER)
        }
        val progress = ProgressBar(this, null, android.R.attr.progressBarStyleLarge).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(p.accent)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(progressSize, progressSize, Gravity.CENTER)
        }
        val mic = ImageButton(this).apply {
            setImageResource(R.drawable.ic_mic)
            imageTintList = ColorStateList.valueOf(p.onAccent)
            scaleType = ImageView.ScaleType.FIT_CENTER
            val pad = (micSize * 0.27f).toInt()
            setPadding(pad, pad, pad, pad)
            background = ImeTheme.rippleOval(p.accent, ColorUtils.setAlphaComponent(p.onAccent, 48))
            contentDescription = locContext.getString(R.string.cd_dictate)
            layoutParams = FrameLayout.LayoutParams(micSize, micSize, Gravity.CENTER)
            setOnClickListener {
                if (!settings.holdToTalk) onMicClicked()
            }
            setOnTouchListener { v, event ->
                if (!settings.holdToTalk) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        holdDownX = event.rawX
                        holdDownY = event.rawY
                        holdDragCancel = false
                        holdSessionStarted = startRecordingIfReady()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (holdSessionStarted && state == ImeState.RECORDING) {
                            val dx = abs(event.rawX - holdDownX)
                            val dy = abs(event.rawY - holdDownY)
                            val threshold = 72f * d
                            val shouldCancel = dx > threshold || dy > threshold
                            if (shouldCancel != holdDragCancel) {
                                holdDragCancel = shouldCancel
                                statusText?.text = if (shouldCancel) {
                                    locContext.getString(R.string.ime_status_release_to_cancel)
                                } else {
                                    listeningStatusText(currentDurationSec)
                                }
                                if (shouldCancel) hapticTick()
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        v.isPressed = false
                        if (holdSessionStarted && state == ImeState.RECORDING) {
                            hapticTick()
                            if (holdDragCancel) {
                                cancelRecording()
                                showTransientStatus(locContext.getString(R.string.ime_status_cancelled), 1200L)
                            } else {
                                stopAndTranscribe()
                            }
                        }
                        holdSessionStarted = false
                        holdDragCancel = false
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        if (holdSessionStarted && state == ImeState.RECORDING) {
                            cancelRecording()
                        }
                        holdSessionStarted = false
                        holdDragCancel = false
                        true
                    }
                    else -> false
                }
            }
        }
        frame.addView(ring)
        frame.addView(progress)
        frame.addView(mic)
        micRing = ring
        micProgress = progress
        micButton = mic
        return frame
    }

    private fun makeIconKey(
        iconRes: Int,
        descRes: Int,
        radiusDp: Float,
        onClick: () -> Unit,
    ): ImageButton {
        val p = palette
        val d = resources.displayMetrics.density
        return ImageButton(this).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(p.textPrimary)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding((13 * d).toInt(), (12 * d).toInt(), (13 * d).toInt(), (12 * d).toInt())
            background = ImeTheme.rippleRounded(this@UnkeysImeService, p.keyBg, p.ripple, radiusDp)
            contentDescription = locContext.getString(descRes)
            setOnClickListener { onClick() }
        }
    }

    private fun attachBottomInsets(view: View) {
        val fallbackBottomPad = (40 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val navIgnore = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars()).bottom
            val mandatory = insets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures()).bottom
            val tappable = insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom
            val sysBottom = maxOf(nav, navIgnore, mandatory, tappable)
            val finalBottom = if (sysBottom > 0) sysBottom else fallbackBottomPad
            v.setPadding(v.paddingLeft, v.paddingTop, v.paddingRight, finalBottom)
            insets
        }
        view.post { applyFallbackBottomPadding(view, fallbackBottomPad) }
    }

    private fun applyFallbackBottomPadding(view: View, fallbackBottomPad: Int) {
        val rootInsets = ViewCompat.getRootWindowInsets(view)
            ?: window?.window?.decorView?.let { ViewCompat.getRootWindowInsets(it) }
        val sysBottom = if (rootInsets != null) {
            maxOf(
                rootInsets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom,
                rootInsets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.navigationBars()).bottom,
                rootInsets.getInsets(WindowInsetsCompat.Type.mandatorySystemGestures()).bottom,
                rootInsets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom,
            )
        } else {
            0
        }
        val finalBottom = if (sysBottom > 0) sysBottom else fallbackBottomPad
        if (view.paddingBottom != finalBottom) {
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, finalBottom)
        }
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        unloadTimerJob?.cancel()
        unloadTimerJob = null
        autoSwitchBackJob?.cancel()
        autoSwitchBackJob = null
        if (!restarting) {
            lastCommittedDictation = null
        }
        app.modelManager.refreshDownloaded()

        locContext = LocaleHelper.wrapContext(this, settings.appLanguage)
        palette = ImeTheme.resolveSystemPalette(this)
        applyPalette()
        applyLocalizedStaticTexts()

        isPasswordField = isPasswordInput(info)
        updateRecoveryBanner()
        setPanel(VoicePanel.MAIN, animate = false)
        renderState()

        rootView?.let {
            ViewCompat.requestApplyInsets(it)
            it.post {
                val fallbackBottomPad = (40 * resources.displayMetrics.density).toInt()
                applyFallbackBottomPadding(it, fallbackBottomPad)
            }
        }

        val activeModel = resolveActiveModel()
        if (!isPasswordField && hasMicPermission() && activeModel != null) {
            startPreload(activeModel)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        activeDialog?.dismiss()
        activeDialog = null
        gestures.clearRepeatRunnables()
        if (state == ImeState.RECORDING) {
            cancelRecording()
        }
        scheduleIdleUnload()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND && state == ImeState.IDLE) {
            serviceScope.launch { app.sttEngine.unload() }
        }
    }

    override fun onDestroy() {
        activeDialog?.dismiss()
        activeDialog = null
        app.clipboardStore.onChanged = null
        app.clipboardStore.stopListening()
        gestures.clearRepeatRunnables()
        mainHandler.removeCallbacksAndMessages(null)
        recorder.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun applyLocalizedStaticTexts() {
        recoveryInsert?.text = locContext.getString(R.string.ime_action_insert)
        recoveryCopy?.text = locContext.getString(R.string.ime_action_copy)
        undoDictationButton?.text = locContext.getString(R.string.ime_action_undo)
        menuButton?.contentDescription = locContext.getString(R.string.cd_settings)
        switchButton?.contentDescription = locContext.getString(R.string.cd_prev_keyboard)
        spaceButton?.contentDescription = locContext.getString(R.string.cd_space)
        backspaceButton?.contentDescription = locContext.getString(R.string.cd_backspace)
        enterButton?.contentDescription = locContext.getString(R.string.cd_enter)
        micButton?.contentDescription = locContext.getString(R.string.cd_dictate)
        cancelRecordButton?.contentDescription = locContext.getString(R.string.cd_cancel_recording)
        recoveryDismiss?.contentDescription = locContext.getString(R.string.cd_dismiss)
    }

    private fun applyPalette() {
        val p = palette
        rootView?.setBackgroundColor(p.bg)
        if (panelState == VoicePanel.MENU) rebuildMenuPanel()
        if (panelState == VoicePanel.CLIPBOARD) rebuildClipboardPanel()
        if (panelState == VoicePanel.HISTORY) rebuildHistoryPanel()
        if (mainPanel != null && (mainPanel?.width ?: 0) > 0) {
            rebuildMainGrid()
        }

        floatingStatusBar?.background = ImeTheme.roundedShape(this, p.keyBg, 18f)
        statusText?.setTextColor(p.textSecondary)
        undoDictationButton?.setTextColor(p.accent)
        cancelRecordButton?.background = null
        cancelRecordButton?.imageTintList = ColorStateList.valueOf(p.textSecondary)
        micProgress?.indeterminateTintList = ColorStateList.valueOf(p.accent)

        recoveryBanner?.background = ImeTheme.roundedShape(this, p.keyBg, 14f)
        recoveryPreview?.setTextColor(p.textPrimary)
        recoveryInsert?.setTextColor(p.accent)
        recoveryCopy?.setTextColor(p.textSecondary)
        recoveryDismiss?.imageTintList = ColorStateList.valueOf(p.textSecondary)
    }

    private fun panelView(panel: VoicePanel): View? = when (panel) {
        VoicePanel.MAIN -> mainPanel
        VoicePanel.MENU -> menuPanel
        VoicePanel.CLIPBOARD -> clipboardPanel
        VoicePanel.HISTORY -> historyPanel
    }

    private fun setPanel(panel: VoicePanel, animate: Boolean = true) {
        val prev = panelState
        panelState = panel
        when (panel) {
            VoicePanel.MENU -> rebuildMenuPanel()
            VoicePanel.CLIPBOARD -> rebuildClipboardPanel()
            VoicePanel.HISTORY -> rebuildHistoryPanel()
            VoicePanel.MAIN -> Unit
        }

        val allPanels = listOf(mainPanel, menuPanel, clipboardPanel, historyPanel)
        val incoming = panelView(panel)

        if (!animate || prev == panel) {
            allPanels.forEach { v ->
                v ?: return@forEach
                v.animate().cancel()
                if (v === incoming) {
                    v.alpha = 1f
                    v.scaleX = 1f
                    v.scaleY = 1f
                    v.visibility = View.VISIBLE
                } else {
                    v.visibility = View.GONE
                    v.alpha = 1f
                    v.scaleX = 1f
                    v.scaleY = 1f
                }
            }
            return
        }

        val interp = android.view.animation.PathInterpolator(0.4f, 0f, 0.2f, 1f)
        allPanels.forEach { v ->
            v ?: return@forEach
            v.animate().cancel()
            if (v === incoming) {
                v.visibility = View.VISIBLE
                v.alpha = 0f
                v.scaleX = 0.96f
                v.scaleY = 0.96f
                v.animate()
                    .alpha(1f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(190L)
                    .setInterpolator(interp)
                    .withEndAction(null)
                    .start()
            } else if (v.visibility == View.VISIBLE) {
                v.animate()
                    .alpha(0f)
                    .scaleX(0.97f)
                    .scaleY(0.97f)
                    .setDuration(130L)
                    .setInterpolator(interp)
                    .withEndAction {
                        if (panelView(panelState) !== v) {
                            v.visibility = View.GONE
                            v.alpha = 1f
                            v.scaleX = 1f
                            v.scaleY = 1f
                        }
                    }
                    .start()
            }
        }
    }

    private fun currentLanguageBadge(): String {
        val model = resolveActiveModel()
            ?: return locContext.getString(R.string.ime_language_unsupported_short)
        val autoLabel = locContext.getString(R.string.lang_auto)
        return when (model.family) {
            ModelFamily.WHISPER ->
                SpeechLanguages.labelFor(settings.whisperLanguage, SpeechLanguages.whisperLanguages, autoLabel)
            ModelFamily.SENSE_VOICE ->
                SpeechLanguages.labelFor(settings.senseVoiceLanguage, SpeechLanguages.senseVoiceLanguages, autoLabel)
            ModelFamily.CANARY -> SpeechLanguages.sanitizeForCanary(settings.canaryLanguage).uppercase()
            else -> locContext.getString(R.string.ime_language_unsupported_short)
        }
    }

    private fun rebuildMenuPanel() {
        val panel = menuPanel ?: return
        val activeModelLabel = resolveActiveModel()?.shortName ?: locContext.getString(R.string.ime_no_model_chip)
        ImePanels.buildMenuPanel(
            context = this,
            locContext = locContext,
            panel = panel,
            palette = palette,
            activeModelLabel = activeModelLabel,
            activeLanguageLabel = currentLanguageBadge(),
            hapticTick = ::hapticTick,
            onClose = { setPanel(VoicePanel.MAIN) },
            onPickModel = {
                setPanel(VoicePanel.MAIN)
                showModelPickerDialog()
            },
            onPickLanguage = {
                setPanel(VoicePanel.MAIN)
                showLanguagePickerDialog()
            },
            onOpenClipboard = { setPanel(VoicePanel.CLIPBOARD) },
            onOpenHistory = { setPanel(VoicePanel.HISTORY) },
            onOpenSettings = {
                setPanel(VoicePanel.MAIN)
                openSettingsActivity()
            },
        )
    }

    private fun rebuildHistoryPanel() {
        val panel = historyPanel ?: return
        ImePanels.buildHistoryPanel(
            context = this,
            locContext = locContext,
            panel = panel,
            palette = palette,
            entries = app.historyStore.entries.value,
            hapticTick = ::hapticTick,
            onClose = { setPanel(VoicePanel.MAIN) },
            onClear = {
                serviceScope.launch {
                    app.historyStore.clear()
                    if (panelState == VoicePanel.HISTORY) rebuildHistoryPanel()
                }
            },
            onInsert = { text ->
                currentInputConnection?.commitText(text, 1)
                setPanel(VoicePanel.MAIN)
            },
            onTogglePin = { id ->
                serviceScope.launch {
                    app.historyStore.togglePin(id)
                    if (panelState == VoicePanel.HISTORY) rebuildHistoryPanel()
                }
            },
            onDelete = { id ->
                serviceScope.launch {
                    app.historyStore.delete(id)
                    if (panelState == VoicePanel.HISTORY) rebuildHistoryPanel()
                }
            },
        )
    }

    private fun rebuildClipboardPanel() {
        val panel = clipboardPanel ?: return
        val clips = if (settings.clipboardHistoryEnabled) app.clipboardStore.getAll() else emptyList()
        ImePanels.buildClipboardPanel(
            context = this,
            locContext = locContext,
            panel = panel,
            palette = palette,
            enabled = settings.clipboardHistoryEnabled,
            clips = clips,
            hapticTick = ::hapticTick,
            onClose = { setPanel(VoicePanel.MAIN) },
            onClear = {
                app.clipboardStore.clearUnpinned()
                rebuildClipboardPanel()
            },
            onInsert = { text ->
                currentInputConnection?.commitText(text, 1)
                setPanel(VoicePanel.MAIN)
            },
            onTogglePin = { text ->
                app.clipboardStore.togglePin(text)
                rebuildClipboardPanel()
            },
            onDelete = { text ->
                app.clipboardStore.remove(text)
                rebuildClipboardPanel()
            },
        )
    }

    private fun showModelPickerDialog() {
        if (state == ImeState.RECORDING) cancelRecording()
        val token = rootView?.windowToken ?: return
        activeDialog?.dismiss()

        app.modelManager.refreshDownloaded()
        val downloaded = app.modelManager.downloadedIds.value
        val availableSpecs = ModelCatalog.models.filter { it.id in downloaded }
        val activeId = resolveActiveModel()?.id

        val builder = AlertDialog.Builder(themedDialogContext())
            .setTitle(locContext.getString(R.string.ime_dialog_select_model))
            .setNeutralButton(locContext.getString(R.string.ime_action_manage)) { _, _ -> openSettingsActivity() }
            .setNegativeButton(locContext.getString(R.string.action_close), null)

        if (availableSpecs.isEmpty()) {
            builder.setMessage(locContext.getString(R.string.ime_no_models_downloaded))
        } else {
            val labels = availableSpecs.map { "${it.displayName} (${it.languagesLabel})" }.toTypedArray()
            val checkedIndex = availableSpecs.indexOfFirst { it.id == activeId }
            builder.setSingleChoiceItems(labels, checkedIndex) { dialog, which ->
                hapticTick()
                val chosen = availableSpecs[which]
                serviceScope.launch {
                    app.settingsStore.setActiveModelId(chosen.id)
                    preloadJob?.cancel()
                    startPreload(chosen)
                    if (panelState == VoicePanel.MENU) rebuildMenuPanel()
                }
                dialog.dismiss()
            }
        }
        showAttachedDialog(builder.create(), token)
    }

    private fun showLanguagePickerDialog() {
        if (state == ImeState.RECORDING) cancelRecording()
        val model = resolveActiveModel()
        if (model == null || !supportsLanguageSelection(model)) {
            showLanguageModelRequiredDialog(model)
            return
        }
        val token = rootView?.windowToken ?: return
        val autoLabel = locContext.getString(R.string.lang_auto)
        activeDialog?.dismiss()

        when (model.family) {
            ModelFamily.WHISPER -> {
                val options = listOf(ImeDialogs.Option("", autoLabel)) +
                    SpeechLanguages.whisperLanguages.map { ImeDialogs.Option(it.code, it.label) }
                ImeDialogs.showRadioDialog(
                    context = this,
                    locContext = locContext,
                    palette = palette,
                    title = locContext.getString(R.string.ime_dialog_select_language),
                    subtitle = model.displayName,
                    options = options,
                    selectedKey = settings.whisperLanguage,
                    hapticTick = ::hapticTick,
                    onSelect = { code ->
                        serviceScope.launch {
                            app.settingsStore.setWhisperLanguage(code)
                            preloadJob?.cancel()
                            startPreload(model)
                        }
                    },
                    onAttach = { showAttachedDialog(it, token) },
                )
            }

            ModelFamily.SENSE_VOICE -> {
                val options = listOf(ImeDialogs.Option("", autoLabel)) +
                    SpeechLanguages.senseVoiceLanguages.map { ImeDialogs.Option(it.code, it.label) }
                ImeDialogs.showRadioDialog(
                    context = this,
                    locContext = locContext,
                    palette = palette,
                    title = locContext.getString(R.string.ime_dialog_select_language),
                    subtitle = model.displayName,
                    options = options,
                    selectedKey = settings.senseVoiceLanguage,
                    hapticTick = ::hapticTick,
                    onSelect = { code ->
                        serviceScope.launch {
                            app.settingsStore.setSenseVoiceLanguage(code)
                            preloadJob?.cancel()
                            startPreload(model)
                        }
                    },
                    onAttach = { showAttachedDialog(it, token) },
                )
            }

            ModelFamily.CANARY -> {
                val options = SpeechLanguages.canaryLanguages.map { ImeDialogs.Option(it.code, it.label) }
                val currentSrc = SpeechLanguages.sanitizeForCanary(settings.canaryLanguage)
                ImeDialogs.showRadioDialog(
                    context = this,
                    locContext = locContext,
                    palette = palette,
                    title = locContext.getString(R.string.ime_dialog_select_language),
                    subtitle = model.displayName,
                    options = options,
                    selectedKey = currentSrc,
                    hapticTick = ::hapticTick,
                    onSelect = { code ->
                        serviceScope.launch {
                            app.settingsStore.setCanaryLanguage(code)
                            preloadJob?.cancel()
                            startPreload(model)
                        }
                    },
                    onAttach = { showAttachedDialog(it, token) },
                )
            }

            else -> showLanguageModelRequiredDialog(model)
        }
    }

    private fun supportsLanguageSelection(spec: ModelSpec): Boolean =
        spec.supportsLanguageSelection ||
            spec.family == ModelFamily.WHISPER ||
            spec.family == ModelFamily.SENSE_VOICE ||
            spec.family == ModelFamily.CANARY

    private fun showLanguageModelRequiredDialog(currentModel: ModelSpec?) {
        val token = rootView?.windowToken ?: return
        activeDialog?.dismiss()
        app.modelManager.refreshDownloaded()
        val downloaded = app.modelManager.downloadedIds.value
        val compatible = ModelCatalog.models
            .filter(::supportsLanguageSelection)
            .sortedWith(compareByDescending<ModelSpec> { it.id in downloaded }.thenBy { it.downloadSizeMb })

        val subtitle = if (currentModel != null) {
            locContext.getString(R.string.ime_language_model_required_msg, currentModel.displayName)
        } else {
            locContext.getString(R.string.ime_language_no_model_msg)
        }

        ImeDialogs.showCompatibleModelsDialog(
            context = this,
            locContext = locContext,
            palette = palette,
            scope = serviceScope,
            title = locContext.getString(R.string.ime_dialog_select_language),
            subtitle = subtitle,
            models = compatible,
            downloadedIdsFlow = app.modelManager.downloadedIds,
            downloadStatesFlow = app.modelManager.downloadStates,
            hapticTick = ::hapticTick,
            onSelectDownloaded = { spec ->
                serviceScope.launch {
                    app.settingsStore.setActiveModelId(spec.id)
                    settings = settings.copy(activeModelId = spec.id)
                    preloadJob?.cancel()
                    startPreload(spec)
                    if (panelState == VoicePanel.MENU) rebuildMenuPanel()
                    showLanguagePickerDialog()
                }
            },
            onStartDownload = { spec ->
                app.modelManager.startDownload(spec) {
                    app.analytics.trackModelDownloaded(spec.id, success = true)
                }
            },
            onCancelDownload = { modelId ->
                app.modelManager.cancelDownload(modelId)
            },
            onManageModels = { openSettingsActivity() },
            onAttach = { showAttachedDialog(it, token) },
        )
    }

    private fun themedDialogContext(): Context {
        val dialogTheme = if (palette.isDark) {
            android.R.style.Theme_DeviceDefault_Dialog_Alert
        } else {
            android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
        }
        return ContextThemeWrapper(this, dialogTheme)
    }

    private fun showAttachedDialog(dialog: AlertDialog, token: android.os.IBinder) {
        activeDialog = dialog
        dialog.setOnDismissListener {
            if (activeDialog === dialog) activeDialog = null
        }
        dialog.window?.let { win ->
            val lp = win.attributes
            lp.token = token
            lp.type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
            lp.dimAmount = 0.55f
            win.attributes = lp
            win.addFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            win.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.show()
    }

    private fun listeningStatusText(sec: Int): String =
        locContext.getString(R.string.ime_status_listening, ImeTextEditing.formatDuration(sec))

    private fun startRecordingIfReady(): Boolean {
        if (state != ImeState.IDLE) return false
        if (isPasswordField) {
            showTransientStatus(locContext.getString(R.string.ime_status_password))
            return false
        }
        if (!hasMicPermission()) {
            openSettingsActivity()
            return false
        }
        val activeModel = resolveActiveModel()
        if (activeModel == null) {
            openSettingsActivity()
            return false
        }
        hapticTick()
        statusResetJob?.cancel()
        autoSwitchBackJob?.cancel()
        autoSwitchBackJob = null
        startPreload(activeModel)

        currentDurationSec = 0
        if (!recorder.start(
                preferredMic = settings.preferredMic,
                muteSystemSounds = settings.muteSystemSounds,
                enableMonitoring = settings.micMonitoring,
            )
        ) {
            showTransientStatus(locContext.getString(R.string.ime_status_mic_busy))
            return false
        }
        state = ImeState.RECORDING
        renderState()
        return true
    }

    private fun onMicClicked() {
        if (state == ImeState.TRANSCRIBING) return
        if (state == ImeState.RECORDING) {
            hapticTick()
            stopAndTranscribe()
            return
        }
        startRecordingIfReady()
    }

    private fun stopAndTranscribe() {
        state = ImeState.TRANSCRIBING
        renderState()

        serviceScope.launch {
            val samples = withContext(Dispatchers.IO) { recorder.stop() }
            if (samples.size < (16000 * 0.3).toInt()) {
                state = ImeState.IDLE
                showTransientStatus(locContext.getString(R.string.ime_status_too_short))
                return@launch
            }
            val energy = ImeTextEditing.measureAudioEnergy(samples)
            if (energy.isSilence) {
                state = ImeState.IDLE
                showTransientStatus(locContext.getString(R.string.ime_status_no_speech))
                return@launch
            }
            val activeModel = resolveActiveModel()
            if (activeModel == null) {
                state = ImeState.IDLE
                showTransientStatus(locContext.getString(R.string.ime_status_no_model))
                return@launch
            }
            try {
                val loadJob = preloadJob
                if (loadJob != null && loadJob.isActive) {
                    statusText?.text = locContext.getString(R.string.ime_status_loading)
                    loadJob.join()
                }
                val latestSettings = app.settingsStore.settingsFlow.first()
                if (app.sttEngine.loadedModelId != activeModel.id) {
                    statusText?.text = locContext.getString(R.string.ime_status_loading)
                    app.sttEngine.load(
                        SttLoadConfig(
                            spec = activeModel,
                            modelDir = app.modelManager.modelDir(activeModel),
                            numThreads = SherpaOnnxEngine.computeOptimalThreads(),
                            language = resolveModelLanguage(activeModel, latestSettings),
                        ),
                    )
                }

                val result = app.sttEngine.transcribe(samples, 16000)
                val totalInferenceMs = result.inferenceMs
                val rawText = result.text.trim()
                if (ImeTextEditing.isLikelySilenceHallucination(rawText, energy)) {
                    state = ImeState.IDLE
                    showTransientStatus(locContext.getString(R.string.ime_status_no_speech))
                    return@launch
                }

                val text = TextPostProcessor.apply(
                    input = rawText,
                    rules = latestSettings.rules,
                ).trim()
                if (text.isEmpty()) {
                    state = ImeState.IDLE
                    showTransientStatus(locContext.getString(R.string.ime_status_no_speech))
                    return@launch
                }

                if (latestSettings.historyEnabled) {
                    app.historyStore.add(
                        text = text,
                        modelName = activeModel.shortName,
                        inferenceMs = totalInferenceMs,
                    )
                }

                val wordCount = text.split(Regex("\\s+")).count { it.isNotBlank() }
                app.analytics.trackDictationCompleted(
                    modelId = activeModel.id,
                    audioSeconds = samples.size / 16000f,
                    inferenceMs = totalInferenceMs,
                    wordCount = wordCount,
                )

                val committed = commitSmartText(text)
                if (committed == null) {
                    lastUncommittedText = text
                    updateRecoveryBanner()
                    state = ImeState.IDLE
                    showTransientStatus(locContext.getString(R.string.ime_status_saved_above))
                } else {
                    lastCommittedDictation = committed
                    val secStr = locContext.getString(R.string.ime_seconds_short, totalInferenceMs / 1000.0)
                    state = ImeState.IDLE
                    if (latestSettings.autoSwitchBack) {
                        showTransientStatus(secStr, durationMs = 1200L)
                        autoSwitchBackJob?.cancel()
                        autoSwitchBackJob = serviceScope.launch {
                            delay(280L)
                            if (state == ImeState.IDLE) {
                                switchBackToOtherKeyboard()
                            }
                        }
                    } else {
                        showTransientStatus(secStr, durationMs = 5000L, showUndo = true)
                    }
                }
            } catch (e: Exception) {
                state = ImeState.IDLE
                showTransientStatus(
                    locContext.getString(R.string.ime_status_error, e.message ?: "unknown"),
                    durationMs = 3500L,
                )
            }
        }
    }

    private fun cancelRecording() {
        recorder.cancel()
        holdDragCancel = false
        state = ImeState.IDLE
        renderState()
    }

    private fun resolveModelLanguage(spec: ModelSpec, s: UnkeysSettings): String = when (spec.family) {
        ModelFamily.WHISPER -> s.whisperLanguage
        ModelFamily.SENSE_VOICE -> s.senseVoiceLanguage
        ModelFamily.CANARY -> s.canaryLanguage
        else -> ""
    }

    private fun startPreload(spec: ModelSpec) {
        if (preloadJob?.isActive == true) return
        preloadJob = serviceScope.launch {
            try {
                val latest = app.settingsStore.settingsFlow.first()
                app.sttEngine.load(
                    SttLoadConfig(
                        spec = spec,
                        modelDir = app.modelManager.modelDir(spec),
                        numThreads = SherpaOnnxEngine.computeOptimalThreads(),
                        language = resolveModelLanguage(spec, latest),
                    ),
                )
            } catch (_: Exception) {
            }
        }
    }

    private fun scheduleIdleUnload() {
        unloadTimerJob?.cancel()
        val minutes = settings.idleUnloadMinutes
        if (minutes <= 0) return
        unloadTimerJob = serviceScope.launch {
            delay(minutes * 60_000L)
            if (state == ImeState.IDLE) {
                app.sttEngine.unload()
            }
        }
    }

    private fun commitSmartText(raw: String): String? {
        val ic = currentInputConnection ?: return null
        val before = ic.getTextBeforeCursor(4, 0)?.toString().orEmpty()
        val toCommit = ImeTextEditing.formatForCommit(
            raw = raw,
            before = before,
            smartCase = settings.smartCase,
            autoSpace = settings.autoSpace,
        )
        return if (ic.commitText(toCommit, 1)) toCommit else null
    }

    private fun undoLastDictation() {
        val last = lastCommittedDictation ?: run {
            showTransientStatus(locContext.getString(R.string.ime_status_nothing_to_undo), 1200L)
            return
        }
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(last.length, 0)?.toString()
        if (before == last) {
            ic.deleteSurroundingText(last.length, 0)
            lastCommittedDictation = null
            showTransientStatus(locContext.getString(R.string.ime_status_undone), 1200L)
        } else {
            lastCommittedDictation = null
            showTransientStatus(locContext.getString(R.string.ime_status_nothing_to_undo), 1200L)
        }
    }

    private fun deleteWordBeforeCursor() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(80, 0)?.toString().orEmpty()
        if (before.isEmpty()) return
        val deleteCount = ImeTextEditing.computeWordDeleteOffsets(before).firstOrNull() ?: 1
        ic.deleteSurroundingText(deleteCount, 0)
    }

    private fun moveCursorBy(dir: Int) {
        val ic = currentInputConnection ?: return
        val keyCode = if (dir > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
        ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        hapticCursorTick()
    }

    private fun sendBackspace() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    private fun sendEnter() {
        val ic = currentInputConnection ?: return
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        val isMultiLine = currentInputEditorInfo?.inputType?.and(InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        if (!isMultiLine && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        }
    }

    private fun showFloatingPill(text: String, showCancel: Boolean, showUndo: Boolean = false) {
        val hasAction = showCancel || showUndo
        val d = resources.displayMetrics.density
        statusText?.text = text
        cancelRecordButton?.visibility = if (showCancel) View.VISIBLE else View.GONE
        undoDictationButton?.visibility = if (showUndo && !showCancel) View.VISIBLE else View.GONE
        floatingStatusBar?.let { pill ->
            pill.setPaddingRelative((16 * d).toInt(), 0, ((if (hasAction) 8 else 16) * d).toInt(), 0)
            pill.requestLayout()
            pill.animate().cancel()
            if (pill.visibility != View.VISIBLE) {
                pill.alpha = 0f
                pill.visibility = View.VISIBLE
            }
            pill.animate().alpha(1f).setDuration(140L).start()
        }
    }

    private fun hideFloatingPill() {
        floatingStatusBar?.let { pill ->
            pill.animate().cancel()
            if (pill.visibility == View.VISIBLE) {
                pill.animate().alpha(0f).setDuration(130L).withEndAction {
                    if (state == ImeState.IDLE) {
                        pill.visibility = View.GONE
                        cancelRecordButton?.visibility = View.GONE
                        undoDictationButton?.visibility = View.GONE
                    }
                }.start()
            }
        }
    }

    private fun renderState() {
        val p = palette
        val btn = micButton
        val progress = micProgress
        val ring = micRing

        when (state) {
            ImeState.IDLE -> {
                btn?.apply {
                    isEnabled = true
                    alpha = 1f
                    background = ImeTheme.rippleOval(p.accent, ColorUtils.setAlphaComponent(p.onAccent, 48))
                    setImageResource(R.drawable.ic_mic)
                    imageTintList = ColorStateList.valueOf(p.onAccent)
                }
                progress?.visibility = View.GONE
                ring?.animate()?.alpha(0f)?.scaleX(1f)?.scaleY(1f)?.setDuration(150)?.start()
                hideFloatingPill()
            }
            ImeState.RECORDING -> {
                btn?.apply {
                    isEnabled = true
                    alpha = 1f
                    background = ImeTheme.rippleOval(p.recording, ColorUtils.setAlphaComponent(Color.WHITE, 60))
                    setImageResource(R.drawable.ic_stop)
                    imageTintList = ColorStateList.valueOf(Color.WHITE)
                }
                progress?.visibility = View.GONE
                ring?.background = ImeTheme.ovalShape(p.recordingSoft)
                ring?.alpha = 0.85f
                showFloatingPill(listeningStatusText(currentDurationSec), showCancel = true)
            }
            ImeState.TRANSCRIBING -> {
                btn?.apply {
                    isEnabled = false
                    alpha = 0.7f
                    background = ImeTheme.rippleOval(p.accent, ColorUtils.setAlphaComponent(p.onAccent, 32))
                    setImageResource(R.drawable.ic_mic)
                    imageTintList = ColorStateList.valueOf(p.onAccent)
                }
                progress?.visibility = View.VISIBLE
                ring?.animate()?.alpha(0f)?.scaleX(1f)?.scaleY(1f)?.setDuration(120)?.start()
                showFloatingPill(locContext.getString(R.string.ime_status_transcribing), showCancel = false)
            }
        }
    }

    private fun updateMicRing(amplitude: Float) {
        if (state != ImeState.RECORDING) return
        val scale = 1.0f + (amplitude * 0.42f).coerceIn(0f, 0.42f)
        micRing?.animate()?.scaleX(scale)?.scaleY(scale)?.setDuration(55)?.start()
    }

    private fun showTransientStatus(text: String, durationMs: Long = 2200L, showUndo: Boolean = false) {
        statusResetJob?.cancel()
        renderState()
        showFloatingPill(text, showCancel = false, showUndo = showUndo)
        statusResetJob = serviceScope.launch {
            delay(durationMs)
            if (state == ImeState.IDLE) hideFloatingPill()
        }
    }

    private fun updateRecoveryBanner() {
        val pending = lastUncommittedText
        if (pending.isNullOrBlank()) {
            recoveryBanner?.visibility = View.GONE
        } else {
            recoveryBanner?.visibility = View.VISIBLE
            recoveryPreview?.text = pending
        }
    }

    private fun resolveActiveModel(): ModelSpec? {
        val downloaded = app.modelManager.downloadedIds.value
        val selected = settings.activeModelId
        if (selected.isNotEmpty() && selected in downloaded) {
            ModelCatalog.findById(selected)?.let { return it }
        }
        return ModelCatalog.models.firstOrNull { it.id in downloaded }
    }

    private fun switchBackToOtherKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (!switchToPreviousInputMethod()) imm.showInputMethodPicker()
        } else {
            @Suppress("DEPRECATION")
            val token = window?.window?.attributes?.token
            @Suppress("DEPRECATION")
            if (token != null && !imm.switchToLastInputMethod(token)) imm.showInputMethodPicker()
        }
    }

    private fun openSettingsActivity(openModelId: String? = null) {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (!openModelId.isNullOrBlank()) {
                putExtra(MainActivity.EXTRA_OPEN_MODEL_ID, openModelId)
            }
        }
        startActivity(intent)
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun isPasswordInput(info: EditorInfo?): Boolean {
        if (info == null) return false
        val inputClass = info.inputType and InputType.TYPE_MASK_CLASS
        val variation = info.inputType and InputType.TYPE_MASK_VARIATION
        if (inputClass == InputType.TYPE_CLASS_TEXT) {
            return variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
        }
        if (inputClass == InputType.TYPE_CLASS_NUMBER) {
            return variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        return false
    }

    private fun hapticCursorTick() {
        if (!settings.hapticsEnabled) return
        rootView?.performHapticFeedback(HapticFeedbackConstants.TEXT_HANDLE_MOVE)
    }

    private fun hapticTick() {
        if (!settings.hapticsEnabled) return
        val v = rootView
        if (v != null && v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
        }
    }
}
