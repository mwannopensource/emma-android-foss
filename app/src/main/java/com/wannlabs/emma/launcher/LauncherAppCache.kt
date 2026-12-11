package com.wannlabs.emma.launcher

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Process-wide cached catalog of installed launcher activities & pre-scaled 96x96 icons.
 * Prevents Emma Home Launcher from decoding 200+ uncompressed Bitmaps on every Home press /
 * Pixel Fold unfold, eliminating memory spikes, UI stutters, and OOM black-screen crashes.
 */
object LauncherAppCache {
    private val mutex = Mutex()

    @Volatile
    private var cachedApps: List<InstalledLauncherApp> = emptyList()

    @Volatile
    private var dirty: Boolean = true

    fun markDirty() {
        dirty = true
    }

    fun peek(): List<InstalledLauncherApp> = cachedApps

    suspend fun getOrLoad(context: Context, forceReload: Boolean = false): List<InstalledLauncherApp> {
        if (!forceReload && !dirty && cachedApps.isNotEmpty()) {
            return cachedApps
        }
        return mutex.withLock {
            if (!forceReload && !dirty && cachedApps.isNotEmpty()) {
                return@withLock cachedApps
            }
            val loaded = withContext(Dispatchers.IO) {
                val pm = context.applicationContext.packageManager
                val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                runCatching {
                    pm.queryIntentActivities(mainIntent, 0)
                        .mapNotNull { ri ->
                            val pkg = ri.activityInfo?.packageName ?: return@mapNotNull null
                            val act = ri.activityInfo?.name ?: return@mapNotNull null
                            val label = runCatching { ri.loadLabel(pm)?.toString()?.trim().orEmpty() }.getOrDefault("")
                            if (label.isBlank()) return@mapNotNull null
                            val icon = runCatching {
                                ri.loadIcon(pm)?.toBitmap(96, 96)?.asImageBitmap()
                            }.getOrNull()
                            InstalledLauncherApp(pkg, act, label, icon)
                        }
                        .distinctBy { "${it.packageName}:${it.activityName}" }
                        .sortedBy { it.label.lowercase() }
                }.getOrDefault(cachedApps)
            }
            cachedApps = loaded
            dirty = false
            loaded
        }
    }
}
