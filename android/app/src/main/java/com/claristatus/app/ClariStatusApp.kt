package com.claristatus.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

/**
 * Extends CapCraft's Application so the editor engine (UniFFI/Rust init,
 * TMPDIR/HOME setup, onTrimMemory) starts exactly as upstream expects;
 * CapCraft's MainActivity casts `application as CapCraftApplication`.
 * Engine init is lazy (first editor open), so quick convert + post pays
 * nothing for the editor.
 */
class ClariStatusApp : io.github.artcraftandroid.capcraft.CapCraftApplication() {

    companion object {
        const val NOTIFICATION_CHANNEL_ID = "claristatus_processing_channel"
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = getString(R.string.channel_name)
            val descriptionText = getString(R.string.channel_description)
            val importance = NotificationManager.IMPORTANCE_LOW
            val channel = NotificationChannel(NOTIFICATION_CHANNEL_ID, name, importance).apply {
                description = descriptionText
                setShowBadge(false)
            }
            val notificationManager = getSystemService(NotificationManager::class.java)
            notificationManager?.createNotificationChannel(channel)
        }
    }
}
