package com.wannlabs.emma.assistant

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.wannlabs.emma.accessibility.EmmaAccessibilityService

/**
 * Android Quick Settings Tile ("Ask Olvie") so you can summon the Emma overlay
 * from the notification shade on any phone regardless of default assistant settings.
 */
class EmmaTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = "Ask Olvie"
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        EmmaAccessibilityService.instance?.let { svc ->
            ScreenContextHolder.updateScreenContext(svc.captureLiveScreenContext())
        }
        val intent = Intent(this, AssistantOverlayActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(AssistantOverlayActivity.EXTRA_AUTO_LISTEN, true)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                1001,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
