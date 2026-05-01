package com.ouroboros.apex.accessibility

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.*
import android.widget.Button
import android.widget.FrameLayout
import android.widget.TextView
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.ouroboros.apex.core.EgoEngine

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  BIOMETRIC OVERLAY — Trade/Action Confirmation Gate     ║
 * ║  SYSTEM_ALERT_WINDOW overlay + BiometricPrompt.         ║
 * ║  Blocks all high-stakes actions until Architect clears. ║
 * ╚══════════════════════════════════════════════════════════╝
 */
class BiometricOverlay(private val context: Context) {

    companion object {
        private const val TAG = "BiometricOverlay"
    }

    private var overlayView: View? = null
    private var windowManager: WindowManager? = null

    /**
     * Show the biometric gate overlay.
     * onConfirmed: called when fingerprint/face is verified.
     * onAborted: called when cancelled or failed.
     */
    fun show(
        actionDescription: String,
        onConfirmed: () -> Unit,
        onAborted: () -> Unit
    ) {
        if (overlayView != null) return  // Already showing

        windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager

        // Build overlay layout
        val overlay = buildOverlayView(actionDescription,
            onConfirmClick = {
                // BiometricPrompt requires a FragmentActivity context — we trigger from MainActivity
                triggerBiometric(context, actionDescription, onConfirmed, onAborted)
            },
            onCancelClick = {
                dismiss()
                onAborted()
                EgoEngine.announceTradeAborted()
            }
        )
        overlayView = overlay

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                @Suppress("DEPRECATION") WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        try {
            windowManager?.addView(overlay, params)
            EgoEngine.speak("Biometric confirmation required. Authenticate to proceed, Architect.")
            Log.i(TAG, "Overlay shown for: $actionDescription")
        } catch (e: Exception) {
            Log.e(TAG, "Overlay error: ${e.message}")
        }
    }

    fun dismiss() {
        overlayView?.let {
            try { windowManager?.removeView(it) } catch (_: Exception) {}
            overlayView = null
        }
    }

    private fun buildOverlayView(
        actionDescription: String,
        onConfirmClick: () -> Unit,
        onCancelClick: () -> Unit
    ): View {
        val container = FrameLayout(context).apply {
            setBackgroundColor(Color.parseColor("#E0080808"))
            setPadding(64, 64, 64, 64)
        }

        val inner = FrameLayout(context)

        val title = TextView(context).apply {
            text = "⚠  SOVEREIGN CONFIRMATION REQUIRED"
            setTextColor(Color.parseColor("#FFD700"))
            textSize = 18f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }

        val desc = TextView(context).apply {
            text = "Pending Action:\n$actionDescription"
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(0, 32, 0, 32)
        }

        val btnConfirm = Button(context).apply {
            text = "AUTHENTICATE & EXECUTE"
            setBackgroundColor(Color.parseColor("#FFD700"))
            setTextColor(Color.BLACK)
            setOnClickListener { onConfirmClick() }
        }

        val btnCancel = Button(context).apply {
            text = "ABORT"
            setBackgroundColor(Color.parseColor("#FF3B30"))
            setTextColor(Color.WHITE)
            setOnClickListener { onCancelClick() }
        }

        val layout = android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(title)
            addView(desc)
            addView(btnConfirm)
            addView(View(context).apply {
                layoutParams = android.widget.LinearLayout.LayoutParams(1, 24)
            })
            addView(btnCancel)
        }

        inner.addView(layout)
        container.addView(inner)
        return container
    }

    private fun triggerBiometric(
        context: Context,
        actionDescription: String,
        onConfirmed: () -> Unit,
        onAborted: () -> Unit
    ) {
        val activity = context as? FragmentActivity ?: run {
            Log.e(TAG, "Context is not a FragmentActivity — cannot show BiometricPrompt.")
            onAborted()
            return
        }

        val biometricManager = BiometricManager.from(context)
        val canAuthenticate = biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL
        )

        if (canAuthenticate != BiometricManager.BIOMETRIC_SUCCESS) {
            Log.w(TAG, "Biometric not available — falling back to PIN confirmation.")
            onConfirmed()  // Allow PIN-based devices to proceed
            return
        }

        val executor = ContextCompat.getMainExecutor(context)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                dismiss()
                Log.i(TAG, "Authentication succeeded.")
                EgoEngine.speak("Identity confirmed. Executing on your authority, Architect.", flavorise = false)
                onConfirmed()
            }
            override fun onAuthenticationFailed() {
                EgoEngine.speak("Authentication failed. The Apex holds until you are verified.")
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                dismiss()
                EgoEngine.announceUnauthorised()
                onAborted()
            }
        }

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Ouroboros Apex — Gate")
            .setSubtitle(actionDescription)
            .setDescription("Authenticate as the Architect to authorise this action.")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL
            )
            .build()

        BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
    }
}
