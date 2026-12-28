package com.unkeys.ime

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import com.unkeys.R
import com.unkeys.data.ClipItem
import com.unkeys.data.HistoryEntry

/**
 * Stateless view builders for the secondary IME overlay panels (Menu, History, Clipboard).
 */
internal object ImePanels {
    fun buildMenuPanel(
        context: Context,
        locContext: Context,
        panel: LinearLayout,
        palette: ImePalette,
        activeModelLabel: String,
        activeLanguageLabel: String,
        hapticTick: () -> Unit,
        onClose: () -> Unit,
        onPickModel: () -> Unit,
        onPickLanguage: () -> Unit,
        onOpenClipboard: () -> Unit,
        onOpenHistory: () -> Unit,
        onOpenLayout: () -> Unit,
        onOpenSettings: () -> Unit,
    ) {
        panel.removeAllViews()
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val fontMedium = ResourcesCompat.getFont(context, R.font.geist_medium)
        val fontRegular = ResourcesCompat.getFont(context, R.font.geist_regular)

        fun tile(iconRes: Int, title: String, subtitle: String?, onClick: () -> Unit): View {
            return LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(px(8), px(10), px(8), px(10))
                background = ImeTheme.rippleRounded(context, palette.keyBg, palette.ripple, 14f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
                    leftMargin = px(4)
                    rightMargin = px(4)
                }
                setOnClickListener {
                    hapticTick()
                    onClick()
                }
                addView(
                    ImageView(context).apply {
                        setImageResource(iconRes)
                        imageTintList = ColorStateList.valueOf(palette.accent)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        layoutParams = LinearLayout.LayoutParams(px(22), px(22)).apply {
                            bottomMargin = px(5)
                        }
                    },
                )
                addView(
                    TextView(context).apply {
                        text = title
                        typeface = fontMedium
                        textSize = 13f
                        setTextColor(palette.textPrimary)
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    },
                )
                if (!subtitle.isNullOrBlank()) {
                    addView(
                        TextView(context).apply {
                            text = subtitle
                            typeface = fontRegular
                            textSize = 10.5f
                            setTextColor(palette.textSecondary)
                            gravity = Gravity.CENTER
                            maxLines = 1
                            ellipsize = TextUtils.TruncateAt.END
                            layoutParams = LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.MATCH_PARENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                            ).apply {
                                topMargin = px(1)
                            }
                        },
                    )
                }
            }
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(4), px(2), px(2), px(6))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(36))
        }
        header.addView(
            TextView(context).apply {
                text = locContext.getString(R.string.layout_key_menu)
                typeface = fontMedium
                textSize = 14f
                setTextColor(palette.textPrimary)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            },
        )
        header.addView(makeCloseButton(context, locContext, palette, hapticTick, onClose))
        panel.addView(header)

        val grid = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, px(2), 0, px(4))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val row1 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                bottomMargin = px(8)
            }
        }
        val row2 = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }

        row1.addView(tile(R.drawable.ic_ui_memory, locContext.getString(R.string.ime_menu_model), activeModelLabel, onPickModel))
        row1.addView(tile(R.drawable.ic_ui_language, locContext.getString(R.string.ime_menu_language), activeLanguageLabel, onPickLanguage))
        row1.addView(tile(R.drawable.ic_ui_clipboard, locContext.getString(R.string.ime_menu_clipboard), null, onOpenClipboard))
        row2.addView(tile(R.drawable.ic_ui_history, locContext.getString(R.string.tab_history), null, onOpenHistory))
        row2.addView(tile(R.drawable.ic_keyboard, locContext.getString(R.string.layout_editor_title), null, onOpenLayout))
        row2.addView(tile(R.drawable.ic_settings, locContext.getString(R.string.ime_menu_settings), null, onOpenSettings))

        grid.addView(row1)
        grid.addView(row2)
        panel.addView(grid)
    }

    fun buildHistoryPanel(
        context: Context,
        locContext: Context,
        panel: LinearLayout,
        palette: ImePalette,
        entries: List<HistoryEntry>,
        hapticTick: () -> Unit,
        onClose: () -> Unit,
        onClear: () -> Unit,
        onInsert: (String) -> Unit,
        onTogglePin: (String) -> Unit,
        onDelete: (String) -> Unit,
    ) {
        panel.removeAllViews()
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val fontMedium = ResourcesCompat.getFont(context, R.font.geist_medium)
        val fontRegular = ResourcesCompat.getFont(context, R.font.geist_regular)

        val header = buildListHeader(
            context = context,
            locContext = locContext,
            palette = palette,
            title = locContext.getString(R.string.tab_history),
            showClear = entries.isNotEmpty(),
            hapticTick = hapticTick,
            onClear = onClear,
            onClose = onClose,
        )
        panel.addView(header)

        if (entries.isEmpty()) {
            panel.addView(buildEmptyState(context, palette, fontRegular, locContext.getString(R.string.history_empty)))
            return
        }

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, px(2), 0, px(4))
        }
        for (entry in entries.take(30)) {
            list.addView(
                buildListRow(
                    context = context,
                    palette = palette,
                    text = entry.text,
                    pinned = entry.pinned,
                    fontRegular = fontRegular,
                    hapticTick = hapticTick,
                    onClick = { onInsert(entry.text) },
                    onTogglePin = { onTogglePin(entry.id) },
                    onDelete = { onDelete(entry.id) },
                ),
            )
        }
        scroll.addView(list)
        panel.addView(scroll)
    }

    fun buildClipboardPanel(
        context: Context,
        locContext: Context,
        panel: LinearLayout,
        palette: ImePalette,
        enabled: Boolean,
        clips: List<ClipItem>,
        hapticTick: () -> Unit,
        onClose: () -> Unit,
        onClear: () -> Unit,
        onInsert: (String) -> Unit,
        onTogglePin: (String) -> Unit,
        onDelete: (String) -> Unit,
    ) {
        panel.removeAllViews()
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val fontRegular = ResourcesCompat.getFont(context, R.font.geist_regular)

        val header = buildListHeader(
            context = context,
            locContext = locContext,
            palette = palette,
            title = locContext.getString(R.string.ime_menu_clipboard),
            showClear = enabled && clips.isNotEmpty(),
            hapticTick = hapticTick,
            onClear = onClear,
            onClose = onClose,
        )
        panel.addView(header)

        if (!enabled) {
            panel.addView(buildEmptyState(context, palette, fontRegular, locContext.getString(R.string.ime_clipboard_disabled)))
            return
        }
        if (clips.isEmpty()) {
            panel.addView(buildEmptyState(context, palette, fontRegular, locContext.getString(R.string.ime_clipboard_empty)))
            return
        }

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, px(2), 0, px(4))
        }
        for (clip in clips) {
            list.addView(
                buildListRow(
                    context = context,
                    palette = palette,
                    text = clip.text,
                    pinned = clip.pinned,
                    fontRegular = fontRegular,
                    hapticTick = hapticTick,
                    onClick = { onInsert(clip.text) },
                    onTogglePin = { onTogglePin(clip.text) },
                    onDelete = { onDelete(clip.text) },
                ),
            )
        }
        scroll.addView(list)
        panel.addView(scroll)
    }

    private fun buildListHeader(
        context: Context,
        locContext: Context,
        palette: ImePalette,
        title: String,
        showClear: Boolean,
        hapticTick: () -> Unit,
        onClear: () -> Unit,
        onClose: () -> Unit,
    ): LinearLayout {
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        val fontMedium = ResourcesCompat.getFont(context, R.font.geist_medium)
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(4), px(4), px(4), px(6))
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(36))
            addView(
                TextView(context).apply {
                    text = title
                    typeface = fontMedium
                    textSize = 14f
                    setTextColor(palette.textPrimary)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                },
            )
            if (showClear) {
                addView(
                    TextView(context).apply {
                        text = locContext.getString(R.string.ime_clipboard_clear)
                        typeface = fontMedium
                        textSize = 12.5f
                        setTextColor(palette.accent)
                        setPadding(px(10), px(4), px(10), px(4))
                        background = ImeTheme.rippleRounded(context, Color.TRANSPARENT, palette.ripple, 8f)
                        setOnClickListener {
                            hapticTick()
                            onClear()
                        }
                    },
                )
            }
            addView(makeCloseButton(context, locContext, palette, hapticTick, onClose))
        }
    }

    private fun buildEmptyState(
        context: Context,
        palette: ImePalette,
        fontRegular: android.graphics.Typeface?,
        message: String,
    ): TextView = TextView(context).apply {
        text = message
        typeface = fontRegular
        textSize = 14f
        setTextColor(palette.textSecondary)
        gravity = Gravity.CENTER
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
    }

    private fun buildListRow(
        context: Context,
        palette: ImePalette,
        text: String,
        pinned: Boolean,
        fontRegular: android.graphics.Typeface?,
        hapticTick: () -> Unit,
        onClick: () -> Unit,
        onTogglePin: () -> Unit,
        onDelete: () -> Unit,
    ): LinearLayout {
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        return LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(px(12), px(9), px(6), px(9))
            background = ImeTheme.rippleRounded(context, palette.keyBg, palette.ripple, 10f)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = px(6)
            }
            setOnClickListener {
                hapticTick()
                onClick()
            }
            addView(
                TextView(context).apply {
                    this.text = text
                    typeface = fontRegular
                    textSize = 13.5f
                    setTextColor(palette.textPrimary)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginEnd = px(6)
                    }
                },
            )
            addView(
                ImageButton(context).apply {
                    setImageResource(if (pinned) R.drawable.ic_ui_pin_filled else R.drawable.ic_ui_pin)
                    imageTintList = ColorStateList.valueOf(
                        if (pinned) palette.accent else ColorUtils.setAlphaComponent(palette.textSecondary, 145),
                    )
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(px(8), px(8), px(8), px(8))
                    background = ImeTheme.rippleOval(Color.TRANSPARENT, palette.ripple)
                    layoutParams = LinearLayout.LayoutParams(px(36), px(36)).apply {
                        marginEnd = px(2)
                    }
                    setOnClickListener {
                        hapticTick()
                        onTogglePin()
                    }
                },
            )
            addView(
                ImageButton(context).apply {
                    setImageResource(R.drawable.ic_close)
                    imageTintList = ColorStateList.valueOf(palette.textSecondary)
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    setPadding(px(8), px(8), px(8), px(8))
                    background = ImeTheme.rippleOval(Color.TRANSPARENT, palette.ripple)
                    layoutParams = LinearLayout.LayoutParams(px(36), px(36))
                    setOnClickListener {
                        hapticTick()
                        onDelete()
                    }
                },
            )
        }
    }

    private fun makeCloseButton(
        context: Context,
        locContext: Context,
        palette: ImePalette,
        hapticTick: () -> Unit,
        onClose: () -> Unit,
    ): ImageButton {
        val d = context.resources.displayMetrics.density
        fun px(v: Int) = (v * d).toInt()
        return ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            imageTintList = ColorStateList.valueOf(palette.textSecondary)
            scaleType = ImageView.ScaleType.FIT_CENTER
            setPadding(px(8), px(8), px(8), px(8))
            background = ImeTheme.rippleOval(Color.TRANSPARENT, palette.ripple)
            contentDescription = locContext.getString(R.string.action_close)
            layoutParams = LinearLayout.LayoutParams(px(36), px(36))
            setOnClickListener {
                hapticTick()
                onClose()
            }
        }
    }
}
