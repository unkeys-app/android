package com.unkeys.ime

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.unkeys.R
import com.unkeys.data.ImeKeyType
import com.unkeys.data.ImeLayoutData
import kotlin.math.abs

/**
 * Renders the customizable IME button grid (including the MIC button, pulsing voice ring,
 * progress spinner, and hold-to-talk drag-to-cancel gesture) and returns bound view refs.
 */
internal object ImeGridRenderer {
    data class GridRefs(
        val menuButton: ImageButton? = null,
        val switchButton: ImageButton? = null,
        val spaceButton: ImageButton? = null,
        val backspaceButton: ImageButton? = null,
        val enterButton: ImageButton? = null,
        val micButton: ImageButton? = null,
        val micRing: View? = null,
        val micProgress: ProgressBar? = null,
    )

    interface Callbacks {
        fun onMenuClick()
        fun onModelClick()
        fun onLanguageClick()
        fun onClipboardClick()
        fun onHistoryClick()
        fun onSettingsClick()
        fun onSwitchClick()
        fun onEnterClick()
        fun onUndoClick()
        fun onCommitText(text: String)
        fun onMicTap()
        fun onHoldStart(): Boolean
        fun onHoldCancelStateChanged(shouldCancel: Boolean)
        fun onHoldRelease(shouldCancel: Boolean)
        fun onHoldAbort()
        fun isRecording(): Boolean
        fun hapticTick()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun render(
        context: Context,
        locContext: Context,
        container: FrameLayout,
        widthPx: Int,
        heightPx: Int,
        layoutData: ImeLayoutData,
        palette: ImePalette,
        holdToTalk: Boolean,
        gestures: ImeTouchGestures,
        callbacks: Callbacks,
    ): GridRefs {
        gestures.clearRepeatRunnables()
        container.removeAllViews()

        val d = context.resources.displayMetrics.density
        fun px(v: Float) = (v * d).toInt()
        val gap = px(6f)
        val cols = layoutData.cols
        val rows = layoutData.rows
        val cellW = (widthPx - gap * (cols - 1)) / cols.toFloat()
        val cellH = (heightPx - gap * (rows - 1)) / rows.toFloat()
        val keyRadius = 14f
        val fontMedium = ResourcesCompat.getFont(context, R.font.geist_medium)

        var menuButton: ImageButton? = null
        var switchButton: ImageButton? = null
        var spaceButton: ImageButton? = null
        var backspaceButton: ImageButton? = null
        var enterButton: ImageButton? = null
        var micButton: ImageButton? = null
        var micRing: View? = null
        var micProgress: ProgressBar? = null

        fun makeIconKey(iconRes: Int, descRes: Int, onClick: () -> Unit): ImageButton =
            ImageButton(context).apply {
                setImageResource(iconRes)
                imageTintList = ColorStateList.valueOf(palette.textPrimary)
                scaleType = ImageView.ScaleType.FIT_CENTER
                setPadding(px(13f), px(12f), px(13f), px(12f))
                background = ImeTheme.rippleRounded(context, palette.keyBg, palette.ripple, keyRadius)
                contentDescription = locContext.getString(descRes)
                setOnClickListener {
                    callbacks.hapticTick()
                    onClick()
                }
            }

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
                ImeKeyType.MIC -> {
                    val (frame, mic, ring, progress) = buildMicCell(
                        context = context,
                        locContext = locContext,
                        itemW = itemW,
                        itemH = itemH,
                        d = d,
                        palette = palette,
                        holdToTalk = holdToTalk,
                        callbacks = callbacks,
                    )
                    micButton = mic
                    micRing = ring
                    micProgress = progress
                    frame
                }

                ImeKeyType.MENU -> makeIconKey(R.drawable.ic_ui_menu, R.string.cd_settings, callbacks::onMenuClick)
                    .also { menuButton = it }

                ImeKeyType.MODEL -> makeIconKey(R.drawable.ic_ui_memory, R.string.ime_menu_model, callbacks::onModelClick)

                ImeKeyType.LANGUAGE -> makeIconKey(R.drawable.ic_ui_language, R.string.cd_language, callbacks::onLanguageClick)

                ImeKeyType.CLIPBOARD -> makeIconKey(R.drawable.ic_ui_clipboard, R.string.ime_menu_clipboard, callbacks::onClipboardClick)

                ImeKeyType.HISTORY -> makeIconKey(R.drawable.ic_ui_history, R.string.tab_history, callbacks::onHistoryClick)

                ImeKeyType.SETTINGS -> makeIconKey(R.drawable.ic_settings, R.string.ime_menu_settings, callbacks::onSettingsClick)

                ImeKeyType.SWITCH -> makeIconKey(R.drawable.ic_keyboard, R.string.cd_prev_keyboard, callbacks::onSwitchClick)
                    .also { switchButton = it }

                ImeKeyType.SPACE -> ImageButton(context).apply {
                    setImageResource(R.drawable.ic_space)
                    imageTintList = ColorStateList.valueOf(palette.textPrimary)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(px(13f), px(12f), px(13f), px(12f))
                    background = ImeTheme.rippleRounded(context, palette.keyBg, palette.ripple, keyRadius)
                    contentDescription = locContext.getString(R.string.cd_space)
                    gestures.attachSpaceTouchListener(this)
                }.also { spaceButton = it }

                ImeKeyType.BACKSPACE -> ImageButton(context).apply {
                    setImageResource(R.drawable.ic_backspace)
                    imageTintList = ColorStateList.valueOf(palette.textPrimary)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(px(13f), px(12f), px(13f), px(12f))
                    background = ImeTheme.rippleRounded(context, palette.keyBg, palette.ripple, keyRadius)
                    contentDescription = locContext.getString(R.string.cd_backspace)
                    gestures.attachBackspaceTouchListener(this)
                }.also { backspaceButton = it }

                ImeKeyType.ENTER -> makeIconKey(R.drawable.ic_enter, R.string.cd_enter, callbacks::onEnterClick)
                    .also { enterButton = it }

                ImeKeyType.UNDO -> makeIconKey(R.drawable.ic_ui_undo, R.string.ime_action_undo, callbacks::onUndoClick)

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
                    TextView(context).apply {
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
                        setTextColor(palette.textPrimary)
                        gravity = Gravity.CENTER
                        background = ImeTheme.rippleRounded(context, palette.keyBg, palette.ripple, keyRadius)
                        gestures.attachRepeatTouchListener(this) {
                            callbacks.onCommitText(text)
                        }
                    }
                }
            }
            container.addView(view, lp)
        }

        return GridRefs(
            menuButton = menuButton,
            switchButton = switchButton,
            spaceButton = spaceButton,
            backspaceButton = backspaceButton,
            enterButton = enterButton,
            micButton = micButton,
            micRing = micRing,
            micProgress = micProgress,
        )
    }

    private data class MicParts(
        val container: FrameLayout,
        val button: ImageButton,
        val ring: View,
        val progress: ProgressBar,
    )

    @SuppressLint("ClickableViewAccessibility")
    private fun buildMicCell(
        context: Context,
        locContext: Context,
        itemW: Int,
        itemH: Int,
        d: Float,
        palette: ImePalette,
        holdToTalk: Boolean,
        callbacks: Callbacks,
    ): MicParts {
        fun px(v: Float) = (v * d).toInt()
        val frame = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
        }
        val maxDiameter = minOf(itemW, itemH)
        val micSize = (maxDiameter - px(12f)).coerceIn(px(36f), px(94f))
        val ringSize = micSize + px(8f)
        val progressSize = micSize + px(14f)

        val ring = View(context).apply {
            alpha = 0f
            background = ImeTheme.ovalShape(palette.recordingSoft)
            layoutParams = FrameLayout.LayoutParams(ringSize, ringSize, Gravity.CENTER)
        }
        val progress = ProgressBar(context, null, android.R.attr.progressBarStyleLarge).apply {
            isIndeterminate = true
            indeterminateTintList = ColorStateList.valueOf(palette.accent)
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(progressSize, progressSize, Gravity.CENTER)
        }

        var holdDownX = 0f
        var holdDownY = 0f
        var holdDragCancel = false
        var holdSessionStarted = false

        val mic = ImageButton(context).apply {
            setImageResource(R.drawable.ic_mic)
            imageTintList = ColorStateList.valueOf(palette.onAccent)
            scaleType = ImageView.ScaleType.FIT_CENTER
            val pad = (micSize * 0.27f).toInt()
            setPadding(pad, pad, pad, pad)
            background = ImeTheme.rippleOval(palette.accent, ColorUtils.setAlphaComponent(palette.onAccent, 48))
            contentDescription = locContext.getString(R.string.cd_dictate)
            layoutParams = FrameLayout.LayoutParams(micSize, micSize, Gravity.CENTER)
            setOnClickListener {
                if (!holdToTalk) callbacks.onMicTap()
            }
            setOnTouchListener { v, event ->
                if (!holdToTalk) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        holdDownX = event.rawX
                        holdDownY = event.rawY
                        holdDragCancel = false
                        holdSessionStarted = callbacks.onHoldStart()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (holdSessionStarted && callbacks.isRecording()) {
                            val dx = abs(event.rawX - holdDownX)
                            val dy = abs(event.rawY - holdDownY)
                            val threshold = 72f * d
                            val shouldCancel = dx > threshold || dy > threshold
                            if (shouldCancel != holdDragCancel) {
                                holdDragCancel = shouldCancel
                                callbacks.onHoldCancelStateChanged(shouldCancel)
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        v.isPressed = false
                        if (holdSessionStarted && callbacks.isRecording()) {
                            callbacks.onHoldRelease(holdDragCancel)
                        }
                        holdSessionStarted = false
                        holdDragCancel = false
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        if (holdSessionStarted && callbacks.isRecording()) {
                            callbacks.onHoldAbort()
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
        return MicParts(frame, mic, ring, progress)
    }
}
