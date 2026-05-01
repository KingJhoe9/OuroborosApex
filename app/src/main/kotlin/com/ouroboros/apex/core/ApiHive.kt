package com.ouroboros.apex.core

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * ╔══════════════════════════════════════════════════════════╗
 * ║  API HIVE — 10-Foundation Load Balancer                 ║
 * ║  Hardcoded primaries + dynamic vault.json override.     ║
 * ║  Auto-rotates on rate-limit (429) or error (5xx).       ║
 * ╚══════════════════════════════════════════════════════════╝
 */
object ApiHive {

    private const val TAG = "ApiHive"
    private const val VAULT_FILE = "vault.json"

    data class ApiProvider(
        val name: String,
        val baseUrl: String,
        val model: String,
        val apiKey: String,
        val priority: Int = 5,          // 1 = highest priority
        var status: String = "ACTIVE",  // ACTIVE | RATE_LIMITED | DEAD
        var failCount: Int = 0
    )

    // ── 10 Hardcoded Foundation APIs ──────────────────────
    private val HARDCODED_PROVIDERS = listOf(
        ApiProvider(
            name = "NVIDIA NIM",
            baseUrl = "https://integrate.api.nvidia.com/v1",
            model = "meta/llama-3.1-70b-instruct",
            apiKey = "nvapi-PLACEHOLDER",
            priority = 1
        ),
        ApiProvider(
            name = "Groq",
            baseUrl = "https://api.groq.com/openai/v1",
            model = "llama3-70b-8192",
            apiKey = "gsk_PLACEHOLDER",
            priority = 2
        ),
        ApiProvider(
            name = "Gemini Flash",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            model = "gemini-2.0-flash",
            apiKey = "AIza_PLACEHOLDER",
            priority = 3
        ),
        ApiProvider(
            name = "Together AI",
            baseUrl = "https://api.together.xyz/v1",
            model = "meta-llama/Llama-3-70b-chat-hf",
            apiKey = "together_PLACEHOLDER",
            priority = 4
        ),
        ApiProvider(
            name = "Mistral AI",
            baseUrl = "https://api.mistral.ai/v1",
            model = "mistral-large-latest",
            apiKey = "mistral_PLACEHOLDER",
            priority = 5
        ),
        ApiProvider(
            name = "Cerebras",
            baseUrl = "https://api.cerebras.ai/v1",
            model = "llama3.1-70b",
            apiKey = "csk-PLACEHOLDER",
            priority = 6
        ),
        ApiProvider(
            name = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            model = "meta-llama/llama-3.1-70b-instruct:free",
            apiKey = "sk-or-PLACEHOLDER",
            priority = 7
        ),
        ApiProvider(
            name = "Fireworks AI",
            baseUrl = "https://api.fireworks.ai/inference/v1",
            model = "accounts/fireworks/models/llama-v3p1-70b-instruct",
            apiKey = "fw_PLACEHOLDER",
            priority = 8
        ),
        ApiProvider(
            name = "SambaNova",
            baseUrl = "https://api.sambanova.ai/v1",
            model = "Meta-Llama-3.1-70B-Instruct",
            apiKey = "sn-PLACEHOLDER",
            priority = 9
        ),
        ApiProvider(
            name = "Hugging Face",
            baseUrl = "https://api-inference.huggingface.co/v1",
            model = "meta-llama/Llama-3.1-70B-Instruct",
            apiKey = "hf_PLACEHOLDER",
            priority = 10
        )
    )

    private val providers = mutableListOf<ApiProvider>()
    private val roundRobinIndex = AtomicInteger(0)
    private lateinit var vaultFile: File
    private val gson = Gson()
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    fun init(context: Context) {
        vaultFile = File(context.filesDir, VAULT_FILE)
        providers.clear()
        providers.addAll(HARDCODED_PROVIDERS)
        loadVaultOverrides()
        Log.i(TAG, "ApiHive armed. ${providers.count { it.status == "ACTIVE" }} active providers.")
    }

    /** Load dynamic keys from vault.json — no recompile needed */
    private fun loadVaultOverrides() {
        if (!vaultFile.exists()) return
        try {
            val type = object : TypeToken<List<ApiProvider>>() {}.type
            val vaultProviders: List<ApiProvider> = gson.fromJson(vaultFile.readText(), type)
            vaultProviders.forEach { vaultEntry ->
                val existing = providers.find { it.name == vaultEntry.name }
                if (existing != null) {
                    // Update the key if a fresh one was scavenged
                    providers[providers.indexOf(existing)] =
                        existing.copy(apiKey = vaultEntry.apiKey, status = "ACTIVE", failCount = 0)
                    Log.i(TAG, "Vault override applied for: ${vaultEntry.name}")
                } else {
                    // Brand new scavenged provider
                    providers.add(vaultEntry)
                    Log.i(TAG, "New provider added from vault: ${vaultEntry.name}")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load vault.json: ${e.message}")
        }
    }

    /** Reload vault at runtime — called by DynamicScavenger */
    fun reloadVault() {
        loadVaultOverrides()
        EgoEngine.announceApiRotation("Vault")
    }

    /** Get best available provider by priority */
    fun primaryProvider(): ApiProvider? =
        providers.filter { it.status == "ACTIVE" }.minByOrNull { it.priority }

    /** Round-robin across all active providers */
    fun nextProvider(): ApiProvider? {
        val active = providers.filter { it.status == "ACTIVE" }
        if (active.isEmpty()) return null
        val idx = roundRobinIndex.getAndIncrement() % active.size
        return active[idx]
    }

    /** Mark a provider as rate-limited; auto-demote */
    fun reportRateLimit(name: String) {
        providers.find { it.name == name }?.let {
            it.status = "RATE_LIMITED"
            Log.w(TAG, "$name rate-limited — rotating to next provider.")
            EgoEngine.announceApiRotation(primaryProvider()?.name ?: "backup")
        }
    }

    /** Mark a provider as dead after repeated failures */
    fun reportFailure(name: String) {
        providers.find { it.name == name }?.let {
            it.failCount++
            if (it.failCount >= 3) {
                it.status = "DEAD"
                Log.e(TAG, "$name marked DEAD after ${it.failCount} failures.")
            }
        }
    }

    /**
     * Core LLM request — tries providers in priority order,
     * auto-rotates on 429 / 5xx.
     */
    suspend fun chat(systemPrompt: String, userMessage: String): String =
        withContext(Dispatchers.IO) {
            val active = providers.filter { it.status == "ACTIVE" }.sortedBy { it.priority }
            for (provider in active) {
                try {
                    val result = callOpenAICompatible(provider, systemPrompt, userMessage)
                    if (result != null) return@withContext result
                } catch (e: Exception) {
                    Log.e(TAG, "Provider ${provider.name} threw: ${e.message}")
                    reportFailure(provider.name)
                }
            }
            return@withContext "[APEX ERROR] All API providers exhausted. Check vault.json."
        }

    private fun callOpenAICompatible(
        provider: ApiProvider,
        systemPrompt: String,
        userMessage: String
    ): String? {
        val json = """
            {
              "model": "${provider.model}",
              "messages": [
                {"role": "system", "content": ${gson.toJson(systemPrompt)}},
                {"role": "user", "content": ${gson.toJson(userMessage)}}
              ],
              "max_tokens": 1024,
              "temperature": 0.7
            }
        """.trimIndent()

        val request = Request.Builder()
            .url("${provider.baseUrl}/chat/completions")
            .post(json.toRequestBody("application/json".toMediaType()))
            .addHeader("Authorization", "Bearer ${provider.apiKey}")
            .addHeader("Content-Type", "application/json")
            .build()

        val response = http.newCall(request).execute()
        return when {
            response.isSuccessful -> {
                val body = response.body?.string() ?: return null
                parseContent(body)
            }
            response.code == 429 -> {
                reportRateLimit(provider.name)
                null
            }
            response.code >= 500 -> {
                reportFailure(provider.name)
                null
            }
            else -> {
                Log.w(TAG, "${provider.name} returned ${response.code}")
                null
            }
        }
    }

    private fun parseContent(json: String): String {
        return try {
            val map = gson.fromJson(json, Map::class.java)
            @Suppress("UNCHECKED_CAST")
            val choices = map["choices"] as? List<Map<String, Any>> ?: return "[parse error]"
            val message = choices[0]["message"] as? Map<String, Any> ?: return "[parse error]"
            message["content"]?.toString() ?: "[empty response]"
        } catch (e: Exception) {
            Log.e(TAG, "JSON parse error: ${e.message}")
            "[parse error]"
        }
    }

    fun statusReport(): String {
        return providers.joinToString("\n") {
            "  [${it.status}] ${it.name} (P${it.priority}) — fails: ${it.failCount}"
        }
    }
}
