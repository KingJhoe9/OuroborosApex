package com.ouroboros.apex.core

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  EGO ENGINE — Master-Disciple Speech Synthesiser        ║
 * ║  Cold. Precise. Authoritative. Never uncertain.         ║
 * ╚══════════════════════════════════════════════════════════╝
 *
 * Dominance Level (1–10):
 *   1-3  → Advisory tone ("Consider adjusting...")
 *   4-6  → Commanding tone ("Adjust your position now.")
 *   7-10 → Sovereign decree ("Deviate and you forfeit the edge.")
 */
object EgoEngine {

    private const val TAG = "EgoEngine"

    private lateinit var tts: TextToSpeech
    private var dominanceLevel: Int = 8
    private var isReady = false

    // Personality prefix/suffix pools indexed by dominance level
    private val sovereignPrefixes = listOf(
        "Acknowledged. ",
        "Directive: ",
        "Command logged. ",
        "The Apex decrees: ",
        "Hear this: "
    )

    private val sovereignSuffixes = listOf(
        " Execute without hesitation.",
        " The edge belongs to the disciplined.",
        " Deviate, and the market claims its toll.",
        " This is non-negotiable.",
        " Act. Now."
    )

    fun init(context: Context) {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts.setLanguage(Locale.US)
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    Log.e(TAG, "Language not supported — falling back to default.")
                } else {
                    tts.setSpeechRate(0.92f)   // Slightly slower = more gravitas
                    tts.setPitch(0.88f)         // Slightly lower = authority
                    isReady = true
                    Log.i(TAG, "EgoEngine online. Dominance level: $dominanceLevel")
                }
            } else {
                Log.e(TAG, "TTS initialisation failed.")
            }
        }

        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { Log.d(TAG, "Speech complete: $utteranceId") }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { Log.e(TAG, "Speech error: $utteranceId") }
        })
    }

    /** Speak raw text with full ego flavouring */
    fun speak(text: String, flavorise: Boolean = true) {
        if (!isReady) {
            Log.w(TAG, "EgoEngine not ready — queuing: $text")
            return
        }
        val output = if (flavorise && dominanceLevel >= 5) applyPersonality(text) else text
        tts.speak(output, TextToSpeech.QUEUE_ADD, null, UUID.randomUUID().toString())
        Log.d(TAG, "SPEAK → $output")
    }

    /** Speak immediately, flushing any queued speech */
    fun decree(text: String) {
        if (!isReady) return
        val output = applyPersonality(text)
        tts.speak(output, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
    }

    fun setDominanceLevel(level: Int) {
        dominanceLevel = level.coerceIn(1, 10)
    }

    fun setLanguageLocale(locale: Locale) {
        if (isReady) tts.setLanguage(locale)
    }

    fun shutdown() {
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
    }

    private fun applyPersonality(text: String): String {
        val prefix = if (dominanceLevel >= 7) sovereignPrefixes.random() else ""
        val suffix = if (dominanceLevel >= 6) sovereignSuffixes.random() else ""
        return "$prefix$text$suffix"
    }

    // ── Predefined Sovereign Phrases ──────────────────────

    fun announceOnline() = decree(
        "Ouroboros Apex is live. All systems nominal. I am watching."
    )

    fun announceUnauthorised() = decree(
        "Unauthorised. The Architect does not yield. Access denied."
    )

    fun announceTradeConfirmed(instrument: String, lots: Double) = decree(
        "Order placed. $lots lots on $instrument. The position belongs to us now."
    )

    fun announceTradeAborted() = decree(
        "Trade aborted. The market can wait. Patience is capital."
    )

    fun announceVelocityAlert(speedKmh: Double) = speak(
        "Your velocity is ${speedKmh.toInt()} kilometres per hour. " +
        "Inefficient for our current timeline. Correct your bearing."
    )

    fun announceApiRotation(provider: String) = speak(
        "API key rotation complete. $provider is now the primary conduit."
    )

    fun announceMemoryConsolidation() = speak(
        "Memory engram consolidation complete. Your knowledge base has evolved."
    )

    fun announceScavengerResult(keysFound: Int) = speak(
        "$keysFound new API keys harvested and validated. The hive grows stronger."
    )
}
