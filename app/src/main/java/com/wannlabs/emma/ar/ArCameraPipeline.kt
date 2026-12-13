package com.wannlabs.emma.ar

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.wannlabs.emma.camera.CameraHelpers
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Real-time CameraX Y-plane visual analyzer & fast JPEG frame compressor for Emma AR.
 * Samples luminance contrast & motion delta to drive live Scouter energy readouts
 * and opportunistic ZXing QR hints without allocating heavy per-frame bitmaps.
 */
class ArFrameAnalyzer(
    private val onLocalEnergySample: (Long) -> Unit,
    private val onQrDetected: (String) -> Unit
) : ImageAnalysis.Analyzer {

    private var lastSampleMs = 0L
    private var lastQrMs = 0L
    private var prevMeanLuma = -1f

    override fun analyze(image: ImageProxy) {
        val now = System.currentTimeMillis()
        try {
            if (now - lastSampleMs >= 260L) {
                lastSampleMs = now
                val plane = image.planes.firstOrNull()
                if (plane != null) {
                    val buf = plane.buffer
                    val total = buf.remaining()
                    if (total > 0) {
                        val step = (total / 1024).coerceAtLeast(1)
                        var sum = 0.0
                        var sumSq = 0.0
                        var count = 0
                        var idx = 0
                        while (idx < total) {
                            val v = (buf.get(idx).toInt() and 0xFF).toDouble()
                            sum += v
                            sumSq += v * v
                            count++
                            idx += step
                        }
                        if (count > 0) {
                            val mean = (sum / count).toFloat()
                            val variance = ((sumSq / count) - (mean * mean)).coerceAtLeast(0.0)
                            val std = sqrt(variance).toFloat()
                            val motion = if (prevMeanLuma >= 0f) abs(mean - prevMeanLuma) * 3.5f else 6f
                            prevMeanLuma = mean
                            val estPower = ArVisionParsers.estimateLocalPowerLevel(mean, std, motion)
                            onLocalEnergySample(estPower)
                        }
                    }
                }
            }

            if (now - lastQrMs >= 900L && image.planes.isNotEmpty()) {
                lastQrMs = now
                val yPlane = image.planes[0]
                val yBuf = yPlane.buffer
                yBuf.rewind()
                val bytes = ByteArray(yBuf.remaining())
                yBuf.get(bytes)
                val decoded = CameraHelpers.decodeQrFromYPlane(bytes, image.width, image.height)
                if (!decoded.isNullOrBlank()) {
                    onQrDetected(decoded)
                }
            }
        } catch (_: Throwable) {
            // Keep camera stream resilient across OEM ImageProxy quirks
        } finally {
            image.close()
        }
    }

    companion object {
        /**
         * Scales a PreviewView Bitmap cleanly to <= maxEdge px and encodes compact JPEG bytes
         * for low-latency multimodal Emma Vision uploads.
         */
        fun encodeBitmapToJpegBytes(
            bitmap: Bitmap,
            maxEdge: Int = 768,
            quality: Int = 76
        ): ByteArray {
            val w = bitmap.width.coerceAtLeast(1)
            val h = bitmap.height.coerceAtLeast(1)
            val largest = maxOf(w, h)
            val scaled = if (largest > maxEdge) {
                val scale = maxEdge.toFloat() / largest.toFloat()
                val m = Matrix().apply { postScale(scale, scale) }
                Bitmap.createBitmap(bitmap, 0, 0, w, h, m, true)
            } else {
                bitmap
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (scaled !== bitmap) {
                scaled.recycle()
            }
            return out.toByteArray()
        }
    }
}
