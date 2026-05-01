package com.ouroboros.apex.market

import android.content.Context
import android.util.Log
import com.ouroboros.apex.accessibility.ApexAccessibilityService
import com.ouroboros.apex.accessibility.BiometricOverlay
import com.ouroboros.apex.core.EgoEngine
import com.ouroboros.apex.memory.EngramMemory

/**
 * Virtual Mouse Controller — DeX / TV Coordinate Mapper
 * Treats screen as coordinate plane for hands-free trading.
 */
class VirtualMouseController(private val context: Context) {

    companion object {
        private const val TAG = "VirtualMouse"

        // MT5 screen coordinates calibrated for 1920x1080 DeX/TV
        object MT5Coords {
            const val NEW_ORDER_X = 156f; const val NEW_ORDER_Y = 45f
            const val LOT_FIELD_X = 960f; const val LOT_FIELD_Y = 480f
            const val BUY_X = 700f;       const val BUY_Y = 680f
            const val SELL_X = 1220f;     const val SELL_Y = 680f
            const val CONFIRM_X = 960f;   const val CONFIRM_Y = 780f
            const val CLOSE_ALL_X = 960f; const val CLOSE_ALL_Y = 900f
        }

        const val DEX_4K_SCALE = 1.0f  // Set to 2.0f for native 4K output
    }

    private val biometricOverlay = BiometricOverlay(context)

    fun executeTrade(command: String) {
        val parsed = parseTradeCommand(command) ?: run {
            EgoEngine.speak("Trade command unclear. Specify direction and lot size.")
            return
        }
        val (direction, lots, instrument) = parsed
        val actionDesc = "${direction.uppercase()} $lots lots of $instrument"
        EgoEngine.speak("Preparing $actionDesc. Authenticate to proceed.")

        biometricOverlay.show(
            actionDescription = actionDesc,
            onConfirmed = { performTrade(direction, lots, instrument) },
            onAborted = { EgoEngine.announceTradeAborted() }
        )
    }

    private fun performTrade(direction: String, lots: Double, instrument: String) {
        val svc = ApexAccessibilityService.instance ?: run {
            EgoEngine.speak("Accessibility layer offline. Trade aborted.")
            return
        }
        Log.i(TAG, "Executing $direction $lots $instrument")
        svc.clickAtCoordinate(s(MT5Coords.NEW_ORDER_X), s(MT5Coords.NEW_ORDER_Y)); sleep(800)
        svc.clickAtCoordinate(s(MT5Coords.LOT_FIELD_X), s(MT5Coords.LOT_FIELD_Y)); sleep(300)
        svc.typeText(lots.toString()); sleep(300)
        if (direction == "buy") svc.clickAtCoordinate(s(MT5Coords.BUY_X), s(MT5Coords.BUY_Y))
        else svc.clickAtCoordinate(s(MT5Coords.SELL_X), s(MT5Coords.SELL_Y))
        sleep(500)
        svc.clickAtCoordinate(s(MT5Coords.CONFIRM_X), s(MT5Coords.CONFIRM_Y))
        EgoEngine.announceTradeConfirmed(instrument, lots)
        EngramMemory.recordTrade(instrument, lots, direction, "SUBMITTED")
    }

    fun closeAllPositions() {
        val svc = ApexAccessibilityService.instance ?: return
        biometricOverlay.show("CLOSE ALL open positions",
            onConfirmed = {
                svc.clickAtCoordinate(s(MT5Coords.CLOSE_ALL_X), s(MT5Coords.CLOSE_ALL_Y))
                EgoEngine.speak("All positions closed. The board is cleared.")
            },
            onAborted = { EgoEngine.announceTradeAborted() }
        )
    }

    fun moveTo(x: Float, y: Float) =
        ApexAccessibilityService.instance?.clickAtCoordinate(s(x), s(y))

    private fun s(c: Float) = c * DEX_4K_SCALE
    private fun sleep(ms: Long) = Thread.sleep(ms)

    data class TradeCommand(val direction: String, val lots: Double, val instrument: String)

    private fun parseTradeCommand(command: String): TradeCommand? {
        val lower = command.lowercase()
        val direction = when {
            lower.contains("buy") -> "buy"
            lower.contains("sell") -> "sell"
            else -> return null
        }
        val lots = Regex("""(\d+(?:\.\d+)?)\s*lot""").find(lower)
            ?.groupValues?.get(1)?.toDoubleOrNull() ?: 0.01
        val instrument = when {
            lower.contains("gold") || lower.contains("xauusd") -> "XAUUSD"
            lower.contains("eurusd") -> "EURUSD"
            lower.contains("btc") -> "BTCUSD"
            lower.contains("nasdaq") || lower.contains("nas100") -> "NAS100"
            else -> "XAUUSD"
        }
        return TradeCommand(direction, lots, instrument)
    }
}
