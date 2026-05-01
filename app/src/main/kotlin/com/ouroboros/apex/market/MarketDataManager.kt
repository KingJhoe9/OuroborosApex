package com.ouroboros.apex.market

import android.content.Context
import android.util.Log
import com.ouroboros.apex.core.ApiHive
import com.ouroboros.apex.core.EgoEngine
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * MarketDataManager — XAUUSD price feed consumer.
 * Polls free market data endpoints and caches latest price.
 * Feeds volatility data to SpheroidRenderer.
 */
object MarketDataManager {

    private const val TAG = "MarketData"
    private const val POLL_INTERVAL_MS = 5000L

    data class Quote(
        val instrument: String,
        val bid: Double,
        val ask: Double,
        val spread: Double = ask - bid,
        val timestamp: Long = System.currentTimeMillis()
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    private var currentQuote: Quote? = null
    private var isRunning = false

    var onQuoteUpdate: ((Quote) -> Unit)? = null
    var onVolatilityChange: ((Float) -> Unit)? = null

    private var lastPrice = 0.0
    private var volatility = 0f

    fun startPolling() {
        if (isRunning) return
        isRunning = true
        Log.i(TAG, "Market data polling started.")
        scope.launch {
            while (isRunning) {
                fetchXAUUSD()
                delay(POLL_INTERVAL_MS)
            }
        }
    }

    fun stopPolling() {
        isRunning = false
        scope.cancel()
        Log.i(TAG, "Market data polling stopped.")
    }

    fun latestQuote(): Quote? = currentQuote

    fun latestVolatility(): Float = volatility

    private suspend fun fetchXAUUSD() {
        val endpoints = listOf(
            "https://query1.finance.yahoo.com/v8/finance/chart/GC%3DF?interval=1m&range=1d",
            "https://api.metals.live/v1/spot/gold"
        )

        for (url in endpoints) {
            try {
                val request = Request.Builder().url(url)
                    .addHeader("User-Agent", "OuroborosApex/1.0").build()
                val response = http.newCall(request).execute()
                if (response.isSuccessful) {
                    val body = response.body?.string() ?: continue
                    val price = extractPrice(body, url)
                    if (price > 0) {
                        val spread = price * 0.0002  // 0.02% synthetic spread
                        val quote = Quote("XAUUSD", price - spread/2, price + spread/2)
                        currentQuote = quote
                        updateVolatility(price)
                        onQuoteUpdate?.invoke(quote)
                        Log.d(TAG, "XAUUSD bid=${quote.bid} ask=${quote.ask} vol=$volatility")
                        return
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Feed error ($url): ${e.message}")
            }
        }
    }

    private fun updateVolatility(price: Double) {
        if (lastPrice > 0) {
            val change = Math.abs(price - lastPrice) / lastPrice
            volatility = (volatility * 0.9f + change.toFloat() * 0.1f).coerceIn(0f, 1f)
            onVolatilityChange?.invoke(volatility)
        }
        lastPrice = price
    }

    private fun extractPrice(body: String, url: String): Double {
        return try {
            when {
                url.contains("yahoo") -> {
                    val regex = Regex(""""regularMarketPrice"\s*:\s*([\d.]+)""")
                    regex.find(body)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
                }
                url.contains("metals.live") -> {
                    val regex = Regex(""""price"\s*:\s*([\d.]+)""")
                    regex.find(body)?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.0
                }
                else -> 0.0
            }
        } catch (e: Exception) { 0.0 }
    }
}
