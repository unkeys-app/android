package com.unkeys.ime

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.unkeys.R

internal data class ImePalette(
    val bg: Int,
    val keyBg: Int,
    val textPrimary: Int,
    val textSecondary: Int,
    val accent: Int,
    val onAccent: Int,
    val recording: Int,
    val recordingSoft: Int,
    val ripple: Int,
    val isDark: Boolean,
)

internal object ImeTheme {
    fun resolveSystemPalette(context: Context): ImePalette {
        val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val accent = if (isDark) {
                context.getColor(android.R.color.system_accent1_200)
            } else {
                context.getColor(android.R.color.system_accent1_600)
            }
            val onAccent = if (isDark) {
                context.getColor(android.R.color.system_accent1_900)
            } else {
                context.getColor(android.R.color.system_neutral1_0)
            }
            val bg = if (isDark) {
                context.getColor(android.R.color.system_neutral1_900)
            } else {
                context.getColor(android.R.color.system_neutral2_50)
            }
            val keyBg = if (isDark) {
                context.getColor(android.R.color.system_neutral2_800)
            } else {
                context.getColor(android.R.color.system_neutral1_0)
            }
            val textPrimary = if (isDark) {
                context.getColor(android.R.color.system_neutral1_50)
            } else {
                context.getColor(android.R.color.system_neutral1_900)
            }
            val textSecondary = if (isDark) {
                context.getColor(android.R.color.system_neutral2_300)
            } else {
                context.getColor(android.R.color.system_neutral2_600)
            }
            val rec = if (isDark) Color.parseColor("#F28B82") else Color.parseColor("#DC2626")
            ImePalette(
                bg = bg,
                keyBg = keyBg,
                textPrimary = textPrimary,
                textSecondary = textSecondary,
                accent = accent,
                onAccent = onAccent,
                recording = rec,
                recordingSoft = ColorUtils.setAlphaComponent(rec, 68),
                ripple = ColorUtils.setAlphaComponent(textPrimary, 28),
                isDark = isDark,
            )
        } else {
            val accent = ContextCompat.getColor(context, R.color.ime_accent)
            val rec = ContextCompat.getColor(context, R.color.ime_recording)
            val textPrimary = ContextCompat.getColor(context, R.color.ime_text_primary)
            ImePalette(
                bg = ContextCompat.getColor(context, R.color.ime_bg),
                keyBg = ContextCompat.getColor(context, R.color.ime_surface),
                textPrimary = textPrimary,
                textSecondary = ContextCompat.getColor(context, R.color.ime_text_secondary),
                accent = accent,
                onAccent = Color.WHITE,
                recording = rec,
                recordingSoft = ColorUtils.setAlphaComponent(rec, 64),
                ripple = ColorUtils.setAlphaComponent(textPrimary, 28),
                isDark = isDark,
            )
        }
    }

    fun roundedShape(context: Context, fillColor: Int, radiusDp: Float): GradientDrawable {
        val r = radiusDp * context.resources.displayMetrics.density
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = r
            setColor(fillColor)
        }
    }

    fun ovalShape(fillColor: Int): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fillColor)
    }

    fun rippleRounded(
        context: Context,
        fillColor: Int,
        rippleColor: Int,
        radiusDp: Float,
    ): RippleDrawable = RippleDrawable(
        ColorStateList.valueOf(rippleColor),
        roundedShape(context, fillColor, radiusDp),
        roundedShape(context, Color.WHITE, radiusDp),
    )

    fun rippleOval(fillColor: Int, rippleColor: Int): RippleDrawable = RippleDrawable(
        ColorStateList.valueOf(rippleColor),
        ovalShape(fillColor),
        ovalShape(Color.WHITE),
    )
}
