package com.unkeys.ime

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.inputmethod.InputMethodManager

/**
 * Invisible trampoline activity launched from [UnkeysTileService].
 * Waits until it genuinely receives window focus (meaning the Quick Settings shade has finished
 * collapsing) before opening the system IME picker, and stays alive while the picker is open
 * so its window token remains valid and interactive.
 */
class UnkeysTileActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var pickerShown = false
    private var lostFocusToPicker = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)

        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val isEnabled = imm.enabledInputMethodList.any { it.packageName == packageName }
        if (!isEnabled) {
            runCatching { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
            finish()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (isFinishing) return

        if (hasFocus && !pickerShown) {
            pickerShown = true
            handler.postDelayed({
                if (!isFinishing) {
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showInputMethodPicker()
                }
            }, 60L)
        } else if (!hasFocus && pickerShown) {
            lostFocusToPicker = true
        } else if (hasFocus && lostFocusToPicker) {
            finish()
        }
    }

    override fun onStop() {
        super.onStop()
        if (lostFocusToPicker) {
            finish()
        }
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
