package com.darwishtech.caller

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.ServiceCompat

/**
 * Runs only while a caller is being looked up. The system lets go of [CallerService] as soon as it
 * answers, and from then on battery saver, data saver and sleep cut the app off the network, even
 * with the card on the screen. A foreground service keeps it connected. Use from the main thread only.
 */
class LookupService : Service() {
    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channel = NotificationChannel(CHANNEL, "البحث عن المتصل", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val notification = Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_mark).setContentTitle("بندوّر على المتصل").build()
        ServiceCompat.startForeground(this, NOTIFICATION, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE)
        running = this
        if (lookups == 0) stopSelf()
        return START_NOT_STICKY
    }

    /** The system allows about three minutes, far more than a phone rings. */
    override fun onTimeout(startId: Int) = stopSelf()

    override fun onDestroy() {
        running = null
    }

    companion object {
        private const val CHANNEL = "lookup"
        private const val NOTIFICATION = 1
        private var lookups = 0
        private var running: LookupService? = null

        /** Call again before each try: Android refuses until the card is really on the screen. */
        fun start(context: Context) {
            if (running != null) return
            try {
                context.startForegroundService(Intent(context, LookupService::class.java))
            } catch (_: IllegalStateException) {
                // Not allowed right now. The lookup still works whenever the phone is not saving power.
            }
        }

        suspend fun <T> during(lookup: suspend () -> T): T {
            lookups++
            try {
                return lookup()
            } finally {
                // A service that is still starting stops itself: stopping it from here would crash the app.
                if (--lookups == 0) running?.stopSelf()
            }
        }
    }
}
