package com.ouroboros.apex.dex

import android.app.Activity
import android.content.Context
import android.graphics.Point
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.WindowManager
import com.ouroboros.apex.core.EgoEngine

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  DEX CONTROLLER — Samsung DeX / 4K TV Optimisation      ║
 * ║  Detects DeX mode, adjusts coordinate scaling,          ║
 * ║  and adapts UI layout for large-screen/TV output.       ║
 * ╚══════════════════════════════════════════════════════════╝
 */
object DexController {

    private const val TAG = "DexController"

    enum class DisplayMode { PHONE, DEX_DESKTOP, TV_4K, TV_1080P }

    data class ScreenProfile(
        val mode: DisplayMode,
        val widthPx: Int,
        val heightPx: Int,
        val densityDpi: Int,
        val scaleFactor: Float   // ratio vs baseline 1080p
    )

    private var currentProfile: ScreenProfile? = null

    fun init(context: Context): ScreenProfile {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()

        @Suppress("DEPRECATION")
        val display: Display = wm.defaultDisplay
        @Suppress("DEPRECATION")
        display.getRealMetrics(metrics)

        val width = metrics.widthPixels
        val height = metrics.heightPixels
        val density = metrics.densityDpi

        val mode = when {
            width >= 3840 -> DisplayMode.TV_4K
            width >= 1920 && density <= 160 -> DisplayMode.DEX_DESKTOP
            width >= 1920 -> DisplayMode.TV_1080P
            else -> DisplayMode.PHONE
        }

        val scaleFactor = width / 1920f

        val profile = ScreenProfile(mode, width, height, density, scaleFactor)
        currentProfile = profile

        Log.i(TAG, "Display: ${mode.name} ${width}x${height} @ ${density}dpi scale=$scaleFactor")
        EgoEngine.speak("Display mode: ${mode.name.replace("_", " ")}. Coordinate system calibrated.")

        return profile
    }

    fun currentProfile(): ScreenProfile? = currentProfile

    fun isDeXMode(): Boolean =
        currentProfile?.mode in listOf(DisplayMode.DEX_DESKTOP, DisplayMode.TV_4K, DisplayMode.TV_1080P)

    fun scaleX(baseX: Float): Float = baseX * (currentProfile?.scaleFactor ?: 1f)
    fun scaleY(baseY: Float): Float = baseY * (currentProfile?.scaleFactor ?: 1f)

    /**
     * Returns whether the app is running in Samsung DeX desktop mode.
     * Uses Samsung's DeX configuration check.
     */
    fun isSamsungDeX(context: Context): Boolean {
        return try {
            val config = context.resources.configuration
            val configClass = config.javaClass
            val field = configClass.getField("SEM_DESKTOP_MODE_ENABLED")
            val semDesktopModeEnabled = field.getInt(config)
            val currentMode = configClass.getField("semDesktopModeEnabled").getInt(config)
            currentMode == semDesktopModeEnabled
        } catch (e: Exception) {
            // Not a Samsung device or DeX not supported
            false
        }
    }

    /**
     * Announce display profile to user.
     */
    fun announceProfile() {
        val p = currentProfile ?: return
        EgoEngine.speak(
            "Operating on ${p.widthPx} by ${p.heightPx} display. " +
            "Mode: ${p.mode.name.replace("_", " ")}. " +
            "Scale factor: ${String.format("%.2f", p.scaleFactor)}."
        )
    }
}
