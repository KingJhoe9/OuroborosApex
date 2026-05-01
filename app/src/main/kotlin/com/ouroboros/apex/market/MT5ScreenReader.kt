package com.ouroboros.apex.market

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import com.ouroboros.apex.accessibility.ApexAccessibilityService
import com.ouroboros.apex.core.EgoEngine

/**
 * MT5ScreenReader — reads price/spread data from MT5 UI
 * via AccessibilityNodeInfo tree traversal.
 */
object MT5ScreenReader {

    private const val TAG = "MT5ScreenReader"
    private const val MT5_PACKAGE = "net.metaquotes.metatrader5"

    data class MT5ScreenData(
        val bid: String = "",
        val ask: String = "",
        val spread: String = "",
        val balance: String = "",
        val equity: String = "",
        val instrument: String = ""
    )

    var onDataRead: ((MT5ScreenData) -> Unit)? = null

    fun readCurrentScreen(): MT5ScreenData? {
        val service = ApexAccessibilityService.instance ?: return null
        val root = service.rootInActiveWindow ?: return null

        if (root.packageName?.toString() != MT5_PACKAGE) {
            Log.d(TAG, "MT5 not in foreground.")
            return null
        }

        val data = MT5ScreenData(
            bid = findTextContaining(root, "Bid") ?: findByIndex(root, 0),
            ask = findTextContaining(root, "Ask") ?: findByIndex(root, 1),
            balance = findTextContaining(root, "Balance") ?: "",
            equity = findTextContaining(root, "Equity") ?: ""
        )

        onDataRead?.invoke(data)
        Log.d(TAG, "MT5 screen: bid=${data.bid} ask=${data.ask} bal=${data.balance}")
        return data
    }

    fun announceCurrentPrice() {
        val data = readCurrentScreen() ?: return
        if (data.bid.isNotBlank()) {
            EgoEngine.speak(
                "Current Gold: Bid ${data.bid}, Ask ${data.ask}. " +
                "Balance: ${data.balance}.",
                flavorise = false
            )
        }
    }

    private fun findTextContaining(
        node: AccessibilityNodeInfo,
        keyword: String
    ): String? {
        val text = node.text?.toString()
        if (text != null && text.contains(keyword, ignoreCase = true)) {
            // Try to get the adjacent/sibling value
            val parent = node.parent
            if (parent != null) {
                for (i in 0 until parent.childCount) {
                    val sibling = parent.getChild(i) ?: continue
                    val sibText = sibling.text?.toString()
                    if (sibText != null && sibText != text) return sibText
                }
            }
            return text
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findTextContaining(child, keyword)
            if (found != null) return found
            child.recycle()
        }
        return null
    }

    private fun findByIndex(node: AccessibilityNodeInfo, index: Int): String {
        val all = mutableListOf<String>()
        collectTextNodes(node, all)
        return all.getOrNull(index) ?: ""
    }

    private fun collectTextNodes(node: AccessibilityNodeInfo, result: MutableList<String>) {
        val text = node.text?.toString()
        if (!text.isNullOrBlank()) result.add(text)
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectTextNodes(child, result)
            child.recycle()
        }
    }
}
