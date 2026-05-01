package com.ouroboros.apex.service

import android.content.Context
import android.util.Log
import androidx.work.*
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.ouroboros.apex.core.ApiHive
import com.ouroboros.apex.core.EgoEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * DynamicScavenger — Android-side WorkManager that checks
 * for a fresh vault.json from the Python worker output and
 * hot-reloads API keys into ApiHive without re-compilation.
 *
 * Checks every 6 hours. Reads from:
 *   1. App's internal filesDir/vault.json (pushed by Python worker)
 *   2. Optional local HTTP endpoint from Python Flask server
 */
class DynamicScavenger(context: Context, params: WorkerParameters) :
    CoroutineWorker(context, params) {

    companion object {
        private const val TAG = "DynamicScavenger"
        private const val WORK_NAME = "ouroboros_scavenger"
        private const val VAULT_FILE = "vault.json"
        private const val LOCAL_FLASK_URL = "http://192.168.1.100:5055/vault"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<DynamicScavenger>(6, TimeUnit.HOURS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .addTag(WORK_NAME)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request
            )
            Log.i(TAG, "Dynamic scavenger scheduled — 6h cycle.")
        }

        fun runNow(context: Context) {
            val request = OneTimeWorkRequestBuilder<DynamicScavenger>()
                .addTag("$WORK_NAME.now").build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        Log.i(TAG, "Scavenger cycle starting.")

        // 1. Try local Flask endpoint first (Python worker running on same Wi-Fi)
        val fresh = tryFetchFromFlask() ?: tryReadLocalFile()

        if (fresh != null) {
            writeVaultFile(fresh)
            ApiHive.reloadVault()
            val count = countKeys(fresh)
            EgoEngine.announceScavengerResult(count)
            Log.i(TAG, "Vault updated. $count keys loaded.")
            Result.success()
        } else {
            Log.w(TAG, "No fresh vault data found.")
            Result.retry()
        }
    }

    private fun tryFetchFromFlask(): String? {
        return try {
            val req = Request.Builder().url(LOCAL_FLASK_URL).build()
            val resp = http.newCall(req).execute()
            if (resp.isSuccessful) resp.body?.string() else null
        } catch (e: Exception) {
            Log.d(TAG, "Flask endpoint not reachable: ${e.message}")
            null
        }
    }

    private fun tryReadLocalFile(): String? {
        val f = File(applicationContext.filesDir, VAULT_FILE)
        return if (f.exists() && f.length() > 0) f.readText() else null
    }

    private fun writeVaultFile(content: String) {
        File(applicationContext.filesDir, VAULT_FILE).writeText(content)
    }

    private fun countKeys(json: String): Int {
        return try {
            val type = object : TypeToken<List<Any>>() {}.type
            val list: List<Any> = Gson().fromJson(json, type)
            list.size
        } catch (e: Exception) { 0 }
    }
}
