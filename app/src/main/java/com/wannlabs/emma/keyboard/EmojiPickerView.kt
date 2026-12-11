package com.wannlabs.emma.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.wannlabs.emma.R
import kotlin.math.roundToInt

/**
 * Clean categorized emoji panel with spacious 8-column grid and ABC / Backspace footer.
 */
@SuppressLint("ViewConstructor")
class EmojiPickerView(
    context: Context,
    private val onEmojiSelected: (String) -> Unit,
    private val onCloseEmoji: () -> Unit,
    private val onBackspace: () -> Unit
) : LinearLayout(context) {

    private var selectedCategoryIndex = 0
    private val gridContainer = LinearLayout(context)
    private val tabRow = LinearLayout(context)

    init {
        orientation = VERTICAL
        setBackgroundColor(KeyboardTheme.BG_KEYBOARD)
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(248))

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        gridContainer.apply {
            orientation = VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(6))
        }
        scroll.addView(gridContainer)
        addView(scroll)

        // Bottom control bar: [ABC] [Category Tabs...] [Backspace]
        val footer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(46))
        }

        val abcBtn = TextView(context).apply {
            text = "ABC"
            setTextColor(KeyboardTheme.INK_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            background = pillBg(KeyboardTheme.KEY_UTILITY, dp(7))
            layoutParams = LayoutParams(dp(56), dp(38)).apply { marginEnd = dp(6) }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onCloseEmoji()
            }
        }
        footer.addView(abcBtn)

        tabRow.apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
        }
        footer.addView(tabRow)

        val bsBtn = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            ContextCompat.getDrawable(context, R.drawable.ic_kb_backspace)?.mutate()?.let { d ->
                DrawableCompat.setTint(d, KeyboardTheme.INK_PRIMARY)
                setImageDrawable(d)
            }
            background = pillBg(KeyboardTheme.KEY_UTILITY, dp(7))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LayoutParams(dp(54), dp(38)).apply { marginStart = dp(6) }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onBackspace()
            }
        }
        footer.addView(bsBtn)

        addView(footer)
        renderCategory(0)
    }

    private fun renderCategory(index: Int) {
        selectedCategoryIndex = index.coerceIn(0, KeyboardLayouts.EMOJI_CATEGORIES.lastIndex)
        renderTabs()

        gridContainer.removeAllViews()
        val emojis = KeyboardLayouts.EMOJI_CATEGORIES[selectedCategoryIndex].emojis
        emojis.chunked(8).forEach { rowItems ->
            val rowView = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(46))
            }
            for (emoji in rowItems) {
                val tv = TextView(context).apply {
                    text = emoji
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
                    layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
                    setOnClickListener {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onEmojiSelected(emoji)
                    }
                }
                rowView.addView(tv)
            }
            repeat(8 - rowItems.size) {
                rowView.addView(TextView(context).apply { layoutParams = LayoutParams(0, LayoutParams.MATCH_PARENT, 1f) })
            }
            gridContainer.addView(rowView)
        }
    }

    private fun renderTabs() {
        tabRow.removeAllViews()
        KeyboardLayouts.EMOJI_CATEGORIES.forEachIndexed { idx, cat ->
            val active = idx == selectedCategoryIndex
            val tab = TextView(context).apply {
                text = cat.tabGlyph
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
                alpha = if (active) 1f else 0.55f
                background = if (active) pillBg(KeyboardTheme.SURFACE_PILL, dp(10)) else null
                layoutParams = LayoutParams(0, dp(34), 1f).apply {
                    setMargins(dp(2), 0, dp(2), 0)
                }
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    renderCategory(idx)
                }
            }
            tabRow.addView(tab)
        }
    }

    private fun pillBg(color: Int, radiusPx: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx.toFloat()
        }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).roundToInt()
}
