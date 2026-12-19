package ly.sayyad.orders

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

class OrderAccessibilityService : AccessibilityService() {

    private var lastReadAt = 0L
    private var firstEventShown = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        Toast.makeText(
            this,
            "صياد الطلبات: خدمة القراءة بدأت",
            Toast.LENGTH_LONG
        ).show()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return

        val root = rootInActiveWindow ?: return
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        collect(root, nodes)

        val texts = nodes.mapNotNull {
            it.text?.toString()?.trim()?.takeIf { value -> value.isNotEmpty() }
        }
        val combined = texts.joinToString(" ")

        // إظهار أول نص وصل من الشاشة مرة واحدة للمساعدة في التشخيص.
        if (!firstEventShown && combined.isNotBlank()) {
            firstEventShown = true
            val preview = combined.take(220)
            Toast.makeText(
                this,
                "وصلت بيانات من الشاشة:\n$preview",
                Toast.LENGTH_LONG
            ).show()
        }

        if (!combined.contains("اسم البائع") &&
            !combined.contains("المسافة")) return

        if (System.currentTimeMillis() - lastReadAt < 4000) return

        val merchant = extractMerchant(texts)
        val distance = extractDistance(combined)

        val result = buildString {
            append("صياد الطلبات - نتيجة القراءة\n")
            append("البائع: ${merchant ?: "لم يُقرأ"}\n")
            append("المسافة: ${distance?.let { "$it كم" } ?: "لم تُقرأ"}")
        }

        lastReadAt = System.currentTimeMillis()
        Toast.makeText(this, result, Toast.LENGTH_LONG).show()
    }

    private fun collect(
        node: AccessibilityNodeInfo,
        out: MutableList<AccessibilityNodeInfo>
    ) {
        out.add(node)
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let { collect(it, out) }
        }
    }

    private fun extractMerchant(texts: List<String>): String? {
        for (i in texts.indices) {
            if (texts[i].contains("اسم البائع")) {
                val after = texts[i]
                    .substringAfter("اسم البائع")
                    .trim()
                    .trimStart(':', '：')

                if (after.isNotBlank()) return after
                if (i + 1 < texts.size) return texts[i + 1]
            }
        }
        return null
    }

    private fun extractDistance(s: String): Double? {
        val regex = Regex(
            "(?:المسافة\\s*[:：]?\\s*)?([0-9٠-٩]+(?:[.,٫][0-9٠-٩]+)?)\\s*كم"
        )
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

    override fun onInterrupt() {}
}
