package com.ouroboros.apex

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import android.util.Log
import com.ouroboros.apex.core.ApiHive
import com.ouroboros.apex.core.EgoEngine
import com.ouroboros.apex.memory.SynapseMemory

/**
 * ╔═══════════════════════════════════════════════════╗
 * ║  OUROBOROS APEX — Application Entry Point        ║
 * ║  Initialises all sovereign systems on boot.      ║
 * ╚═══════════════════════════════════════════════════╝
 */
class OuroborosApplication : Application() {

    companion object {
        private const val TAG = "OuroborosApex"
        lateinit var instance: OuroborosApplication
            private set
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        Log.i(TAG, "▶ Ouroboros Apex awakens. Sovereignty initialising.")

        createNotificationChannel()
        ApiHive.init(this)
        SynapseMemory.init(this)
        EgoEngine.init(this)

        Log.i(TAG, "✓ All systems nominal. The Apex is live.")
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                getString(R.string.notification_channel_id),
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Ouroboros Apex foreground intelligence service"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(channel)
        }
    }
}
