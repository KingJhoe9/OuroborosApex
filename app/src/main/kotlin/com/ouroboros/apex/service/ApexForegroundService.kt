package com.ouroboros.apex.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import com.ouroboros.apex.MainActivity
import com.ouroboros.apex.R
import com.ouroboros.apex.core.OuroborosOrchestrator
import com.ouroboros.apex.hardware.AudioBeamformer
import com.ouroboros.apex.hardware.NavigationMonitor
import com.ouroboros.apex.market.MarketDataManager
import com.ouroboros.apex.memory.ReflectionLoop

/**
 * ApexForegroundService — persistent foreground service.
 * Keeps AudioBeamformer, MarketData, and NavigationMonitor alive.
 */
class ApexForegroundService : LifecycleService() {

    companion object {
        private const val TAG = "ApexService"
        private const val NOTIF_ID = 1001
    }

    private lateinit var audioBeamformer: AudioBeamformer
    private lateinit var navigationMonitor: NavigationMonitor

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "ApexForegroundService starting.")

        audioBeamformer = AudioBeamformer(this).apply {
            onTranscript = { text, conf ->
                Log.d(TAG, "Transcript: $text (conf=$conf)")
            }
            init("en")
        }

        navigationMonitor = NavigationMonitor(this).apply { init() }
        MarketDataManager.startPolling()
        ReflectionLoop.schedule(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        startForeground(NOTIF_ID, buildNotification())
        audioBeamformer.startListening()
        Log.i(TAG, "Foreground service active.")
        return START_STICKY
    }

    override fun onDestroy() {
        audioBeamformer.stopListening()
        navigationMonitor.stopTracking()
        MarketDataManager.stopPolling()
        Log.i(TAG, "ApexForegroundService destroyed — will restart.")
        super.onDestroy()
    }

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    private fun buildNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pi = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)

        return NotificationCompat.Builder(this, getString(R.string.notification_channel_id))
            .setContentTitle(getString(R.string.notification_foreground_title))
            .setContentText(getString(R.string.notification_foreground_text))
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .build()
    }
}
