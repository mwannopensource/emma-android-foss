package com.wannlabs.emma.camera

import android.provider.MediaStore
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

enum class CameraCaptureMode(val label: String) {
    PHOTO("Photo"),
    VIDEO("Video"),
    QR_SCAN("QR / Scan"),
    ASK_EMMA("Ask Olvie")
}

enum class CameraFlashSetting(val label: String) {
    AUTO("Auto"),
    ON("On"),
    OFF("Off")
}

enum class CameraTimerOption(val seconds: Int, val label: String) {
    OFF(0, "Off"),
    THREE_SEC(3, "3s"),
    TEN_SEC(10, "10s");

    fun next(): CameraTimerOption = when (this) {
        OFF -> THREE_SEC
        THREE_SEC -> TEN_SEC
        TEN_SEC -> OFF
    }
}

enum class CameraIntentKind {
    STANDALONE,
    STILL_CAMERA,
    VIDEO_CAMERA,
    EXTERNAL_IMAGE_CAPTURE,
    EXTERNAL_VIDEO_CAPTURE,
    SECURE_LOCKSCREEN
}

enum class QrPayloadKind {
    URL,
    WIFI,
    EMAIL,
    PHONE,
    TEXT
}

/**
 * Pure, unit-testable camera helpers for Emma Camera.
 */
object CameraHelpers {

    fun resolveIntentKind(action: String?): CameraIntentKind = when (action) {
        MediaStore.ACTION_IMAGE_CAPTURE -> CameraIntentKind.EXTERNAL_IMAGE_CAPTURE
        MediaStore.ACTION_IMAGE_CAPTURE_SECURE -> CameraIntentKind.EXTERNAL_IMAGE_CAPTURE
        MediaStore.ACTION_VIDEO_CAPTURE -> CameraIntentKind.EXTERNAL_VIDEO_CAPTURE
        MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE -> CameraIntentKind.SECURE_LOCKSCREEN
        MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA -> CameraIntentKind.STILL_CAMERA
        MediaStore.INTENT_ACTION_VIDEO_CAMERA -> CameraIntentKind.VIDEO_CAMERA
        else -> CameraIntentKind.STANDALONE
    }

    fun initialModeForIntent(kind: CameraIntentKind): CameraCaptureMode = when (kind) {
        CameraIntentKind.VIDEO_CAMERA,
        CameraIntentKind.EXTERNAL_VIDEO_CAPTURE -> CameraCaptureMode.VIDEO
        else -> CameraCaptureMode.PHOTO
    }

    /**
     * Generates clean zoom pill buttons (e.g., 0.6x, 1x, 2x, 5x) strictly clamped to camera hardware limits.
     */
    fun computeZoomStops(minZoom: Float, maxZoom: Float): List<Float> {
        val safeMin = minZoom.coerceAtLeast(0.5f)
        val safeMax = maxZoom.coerceAtLeast(safeMin)
        val stops = mutableListOf<Float>()
        if (safeMin < 0.85f) stops.add((safeMin * 10f).toInt() / 10f)
        if (1.0f in safeMin..safeMax) stops.add(1.0f)
        if (2.0f <= safeMax) stops.add(2.0f)
        if (5.0f <= safeMax) stops.add(5.0f)
        else if (3.0f <= safeMax && stops.none { abs(it - 3.0f) < 0.2f }) stops.add(3.0f)
        return stops.distinct().ifEmpty { listOf(1.0f) }
    }

    fun formatZoomLabel(zoom: Float): String {
        val rounded = (zoom * 10f).toInt() / 10f
        return if (abs(rounded - rounded.toInt()) < 0.05f) "${rounded.toInt()}x" else "${rounded}x"
    }

    fun formatRecordingDuration(totalSeconds: Long): String {
        val safe = totalSeconds.coerceAtLeast(0L)
        val hrs = safe / 3600L
        val mins = (safe % 3600L) / 60L
        val secs = safe % 60L
        return if (hrs > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun buildMediaFilename(prefix: String, extension: String, timestampMs: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(timestampMs))
        val cleanExt = extension.trimStart('.')
        return "${prefix}_$stamp.$cleanExt"
    }

    fun classifyQrPayload(raw: String): QrPayloadKind {
        val t = raw.trim()
        return when {
            t.startsWith("https://", ignoreCase = true) || t.startsWith("http://", ignoreCase = true) -> QrPayloadKind.URL
            t.startsWith("WIFI:", ignoreCase = true) -> QrPayloadKind.WIFI
            t.startsWith("mailto:", ignoreCase = true) -> QrPayloadKind.EMAIL
            t.startsWith("tel:", ignoreCase = true) -> QrPayloadKind.PHONE
            else -> QrPayloadKind.TEXT
        }
    }

    private val qrHints: Map<DecodeHintType, Any> = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(
            BarcodeFormat.QR_CODE,
            BarcodeFormat.EAN_13,
            BarcodeFormat.EAN_8,
            BarcodeFormat.UPC_A,
            BarcodeFormat.CODE_128,
            BarcodeFormat.CODE_39,
            BarcodeFormat.PDF_417,
            BarcodeFormat.DATA_MATRIX
        ),
        DecodeHintType.TRY_HARDER to false
    )

    fun decodeQrFromYPlane(yBytes: ByteArray, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || yBytes.size < width * height) return null
        return runCatching {
            val source = PlanarYUVLuminanceSource(
                yBytes,
                width,
                height,
                0,
                0,
                width,
                height,
                false
            )
            val bitmap = BinaryBitmap(HybridBinarizer(source))
            val reader = MultiFormatReader().apply { setHints(qrHints) }
            reader.decodeWithState(bitmap).text?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }
}
