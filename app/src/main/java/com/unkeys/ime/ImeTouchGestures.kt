package com.unkeys.ime

import android.annotation.SuppressLint
import android.os.Handler
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import kotlin.math.abs

/**
 * Encapsulates touch gestures for Space trackpad cursor movement,
 * Backspace swipe-to-select-and-delete words, and repeating punctuation keys.
 */
internal class ImeTouchGestures(
    private val mainHandler: Handler,
    private val inputConnectionProvider: () -> InputConnection?,
    private val hapticTick: () -> Unit,
    private val hapticCursorTick: () -> Unit,
    private val moveCursorBy: (Int) -> Unit,
    private val sendBackspace: () -> Unit,
    private val deleteWordBeforeCursor: () -> Unit,
) {
    private val activeRepeatRunnables = mutableSetOf<Runnable>()

    fun clearRepeatRunnables() {
        activeRepeatRunnables.forEach { mainHandler.removeCallbacks(it) }
        activeRepeatRunnables.clear()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachSpaceTouchListener(view: View) {
        val d = view.resources.displayMetrics.density
        val slideSlopPx = 14f * d
        val stepPx = 10f * d
        var downX = 0f
        var lastStepX = 0f
        var sliding = false
        var repeated = false

        val repeatRunnable = object : Runnable {
            override fun run() {
                if (sliding) return
                repeated = true
                inputConnectionProvider()?.commitText(" ", 1)
                mainHandler.postDelayed(this, 45L)
            }
        }

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    downX = event.rawX
                    lastStepX = event.rawX
                    sliding = false
                    repeated = false
                    hapticTick()
                    activeRepeatRunnables.add(repeatRunnable)
                    mainHandler.removeCallbacks(repeatRunnable)
                    mainHandler.postDelayed(repeatRunnable, 300L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!sliding && abs(event.rawX - downX) > slideSlopPx) {
                        sliding = true
                        mainHandler.removeCallbacks(repeatRunnable)
                        activeRepeatRunnables.remove(repeatRunnable)
                        lastStepX = event.rawX
                    }
                    if (sliding) {
                        var delta = event.rawX - lastStepX
                        while (delta >= stepPx) {
                            moveCursorBy(1)
                            lastStepX += stepPx
                            delta -= stepPx
                        }
                        while (delta <= -stepPx) {
                            moveCursorBy(-1)
                            lastStepX -= stepPx
                            delta += stepPx
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(repeatRunnable)
                    activeRepeatRunnables.remove(repeatRunnable)
                    if (!sliding && !repeated) {
                        inputConnectionProvider()?.commitText(" ", 1)
                    }
                    sliding = false
                    repeated = false
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(repeatRunnable)
                    activeRepeatRunnables.remove(repeatRunnable)
                    sliding = false
                    repeated = false
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachBackspaceTouchListener(view: View) {
        val d = view.resources.displayMetrics.density
        val swipeThresholdPx = 22f * d
        val wordStridePx = 28f * d
        var downX = 0f
        var lastStepX = 0f
        var swiping = false
        var swipeAnchorEnd = -1
        var wordStep = 0
        val wordOffsets = mutableListOf<Int>()

        val repeatRunnable = object : Runnable {
            override fun run() {
                if (swiping) return
                sendBackspace()
                mainHandler.postDelayed(this, 45L)
            }
        }

        fun applyWordSelection() {
            val ic = inputConnectionProvider() ?: return
            if (swipeAnchorEnd < 0 || wordOffsets.isEmpty()) return
            val clamped = wordStep.coerceIn(0, wordOffsets.lastIndex)
            val start = (swipeAnchorEnd - wordOffsets[clamped]).coerceAtLeast(0)
            ic.setSelection(start, swipeAnchorEnd)
        }

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    downX = event.rawX
                    lastStepX = event.rawX
                    swiping = false
                    swipeAnchorEnd = -1
                    wordStep = 0
                    wordOffsets.clear()
                    hapticTick()
                    sendBackspace()
                    activeRepeatRunnables.add(repeatRunnable)
                    mainHandler.removeCallbacks(repeatRunnable)
                    mainHandler.postDelayed(repeatRunnable, 300L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!swiping && event.rawX - downX <= -swipeThresholdPx) {
                        swiping = true
                        mainHandler.removeCallbacks(repeatRunnable)
                        activeRepeatRunnables.remove(repeatRunnable)
                        lastStepX = event.rawX
                        val ic = inputConnectionProvider()
                        val extracted = ic?.getExtractedText(
                            ExtractedTextRequest().apply { flags = 0 },
                            0,
                        )
                        val before = ic?.getTextBeforeCursor(240, 0)?.toString().orEmpty()
                        if (extracted != null && extracted.selectionEnd >= 0 && before.isNotEmpty()) {
                            swipeAnchorEnd = extracted.selectionEnd
                            wordOffsets.clear()
                            wordOffsets.add(0)
                            wordOffsets.addAll(ImeTextEditing.computeWordDeleteOffsets(before))
                            wordStep = if (wordOffsets.size > 1) 1 else 0
                            applyWordSelection()
                            hapticCursorTick()
                        } else {
                            deleteWordBeforeCursor()
                            hapticCursorTick()
                        }
                    } else if (swiping) {
                        if (swipeAnchorEnd >= 0 && wordOffsets.size > 1) {
                            while (event.rawX <= lastStepX - wordStridePx && wordStep < wordOffsets.lastIndex) {
                                wordStep += 1
                                lastStepX -= wordStridePx
                                applyWordSelection()
                                hapticCursorTick()
                            }
                            while (event.rawX >= lastStepX + wordStridePx && wordStep > 0) {
                                wordStep -= 1
                                lastStepX += wordStridePx
                                applyWordSelection()
                                hapticCursorTick()
                            }
                        } else if (event.rawX <= lastStepX - wordStridePx) {
                            lastStepX -= wordStridePx
                            deleteWordBeforeCursor()
                            hapticCursorTick()
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(repeatRunnable)
                    activeRepeatRunnables.remove(repeatRunnable)
                    if (swiping && swipeAnchorEnd >= 0) {
                        val ic = inputConnectionProvider()
                        if (wordStep > 0) {
                            ic?.commitText("", 1)
                        } else {
                            ic?.setSelection(swipeAnchorEnd, swipeAnchorEnd)
                        }
                    }
                    swiping = false
                    swipeAnchorEnd = -1
                    wordStep = 0
                    wordOffsets.clear()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(repeatRunnable)
                    activeRepeatRunnables.remove(repeatRunnable)
                    if (swiping && swipeAnchorEnd >= 0) {
                        inputConnectionProvider()?.setSelection(swipeAnchorEnd, swipeAnchorEnd)
                    }
                    swiping = false
                    swipeAnchorEnd = -1
                    wordStep = 0
                    wordOffsets.clear()
                    true
                }
                else -> false
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachRepeatTouchListener(view: View, onTrigger: () -> Unit) {
        val repeatRunnable = object : Runnable {
            override fun run() {
                onTrigger()
                mainHandler.postDelayed(this, 45L)
            }
        }
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    hapticTick()
                    onTrigger()
                    activeRepeatRunnables.add(repeatRunnable)
                    mainHandler.removeCallbacks(repeatRunnable)
                    mainHandler.postDelayed(repeatRunnable, 300L)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    mainHandler.removeCallbacks(repeatRunnable)
                    activeRepeatRunnables.remove(repeatRunnable)
                    true
                }
                else -> false
            }
        }
    }
}
