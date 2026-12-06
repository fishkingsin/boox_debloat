package com.example.booxlockscreen.refresh

import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.example.booxlockscreen.R
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class RefreshTile : TileService() {
    private val inFlight = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var listening = false

    override fun onStartListening() {
        super.onStartListening()
        listening = true
        qsTile?.apply {
            label = getString(R.string.tile_label)
            state = Tile.STATE_INACTIVE
            updateTile()
        }
    }

    override fun onStopListening() {
        listening = false
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (!inFlight.compareAndSet(false, true)) return
        val appContext = applicationContext
        thread(name = "boox-lock-tile") {
            try {
                val generator = DashboardGenerator(appContext)
                generator.generate(Trigger.TILE)
                generator.enqueueWeatherIfStale()
            } catch (e: Exception) {
                Log.w(DashboardGenerator.TAG, "tile refresh failed", e)
            } finally {
                inFlight.set(false)
                mainHandler.post {
                    if (!listening) return@post
                    qsTile?.apply {
                        state = Tile.STATE_INACTIVE
                        updateTile()
                    }
                }
            }
        }
    }
}
