package com.wannlabs.emma.assistant

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.wannlabs.emma.core.ScreenContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.FileOutputStream

data class SharedPayload(
    val text: String? = null,
    val uri: Uri? = null,
    val mimeType: String? = null,
    val fileName: String? = null
)

data class ScreenTextBlock(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

/**
 * Ephemeral in-memory bridge carrying AssistStructure / screenshot context from
 * VoiceInteractionSession (or AccessibilityService) and Share intents into the UI.
 */
object ScreenContextHolder {
    private val _screenContext = MutableStateFlow<ScreenContext?>(null)
    val screenContext: StateFlow<ScreenContext?> = _screenContext.asStateFlow()

    private val _screenTextBlocks = MutableStateFlow<List<ScreenTextBlock>>(emptyList())
    val screenTextBlocks: StateFlow<List<ScreenTextBlock>> = _screenTextBlocks.asStateFlow()

    private val _sharedPayload = MutableStateFlow<SharedPayload?>(null)
    val sharedPayload: StateFlow<SharedPayload?> = _sharedPayload.asStateFlow()

    fun updateScreenContext(ctx: ScreenContext) {
        _screenContext.value = ctx
    }

    fun updateScreenTextBlocks(blocks: List<ScreenTextBlock>) {
        _screenTextBlocks.value = blocks
    }

    fun attachScreenshot(context: Context, bitmap: Bitmap) {
        runCatching {
            val dir = File(context.cacheDir, "camera").apply { mkdirs() }
            val file = File(dir, "assist_screen_${System.currentTimeMillis()}.jpg")
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
            }
            val cur = _screenContext.value ?: ScreenContext()
            _screenContext.value = cur.copy(screenshotPath = file.absolutePath)
        }
    }

    fun clearScreenContext() {
        _screenContext.value?.screenshotPath?.let { path ->
            runCatching { File(path).delete() }
        }
        _screenContext.value = null
    }

    fun setSharedPayload(payload: SharedPayload?) {
        _sharedPayload.value = payload
    }

    fun consumeSharedPayload(): SharedPayload? {
        val current = _sharedPayload.value
        _sharedPayload.value = null
        return current
    }
}
