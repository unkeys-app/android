package com.unkeys.ime

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.unkeys.R
import com.unkeys.data.ModelDownloadState
import com.unkeys.data.ModelSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Custom Material 3-style dialogs for the IME window that match the visual language of
 * [com.unkeys.ui.MainActivity] and [com.unkeys.ui.OnboardingScreen] (Geist typography,
 * 28dp rounded dialog shell, grouped 20dp card with hairline dividers, native radio/check/download icons).
 */
internal object ImeDialogs {
    data class Option(
        val key: String,
        val title: String,
        val subtitle: String? = null,
    )

    fun showRadioDialog(
        context: Context,
        locContext: Context,
        palette: ImePalette,
        title: String,
        subtitle: String? = null,
        options: List<Option>,
        selectedKey: String,
        neutralButtonLabel: String? = null,
        onNeutral: (() -> Unit)? = null,
        hapticTick: () -> Unit,
        onSelect: (String) -> Unit,
        onAttach: (AlertDialog) -> Unit,
    ) {
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val fontRegular = ResourcesCompat.getFont(context, R.font.geist_regular)
        val fontMedium = ResourcesCompat.getFont(context, R.font.geist_medium)
        val fontSemiBold = ResourcesCompat.getFont(context, R.font.geist_semibold)

        val dialogHolder = arrayOfNulls<AlertDialog>(1)
        val root = createDialogShell(context, palette)

        root.addView(createHeader(context, palette, title, subtitle, fontSemiBold, fontRegular))

        val card = createGroupedCard(context, palette)
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        options.forEachIndexed { index, opt ->
            val isSelected = opt.key == selectedKey
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(16), px(16), px(16), px(16))
                background = ImeTheme.rippleRounded(context, Color.TRANSPARENT, palette.ripple, 0f)
                setOnClickListener {
                    hapticTick()
                    dialogHolder[0]?.dismiss()
                    onSelect(opt.key)
                }
            }
            row.addView(createRadioIndicator(context, palette, isSelected))

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = px(14)
                }
            }
            textCol.addView(
                TextView(context).apply {
                    text = opt.title
                    typeface = if (isSelected) fontMedium else fontRegular
                    textSize = 15.5f
                    setTextColor(palette.textPrimary)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                },
            )
            if (!opt.subtitle.isNullOrBlank()) {
                textCol.addView(
                    TextView(context).apply {
                        text = opt.subtitle
                        typeface = fontRegular
                        textSize = 12f
                        setTextColor(ColorUtils.setAlphaComponent(palette.textSecondary, 175))
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply {
                            topMargin = px(2)
                        }
                    },
                )
            }
            row.addView(textCol)
            list.addView(row)

            if (index < options.lastIndex) {
                list.addView(createDivider(context, palette, startMarginDp = 50))
            }
        }

        val maxListHeight = (context.resources.displayMetrics.heightPixels * 0.42f).toInt().coerceAtLeast(px(180))
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = if (options.size > 6) {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxListHeight)
            } else {
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            }
            addView(list)
        }
        card.addView(scroll)
        root.addView(card)

        root.addView(
            createFooter(
                context = context,
                palette = palette,
                fontMedium = fontMedium,
                neutralLabel = neutralButtonLabel,
                onNeutral = if (onNeutral != null) {
                    {
                        hapticTick()
                        dialogHolder[0]?.dismiss()
                        onNeutral()
                    }
                } else {
                    null
                },
                closeLabel = locContext.getString(R.string.action_close),
                onClose = {
                    hapticTick()
                    dialogHolder[0]?.dismiss()
                },
            ),
        )

        val dialog = buildRoundedDialog(context, root, onAttach)
        dialogHolder[0] = dialog
    }

    /**
     * Shows compatible models in-place without closing the keyboard when the user starts a download.
     * Live download progress is rendered as a circular spinner/ring directly in each row.
     */
    fun showCompatibleModelsDialog(
        context: Context,
        locContext: Context,
        palette: ImePalette,
        scope: CoroutineScope,
        title: String,
        subtitle: String? = null,
        models: List<ModelSpec>,
        downloadedIdsFlow: StateFlow<Set<String>>,
        downloadStatesFlow: StateFlow<Map<String, ModelDownloadState>>,
        activeModelId: String? = null,
        showRadioForInstalled: Boolean = false,
        hapticTick: () -> Unit,
        onSelectDownloaded: (ModelSpec) -> Unit,
        onStartDownload: (ModelSpec) -> Unit,
        onCancelDownload: (String) -> Unit,
        onManageModels: () -> Unit,
        onAttach: (AlertDialog) -> Unit,
    ) {
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val fontRegular = ResourcesCompat.getFont(context, R.font.geist_regular)
        val fontMedium = ResourcesCompat.getFont(context, R.font.geist_medium)
        val fontSemiBold = ResourcesCompat.getFont(context, R.font.geist_semibold)

        val dialogHolder = arrayOfNulls<AlertDialog>(1)
        val root = createDialogShell(context, palette)

        root.addView(createHeader(context, palette, title, subtitle, fontSemiBold, fontRegular))

        val card = createGroupedCard(context, palette)
        val list = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        data class RowRefs(
            val spec: ModelSpec,
            val row: LinearLayout,
            val radioSlot: FrameLayout,
            val titleView: TextView,
            val subtitleView: TextView,
            val actionSlot: FrameLayout,
            val actionIcon: ImageView,
            val spinner: ProgressBar,
            val progressRing: CircularProgressView,
            val divider: View?,
        )

        val rowRefs = mutableListOf<RowRefs>()

        models.forEachIndexed { index, spec ->
            val sizeText = locContext.getString(R.string.size_mb, spec.downloadSizeMb)

            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(px(16), px(14), px(12), px(14))
                background = ImeTheme.rippleRounded(context, Color.TRANSPARENT, palette.ripple, 0f)
            }

            val radioSlot = FrameLayout(context).apply {
                visibility = View.GONE
                layoutParams = LinearLayout.LayoutParams(px(20), px(20)).apply {
                    marginEnd = px(14)
                }
            }
            row.addView(radioSlot)

            val textCol = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = px(10)
                }
            }
            val titleView = TextView(context).apply {
                text = spec.displayName
                typeface = fontRegular
                textSize = 15.5f
                setTextColor(palette.textPrimary)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val subtitleView = TextView(context).apply {
                text = "${spec.languagesLabel} · $sizeText"
                typeface = fontRegular
                textSize = 12f
                setTextColor(ColorUtils.setAlphaComponent(palette.textSecondary, 175))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply {
                    topMargin = px(3)
                }
            }
            textCol.addView(titleView)
            textCol.addView(subtitleView)
            row.addView(textCol)

            val actionSlot = FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(px(36), px(36))
                background = ImeTheme.rippleOval(Color.TRANSPARENT, palette.ripple)
            }
            val actionIcon = ImageView(context).apply {
                imageTintList = ColorStateList.valueOf(palette.accent)
                scaleType = ImageView.ScaleType.FIT_CENTER
                layoutParams = FrameLayout.LayoutParams(px(20), px(20), Gravity.CENTER)
            }
            val spinner = ProgressBar(context, null, android.R.attr.progressBarStyleSmall).apply {
                isIndeterminate = true
                indeterminateTintList = ColorStateList.valueOf(palette.accent)
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(px(22), px(22), Gravity.CENTER)
            }
            val progressRing = CircularProgressView(
                context = context,
                trackColor = ColorUtils.setAlphaComponent(palette.accent, 52),
                indicatorColor = palette.accent,
            ).apply {
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(px(22), px(22), Gravity.CENTER)
            }
            actionSlot.addView(actionIcon)
            actionSlot.addView(spinner)
            actionSlot.addView(progressRing)
            row.addView(actionSlot)

            val divider = if (index < models.lastIndex) {
                createDivider(context, palette, startMarginDp = 16)
            } else {
                null
            }

            val refs = RowRefs(
                spec = spec,
                row = row,
                radioSlot = radioSlot,
                titleView = titleView,
                subtitleView = subtitleView,
                actionSlot = actionSlot,
                actionIcon = actionIcon,
                spinner = spinner,
                progressRing = progressRing,
                divider = divider,
            )
            rowRefs.add(refs)
            list.addView(row)
            divider?.let { list.addView(it) }
        }

        fun bindRows(downloaded: Set<String>, states: Map<String, ModelDownloadState>) {
            for (refs in rowRefs) {
                val isInstalled = refs.spec.id in downloaded
                val isActive = isInstalled && refs.spec.id == activeModelId
                val dlState = states[refs.spec.id] ?: ModelDownloadState.Idle
                val sizeText = locContext.getString(R.string.size_mb, refs.spec.downloadSizeMb)
                val showRadio = showRadioForInstalled && isInstalled && dlState is ModelDownloadState.Idle

                if (showRadio) {
                    refs.radioSlot.removeAllViews()
                    refs.radioSlot.addView(createRadioIndicator(context, palette, isActive))
                    refs.radioSlot.visibility = View.VISIBLE
                } else {
                    refs.radioSlot.visibility = View.GONE
                }
                (refs.divider?.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                    val targetMargin = if (showRadio) px(50) else px(16)
                    if (lp.marginStart != targetMargin) {
                        lp.marginStart = targetMargin
                        refs.divider.layoutParams = lp
                    }
                }

                when (dlState) {
                    is ModelDownloadState.Downloading -> {
                        refs.actionSlot.visibility = View.VISIBLE
                        refs.titleView.typeface = fontRegular
                        refs.subtitleView.setTextColor(palette.accent)
                        refs.subtitleView.text = locContext.getString(
                            R.string.download_progress,
                            dlState.downloadedMb,
                            dlState.totalMb,
                        )
                        refs.actionIcon.visibility = View.GONE
                        if (dlState.progress > 0.01f) {
                            refs.spinner.visibility = View.GONE
                            refs.progressRing.visibility = View.VISIBLE
                            refs.progressRing.progress = dlState.progress
                        } else {
                            refs.progressRing.visibility = View.GONE
                            refs.spinner.visibility = View.VISIBLE
                        }
                        refs.row.setOnClickListener(null)
                        refs.row.isClickable = false
                        refs.actionSlot.setOnClickListener {
                            hapticTick()
                            onCancelDownload(refs.spec.id)
                        }
                    }

                    is ModelDownloadState.Error -> {
                        refs.actionSlot.visibility = View.VISIBLE
                        refs.titleView.typeface = fontRegular
                        refs.subtitleView.setTextColor(palette.recording)
                        refs.subtitleView.text = dlState.message
                        refs.spinner.visibility = View.GONE
                        refs.progressRing.visibility = View.GONE
                        refs.actionIcon.visibility = View.VISIBLE
                        refs.actionIcon.setImageResource(R.drawable.ic_ui_download)
                        refs.row.isClickable = true
                        refs.row.setOnClickListener {
                            hapticTick()
                            onStartDownload(refs.spec)
                        }
                        refs.actionSlot.setOnClickListener {
                            hapticTick()
                            onStartDownload(refs.spec)
                        }
                    }

                    ModelDownloadState.Idle -> {
                        refs.spinner.visibility = View.GONE
                        refs.progressRing.visibility = View.GONE
                        refs.subtitleView.setTextColor(ColorUtils.setAlphaComponent(palette.textSecondary, 175))
                        refs.subtitleView.text = "${refs.spec.languagesLabel} · $sizeText"
                        if (isInstalled) {
                            refs.titleView.typeface = if (!showRadioForInstalled || isActive) fontMedium else fontRegular
                            if (showRadioForInstalled) {
                                refs.actionIcon.visibility = View.GONE
                                refs.actionSlot.visibility = View.GONE
                            } else {
                                refs.actionSlot.visibility = View.VISIBLE
                                refs.actionIcon.visibility = View.VISIBLE
                                refs.actionIcon.setImageResource(R.drawable.ic_ui_check)
                            }
                            refs.row.isClickable = true
                            refs.row.setOnClickListener {
                                hapticTick()
                                dialogHolder[0]?.dismiss()
                                onSelectDownloaded(refs.spec)
                            }
                            refs.actionSlot.setOnClickListener {
                                hapticTick()
                                dialogHolder[0]?.dismiss()
                                onSelectDownloaded(refs.spec)
                            }
                        } else {
                            refs.actionSlot.visibility = View.VISIBLE
                            refs.actionIcon.visibility = View.VISIBLE
                            refs.titleView.typeface = fontRegular
                            refs.actionIcon.setImageResource(R.drawable.ic_ui_download)
                            refs.row.isClickable = true
                            refs.row.setOnClickListener {
                                hapticTick()
                                onStartDownload(refs.spec)
                            }
                            refs.actionSlot.setOnClickListener {
                                hapticTick()
                                onStartDownload(refs.spec)
                            }
                        }
                    }
                }
            }
        }

        // Initial bind synchronously so the dialog renders immediately with accurate state
        bindRows(downloadedIdsFlow.value, downloadStatesFlow.value)

        val maxListHeight = (context.resources.displayMetrics.heightPixels * 0.42f).toInt().coerceAtLeast(px(180))
        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = if (models.size > 5) {
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, maxListHeight)
            } else {
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            }
            addView(list)
        }
        card.addView(scroll)
        root.addView(card)

        root.addView(
            createFooter(
                context = context,
                palette = palette,
                fontMedium = fontMedium,
                neutralLabel = locContext.getString(R.string.ime_action_manage),
                onNeutral = {
                    hapticTick()
                    dialogHolder[0]?.dismiss()
                    onManageModels()
                },
                closeLabel = locContext.getString(R.string.action_close),
                onClose = {
                    hapticTick()
                    dialogHolder[0]?.dismiss()
                },
            ),
        )

        var observerJob: Job? = null
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                observerJob?.cancel()
                observerJob = scope.launch {
                    combine(downloadedIdsFlow, downloadStatesFlow) { downloaded, states ->
                        downloaded to states
                    }.collect { (downloaded, states) ->
                        bindRows(downloaded, states)
                    }
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                observerJob?.cancel()
                observerJob = null
            }
        })
        val dialog = buildRoundedDialog(context, root, onAttach)
        dialogHolder[0] = dialog
    }

    private class CircularProgressView(
        context: Context,
        trackColor: Int,
        indicatorColor: Int,
    ) : View(context) {
        private val strokePx = 2.4f * context.resources.displayMetrics.density
        private val oval = RectF()
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            color = trackColor
        }
        private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
            color = indicatorColor
        }

        var progress: Float = 0f
            set(value) {
                val clamped = value.coerceIn(0f, 1f)
                if (field != clamped) {
                    field = clamped
                    invalidate()
                }
            }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val pad = strokePx / 2f
            oval.set(pad, pad, width - pad, height - pad)
            canvas.drawArc(oval, 0f, 360f, false, trackPaint)
            canvas.drawArc(oval, -90f, progress * 360f, false, indicatorPaint)
        }
    }

    private fun createDialogShell(context: Context, palette: ImePalette): LinearLayout {
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(20), px(22), px(20), px(12))
            background = ImeTheme.roundedShape(context, palette.bg, 28f)
        }
    }

    private fun createHeader(
        context: Context,
        palette: ImePalette,
        title: String,
        subtitle: String?,
        fontSemiBold: android.graphics.Typeface?,
        fontRegular: android.graphics.Typeface?,
    ): LinearLayout {
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(4), 0, px(4), px(14))
            addView(
                TextView(context).apply {
                    text = title
                    typeface = fontSemiBold
                    textSize = 20f
                    setTextColor(palette.textPrimary)
                },
            )
            if (!subtitle.isNullOrBlank()) {
                addView(
                    TextView(context).apply {
                        text = subtitle
                        typeface = fontRegular
                        textSize = 13f
                        setLineSpacing(px(2).toFloat(), 1f)
                        setTextColor(palette.textSecondary)
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply {
                            topMargin = px(6)
                        }
                    },
                )
            }
        }
    }

    private fun createGroupedCard(context: Context, palette: ImePalette): LinearLayout {
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = ImeTheme.roundedShape(context, palette.keyBg, 20f)
            clipToOutline = true
        }
    }

    private fun createRadioIndicator(context: Context, palette: ImePalette, selected: Boolean): View {
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val size = px(20)
        val dotSize = px(10)
        val frame = FrameLayout(context).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(
                    px(2),
                    if (selected) palette.accent else ColorUtils.setAlphaComponent(palette.textSecondary, 160),
                )
            }
        }
        if (selected) {
            frame.addView(
                View(context).apply {
                    background = ImeTheme.ovalShape(palette.accent)
                    layoutParams = FrameLayout.LayoutParams(dotSize, dotSize, Gravity.CENTER)
                },
            )
        }
        return frame
    }

    private fun createDivider(context: Context, palette: ImePalette, startMarginDp: Int): View {
        val d = context.resources.displayMetrics.density
        val heightPx = (0.8f * d).toInt().coerceAtLeast(1)
        return View(context).apply {
            setBackgroundColor(ColorUtils.setAlphaComponent(palette.textSecondary, 38))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, heightPx).apply {
                marginStart = (startMarginDp * d).toInt()
                marginEnd = (16 * d).toInt()
            }
        }
    }

    private fun createFooter(
        context: Context,
        palette: ImePalette,
        fontMedium: android.graphics.Typeface?,
        neutralLabel: String?,
        onNeutral: (() -> Unit)?,
        closeLabel: String,
        onClose: () -> Unit,
    ): LinearLayout {
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        fun actionButton(label: String, onClick: () -> Unit): TextView = TextView(context).apply {
            text = label
            typeface = fontMedium
            textSize = 14f
            setTextColor(palette.accent)
            setPadding(px(14), px(10), px(14), px(10))
            background = ImeTheme.rippleRounded(context, Color.TRANSPARENT, palette.ripple, 20f)
            setOnClickListener { onClick() }
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(10), 0, 0)
            if (neutralLabel != null && onNeutral != null) {
                addView(actionButton(neutralLabel, onNeutral))
            }
            addView(
                View(context).apply {
                    layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
                },
            )
            addView(actionButton(closeLabel, onClose))
        }
    }

    private fun buildRoundedDialog(
        context: Context,
        contentView: View,
        onAttach: (AlertDialog) -> Unit,
    ): AlertDialog {
        val dialog = AlertDialog.Builder(context)
            .setView(contentView)
            .create()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes = attributes.apply { dimAmount = 0.55f }
        }
        onAttach(dialog)
        return dialog
    }
}
