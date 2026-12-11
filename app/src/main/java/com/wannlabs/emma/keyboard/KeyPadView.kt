package com.wannlabs.emma.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.DrawableCompat
import com.wannlabs.emma.R
import java.util.EnumMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

interface KeyPadListener {
    fun onKeyTap(spec: KeySpec)
    fun onAltCharSelected(text: String)
    fun onSpaceLongPress()
    fun onCursorMove(delta: Int)
    fun onDeleteWordSwipe()
    fun onGlideCompleted(pathChars: List<Char>)
}

/**
 * Pure JVM-testable animation timing math for key pop-up tap balloons.
 */
object KeyPopupAnimator {
    const val POP_IN_MS = 45L
    const val HOLD_AFTER_RELEASE_MS = 65L
    const val FADE_OUT_MS = 80L
    const val TOTAL_LINGER_MS = HOLD_AFTER_RELEASE_MS + FADE_OUT_MS

    data class Frame(
        val alpha: Float,
        val scale: Float,
        val liftFraction: Float,
        val finished: Boolean
    )

    fun evaluate(nowMs: Long, startedAtMs: Long, releasedAtMs: Long): Frame {
        val elapsedIn = (nowMs - startedAtMs).coerceAtLeast(0L)
        val inT = (elapsedIn.toFloat() / POP_IN_MS.toFloat()).coerceIn(0f, 1f)
        // Crisp slight overshoot pop-in (0.86 -> 1.04 -> 1.0)
        val popScale = if (inT < 0.7f) {
            0.86f + (inT / 0.7f) * 0.18f
        } else {
            1.04f - ((inT - 0.7f) / 0.3f) * 0.04f
        }
        if (releasedAtMs <= 0L) {
            return Frame(alpha = 1f, scale = popScale, liftFraction = inT, finished = false)
        }
        val sinceRelease = (nowMs - releasedAtMs).coerceAtLeast(0L)
        if (sinceRelease <= HOLD_AFTER_RELEASE_MS) {
            return Frame(alpha = 1f, scale = 1f, liftFraction = 1f, finished = false)
        }
        val fadeElapsed = sinceRelease - HOLD_AFTER_RELEASE_MS
        if (fadeElapsed >= FADE_OUT_MS) {
            return Frame(alpha = 0f, scale = 0.92f, liftFraction = 0.85f, finished = true)
        }
        val fadeT = (fadeElapsed.toFloat() / FADE_OUT_MS.toFloat()).coerceIn(0f, 1f)
        val easeOut = 1f - (1f - fadeT) * (1f - fadeT)
        return Frame(
            alpha = (1f - easeOut).coerceIn(0f, 1f),
            scale = 1f - easeOut * 0.08f,
            liftFraction = 1f - easeOut * 0.18f,
            finished = false
        )
    }
}

/**
 * Hardware-accelerated Canvas-rendered multi-touch keyboard pad.
 *
 * Features:
 * - Split foldable ergonomic layout for unfolded Pixel Fold & tablets (auto >= 580dp or manual toggle)
 * - Larger, easier-to-tap keys with generous touch zones and split-chasm palm rejection
 * - Zero-latency in-Canvas animated letter pop-up tap balloons (linger ~145ms after release so even
 *   fast 100-WPM taps vividly pop up above your thumb without Android 15 IME PopupWindow clipping)
 * - Multi-touch two-thumb rollover typing (never drops rapid alternating taps)
 * - Crisp Material vector icons + top-right superscript digit/accent hints
 * - Spacebar swipe cursor trackpad, Backspace swipe-left whole-word delete, Ember glide typing
 */
@SuppressLint("ViewConstructor")
class KeyPadView(
    context: Context,
    private val listener: KeyPadListener
) : View(context) {

    private data class LaidOutKey(
        val spec: KeySpec,
        val rowIndex: Int,
        val drawRect: RectF,
        val hitRect: RectF
    )

    private data class PopBubble(
        val keyRef: KeySpec,
        val label: String,
        val anchorRect: RectF,
        val startedAtMs: Long,
        var releasedAtMs: Long = 0L
    )

    private val handler = Handler(Looper.getMainLooper())
    private val popup = KeyPopupHelper(context)
    private val iconCache = EnumMap<KeyIcon, Drawable>(KeyIcon::class.java)

    private var rows: List<List<KeySpec>> = emptyList()
    private var shiftState: ShiftState = ShiftState.OFF
    private var glideAllowed: Boolean = true
    private var isSplitMode: Boolean = false
    var hapticsEnabled: Boolean = true
    var keyPopupEnabled: Boolean = true
    var keyHeightScale: Float = 1.0f

    private val keys = ArrayList<LaidOutKey>(48)
    private val activePopups = ArrayList<PopBubble>(8)
    private val popupRectScratch = RectF()
    private val popupShadowScratch = RectF()

    // Paints (allocated once — zero per-frame allocations)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = KeyboardTheme.KEY_SHADOW }
    private val keyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val highlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = KeyboardTheme.KEY_HIGHLIGHT
        style = Paint.Style.STROKE
        strokeWidth = dp(0.75f)
    }
    private val pressedRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = KeyboardTheme.ACCENT_EMBER_BORDER
        style = Paint.Style.STROKE
        strokeWidth = dp(1.25f)
    }
    private val letterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = KeyboardTheme.INK_PRIMARY
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val numberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = KeyboardTheme.INK_SECONDARY
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val utilityTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = KeyboardTheme.INK_PRIMARY
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val spaceTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = KeyboardTheme.INK_MUTED
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = KeyboardTheme.INK_SECONDARY
        textAlign = Paint.Align.RIGHT
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val glidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = KeyboardTheme.GLIDE_TRAIL
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        strokeWidth = dp(5.5f)
    }

    // In-Canvas animated pop-up balloon paints
    private val bubbleShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#88000000")
    }
    private val bubbleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3B404F")
    }
    private val bubbleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#88FFA54C")
        style = Paint.Style.STROKE
        strokeWidth = dp(1.4f)
    }
    private val bubbleTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
    }

    // Touch / gesture state
    private var activePointerId: Int = MotionEvent.INVALID_POINTER_ID
    private var downKey: LaidOutKey? = null
    private var pressedKey: LaidOutKey? = null
    private var downX: Float = 0f
    private var downY: Float = 0f
    private var lastX: Float = 0f

    private var altPopupActive: Boolean = false
    private var altChars: List<String> = emptyList()
    private var altSelectedIndex: Int = 0

    private var spaceTrackpadActive: Boolean = false
    private var spaceAccumX: Float = 0f

    private var bsSwipeActive: Boolean = false
    private var bsAccumX: Float = 0f
    private var bsRepeating: Boolean = false
    private var bsRepeatCount: Int = 0

    private var glideActive: Boolean = false
    private val glidePoints = ArrayList<Pair<Float, Float>>(64)
    private val glideChars = ArrayList<Char>(32)
    private val glidePath = Path()

    private val longPressRunnable = Runnable { handleLongPressTriggered() }
    private val bsRepeatRunnable = object : Runnable {
        override fun run() {
            if (!bsRepeating || bsSwipeActive) return
            val k = pressedKey ?: return
            if (k.spec.special != SpecialKey.BACKSPACE) return
            bsRepeatCount++
            listener.onKeyTap(k.spec)
            val nextDelay = if (bsRepeatCount > 10) 34L else 52L
            handler.postDelayed(this, nextDelay)
        }
    }

    private val rowGapPx = dp(7.5f)
    private val compactKeyGapPx = dp(5.5f)
    private val splitKeyGapPx = dp(7.5f)
    private val hPadPx = dp(6f)
    private val topPadPx = dp(5f)
    private val bottomPadPx = dp(5f)
    private val cornerRadiusPx = dp(9f)
    private val pillRadiusPx = dp(24f)
    private val shadowOffsetPx = dp(1.4f)
    private val iconSizePx = dp(22f).roundToInt()

    init {
        isClickable = true
        isFocusable = false
        loadIcons()
    }

    private fun loadIcons() {
        val map = mapOf(
            KeyIcon.SHIFT_OFF to R.drawable.ic_kb_shift,
            KeyIcon.SHIFT_ONCE to R.drawable.ic_kb_shift_filled,
            KeyIcon.SHIFT_CAPS to R.drawable.ic_kb_caps_lock,
            KeyIcon.BACKSPACE to R.drawable.ic_kb_backspace,
            KeyIcon.EMOJI to R.drawable.ic_kb_emoji,
            KeyIcon.GLOBE to R.drawable.ic_kb_globe,
            KeyIcon.ENTER to R.drawable.ic_kb_enter,
            KeyIcon.SEARCH to R.drawable.ic_kb_search,
            KeyIcon.SEND to R.drawable.ic_kb_send,
            KeyIcon.DONE to R.drawable.ic_kb_done,
            KeyIcon.NEXT to R.drawable.ic_kb_next
        )
        for ((key, resId) in map) {
            ContextCompat.getDrawable(context, resId)?.mutate()?.let { iconCache[key] = it }
        }
    }

    fun setLayout(
        newRows: List<List<KeySpec>>,
        newShift: ShiftState,
        allowGlide: Boolean,
        splitMode: Boolean = false
    ) {
        val rowCountChanged = newRows.size != rows.size ||
            splitMode != isSplitMode ||
            (newRows.firstOrNull()?.firstOrNull()?.isNumberRow != rows.firstOrNull()?.firstOrNull()?.isNumberRow)
        rows = newRows
        shiftState = newShift
        glideAllowed = allowGlide
        isSplitMode = splitMode
        if (width > 0) {
            computeGeometry(width)
        }
        if (rowCountChanged) {
            requestLayout()
        }
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        var totalH = topPadPx + bottomPadPx
        rows.forEachIndexed { idx, row ->
            totalH += rowHeightFor(row, idx)
            if (idx < rows.lastIndex) totalH += rowGapPx
        }
        setMeasuredDimension(w, totalH.roundToInt().coerceAtLeast(dp(205f).roundToInt()))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0) computeGeometry(w)
    }

    private fun rowHeightFor(row: List<KeySpec>, rowIdx: Int): Float {
        val scale = keyHeightScale.coerceIn(0.9f, 1.2f)
        val base = when {
            row.firstOrNull()?.isNumberRow == true -> dp(38f)
            rowIdx == rows.lastIndex -> if (isSplitMode) dp(52f) else dp(49f)
            isSplitMode -> dp(56f)
            else -> dp(53f)
        }
        return base * scale
    }

    private fun computeGeometry(viewWidth: Int) {
        keys.clear()
        if (rows.isEmpty() || viewWidth <= 0) return

        val sidePad = if (isSplitMode) dp(10f) else hPadPx
        val usableW = viewWidth - sidePad * 2f
        val gapPx = if (isSplitMode) splitKeyGapPx else compactKeyGapPx
        var y = topPadPx

        rows.forEachIndexed { rowIdx, row ->
            val rowH = rowHeightFor(row, rowIdx)
            val isNineLetterMiddleRow = !isSplitMode && row.size == 9 &&
                row.all { it.special == null && !it.isNumberRow && !it.isSpacer }
            val sideInset = if (isNineLetterMiddleRow) usableW * 0.045f else 0f
            val rowW = usableW - sideInset * 2f
            val totalWeight = row.sumOf { it.weight.toDouble() }.toFloat().coerceAtLeast(1f)
            var x = sidePad + sideInset

            val hitTop = if (rowIdx == 0) 0f else y - rowGapPx / 2f
            val hitBottom = if (rowIdx == rows.lastIndex) y + rowH + bottomPadPx + dp(10f) else y + rowH + rowGapPx / 2f

            val gapSlop = dp(12f)

            row.forEachIndexed { colIdx, spec ->
                val cellW = rowW * (spec.weight / totalWeight)
                if (!spec.isSpacer) {
                    val halfGap = gapPx / 2f
                    val drawLeft = x + halfGap
                    val drawRight = x + cellW - halfGap
                    val drawRect = RectF(drawLeft, y, drawRight, y + rowH)

                    val prevIsSpacer = colIdx > 0 && row[colIdx - 1].isSpacer
                    val nextIsSpacer = colIdx < row.lastIndex && row[colIdx + 1].isSpacer
                    val hitLeft = when {
                        colIdx == 0 -> 0f
                        prevIsSpacer -> (x - gapSlop).coerceAtLeast(0f)
                        else -> x
                    }
                    val hitRight = when {
                        colIdx == row.lastIndex -> viewWidth.toFloat()
                        nextIsSpacer -> (x + cellW + gapSlop).coerceAtMost(viewWidth.toFloat())
                        else -> x + cellW
                    }
                    val hitRect = RectF(hitLeft, hitTop, hitRight, hitBottom)

                    keys.add(LaidOutKey(spec, rowIdx, drawRect, hitRect))
                }
                x += cellW
            }
            y += rowH + rowGapPx
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (keys.isEmpty()) return

        letterPaint.textSize = sp(if (isSplitMode) 24.5f else 23f)
        numberPaint.textSize = sp(16f)
        utilityTextPaint.textSize = sp(if (isSplitMode) 15f else 14f)
        spaceTextPaint.textSize = sp(12.5f)
        hintPaint.textSize = sp(if (isSplitMode) 11f else 9.5f)

        val currentPressed = pressedKey

        for (k in keys) {
            val isPressed = currentPressed != null && currentPressed.spec === k.spec && !glideActive
            val spec = k.spec
            val rect = k.drawRect
            val isShiftOnce = spec.special == SpecialKey.SHIFT && shiftState == ShiftState.ONCE
            val isShiftCaps = spec.special == SpecialKey.SHIFT && shiftState == ShiftState.CAPS_LOCK
            val isEnter = spec.special == SpecialKey.ENTER
            val radius = if (isEnter) minOf(pillRadiusPx, rect.height() / 2f) else cornerRadiusPx

            // 1. Subtle physical key shadow
            if (!isPressed) {
                canvas.drawRoundRect(
                    rect.left,
                    rect.top + shadowOffsetPx,
                    rect.right,
                    rect.bottom + shadowOffsetPx,
                    radius,
                    radius,
                    shadowPaint
                )
            }

            // 2. Key surface fill
            keyPaint.color = when {
                isEnter -> if (isPressed) KeyboardTheme.ACCENT_EMBER_PRESSED else KeyboardTheme.ACCENT_EMBER
                isShiftCaps -> if (isPressed) KeyboardTheme.ACCENT_EMBER_PRESSED else KeyboardTheme.ACCENT_EMBER
                isShiftOnce -> if (isPressed) KeyboardTheme.KEY_PRESSED else KeyboardTheme.KEY_SHIFT_ONCE_BG
                isPressed -> KeyboardTheme.KEY_PRESSED
                spec.isNumberRow -> KeyboardTheme.KEY_NUMBER
                spec.isUtility -> KeyboardTheme.KEY_UTILITY
                else -> KeyboardTheme.KEY_LETTER
            }
            canvas.drawRoundRect(rect, radius, radius, keyPaint)

            // 3. Subtle top sheen or warm press rim
            if (isPressed && !isEnter && !isShiftCaps) {
                canvas.drawRoundRect(
                    rect.left + 0.75f,
                    rect.top + 0.75f,
                    rect.right - 0.75f,
                    rect.bottom - 0.75f,
                    radius,
                    radius,
                    pressedRimPaint
                )
            } else if (!isEnter && !isShiftOnce && !isShiftCaps) {
                canvas.drawRoundRect(
                    rect.left + 0.5f,
                    rect.top + 0.5f,
                    rect.right - 0.5f,
                    rect.bottom - 0.5f,
                    radius,
                    radius,
                    highlightPaint
                )
            }

            // 4. Crisp top-right superscript hint glyph (1..0 in split mode or accents)
            if (!spec.hint.isNullOrEmpty()) {
                canvas.drawText(
                    spec.hint,
                    rect.right - dp(if (isSplitMode) 6f else 4.5f),
                    rect.top + dp(if (isSplitMode) 14f else 12f),
                    hintPaint
                )
            }

            // 5. Crisp Vector Icon OR optically centered text
            val iconType = spec.icon
            if (iconType != null) {
                val drawable = iconCache[iconType]
                if (drawable != null) {
                    val tint = when {
                        isEnter || isShiftCaps -> Color.WHITE
                        isShiftOnce -> KeyboardTheme.KEY_SHIFT_ONCE_ICON
                        spec.special == SpecialKey.EMOJI || spec.special == SpecialKey.GLOBE -> KeyboardTheme.INK_SECONDARY
                        else -> KeyboardTheme.INK_PRIMARY
                    }
                    DrawableCompat.setTint(drawable, tint)
                    val cx = rect.centerX().roundToInt()
                    val cy = rect.centerY().roundToInt()
                    val half = iconSizePx / 2
                    drawable.setBounds(cx - half, cy - half, cx + half, cy + half)
                    drawable.draw(canvas)
                }
            } else if (spec.label.isNotEmpty()) {
                val paint = when {
                    spec.special == SpecialKey.SPACE -> spaceTextPaint
                    spec.isNumberRow -> numberPaint
                    spec.isUtility && spec.label.length > 1 -> utilityTextPaint
                    else -> letterPaint
                }
                val fm = paint.fontMetrics
                var baselineY = rect.centerY() - (fm.ascent + fm.descent) / 2f
                if (spec.label == "," || spec.label == ".") {
                    baselineY -= dp(2.8f)
                }
                canvas.drawText(spec.label, rect.centerX(), baselineY, paint)
            }
        }

        // 6. Glide typing tapered Ember trail
        if (glideActive && glidePoints.size >= 2) {
            glidePath.reset()
            glidePath.moveTo(glidePoints[0].first, glidePoints[0].second)
            for (i in 1 until glidePoints.size) {
                val prev = glidePoints[i - 1]
                val curr = glidePoints[i]
                val midX = (prev.first + curr.first) / 2f
                val midY = (prev.second + curr.second) / 2f
                glidePath.quadTo(prev.first, prev.second, midX, midY)
            }
            canvas.drawPath(glidePath, glidePaint)
        }

        // 7. Hardware-accelerated animated letter pop-up balloons (drawn on top, floats over top strip cleanly!)
        if (keyPopupEnabled && activePopups.isNotEmpty() && !altPopupActive && !glideActive) {
            drawActivePopups(canvas)
        }
    }

    private fun drawActivePopups(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        var needsNextFrame = false
        val iter = activePopups.iterator()
        val baseW = dp(56f)
        val baseH = dp(60f)
        val liftPx = dp(54f)
        val bubbleRadius = dp(15f)
        val minTopAllowed = -dp(42f) // Floats cleanly over top strip without clipping off IME window

        bubbleTextPaint.textSize = sp(31f)
        val fm = bubbleTextPaint.fontMetrics

        while (iter.hasNext()) {
            val bubble = iter.next()
            val frame = KeyPopupAnimator.evaluate(now, bubble.startedAtMs, bubble.releasedAtMs)
            if (frame.finished) {
                iter.remove()
                continue
            }
            if (bubble.releasedAtMs > 0L || (now - bubble.startedAtMs) < KeyPopupAnimator.POP_IN_MS) {
                needsNextFrame = true
            }

            val w = maxOf(bubble.anchorRect.width() * 1.24f, baseW) * frame.scale
            val h = baseH * frame.scale
            val centerX = bubble.anchorRect.centerX()
                .coerceIn(w / 2f + dp(4f), (width - w / 2f - dp(4f)).coerceAtLeast(w / 2f + dp(4f)))
            val targetBottom = bubble.anchorRect.top - dp(6f) - (liftPx - baseH).coerceAtLeast(0f) * frame.liftFraction
            val top = (targetBottom - h).coerceAtLeast(minTopAllowed)
            val bottom = top + h

            popupRectScratch.set(centerX - w / 2f, top, centerX + w / 2f, bottom)
            popupShadowScratch.set(
                popupRectScratch.left,
                popupRectScratch.top + dp(3f),
                popupRectScratch.right,
                popupRectScratch.bottom + dp(4f)
            )

            val alphaInt = (frame.alpha * 255f).roundToInt().coerceIn(0, 255)
            bubbleShadowPaint.alpha = (frame.alpha * 140f).roundToInt().coerceIn(0, 255)
            bubbleFillPaint.alpha = alphaInt
            bubbleStrokePaint.alpha = (frame.alpha * 165f).roundToInt().coerceIn(0, 255)
            bubbleTextPaint.alpha = alphaInt

            canvas.drawRoundRect(popupShadowScratch, bubbleRadius, bubbleRadius, bubbleShadowPaint)
            canvas.drawRoundRect(popupRectScratch, bubbleRadius, bubbleRadius, bubbleFillPaint)
            canvas.drawRoundRect(popupRectScratch, bubbleRadius, bubbleRadius, bubbleStrokePaint)

            val baselineY = popupRectScratch.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(bubble.label, popupRectScratch.centerX(), baselineY, bubbleTextPaint)
        }

        if (needsNextFrame) {
            postInvalidateOnAnimation()
        }
    }

    private fun pushPopBubble(key: LaidOutKey) {
        if (!keyPopupEnabled || !shouldShowPreview(key.spec)) return
        val now = SystemClock.uptimeMillis()
        // Release any currently held bubble so rollover shows both crisp pops cleanly
        for (b in activePopups) {
            if (b.releasedAtMs == 0L) b.releasedAtMs = now
        }
        if (activePopups.size >= 6) {
            activePopups.removeAt(0)
        }
        activePopups.add(
            PopBubble(
                keyRef = key.spec,
                label = key.spec.label,
                anchorRect = RectF(key.drawRect),
                startedAtMs = now,
                releasedAtMs = 0L
            )
        )
        postInvalidateOnAnimation()
    }

    private fun releaseHeldPopBubbles() {
        val now = SystemClock.uptimeMillis()
        var touched = false
        for (b in activePopups) {
            if (b.releasedAtMs == 0L) {
                b.releasedAtMs = now
                touched = true
            }
        }
        if (touched) postInvalidateOnAnimation()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val idx = event.actionIndex
                startPointerPress(event.getPointerId(idx), event.getX(idx), event.getY(idx))
                return true
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // Multi-touch rollover: commit existing tap immediately so fast two-thumb typing never drops keys!
                val current = pressedKey
                if (current != null && !altPopupActive && !spaceTrackpadActive && !bsSwipeActive && !glideActive) {
                    if (current.spec.special != SpecialKey.BACKSPACE) {
                        listener.onKeyTap(current.spec)
                    }
                    resetGestureState(keepLingeringPopups = true)
                }
                val idx = event.actionIndex
                startPointerPress(event.getPointerId(idx), event.getX(idx), event.getY(idx))
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val idx = event.findPointerIndex(activePointerId)
                if (idx >= 0) {
                    handlePointerMove(event.getX(idx), event.getY(idx))
                }
                return true
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val idx = event.actionIndex
                if (event.getPointerId(idx) == activePointerId) {
                    finishPointerPress(event.getX(idx), event.getY(idx))
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                val idx = event.actionIndex
                if (event.getPointerId(idx) == activePointerId) {
                    finishPointerPress(event.getX(idx), event.getY(idx))
                } else {
                    resetGestureState(keepLingeringPopups = true)
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                resetGestureState(keepLingeringPopups = false)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun startPointerPress(pointerId: Int, x: Float, y: Float) {
        resetGestureState(keepLingeringPopups = true)
        val key = findKeyAt(x, y) ?: return
        activePointerId = pointerId
        downKey = key
        pressedKey = key
        downX = x
        downY = y
        lastX = x

        tapHaptic()

        if (key.spec.special == SpecialKey.BACKSPACE) {
            listener.onKeyTap(key.spec)
            bsRepeating = true
            bsRepeatCount = 0
            handler.postDelayed(bsRepeatRunnable, 320L)
        } else {
            pushPopBubble(key)
            if (key.spec.altChars.isNotEmpty() || key.spec.special == SpecialKey.SPACE) {
                handler.postDelayed(longPressRunnable, 330L)
            }
            if (isLetterKey(key.spec) && glideAllowed) {
                glidePoints.clear()
                glideChars.clear()
                glidePoints.add(x to y)
                glideChars.add(key.spec.output[0].lowercaseChar())
            }
        }
        invalidate()
    }

    private fun handlePointerMove(x: Float, y: Float) {
        val current = pressedKey ?: return

        // 1. Sliding selection in long-press accent/symbol popup
        if (altPopupActive) {
            val nextIdx = popup.indexForTouchX(x)
            if (nextIdx != altSelectedIndex) {
                altSelectedIndex = nextIdx
                tickHaptic()
                popup.showAltChars(this, current.drawRect, altChars, altSelectedIndex)
            }
            return
        }

        // 2. Spacebar swipe cursor trackpad
        if (current.spec.special == SpecialKey.SPACE) {
            val dxTotal = x - downX
            if (!spaceTrackpadActive && abs(dxTotal) > dp(14f)) {
                spaceTrackpadActive = true
                handler.removeCallbacks(longPressRunnable)
                spaceAccumX = 0f
                lastX = x
            }
            if (spaceTrackpadActive) {
                spaceAccumX += (x - lastX)
                lastX = x
                val stepPx = dp(13f)
                while (abs(spaceAccumX) >= stepPx) {
                    val dir = if (spaceAccumX > 0) 1 else -1
                    spaceAccumX -= dir * stepPx
                    tickHaptic()
                    listener.onCursorMove(dir)
                }
            }
            return
        }

        // 3. Backspace swipe-left to delete whole words
        if (current.spec.special == SpecialKey.BACKSPACE) {
            val dxTotal = x - downX
            if (!bsSwipeActive && dxTotal < -dp(22f)) {
                bsSwipeActive = true
                bsRepeating = false
                handler.removeCallbacks(bsRepeatRunnable)
                bsAccumX = 0f
                lastX = x
                tickHaptic()
                listener.onDeleteWordSwipe()
            } else if (bsSwipeActive) {
                bsAccumX += (x - lastX)
                lastX = x
                val stepPx = dp(24f)
                while (bsAccumX <= -stepPx) {
                    bsAccumX += stepPx
                    tickHaptic()
                    listener.onDeleteWordSwipe()
                }
            }
            return
        }

        // 4. Glide typing detection across alpha keys
        val originKey = downKey ?: current
        if (glideAllowed && isLetterKey(originKey.spec)) {
            val dist = hypot(x - downX, y - downY)
            val keyW = originKey.drawRect.width().coerceAtLeast(dp(30f))
            if (!glideActive && dist > keyW * 1.15f) {
                val hovered = findKeyAt(x, y)
                if (hovered != null && isLetterKey(hovered.spec) && hovered.spec !== originKey.spec) {
                    glideActive = true
                    handler.removeCallbacks(longPressRunnable)
                    activePopups.clear()
                    popup.dismissAll()
                }
            }
            if (glideActive) {
                if (glidePoints.size < 160) {
                    glidePoints.add(x to y)
                }
                val hovered = findKeyAt(x, y)
                if (hovered != null && isLetterKey(hovered.spec)) {
                    val ch = hovered.spec.output[0].lowercaseChar()
                    if (glideChars.isEmpty() || glideChars.last() != ch) {
                        glideChars.add(ch)
                    }
                }
                invalidate()
                return
            }
        }

        // 5. Normal finger drift onto a neighboring key before release
        val movedKey = findKeyAt(x, y)
        if (movedKey != null && movedKey.spec !== current.spec && !bsRepeating) {
            handler.removeCallbacks(longPressRunnable)
            pressedKey = movedKey
            pushPopBubble(movedKey)
            invalidate()
        }
    }

    private fun finishPointerPress(x: Float, y: Float) {
        val current = pressedKey
        val wasAlt = altPopupActive
        val selectedAlt = if (wasAlt && altSelectedIndex in altChars.indices) altChars[altSelectedIndex] else null
        val wasTrackpad = spaceTrackpadActive
        val wasBsSwipe = bsSwipeActive
        val wasGlide = glideActive
        val collectedGlide = if (wasGlide) glideChars.toList() else emptyList()

        resetGestureState(keepLingeringPopups = !wasAlt && !wasGlide)

        when {
            wasAlt && selectedAlt != null -> listener.onAltCharSelected(selectedAlt)
            wasTrackpad || wasBsSwipe -> Unit
            wasGlide && collectedGlide.size >= 2 -> listener.onGlideCompleted(collectedGlide)
            current != null -> {
                if (current.spec.special != SpecialKey.BACKSPACE) {
                    val releaseKey = findKeyAt(x, y) ?: current
                    listener.onKeyTap(releaseKey.spec)
                }
            }
        }
    }

    private fun handleLongPressTriggered() {
        val current = pressedKey ?: return
        if (glideActive || spaceTrackpadActive || bsSwipeActive) return

        if (current.spec.special == SpecialKey.SPACE) {
            tickHaptic()
            resetGestureState(keepLingeringPopups = false)
            listener.onSpaceLongPress()
            return
        }

        val alts = current.spec.altChars
        if (alts.isNotEmpty()) {
            altPopupActive = true
            altChars = alts
            altSelectedIndex = 0
            activePopups.clear()
            tickHaptic()
            popup.showAltChars(this, current.drawRect, alts, 0)
            invalidate()
        }
    }

    private fun resetGestureState(keepLingeringPopups: Boolean = false) {
        handler.removeCallbacks(longPressRunnable)
        handler.removeCallbacks(bsRepeatRunnable)
        activePointerId = MotionEvent.INVALID_POINTER_ID
        downKey = null
        pressedKey = null
        altPopupActive = false
        altChars = emptyList()
        altSelectedIndex = 0
        spaceTrackpadActive = false
        spaceAccumX = 0f
        bsSwipeActive = false
        bsAccumX = 0f
        bsRepeating = false
        bsRepeatCount = 0
        glideActive = false
        glidePoints.clear()
        glideChars.clear()
        popup.dismissAll()
        if (keepLingeringPopups) {
            releaseHeldPopBubbles()
        } else {
            activePopups.clear()
        }
        invalidate()
    }

    private fun findKeyAt(x: Float, y: Float): LaidOutKey? {
        for (k in keys) {
            if (k.hitRect.contains(x, y)) return k
        }
        val nearest = keys.minByOrNull { hypot(it.drawRect.centerX() - x, it.drawRect.centerY() - y) } ?: return null
        // In split foldable mode, ignore accidental taps deep inside the empty center thumb chasm
        if (isSplitMode) {
            val dx = when {
                x < nearest.drawRect.left -> nearest.drawRect.left - x
                x > nearest.drawRect.right -> x - nearest.drawRect.right
                else -> 0f
            }
            val dy = when {
                y < nearest.drawRect.top -> nearest.drawRect.top - y
                y > nearest.drawRect.bottom -> y - nearest.drawRect.bottom
                else -> 0f
            }
            if (hypot(dx, dy) > dp(26f)) return null
        }
        return nearest
    }

    private fun isLetterKey(spec: KeySpec): Boolean =
        spec.special == null && !spec.isNumberRow && spec.output.length == 1 && spec.output[0].isLetter()

    private fun shouldShowPreview(spec: KeySpec): Boolean =
        spec.special == null && spec.label.length == 1 && spec.icon == null

    private fun tapHaptic() {
        if (hapticsEnabled) {
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        }
    }

    private fun tickHaptic() {
        if (hapticsEnabled) {
            val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                HapticFeedbackConstants.TEXT_HANDLE_MOVE
            } else {
                HapticFeedbackConstants.CLOCK_TICK
            }
            performHapticFeedback(code)
        }
    }

    override fun onDetachedFromWindow() {
        resetGestureState(keepLingeringPopups = false)
        super.onDetachedFromWindow()
    }

    private fun dp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private fun sp(v: Float): Float =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)
}
