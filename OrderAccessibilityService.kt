package ly.sayyad.orders

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.text.Normalizer
import java.util.Locale

class OrderAccessibilityService : AccessibilityService() {
    private var lastActionAt = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val prefs = getSharedPreferences("rules", MODE_PRIVATE)
        if (!prefs.getBoolean("auto_enabled", false)) return
        val root = rootInActiveWindow ?: return
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collect(root, nodes)
        val texts = nodes.mapNotNull { it.text?.toString()?.trim()?.takeIf(String::isNotEmpty) }
        val combined = texts.joinToString(" ")

        // لا نعمل إلا عند ظهور نافذة التأكيد المعروفة في كابتن بايلوت.
        val dialogText = normalize(combined)
        if (!dialogText.contains(normalize("هل انت متأكد")) || !dialogText.contains(normalize("قبول هذا الطلب"))) return
        if (System.currentTimeMillis() - lastActionAt < 1800) return

        val merchant = extractMerchant(texts) ?: return
        val km = extractDistance(combined) ?: return
        val allow = splitNames(prefs.getString("allow", "") ?: "")
        val block = splitNames(prefs.getString("block", "") ?: "")
        val maxKm = parseNumber(prefs.getString("distance", "2") ?: "2") ?: return

        val m = normalize(merchant)
        val denied = block.any { m.contains(normalize(it)) || normalize(it).contains(m) }
        val approved = allow.any { m.contains(normalize(it)) || normalize(it).contains(m) }
        val choice = if (!denied && approved && km <= maxKm) "نعم" else "لا"
        val button = findButton(nodes, choice) ?: return
        lastActionAt = System.currentTimeMillis()
        button.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun collect(node: AccessibilityNodeInfo, out: MutableList<AccessibilityNodeInfo>) {
        out.add(node)
        for (i in 0 until node.childCount) node.getChild(i)?.let { collect(it, out) }
    }

    private fun extractMerchant(texts: List<String>): String? {
        for (i in texts.indices) {
            if (texts[i].contains("اسم البائع")) {
                val after = texts[i].substringAfter("اسم البائع").trim().trimStart(':', '：')
                if (after.isNotBlank()) return after
                if (i + 1 < texts.size) return texts[i + 1]
            }
        }
        return null
    }

    private fun extractDistance(s: String): Double? {
        val regex = Regex("(?:المسافة\\s*[:：]?\\s*)?([0-9٠-٩]+(?:[.,٫][0-9٠-٩]+)?)\\s*كم")
        val match = regex.find(s) ?: return null
        val raw = match.groupValues[1].map { c ->
            when (c) {
                in '٠'..'٩' -> ('0'.code + (c - '٠')).toChar()
                '٫' -> '.'
                else -> c
            }
        }.joinToString("").replace(',', '.')
        return raw.toDoubleOrNull()
    }

    private fun findButton(nodes: List<AccessibilityNodeInfo>, label: String): AccessibilityNodeInfo? {
        val node = nodes.firstOrNull {
            normalize(it.text?.toString() ?: "") == normalize(label) &&
                (it.isClickable || it.parent?.isClickable == true)
        } ?: return null
        return if (node.isClickable) node else node.parent
    }

    private fun parseNumber(value: String): Double? {
        val normalized = value.trim().map { c ->
            when (c) {
                in '٠'..'٩' -> ('0'.code + (c - '٠')).toChar()
                '٫', '،' -> '.'
                else -> c
            }
        }.joinToString("").replace(',', '.')
        return normalized.toDoubleOrNull()
    }

    private fun splitNames(s: String) = s.split(',', '،', '\n').map { it.trim() }.filter { it.isNotEmpty() }
    private fun normalize(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFKC)
            .replace(Regex("[\\u064B-\\u065F\\u0670]"), "")
            .replace("أ", "ا").replace("إ", "ا").replace("آ", "ا")
            .replace("ى", "ي").lowercase(Locale.ROOT).trim()

    override fun onInterrupt() {}
}
