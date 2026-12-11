package com.wannlabs.emma.search

import com.wannlabs.emma.assistant.ScreenTextBlock
import kotlin.math.max
import kotlin.math.min

data class NormalizedRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val isValid: Boolean get() = width >= 0.02f && height >= 0.02f
}

/**
 * Pure geometry & text-selection helpers for Emma Circle to Search & Copy (unit-testable on JVM).
 */
object CircleSearchHelper {

    /**
     * Converts a list of finger-drawn (x, y) screen points into a padded normalized [0..1]
     * bounding box clamped to the canvas dimensions.
     */
    fun computeSelectionRect(
        points: List<Pair<Float, Float>>,
        canvasWidth: Float,
        canvasHeight: Float,
        padFraction: Float = 0.015f
    ): NormalizedRect? {
        if (points.size < 2 || canvasWidth <= 1f || canvasHeight <= 1f) return null
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = Float.MIN_VALUE
        var maxY = Float.MIN_VALUE
        for ((x, y) in points) {
            if (x < minX) minX = x
            if (y < minY) minY = y
            if (x > maxX) maxX = x
            if (y > maxY) maxY = y
        }
        val nLeft = ((minX / canvasWidth) - padFraction).coerceIn(0f, 1f)
        val nTop = ((minY / canvasHeight) - padFraction).coerceIn(0f, 1f)
        val nRight = ((maxX / canvasWidth) + padFraction).coerceIn(0f, 1f)
        val nBottom = ((maxY / canvasHeight) + padFraction).coerceIn(0f, 1f)
        val rect = NormalizedRect(nLeft, nTop, nRight, nBottom)
        return if (rect.isValid) rect else null
    }

    /**
     * Computes exact integer pixel crop bounds (left, top, width, height) inside a bitmap of size [bmpWidth] x [bmpHeight].
     */
    fun toPixelCropBounds(
        rect: NormalizedRect,
        bmpWidth: Int,
        bmpHeight: Int
    ): IntArray {
        val left = (rect.left * bmpWidth).toInt().coerceIn(0, (bmpWidth - 1).coerceAtLeast(0))
        val top = (rect.top * bmpHeight).toInt().coerceIn(0, (bmpHeight - 1).coerceAtLeast(0))
        val right = (rect.right * bmpWidth).toInt().coerceIn((left + 1).coerceAtMost(bmpWidth), bmpWidth)
        val bottom = (rect.bottom * bmpHeight).toInt().coerceIn((top + 1).coerceAtMost(bmpHeight), bmpHeight)
        return intArrayOf(left, top, (right - left).coerceAtLeast(1), (bottom - top).coerceAtLeast(1))
    }

    /**
     * Returns all on-screen text blocks whose screen bounding box intersects the user's circled region.
     */
    fun findTextBlocksInRect(
        blocks: List<ScreenTextBlock>,
        rect: NormalizedRect,
        screenWidth: Int,
        screenHeight: Int
    ): List<ScreenTextBlock> {
        if (blocks.isEmpty() || screenWidth <= 1 || screenHeight <= 1) return emptyList()
        val selL = rect.left * screenWidth
        val selT = rect.top * screenHeight
        val selR = rect.right * screenWidth
        val selB = rect.bottom * screenHeight

        return blocks.filter { b ->
            val overlapX = min(selR, b.right.toFloat()) - max(selL, b.left.toFloat())
            val overlapY = min(selB, b.bottom.toFloat()) - max(selT, b.top.toFloat())
            overlapX > 4f && overlapY > 4f
        }.sortedWith(compareBy<ScreenTextBlock> { it.top / 40 }.thenBy { it.left })
    }

    fun mergeSelectedTexts(blocks: List<ScreenTextBlock>): String =
        blocks.map { it.text.trim() }.filter { it.isNotBlank() }.distinct().joinToString("\n")
}
