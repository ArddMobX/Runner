package com.runner.app.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.runner.app.ui.OverlayActivity
import com.runner.app.util.tr

/**
 * Плитка быстрых настроек Android (Quick Settings Tile).
 * Позволяет вызвать плавающего ассистента Runner из любого приложения в один тап.
 */
class RunnerTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = tr("Спросить Runner", "Ask Runner")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = tr("Ассистент", "Assistant")
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val launch = {
            val intent = Intent(this, OverlayActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(OverlayActivity.EXTRA_AUTO_SCREENSHOT, true)
            }
            OverlayActivity.markInternalIntent(intent)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                launchLegacy(intent)
            }
        }

        if (isLocked) {
            unlockAndRun(launch)
        } else {
            launch()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun launchLegacy(intent: Intent) {
        startActivityAndCollapse(intent)
    }
}
