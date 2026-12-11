package com.wannlabs.emma.keyboard

import android.content.Context
import android.graphics.Color
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Lightweight, flicker-free floating key preview bubble and interactive long-press
 * accent/punctuation selector bar anchored directly above pressed keys.
 */
class KeyPopupHelper(private val context: Context) {

    private val previewView = TextView(context).apply {
        gravity = Gravity.CENTER
        setTextColor(KeyboardTheme.INK_PRIMARY)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 26f)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        includeFontPadding = false
        background = GradientDrawable().apply {
            setColor(KeyboardTheme.POPUP_BG)
            cornerRadius = dp(11).toFloat()
            setStroke(dp(1), KeyboardTheme.POPUP_BORDER)
        }
    }

    private val previewPopup = PopupWindow(previewView, dp(48), dp(56), false).apply {
        isTouchable = false
        isClippingEnabled = false
        elevation = dp(10).toFloat()
        animationStyle = 0
    }

    private val altRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(4), dp(4), dp(4), dp(4))
        background = GradientDrawable().apply {
            setColor(KeyboardTheme.POPUP_BG)
            cornerRadius = dp(12).toFloat()
            setStroke(dp(1), KeyboardTheme.POPUP_BORDER)
        }
    }

    private val altPopup = PopupWindow(
        altRow,
        LinearLayout.LayoutParams.WRAP_CONTENT,
        dp(50),
        false
    ).apply {
        isTouchable = false
        isClippingEnabled = false
        elevation = dp(12).toFloat()
        animationStyle = 0
    }

    private val anchorLoc = IntArray(2)
    private var currentAlts: List<String> = emptyList()
    private var currentAltLeftX: Float = 0f
    private var currentAltCellWidth: Float = dp(38).toFloat()

    fun showPreview(anchor: View, keyRect: RectF, label: String) {
        if (!anchor.isAttachedToWindow || anchor.windowToken == null) return
        dismissAlt()
        val w = maxOf((keyRect.width() * 1.32f).roundToInt(), dp(48))
        val h = dp(56)
        previewView.text = label

        anchor.getLocationInWindow(anchorLoc)
        val x = (anchorLoc[0] + keyRect.centerX() - w / 2f).roundToInt()
            .coerceIn(dp(4), maxOf(dp(4), anchor.width - w - dp(4)))
        val y = (anchorLoc[1] + keyRect.top - h - dp(6)).roundToInt()

        runCatching {
            if (previewPopup.isShowing) {
                previewPopup.update(x, y, w, h)
            } else {
                previewPopup.width = w
                previewPopup.height = h
                previewPopup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
            }
        }
    }

    fun showAltChars(anchor: View, keyRect: RectF, alts: List<String>, selectedIndex: Int) {
        if (!anchor.isAttachedToWindow || anchor.windowToken == null || alts.isEmpty()) return
        dismissPreview()

        val cellW = dp(38)
        val totalW = alts.size * cellW + dp(8)
        val totalH = dp(50)
        currentAlts = alts
        currentAltCellWidth = cellW.toFloat()

        altRow.removeAllViews()
        alts.forEachIndexed { idx, ch ->
            val active = idx == selectedIndex
            val tv = TextView(context).apply {
                text = ch
                gravity = Gravity.CENTER
                includeFontPadding = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                setTextColor(if (active) Color.WHITE else KeyboardTheme.INK_PRIMARY)
                typeface = if (active) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                background = if (active) {
                    GradientDrawable().apply {
                        setColor(KeyboardTheme.POPUP_ACTIVE_BG)
                        cornerRadius = dp(8).toFloat()
                    }
                } else {
                    null
                }
                layoutParams = LinearLayout.LayoutParams(cellW, dp(40))
            }
            altRow.addView(tv)
        }

        anchor.getLocationInWindow(anchorLoc)
        val desiredX = (keyRect.centerX() - totalW / 2f).roundToInt()
        val clampedLocalX = desiredX.coerceIn(dp(6), maxOf(dp(6), anchor.width - totalW - dp(6)))
        currentAltLeftX = clampedLocalX.toFloat() + dp(4)
        val winX = anchorLoc[0] + clampedLocalX
        val winY = (anchorLoc[1] + keyRect.top - totalH - dp(8)).roundToInt()

        runCatching {
            if (altPopup.isShowing) {
                altPopup.update(winX, winY, totalW, totalH)
            } else {
                altPopup.width = totalW
                altPopup.height = totalH
                altPopup.showAtLocation(anchor, Gravity.NO_GRAVITY, winX, winY)
            }
        }
    }

    fun indexForTouchX(localX: Float): Int {
        if (currentAlts.isEmpty()) return 0
        val idx = ((localX - currentAltLeftX) / currentAltCellWidth).toInt()
        return idx.coerceIn(0, currentAlts.lastIndex)
    }

    fun dismissPreview() {
        runCatching { if (previewPopup.isShowing) previewPopup.dismiss() }
    }

    fun dismissAlt() {
        currentAlts = emptyList()
        runCatching { if (altPopup.isShowing) altPopup.dismiss() }
    }

    fun dismissAll() {
        dismissPreview()
        dismissAlt()
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).roundToInt()
}
