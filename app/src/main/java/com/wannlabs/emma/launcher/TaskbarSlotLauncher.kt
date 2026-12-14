package com.wannlabs.emma.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.auth.WannlabsWebViewSso
import com.wannlabs.emma.camera.EmmaCameraActivity
import com.wannlabs.emma.core.EmmaApp
import com.wannlabs.emma.core.EmmaConfig
import com.wannlabs.emma.dialer.EmmaDialerActivity
import com.wannlabs.emma.files.EmmaFilesActivity
import com.wannlabs.emma.messaging.EmmaMessagesActivity
import com.wannlabs.emma.search.EmmaSearchActivity
import com.wannlabs.emma.settings.EmmaSettingsActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Shared intent dispatcher used by the Emma Floating Taskbar overlay so any slot
 * (built-in Emma app, Wannlabs standalone app with SSO, or installed Android app)
 * launches cleanly into its dedicated task from anywhere on the phone.
 */
object TaskbarSlotLauncher {

    fun openAllAppsDrawer(context: Context) {
        val intent = Intent(context, EmmaLauncherActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EmmaLauncherActivity.EXTRA_OPEN_DRAWER, true)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openEmmaSearch(context: Context) {
        val intent = Intent(context, EmmaSearchActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun launchSlot(context: Context, slotKey: String, scope: CoroutineScope) {
        EmmaTaskbarController.recordRecentSlot(slotKey)
        when {
            slotKey == "builtin:phone" -> startNewTask(context, EmmaDialerActivity::class.java)
            slotKey == "builtin:messages" -> startNewTask(context, EmmaMessagesActivity::class.java)
            slotKey == "builtin:camera" -> startNewTask(context, EmmaCameraActivity::class.java)
            slotKey == "builtin:files" -> startNewTask(context, EmmaFilesActivity::class.java)
            slotKey == "builtin:settings" -> startNewTask(context, EmmaSettingsActivity::class.java)
            slotKey == "builtin:store" -> com.wannlabs.emma.core.WannamiaOsRuntime.openWannamiaStore(context)
            slotKey == "builtin:emma" -> startNewTask(context, MainActivity::class.java)
            slotKey == "builtin:search" -> openEmmaSearch(context)
            slotKey == "builtin:apps" -> openAllAppsDrawer(context)
            slotKey == "builtin:browser" -> {
                com.wannlabs.emma.browser.OlvieBrowserActivity.launch(context)
            }
            slotKey == "builtin:netguard" -> {
                com.wannlabs.emma.netguard.OlvieNetGuardActivity.launch(context)
            }
            slotKey.startsWith("wl:") -> launchWannlabsApp(context, slotKey.removePrefix("wl:"), scope)
            slotKey.startsWith("cmp:") -> launchComponentKey(context, slotKey.removePrefix("cmp:"))
            slotKey.startsWith("pkg:") -> launchPackage(context, slotKey.removePrefix("pkg:"))
        }
    }

    private fun startNewTask(context: Context, cls: Class<*>) {
        runCatching {
            context.startActivity(Intent(context, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun launchWannlabsApp(context: Context, key: String, scope: CoroutineScope) {
        val app = LauncherCatalog.findWannlabsApp(key) ?: return
        val pm = context.packageManager
        val nativePkg = when (app.key) {
            "mail" -> EmmaConfig.WANNLABS_MAIL_PACKAGE
            "calendar" -> EmmaConfig.WANNLABS_CALENDAR_PACKAGE
            else -> null
        }
        val nativeIntent = nativePkg?.let { pm.getLaunchIntentForPackage(it) }
        if (nativePkg != null && nativeIntent != null) {
            if (app.key == "calendar") {
                val container = EmmaApp.containerOf(context)
                if (container.authRepository.isSignedIn()) {
                    scope.launch(Dispatchers.Main) {
                        val token = withTimeoutOrNull(2_000L) {
                            runCatching { container.authRepository.getValidAccessToken() }.getOrNull()
                        } ?: container.storage.getAccessToken()
                        val ok = if (!token.isNullOrBlank()) {
                            val ssoUri = WannlabsWebViewSso.buildNativeAppSsoUri(
                                scheme = "wannlabs-calendar",
                                accessToken = token,
                                refreshToken = container.storage.getRefreshToken(),
                                expiresAtMs = container.storage.getTokenExpiresAtMs(),
                                user = container.storage.getUser()
                            )
                            val ssoIntent = Intent(Intent.ACTION_VIEW, Uri.parse(ssoUri)).apply {
                                setPackage(nativePkg)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { context.startActivity(ssoIntent); true }.getOrDefault(false)
                        } else {
                            false
                        }
                        if (!ok) {
                            nativeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { context.startActivity(nativeIntent) }
                        }
                    }
                    return
                }
            }
            nativeIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(nativeIntent) }
        } else {
            WannlabsAppActivity.launch(context, app.key, app.name, app.url)
        }
    }

    private fun launchComponentKey(context: Context, raw: String) {
        val slash = raw.indexOf('/')
        if (slash <= 0) {
            launchPackage(context, raw)
            return
        }
        val pkg = raw.substring(0, slash)
        val act = raw.substring(slash + 1)
        val main = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
            component = ComponentName(pkg, act)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }
        val ok = runCatching { context.startActivity(main); true }.getOrDefault(false)
        if (!ok) {
            val direct = Intent().apply {
                component = ComponentName(pkg, act)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (!runCatching { context.startActivity(direct); true }.getOrDefault(false)) {
                launchPackage(context, pkg)
            }
        }
    }

    private fun launchPackage(context: Context, pkg: String) {
        context.packageManager.getLaunchIntentForPackage(pkg)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(it) }
        }
    }
}
