package com.wannlabs.emma.assistant

import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import com.wannlabs.emma.accessibility.EmmaAccessibilityService
import com.wannlabs.emma.core.ScreenContext
import com.wannlabs.emma.search.EmmaCircleSearchActivity

/**
 * Registers Emma as an official Android Digital Assistant selectable in
 * Settings -> Apps -> Default apps -> Digital assistant app.
 */
class EmmaVoiceInteractionService : VoiceInteractionService() {
    override fun onReady() {
        super.onReady()
    }
}

class EmmaVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        EmmaVoiceInteractionSession(this)
}

/**
 * Minimal RecognitionService declaration required by Android OEMs (Samsung, Pixel, OnePlus)
 * before listing a custom VoiceInteractionService in the Default Assistant picker.
 */
class EmmaRecognitionService : RecognitionService() {
    override fun onStartListening(recognizerIntent: Intent?, listener: Callback?) {
        listener?.readyForSpeech(Bundle())
    }

    override fun onCancel(listener: Callback?) {}
    override fun onStopListening(listener: Callback?) {}
}

class EmmaVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var gotScreenshot = false
    private var gotAssist = false
    private var hidePosted = false

    private val finishSessionRunnable = Runnable {
        if (!hidePosted) {
            hidePosted = true
            runCatching { hide() }
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        gotScreenshot = false
        gotAssist = false
        hidePosted = false
        ScreenContextHolder.clearScreenContext()
        ScreenContextHolder.updateScreenTextBlocks(emptyList())

        // If AccessibilityService is active, grab live screen text & bitmap right away as fast backup
        EmmaAccessibilityService.instance?.let { svc ->
            runCatching { ScreenContextHolder.updateScreenContext(svc.captureLiveScreenContext()) }
            svc.captureScreenBitmap { bmp ->
                if (bmp != null && !gotScreenshot) {
                    ScreenContextHolder.attachScreenshot(context, bmp)
                }
            }
        }

        // Launch Emma Circle to Search & OCR immediately (overlay listens reactively as screenshot arrives)
        val intent = Intent(context, EmmaCircleSearchActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            putExtra(EmmaCircleSearchActivity.EXTRA_FROM_ASSIST, true)
        }
        runCatching { context.startActivity(intent) }

        // Keep session alive briefly (~700ms max) so Android finishes delivering onHandleScreenshot & onHandleAssist!
        mainHandler.removeCallbacks(finishSessionRunnable)
        mainHandler.postDelayed(finishSessionRunnable, 700L)
    }

    private fun maybeFinishSession() {
        if (gotScreenshot && gotAssist && !hidePosted) {
            mainHandler.removeCallbacks(finishSessionRunnable)
            hidePosted = true
            runCatching { hide() }
        }
    }

    override fun onHandleAssist(state: AssistState) {
        super.onHandleAssist(state)
        processAssistData(state.assistStructure, state.assistContent)
        gotAssist = true
        maybeFinishSession()
    }

    @Deprecated("Deprecated in Java")
    override fun onHandleAssist(data: Bundle?, structure: AssistStructure?, content: AssistContent?) {
        super.onHandleAssist(data, structure, content)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            processAssistData(structure, content)
            gotAssist = true
            maybeFinishSession()
        }
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        if (screenshot != null) {
            ScreenContextHolder.attachScreenshot(context, screenshot)
        }
        gotScreenshot = true
        maybeFinishSession()
    }

    override fun onHide() {
        mainHandler.removeCallbacks(finishSessionRunnable)
        super.onHide()
    }

    private fun processAssistData(structure: AssistStructure?, content: AssistContent?) {
        val texts = mutableListOf<String>()
        val blocks = mutableListOf<ScreenTextBlock>()
        var pkg = ""

        if (structure != null) {
            pkg = structure.activityComponent?.packageName.orEmpty()
            for (w in 0 until structure.windowNodeCount) {
                val win = structure.getWindowNodeAt(w)
                extractViewNodeText(win.rootViewNode, texts, blocks, win.left, win.top, 0)
            }
        }

        val appLabel = if (pkg.isNotBlank()) {
            runCatching {
                val ai = context.packageManager.getApplicationInfo(pkg, 0)
                context.packageManager.getApplicationLabel(ai).toString()
            }.getOrDefault(pkg)
        } else {
            ""
        }

        val webUrl = content?.webUri?.toString().orEmpty()
        val prev = ScreenContextHolder.screenContext.value
        ScreenContextHolder.updateScreenTextBlocks(blocks)
        ScreenContextHolder.updateScreenContext(
            ScreenContext(
                packageName = pkg,
                appLabel = appLabel,
                webUrl = webUrl,
                extractedText = texts.distinct().joinToString(" | ").take(1800),
                screenshotPath = prev?.screenshotPath
            )
        )
    }

    private fun extractViewNodeText(
        node: AssistStructure.ViewNode?,
        out: MutableList<String>,
        blocks: MutableList<ScreenTextBlock>,
        offsetX: Int,
        offsetY: Int,
        depth: Int
    ) {
        if (node == null || depth > 24 || out.size >= 110) return
        val absLeft = offsetX + node.left
        val absTop = offsetY + node.top
        val absRight = absLeft + node.width
        val absBottom = absTop + node.height

        val txt = node.text?.toString()?.trim().orEmpty()
        if (txt.isNotBlank() && txt.length > 1) {
            out.add(txt.take(240))
            if (node.width > 12 && node.height > 12 && blocks.size < 120) {
                blocks.add(ScreenTextBlock(txt.take(300), absLeft, absTop, absRight, absBottom))
            }
        }
        val desc = node.contentDescription?.toString()?.trim().orEmpty()
        if (desc.isNotBlank() && desc != txt) {
            out.add(desc.take(160))
            if (txt.isBlank() && node.width > 12 && node.height > 12 && blocks.size < 120) {
                blocks.add(ScreenTextBlock(desc.take(220), absLeft, absTop, absRight, absBottom))
            }
        }
        val childBaseX = absLeft - node.scrollX
        val childBaseY = absTop - node.scrollY
        for (i in 0 until node.childCount) {
            extractViewNodeText(node.getChildAt(i), out, blocks, childBaseX, childBaseY, depth + 1)
        }
    }
}
