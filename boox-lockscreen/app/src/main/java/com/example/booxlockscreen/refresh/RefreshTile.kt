package com.example.booxlockscreen.refresh

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.example.booxlockscreen.R
import kotlin.concurrent.thread

class RefreshTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            label = getString(R.string.tile_label)
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val appContext = applicationContext
        thread(name = "boox-lock-tile") {
            try {
                val generator = DashboardGenerator(appContext)
                generator.generate(Trigger.TILE)
                generator.enqueueWeatherIfStale()
            } catch (e: Exception) {
                Log.w(DashboardGenerator.TAG, "tile refresh failed", e)
            } finally {
                qsTile?.apply {
                    state = Tile.STATE_INACTIVE
                    updateTile()
                }
            }
        }
    }
}
