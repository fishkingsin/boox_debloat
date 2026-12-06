package com.example.booxlockscreen.screensaver

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import java.io.File

object BooxScreensaver {
    const val ACTION = "onyx.action.SCREENSAVER"
    const val TYPE_FIXED_IMAGE = 16

    fun register(context: Context, file: File): Boolean {
        val intent = Intent(ACTION)
        intent.putExtra("type", TYPE_FIXED_IMAGE)
        intent.putExtra("file", file.absolutePath)
        intent.putExtra("show_result_hint", false)
        return try {
            context.sendBroadcast(intent)
            true
        } catch (e: SecurityException) {
            false
        } catch (e: ActivityNotFoundException) {
            false
        }
    }
}
