package com.darwishtech.caller

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.darwishtech.caller.ui.AppTheme
import com.darwishtech.caller.ui.FakeCallScreen
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * A pretend call, to get out of a situation politely. Nothing is dialled. The service only waits, and
 * Android allows this kind three minutes, so the longest wait has to stay under that.
 */
class FakeCallService : Service() {
    private var waiting: Job? = null
    private var awake: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val name = intent?.getStringExtra(NAME)
        val seconds = intent?.getIntExtra(SECONDS, 0) ?: 0
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "المكالمة الوهمية", NotificationManager.IMPORTANCE_LOW))
        val note = Notification.Builder(this, CHANNEL).setSmallIcon(android.R.drawable.ic_menu_recent_history).setContentTitle("شغال لثواني").build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE) else startForeground(1, note)
        if (name == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        release()
        // Without this the wait would stretch while the phone sleeps in a pocket.
        awake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "meen:fake-call").apply { acquire((seconds + 10) * 1000L) }
        pending = true
        waiting = (application as CallerApp).scope.launch {
            delay(seconds * 1000L)
            startActivity(Intent(this@FakeCallService, FakeCallActivity::class.java).putExtra(NAME, name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            delay(1_000) // Stay until the screen is up.
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int) = stopSelf()

    override fun onDestroy() = release()

    private fun release() {
        waiting?.cancel()
        awake?.takeIf { it.isHeld }?.release()
        pending = false
    }

    companion object {
        const val NAME = "name"
        private const val SECONDS = "seconds"
        private const val CHANNEL = "fake-call"

        var pending by mutableStateOf(false); private set

        fun start(context: Context, name: String, seconds: Int) {
            context.startForegroundService(Intent(context, FakeCallService::class.java).putExtra(NAME, name).putExtra(SECONDS, seconds))
        }

        fun cancel(context: Context) {
            context.stopService(Intent(context, FakeCallService::class.java))
        }
    }
}

class FakeCallActivity : ComponentActivity() {
    private var ringtone: Ringtone? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        if (savedInstanceState == null) ringtone = RingtoneManager.getRingtone(this, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE))?.apply {
            audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build()
            isLooping = true
            play()
        }
        val name = intent.getStringExtra(FakeCallService.NAME).orEmpty()
        setContent { AppTheme { FakeCallScreen(name, onAnswer = ::quiet, onEnd = ::finish) } }
    }

    private fun quiet() {
        ringtone?.stop()
        ringtone = null
    }

    override fun onDestroy() {
        quiet()
        super.onDestroy()
    }
}
