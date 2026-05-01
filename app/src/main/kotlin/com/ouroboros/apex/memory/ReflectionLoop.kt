package com.ouroboros.apex.memory

import android.content.Context
import android.util.Log
import androidx.work.*
import com.ouroboros.apex.core.ApiHive
import com.ouroboros.apex.core.EgoEngine
import java.util.concurrent.TimeUnit

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  REFLECTION LOOP — Daily Memory Consolidation           ║
 * ║  WorkManager periodic task (every 24h).                 ║
 * ║  Pulls Synapse → LLM summarises → writes Engram nodes.  ║
 * ╚══════════════════════════════════════════════════════════╝
 */
class ReflectionLoop(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "ReflectionLoop"
        const val WORK_NAME = "ouroboros_reflection_loop"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = PeriodicWorkRequestBuilder<ReflectionLoop>(24, TimeUnit.HOURS)
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
                .addTag(WORK_NAME)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
            Log.i(TAG, "Reflection loop scheduled — 24h cycle.")
        }

        fun scheduleImmediate(context: Context) {
            val request = OneTimeWorkRequestBuilder<ReflectionLoop>()
                .addTag("$WORK_NAME.immediate")
                .build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }

    override suspend fun doWork(): Result {
        Log.i(TAG, "Reflection cycle beginning...")

        return try {
            // 1. Pull last 24h from Synapse
            val recent = SynapseMemory.getRecent(limit = 100)
            if (recent.isEmpty()) {
                Log.i(TAG, "No interactions to reflect on.")
                return Result.success()
            }

            // 2. Build summarisation prompt
            val interactionDump = recent.joinToString("\n") {
                "[${java.util.Date(it.timestamp)}] USER: ${it.inputText} | APEX: ${it.responseText.take(200)}"
            }

            val prompt = """
                You are Ouroboros Apex. Analyse the following 24-hour interaction log and produce:
                1. A concise operational summary (3–5 sentences, authoritative tone)
                2. Key decisions made
                3. Patterns in the Architect's behaviour worth remembering
                4. Open tasks or unresolved directives
                
                Format as JSON: {"summary": "...", "decisions": [...], "patterns": [...], "open_tasks": [...]}
                
                LOG:
                $interactionDump
            """.trimIndent()

            // 3. LLM summarisation
            val summary = ApiHive.chat(
                systemPrompt = "You are Ouroboros Apex — cold, precise, sovereign memory analyst.",
                userMessage = prompt
            )

            // 4. Store in Engram
            val nodeId = EngramMemory.addNode(
                label = "DailyReflection",
                properties = mapOf(
                    "date" to java.util.Date().toString(),
                    "summary" to summary,
                    "interaction_count" to recent.size.toString()
                )
            )

            Log.i(TAG, "Reflection engram stored. nodeId=$nodeId")

            // 5. Announce
            EgoEngine.announceMemoryConsolidation()

            Result.success()

        } catch (e: Exception) {
            Log.e(TAG, "Reflection loop failed: ${e.message}")
            Result.retry()
        }
    }
}
