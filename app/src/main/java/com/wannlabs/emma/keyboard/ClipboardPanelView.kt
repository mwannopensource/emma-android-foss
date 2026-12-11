package com.wannlabs.emma.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.wannlabs.emma.R
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
class ClipboardPanelView(
    context: Context,
    private val onPasteItem: (ClipboardItem) -> Unit,
    private val onPasteCurrent: () -> Unit,
    private val onTogglePin: (String) -> Unit,
    private val onDeleteItem: (String) -> Unit,
    private val onClearRecent: () -> Unit,
    private val onCloseClipboard: () -> Unit,
    private val onBackspace: () -> Unit
) : LinearLayout(context) {

    private val headerTitle = TextView(context)
    private val clearRecentBtn = TextView(context)
    private val listContainer = LinearLayout(context)
    private var lastRenderSig: String = ""

    init {
        orientation = VERTICAL
        setBackgroundColor(KeyboardTheme.BG_KEYBOARD)
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(248))

        val header = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(6), dp(10), dp(4))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(42))
        }

        headerTitle.apply {
            text = "Clipboard"
            setTextColor(KeyboardTheme.INK_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        }
        header.addView(headerTitle)

        header.addView(LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = pressablePill(
                KeyboardTheme.ACCENT_EMBER_TINT,
                KeyboardTheme.KEY_PRESSED,
                dp(15),
                KeyboardTheme.ACCENT_EMBER_BORDER
            )
            setPadding(dp(10), 0, dp(12), 0)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(30)).apply { marginEnd = dp(6) }
            addView(ImageView(context).apply {
                setTintedIcon(R.drawable.ic_kb_paste, KeyboardTheme.ACCENT_EMBER_HI)
                layoutParams = LayoutParams(dp(14), dp(14)).apply { marginEnd = dp(5) }
            })
            addView(TextView(context).apply {
                text = "Paste"
                setTextColor(KeyboardTheme.ACCENT_EMBER_HI)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onPasteCurrent()
            }
        })

        clearRecentBtn.apply {
            text = "Clear"
            setTextColor(KeyboardTheme.INK_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            background = pressablePill(KeyboardTheme.SURFACE_PILL, KeyboardTheme.KEY_PRESSED, dp(15))
            setPadding(dp(10), 0, dp(10), 0)
            layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(30))
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClearRecent()
            }
        }
        header.addView(clearRecentBtn)
        addView(header)

        val scroll = ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
        }
        listContainer.apply {
            orientation = VERTICAL
            setPadding(dp(8), dp(2), dp(8), dp(6))
        }
        scroll.addView(listContainer)
        addView(scroll)

        val footer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(6), dp(4))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(46))
        }

        footer.addView(TextView(context).apply {
            text = "ABC"
            setTextColor(KeyboardTheme.INK_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            background = pressablePill(KeyboardTheme.KEY_UTILITY, KeyboardTheme.KEY_PRESSED, dp(7))
            layoutParams = LayoutParams(dp(56), dp(38)).apply { marginEnd = dp(6) }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onCloseClipboard()
            }
        })

        footer.addView(TextView(context).apply {
            text = "Tap any clip to paste · Pin to keep"
            setTextColor(KeyboardTheme.INK_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
        })

        footer.addView(ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setTintedIcon(R.drawable.ic_kb_backspace, KeyboardTheme.INK_PRIMARY)
            background = pressablePill(KeyboardTheme.KEY_UTILITY, KeyboardTheme.KEY_PRESSED, dp(7))
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LayoutParams(dp(54), dp(38)).apply { marginStart = dp(6) }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onBackspace()
            }
        })

        addView(footer)
    }

    fun render(items: List<ClipboardItem>) {
        val sig = items.joinToString(";") { "${it.id}:${it.pinned}:${it.sensitive}:${it.timestampMs}" }
        if (sig == lastRenderSig) return
        lastRenderSig = sig

        val pinned = items.filter { it.pinned }
        val recent = items.filter { !it.pinned }
        headerTitle.text = if (items.isEmpty()) "Clipboard" else "Clipboard (${items.size})"
        clearRecentBtn.visibility = if (recent.isNotEmpty()) VISIBLE else GONE

        listContainer.removeAllViews()
        if (items.isEmpty()) {
            listContainer.addView(LinearLayout(context).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(20), dp(24), dp(20), dp(16))
                addView(ImageView(context).apply {
                    setTintedIcon(R.drawable.ic_kb_clipboard, KeyboardTheme.INK_MUTED)
                    layoutParams = LayoutParams(dp(28), dp(28)).apply { bottomMargin = dp(8) }
                })
                addView(TextView(context).apply {
                    text = "Pasteboard is empty"
                    setTextColor(KeyboardTheme.INK_PRIMARY)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    gravity = Gravity.CENTER
                })
                addView(TextView(context).apply {
                    text = "Copy text in any app and it will show up here for 1-tap paste and pinning."
                    setTextColor(KeyboardTheme.INK_SECONDARY)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(4), 0, 0)
                })
            })
            return
        }

        if (pinned.isNotEmpty()) {
            listContainer.addView(sectionLabel("Pinned"))
            appendCards(pinned)
        }
        if (recent.isNotEmpty()) {
            listContainer.addView(sectionLabel(if (pinned.isNotEmpty()) "Recent" else "Recent clips"))
            appendCards(recent)
        }
    }

    private fun sectionLabel(label: String): TextView = TextView(context).apply {
        text = label.uppercase()
        setTextColor(KeyboardTheme.INK_MUTED)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        letterSpacing = 0.06f
        setPadding(dp(4), dp(4), dp(4), dp(4))
    }

    private fun appendCards(items: List<ClipboardItem>) {
        items.chunked(2).forEach { pair ->
            val row = LinearLayout(context).apply {
                orientation = HORIZONTAL
                layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(6)
                }
            }
            row.addView(clipCard(pair[0], addEndGap = true))
            if (pair.size > 1) {
                row.addView(clipCard(pair[1], addEndGap = false))
            } else {
                row.addView(View(context).apply { layoutParams = LayoutParams(0, 1, 1f) })
            }
            listContainer.addView(row)
        }
    }

    private fun clipCard(item: ClipboardItem, addEndGap: Boolean): LinearLayout {
        val borderColor = if (item.pinned) KeyboardTheme.ACCENT_EMBER_BORDER else KeyboardTheme.BORDER_HAIRLINE
        val bgColor = if (item.pinned) KeyboardTheme.ACCENT_EMBER_TINT else KeyboardTheme.SURFACE_CARD
        return LinearLayout(context).apply {
            orientation = VERTICAL
            background = pressablePill(bgColor, KeyboardTheme.KEY_PRESSED, dp(12), borderColor)
            setPadding(dp(10), dp(8), dp(8), dp(6))
            layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply {
                if (addEndGap) marginEnd = dp(6)
            }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onPasteItem(item)
            }

            addView(TextView(context).apply {
                text = if (item.sensitive) "••••••••  (Sensitive)" else ClipboardHistoryEngine.formatPreview(item, 90)
                setTextColor(if (item.sensitive) KeyboardTheme.MINT else KeyboardTheme.INK_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                minLines = 2
                setLineSpacing(dp(2).toFloat(), 1f)
            })

            val actions = LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.END or Gravity.CENTER_VERTICAL
                setPadding(0, dp(4), 0, 0)
            }
            if (item.sensitive) {
                actions.addView(ImageView(context).apply {
                    setTintedIcon(R.drawable.ic_kb_lock, KeyboardTheme.MINT)
                    layoutParams = LayoutParams(dp(13), dp(13)).apply { marginEnd = dp(8) }
                })
            } else {
                actions.addView(ImageView(context).apply {
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    setTintedIcon(
                        R.drawable.ic_kb_pin,
                        if (item.pinned) KeyboardTheme.ACCENT_EMBER_HI else KeyboardTheme.INK_MUTED
                    )
                    setPadding(dp(5), dp(4), dp(5), dp(4))
                    background = pressablePill(Color.TRANSPARENT, KeyboardTheme.SURFACE_PILL, dp(8))
                    layoutParams = LayoutParams(dp(26), dp(24)).apply { marginEnd = dp(2) }
                    setOnClickListener {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        onTogglePin(item.id)
                    }
                })
            }
            actions.addView(ImageView(context).apply {
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setTintedIcon(R.drawable.ic_kb_trash, KeyboardTheme.INK_MUTED)
                setPadding(dp(5), dp(4), dp(5), dp(4))
                background = pressablePill(Color.TRANSPARENT, KeyboardTheme.SURFACE_PILL, dp(8))
                layoutParams = LayoutParams(dp(26), dp(24))
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onDeleteItem(item.id)
                }
            })
            addView(actions)
        }
    }

    private fun ImageView.setTintedIcon(resId: Int, color: Int) {
        ContextCompat.getDrawable(context, resId)?.mutate()?.let { d ->
            DrawableCompat.setTint(d, color)
            setImageDrawable(d)
        }
    }

    private fun roundedRect(color: Int, radiusPx: Int, strokeColor: Int = Color.TRANSPARENT): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = radiusPx.toFloat()
            if (strokeColor != Color.TRANSPARENT) setStroke(1, strokeColor)
        }

    private fun pressablePill(
        normal: Int,
        pressed: Int,
        radiusPx: Int,
        strokeColor: Int = Color.TRANSPARENT
    ): StateListDrawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), roundedRect(pressed, radiusPx, strokeColor))
        addState(intArrayOf(), roundedRect(normal, radiusPx, strokeColor))
    }

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).roundToInt()
}
