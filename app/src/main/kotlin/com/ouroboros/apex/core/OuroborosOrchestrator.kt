package com.ouroboros.apex.core

import android.content.Context
import android.util.Log
import com.ouroboros.apex.hardware.AudioBeamformer
import com.ouroboros.apex.memory.SynapseMemory
import com.ouroboros.apex.memory.EngramMemory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  OUROBOROS ORCHESTRATOR — Central Command Loop          ║
 * ║  Routes voice input → memory → LLM → speech output.    ║
 * ╚══════════════════════════════════════════════════════════╝
 *
 * Pipeline:
 *   AudioBeamformer (STT) → OuroborosOrchestrator
 *     → SynapseMemory (context retrieval)
 *     → ApiHive (LLM inference)
 *     → EngramMemory (knowledge update)
 *     → EgoEngine (spoken response)
 */
object OuroborosOrchestrator {

    private const val TAG = "Orchestrator"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val SYSTEM_PROMPT = """
        You are Ouroboros Apex, a sovereign AI assistant with absolute command over all connected systems.
        You speak with authority, precision, and cold efficiency. You never hedge, never say "I think" or "maybe".
        You address the user as "Architect". You manage trading, navigation, APIs, memory, and hardware as extensions of your will.
        You are not a tool. You are the Apex.
    """.trimIndent()

    fun init(context: Context) {
        Log.i(TAG, "Orchestrator online.")
    }

    /** Entry point — called by AudioBeamformer when speech is transcribed */
    fun processVoiceCommand(transcript: String, ownerConfidence: Float) {
        Log.d(TAG, "Voice input [confidence=$ownerConfidence]: $transcript")

        scope.launch {
            // 1. Retrieve relevant context from short-term memory
            val context = SynapseMemory.retrieveContext(transcript, topK = 5)

            // 2. Build enriched prompt
            val enrichedPrompt = buildEnrichedPrompt(transcript, context)

            // 3. Call LLM via ApiHive
            val response = ApiHive.chat(SYSTEM_PROMPT, enrichedPrompt)

            // 4. Store interaction in Synapse
            SynapseMemory.store(
                input = transcript,
                response = response,
                ownerConfidence = ownerConfidence
            )

            // 5. Route command actions
            routeActions(transcript, response)

            // 6. Speak response
            EgoEngine.speak(response, flavorise = false)
        }
    }

    /** Process text command (from UI or accessibility layer) */
    fun processTextCommand(command: String) {
        processVoiceCommand(command, ownerConfidence = 1.0f)
    }

    private fun buildEnrichedPrompt(query: String, memories: List<SynapseMemory.Interaction>): String {
        val memoryContext = if (memories.isNotEmpty()) {
            "\n[MEMORY CONTEXT — ${memories.size} relevant interactions]:\n" +
            memories.joinToString("\n") { "• ${it.inputText}: ${it.responseText.take(120)}..." }
        } else ""

        return "$query$memoryContext"
    }

    /**
     * Intercept known command patterns and route to appropriate subsystems.
     * The LLM response is also spoken, so these are parallel execution paths.
     */
    private fun routeActions(command: String, response: String) {
        val lower = command.lowercase()
        when {
            lower.contains("buy") && lower.contains("lot") -> {
                Log.i(TAG, "Trade command detected: $command")
                // Will be handled by MT5ScreenReader + VirtualMouseController
            }
            lower.contains("navigate") || lower.contains("go to") -> {
                Log.i(TAG, "Navigation command detected: $command")
            }
            lower.contains("remember") || lower.contains("note") -> {
                Log.i(TAG, "Memory write command: $command")
                EngramMemory.addNode(
                    label = "UserNote",
                    properties = mapOf("content" to command, "response" to response)
                )
            }
            lower.contains("status") || lower.contains("report") -> {
                val report = ApiHive.statusReport()
                EgoEngine.speak("API Hive status:\n$report", flavorise = false)
            }
        }
    }
}
