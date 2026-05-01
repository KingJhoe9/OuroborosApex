package com.ouroboros.apex

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import androidx.appcompat.app.AppCompatActivity
import com.ouroboros.apex.core.EgoEngine
import com.ouroboros.apex.core.OuroborosOrchestrator
import com.ouroboros.apex.dex.DexController
import com.ouroboros.apex.market.MarketDataManager
import com.ouroboros.apex.memory.EngramMemory
import com.ouroboros.apex.memory.SynapseMemory
import com.ouroboros.apex.service.ApexForegroundService
import com.ouroboros.apex.service.DynamicScavenger
import com.ouroboros.apex.ui.SpheroidRenderer

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  MAIN ACTIVITY — Ouroboros Apex Command Centre          ║
 * ║  Full-screen. Hosts Filament Spheroid.                  ║
 * ║  DeX / 4K TV optimised.                                 ║
 * ╚══════════════════════════════════════════════════════════╝
 */
class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "MainActivity"
        private const val REQ_OVERLAY = 1001
    }

    private lateinit var spheroidRenderer: SpheroidRenderer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Detect DeX / TV display profile
        val profile = DexController.init(this)
        Log.i(TAG, "Display: ${profile.mode} ${profile.widthPx}x${profile.heightPx}")

        // Full-screen immersive (hides nav bar for DeX / TV)
        enableFullScreen()

        // Init memory systems with Activity context
        EngramMemory.init(this)

        // Init orchestrator
        OuroborosOrchestrator.init(this)

        // Spheroid renderer
        spheroidRenderer = SpheroidRenderer(this, findViewById(R.id.spheroid_surface))
        spheroidRenderer.init()

        // Wire market volatility → spheroid pulse
        MarketDataManager.onVolatilityChange = { volatility ->
            spheroidRenderer.setVolatility(volatility)
        }

        // Request overlay permission if not granted
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivityForResult(intent, REQ_OVERLAY)
        }

        // Start foreground service
        val serviceIntent = Intent(this, ApexForegroundService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }

        // Schedule background workers
        DynamicScavenger.schedule(this)

        // Announce to Architect
        EgoEngine.announceOnline()
    }

    override fun onResume() {
        super.onResume()
        spheroidRenderer.resume()
        MarketDataManager.startPolling()
    }

    override fun onPause() {
        super.onPause()
        spheroidRenderer.pause()
    }

    override fun onDestroy() {
        spheroidRenderer.destroy()
        super.onDestroy()
    }

    private fun enableFullScreen() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.insetsController?.apply {
                hide(WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            )
        }
    }
}
