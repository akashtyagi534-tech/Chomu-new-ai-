package com.chomu.app.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.chomu.app.core.ScreenSnapshot
import com.chomu.app.core.TextTools
import com.chomu.app.core.ToolResult
import com.chomu.app.core.UiNodeInfo
import java.util.ArrayDeque

/**
 * Clean-room Accessibility service: builds snapshot-oriented UI trees, matches labels and
 * executes verified taps/typing/scrolling. Password/PIN/OTP fields are masked before they
 * ever leave the service.
 */
class ChomuAccessibilityService : AccessibilityService() {

    private var refs: List<AccessibilityNodeInfo> = emptyList()
    private var numberedRefs: List<AccessibilityNodeInfo> = emptyList()
    private var numberedInfo: List<UiNodeInfo> = emptyList()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Snapshots are taken on demand; events only keep the service alive.
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (instance === this) instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun buildSnapshot(maxNodes: Int = 120): ScreenSnapshot {
        val root = rootInActiveWindow
        if (root == null) {
            refs = emptyList()
            val snap = ScreenSnapshot("", "", TextTools.sha256Hex("empty"), emptyList())
            lastSnapshot = snap
            return snap
        }
        val pkg = root.packageName?.toString().orEmpty()
        val title = runCatching { windows.firstOrNull { it.isActive }?.title?.toString() }.getOrNull()
            ?: runCatching { root.contentDescription?.toString() }.getOrNull().orEmpty()
        val nodes = ArrayList<UiNodeInfo>()
        val nodeRefs = ArrayList<AccessibilityNodeInfo>()
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.add(root to 0)
        var visited = 0
        while (queue.isNotEmpty() && nodes.size < maxNodes && visited < 700) {
            val (node, depth) = queue.removeFirst()
            visited++
            val rawText = node.text?.toString()?.trim().orEmpty()
            val rawDesc = node.contentDescription?.toString()?.trim().orEmpty()
            val rawHint = if (Build.VERSION.SDK_INT >= 26) node.hintText?.toString()?.trim().orEmpty() else ""
            val className = node.className?.toString().orEmpty()
            val editable = node.isEditable || className.contains("EditText", ignoreCase = true)
            val isPassword = Build.VERSION.SDK_INT >= 18 && node.isPassword
            val sensitive = isPassword || TextTools.isSensitiveField(rawText) ||
                TextTools.isSensitiveField(rawDesc) || TextTools.isSensitiveField(rawHint)
            val rawLabel = rawText.ifEmpty { rawDesc }.ifEmpty { rawHint }
            val label = when {
                sensitive -> "[hidden]"
                else -> rawLabel.replace(Regex("\\s+"), " ").take(120)
            }
            val rect = Rect()
            node.getBoundsInScreen(rect)
            val visible = node.isVisibleToUser && rect.width() > 0 && rect.height() > 0
            val clickable = node.isClickable || node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_CLICK }
            if (visible && (label.isNotBlank() || editable || clickable)) {
                val info = UiNodeInfo(
                    index = nodes.size,
                    label = label,
                    description = if (sensitive) "" else rawDesc.replace(Regex("\\s+"), " ").take(120),
                    className = className.substringAfterLast('.').take(40),
                    clickable = clickable,
                    editable = editable,
                    focused = node.isFocused,
                    sensitive = sensitive,
                    bounds = "${rect.left},${rect.top},${rect.right},${rect.bottom}",
                    centerX = rect.centerX(),
                    centerY = rect.centerY()
                )
                nodes += info
                nodeRefs += node
            }
            if (depth < 20) {
                for (i in 0 until node.childCount) {
                    node.getChild(i)?.let { queue.add(it to depth + 1) }
                }
            }
        }
        refs = nodeRefs
        val digestSource = pkg + "|" + title + "|" + nodes.joinToString(";") {
            "${it.index}:${it.label}:${it.description}:${it.className}:${it.clickable}:${it.bounds}"
        }
        val snap = ScreenSnapshot(pkg, title.take(80), TextTools.sha256Hex(digestSource), nodes)
        lastSnapshot = snap
        return snap
    }

    fun snapshot(): ScreenSnapshot = buildSnapshot()

    fun uiTreeText(limit: Int = 60): String {
        val snap = buildSnapshot()
        if (snap.nodes.isEmpty()) return "No readable screen content."
        val sb = StringBuilder()
        sb.append("app=").append(snap.packageName.ifBlank { "unknown" })
        if (snap.windowTitle.isNotBlank()) sb.append(" screen=\"").append(snap.windowTitle).append('"')
        sb.append(" digest=").append(snap.digest.take(8)).append('\n')
        for (n in snap.nodes.take(limit)) {
            val label = n.label.ifBlank { n.description }
            if (label.isBlank() && !n.editable) continue
            sb.append(n.index).append(". [").append(n.className.ifBlank { "node" }).append("] ")
                .append(label.ifBlank { "(empty)" })
            if (n.editable) sb.append(n.description.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: " (input)")
            if (n.clickable) sb.append(" *tap")
            if (n.focused) sb.append(" *focus")
            sb.append('\n')
        }
        return sb.toString().trim()
    }

    fun tapText(query: String): ToolResult {
        val snap = buildSnapshot()
        return when (val m = NodeMatcher.bestMatch(query, snap.nodes)) {
            is MatchResult.Selected -> {
                val node = refs.getOrNull(m.node.index)
                if (node == null) ToolResult(false, "That item is no longer on screen.")
                else tapNode(node, m.node)
            }
            is MatchResult.Ambiguous -> {
                val names = m.candidates.joinToString(", ") { it.label.ifBlank { it.description }.take(30) }
                ToolResult(false, "Multiple matches for \"$query\": $names. Say \"show numbers\" and pick one.", needsConfirmation = false)
            }
            MatchResult.NotFound -> ToolResult(false, "Could not find \"$query\" on screen. Current screen:\n${uiTreeText(18)}")
        }
    }

    private fun tapNode(node: AccessibilityNodeInfo, info: UiNodeInfo): ToolResult {
        var current: AccessibilityNodeInfo? = node
        var depth = 0
        while (current != null && depth < 6) {
            if (current.isClickable && current.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                return ToolResult(true, "Tapped \"${info.label.ifBlank { info.description }}\".")
            }
            current = current.parent
            depth++
        }
        if (tapAt(info.centerX, info.centerY)) {
            return ToolResult(true, "Tapped \"${info.label.ifBlank { info.description }}\".")
        }
        return ToolResult(false, "The tap on \"${info.label.ifBlank { info.description }}\" was not dispatched.")
    }

    fun showNumbers(): ToolResult {
        val snap = buildSnapshot()
        val candidates = NodeMatcher.numberedCandidates(snap.nodes, 12)
        if (candidates.isEmpty()) return ToolResult(false, "No tappable items on screen.")
        numberedInfo = candidates
        numberedRefs = candidates.mapNotNull { refs.getOrNull(it.index) }
        val list = candidates.mapIndexed { i, n ->
            val label = n.label.ifBlank { n.description }
            "${i + 1}. $label"
        }.joinToString("\n")
        return ToolResult(true, "Tap a number:\n$list")
    }

    fun tapNumber(number: Int): ToolResult {
        if (numberedRefs.isEmpty() || numberedInfo.isEmpty()) {
            val shown = showNumbers()
            if (!shown.ok) return shown
        }
        val idx = number - 1
        if (idx !in numberedInfo.indices) {
            return ToolResult(false, "Number $number is not in the list.")
        }
        val node = numberedRefs.getOrNull(idx)
        return if (node == null) ToolResult(false, "That item is no longer on screen.")
        else tapNode(node, numberedInfo[idx])
    }

    fun tapNormalized(xPermille: Int, yPermille: Int): ToolResult {
        val dm = resources.displayMetrics
        val x = (dm.widthPixels * xPermille.coerceIn(0, 1000) / 1000f).toInt()
        val y = (dm.heightPixels * yPermille.coerceIn(0, 1000) / 1000f).toInt()
        return if (tapAt(x, y)) ToolResult(true, "Tapped at $x,$y.") else ToolResult(false, "Tap gesture failed.")
    }

    private fun tapAt(x: Int, y: Int): Boolean {
        if (x < 0 || y < 0) return false
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val stroke = GestureDescription.StrokeDescription(path, 0, 36)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        return dispatchGesture(gesture, null, null)
    }

    fun typeText(text: String, submit: Boolean): ToolResult {
        val snap = buildSnapshot()
        var target = refs.getOrNull(snap.nodes.indexOfFirst { it.focused && it.editable })
            ?: refs.getOrNull(snap.nodes.indexOfFirst { it.editable })
        if (target == null) return ToolResult(false, "No text field is visible on screen.")
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        var ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!ok) {
            val clip = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clip.setPrimaryClip(ClipData.newPlainText("chomu", text))
            target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            ok = target.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        }
        if (!ok) return ToolResult(false, "Could not type into the field.")
        if (submit) {
            val root = rootInActiveWindow
            val submitted = if (Build.VERSION.SDK_INT >= 30) {
                target.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            } else false
            if (!submitted && root != null) {
                val found = root.findAccessibilityNodeInfosByText("Send")
                    .firstOrNull { it.isClickable } ?: root.findAccessibilityNodeInfosByText("Search").firstOrNull { it.isClickable }
                found?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
        }
        return ToolResult(true, if (submit) "Typed and submitted." else "Typed the text.")
    }

    fun scroll(direction: String = "down"): ToolResult {
        val root = rootInActiveWindow ?: return ToolResult(false, "No active window.")
        val forward = direction.lowercase() in setOf("down", "forward", "right")
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var guard = 0
        while (queue.isNotEmpty() && guard++ < 400) {
            val n = queue.removeFirst()
            if (n.isScrollable && n.performAction(action)) return ToolResult(true, "Scrolled $direction.")
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
        }
        val dm = resources.displayMetrics
        val x = dm.widthPixels / 2f
        val path = Path().apply {
            if (forward) { moveTo(x, dm.heightPixels * 0.75f); lineTo(x, dm.heightPixels * 0.25f) }
            else { moveTo(x, dm.heightPixels * 0.25f); lineTo(x, dm.heightPixels * 0.75f) }
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 260)).build()
        return if (dispatchGesture(gesture, null, null)) ToolResult(true, "Scrolled $direction.")
        else ToolResult(false, "Scroll failed.")
    }

    fun globalAction(name: String): ToolResult {
        val action = when (name.lowercase()) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "lock_screen" -> GLOBAL_ACTION_LOCK_SCREEN
            else -> return ToolResult(false, "Unknown system action: $name")
        }
        return if (performGlobalAction(action)) ToolResult(true, "Done: $name.") else ToolResult(false, "System action failed: $name")
    }

    fun activePackage(): String = rootInActiveWindow?.packageName?.toString().orEmpty()

    companion object {
        @Volatile
        var instance: ChomuAccessibilityService? = null
            private set

        @Volatile
        var lastSnapshot: ScreenSnapshot? = null

        fun isEnabled(context: Context): Boolean {
            val expected = "${context.packageName}/${ChomuAccessibilityService::class.java.name}"
            val expectedShort = "${context.packageName}/.accessibility.ChomuAccessibilityService"
            val enabled = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            }.getOrNull().orEmpty()
            return enabled.split(':').any { it.equals(expected, true) || it.equals(expectedShort, true) } ||
                instance != null
        }
    }
}
