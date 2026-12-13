package com.wannlabs.emma.settings

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.view.Gravity
import android.view.PixelCopy
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.wannlabs.emma.accessibility.EmmaAccessibilityService
import com.wannlabs.emma.assistant.ScreenContextHolder
import com.wannlabs.emma.files.EmmaFilesActivity
import com.wannlabs.emma.search.EmmaCircleSearchActivity
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot

/**
 * Pure JVM-testable double-tap detector & native Android screenshot overlay classifier.
 */
object EmmaScreenshotHelper {
    const val MAX_DOUBLE_TAP_MS = 380L
    const val MIN_DOUBLE_TAP_MS = 35L

    fun isDoubleTap(
        firstTapMs: Long,
        secondTapMs: Long,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        maxSlopPx: Float
    ): Boolean {
        val dt = secondTapMs - firstTapMs
        if (dt !in MIN_DOUBLE_TAP_MS..MAX_DOUBLE_TAP_MS) return false
        return hypot((x2 - x1).toDouble(), (y2 - y1).toDouble()) <= maxSlopPx
    }

    fun isNativeScreenshotOverlay(
        packageName: String?,
        className: String?,
        nodeHintsJoined: String
    ): Boolean {
        if (!packageName.equals("com.android.systemui", ignoreCase = true) &&
            !packageName.equals("com.google.android.markup", ignoreCase = true)
        ) {
            return false
        }
        val hay = "${className.orEmpty()} $nodeHintsJoined".lowercase(Locale.US)
        return hay.contains("screenshot_preview") ||
            hay.contains("global_screenshot") ||
            hay.contains("screenshot_dismiss") ||
            hay.contains("screenshot_container") ||
            hay.contains("longscreenshotactivity") ||
            hay.contains("screenshotactivity") ||
            hay.contains("edit screenshot") ||
            hay.contains("capture more")
    }

    fun buildScreenshotFilename(nowMs: Long = System.currentTimeMillis()): String {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date(nowMs))
        return "Emma_Screenshot_$stamp.png"
    }
}

/**
 * Native Emma Screenshot Engine replacing Android's built-in screenshot tool.
 * Captures the live screen via AccessibilityService.takeScreenshot (over any app) or
 * PixelCopy (inside Emma activities), saves directly to Pictures/Screenshots via MediaStore,
 * and shows Emma's sleek floating preview card (Share · OCR/Circle · Files · Delete).
 */
object EmmaScreenshotManager {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var lastCaptureMs: Long = 0L

    private var activePreviewView: View? = null
    private var dismissRunnable: Runnable? = null

    fun captureAndSave(context: Context, delayMs: Long = 0L) {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        if (now - lastCaptureMs < 900L) return
        lastCaptureMs = now

        val trigger = Runnable {
            val svc = EmmaAccessibilityService.instance
            if (svc != null) {
                svc.captureScreenBitmap { bmp ->
                    if (bmp != null) {
                        saveAndShowPreview(appCtx, bmp)
                    } else {
                        mainHandler.post {
                            Toast.makeText(appCtx, "Could not capture screen right now.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            } else {
                mainHandler.post {
                    Toast.makeText(
                        appCtx,
                        "Enable 'Olvie UI Agent' in Accessibility once so double-tap screenshots work over every app.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
        if (delayMs > 0L) mainHandler.postDelayed(trigger, delayMs) else mainHandler.post(trigger)
    }

    fun captureFromActivity(activity: Activity) {
        val svc = EmmaAccessibilityService.instance
        if (svc != null) {
            captureAndSave(activity.applicationContext)
            return
        }
        val now = System.currentTimeMillis()
        if (now - lastCaptureMs < 900L) return
        lastCaptureMs = now

        val decor = activity.window?.decorView
        val w = decor?.width ?: 0
        val h = decor?.height ?: 0
        if (w <= 10 || h <= 10) return
        val bmp = runCatching { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }.getOrNull() ?: return
        runCatching {
            PixelCopy.request(
                activity.window,
                bmp,
                { result ->
                    if (result == PixelCopy.SUCCESS) {
                        saveAndShowPreview(activity.applicationContext, bmp)
                    }
                },
                mainHandler
            )
        }
    }

    private fun saveAndShowPreview(context: Context, bitmap: Bitmap) {
        Thread {
            val savedUri = saveBitmapToGallery(context, bitmap)
            mainHandler.post {
                if (savedUri != null) {
                    showFloatingPreviewCard(context, bitmap, savedUri)
                } else {
                    Toast.makeText(context, "Screenshot failed to save.", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    private fun saveBitmapToGallery(context: Context, bitmap: Bitmap): Uri? {
        val fileName = EmmaScreenshotHelper.buildScreenshotFilename()
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Screenshots")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return null
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } else {
                @Suppress("DEPRECATION")
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                    "Screenshots"
                ).apply { mkdirs() }
                val outFile = File(dir, fileName)
                FileOutputStream(outFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                Uri.fromFile(outFile)
            }
        }.getOrNull()
    }

    private fun showFloatingPreviewCard(baseContext: Context, bitmap: Bitmap, uri: Uri) {
        val context = com.wannlabs.emma.core.OverlayWindowHelper.createOverlayContext(baseContext)
        val wm = com.wannlabs.emma.core.OverlayWindowHelper.windowManagerOf(context)
        if (wm == null || !Settings.canDrawOverlays(context)) {
            Toast.makeText(baseContext, "Screenshot saved by Olvie", Toast.LENGTH_SHORT).show()
            return
        }
        dismissPreview(wm)

        val d = context.resources.displayMetrics.density
        val dp = { v: Int -> (v * d).toInt() }

        // Downscale preview thumbnail so we never pin a ~16MB full-resolution Pixel Fold Bitmap in WindowManager
        val thumbBitmap = runCatching {
            val maxDim = dp(96).coerceAtLeast(120)
            val ratio = minOf(maxDim.toFloat() / bitmap.width.coerceAtLeast(1), maxDim.toFloat() / bitmap.height.coerceAtLeast(1), 1f)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        }.getOrNull() ?: bitmap

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(10), dp(12), dp(10))
            elevation = dp(12).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(20).toFloat()
                setColor(Color.parseColor("#F2151311"))
                setStroke(dp(1), Color.parseColor("#AAFF7A3D"))
            }
        }

        val thumb = ImageView(context).apply {
            setImageBitmap(thumbBitmap)
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(10).toFloat()
            }
            clipToOutline = true
        }
        card.addView(thumb, LinearLayout.LayoutParams(dp(44), dp(72)).apply { marginEnd = dp(10) })

        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val title = TextView(context).apply {
            text = "Screenshot saved · Olvie"
            textSize = 13f
            setTextColor(Color.parseColor("#F5F2EE"))
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        col.addView(title)

        val actionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(7), 0, 0)
        }

        fun makeChip(label: String, bgHex: String, fgHex: String, onClick: () -> Unit): TextView =
            TextView(context).apply {
                text = label
                textSize = 11.5f
                setTextColor(Color.parseColor(fgHex))
                setTypeface(null, android.graphics.Typeface.BOLD)
                setPadding(dp(10), dp(5), dp(10), dp(5))
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(999).toFloat()
                    setColor(Color.parseColor(bgHex))
                }
                setOnClickListener {
                    dismissPreview(wm)
                    onClick()
                }
            }

        actionsRow.addView(
            makeChip("OCR", "#33FF7A3D", "#FFFFA54C") {
                ScreenContextHolder.attachScreenshot(context, bitmap)
                runCatching {
                    context.startActivity(
                        Intent(context, EmmaCircleSearchActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    )
                }
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(6)
            }
        )
        actionsRow.addView(
            makeChip("Share", "#332DD4BF", "#FF2DD4BF") {
                runCatching {
                    val share = Intent(Intent.ACTION_SEND).apply {
                        type = "image/png"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(
                        Intent.createChooser(share, "Share screenshot")
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(6)
            }
        )
        actionsRow.addView(
            makeChip("Files", "#26FFFFFF", "#FFF5F2EE") {
                runCatching {
                    context.startActivity(
                        Intent(context, EmmaFilesActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                marginEnd = dp(6)
            }
        )
        actionsRow.addView(
            makeChip("Delete", "#33EF4444", "#FFF87171") {
                runCatching { context.contentResolver.delete(uri, null, null) }
                Toast.makeText(context, "Screenshot deleted", Toast.LENGTH_SHORT).show()
            }
        )
        col.addView(actionsRow)
        card.addView(col)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            x = dp(14)
            y = dp(96)
        }

        runCatching {
            wm.addView(card, params)
            activePreviewView = card
            val r = Runnable { dismissPreview(wm) }
            dismissRunnable = r
            mainHandler.postDelayed(r, 4_500L)
        }
    }

    private fun dismissPreview(wm: WindowManager) {
        dismissRunnable?.let { mainHandler.removeCallbacks(it) }
        dismissRunnable = null
        activePreviewView?.let { v ->
            runCatching { wm.removeView(v) }
        }
        activePreviewView = null
    }
}
