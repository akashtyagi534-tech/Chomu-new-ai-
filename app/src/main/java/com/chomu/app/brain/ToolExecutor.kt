package com.chomu.app.brain

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import com.chomu.app.accessibility.ChomuAccessibilityService
import com.chomu.app.core.ChomuPrefs
import com.chomu.app.core.PendingApproval
import com.chomu.app.core.SafetyGate
import com.chomu.app.core.TextTools
import com.chomu.app.core.ToolResult
import com.chomu.app.data.MemoryDb
import com.chomu.app.data.SaveResult
import com.chomu.app.skills.SkillManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Single entry point for every phone action, shared by the chat router, Gemini Live tool
 * calls and the MCP bridge. Consequential actions pass through [SafetyGate] first.
 */
class ToolExecutor(
    private val context: Context,
    private val prefs: ChomuPrefs,
    private val db: MemoryDb,
    private val skills: SkillManager,
    private val safety: SafetyGate
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun execute(name: String, args: Map<String, Any?>, approved: Boolean = false): ToolResult {
        if (!approved && isSensitiveCall(name, args)) {
            val summary = describe(name, args)
            val argsJson = buildJsonObject {
                for ((k, v) in args) {
                    when (v) {
                        is Boolean -> put(k, v)
                        is Int -> put(k, v)
                        is Long -> put(k, v)
                        is Number -> put(k, v.toDouble())
                        null -> Unit
                        else -> put(k, v.toString())
                    }
                }
            }.toString()
            safety.requireApproval(name, summary, "Tap \"$summary\"?", argsJson)
            return ToolResult(
                ok = false,
                message = "Please confirm: I am about to \"$summary\". Reply yes to proceed or no to cancel.",
                needsConfirmation = true
            )
        }
        return executeRaw(name, args)
    }

    suspend fun executeApproved(approvalId: String? = null): ToolResult {
        val pending = safety.consume(approvalId)
            ?: return ToolResult(false, "That confirmation expired or was already used.")
        val args = parseArgs(pending.argsJson)
        return executeRaw(pending.tool, args)
    }

    /** Executes an approval that was already consumed from [SafetyGate]. */
    suspend fun executePending(pending: PendingApproval): ToolResult =
        executeRaw(pending.tool, parseArgs(pending.argsJson))

    fun isSensitiveCall(name: String, args: Map<String, Any?>): Boolean = when (name) {
        "tap_text" -> TextTools.isSensitiveLabel(args["target"]?.toString())
        "type_text" -> args["submit"] == true || args["submit"]?.toString() == "true"
        else -> false
    }

    private fun describe(name: String, args: Map<String, Any?>): String = when (name) {
        "tap_text" -> args["target"]?.toString()?.take(60).orEmpty()
        "type_text" -> "type text and submit"
        else -> name
    }

    private fun parseArgs(raw: String): Map<String, Any?> {
        val obj = runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull() ?: return emptyMap()
        val out = HashMap<String, Any?>()
        for ((k, v) in obj) {
            val p = v as? JsonPrimitive
            out[k] = when {
                p == null -> v.toString()
                p.isString -> p.content
                p.contentOrNull == "true" -> true
                p.contentOrNull == "false" -> false
                p.contentOrNull?.toIntOrNull() != null -> p.contentOrNull!!.toInt()
                else -> p.content
            }
        }
        return out
    }

    fun parseArgsFromJson(obj: JsonObject): Map<String, Any?> = parseArgs(obj.toString())

    private suspend fun executeRaw(name: String, args: Map<String, Any?>): ToolResult = when (name) {
        "get_status" -> getStatus()
        "get_ui_tree" -> withService { ToolResult(true, it.uiTreeText((args["limit"] as? Number)?.toInt() ?: 60)) }
        "tap_text" -> {
            val target = args["target"]?.toString()?.trim().orEmpty()
            if (target.isEmpty()) ToolResult(false, "Missing target label.")
            else withService { it.tapText(target) }
        }
        "tap_number" -> withService { it.tapNumber((args["number"] as? Number)?.toInt() ?: args["number"]?.toString()?.toIntOrNull() ?: 0) }
        "show_numbers" -> withService { it.showNumbers() }
        "tap_normalized" -> withService {
            it.tapNormalized(
                (args["x"] as? Number)?.toInt() ?: 0,
                (args["y"] as? Number)?.toInt() ?: 0
            )
        }
        "type_text" -> {
            val text = args["text"]?.toString().orEmpty()
            val submit = args["submit"] == true || args["submit"]?.toString() == "true"
            if (text.isEmpty()) ToolResult(false, "Nothing to type.")
            else withService { it.typeText(text, submit) }
        }
        "global_action" -> withService { it.globalAction(args["action"]?.toString().orEmpty()) }
        "scroll" -> withService { it.scroll(args["direction"]?.toString() ?: "down") }
        "open_app" -> openApp(args["app"]?.toString().orEmpty())
        "flash_toggle" -> {
            val raw = args["enable"]
            val enable: Boolean? = when {
                raw == null -> null
                raw is Boolean -> raw
                raw.toString() == "true" -> true
                raw.toString() == "false" -> false
                else -> null
            }
            toggleFlash(enable)
        }
        "speak" -> {
            val text = args["text"]?.toString().orEmpty().trim()
            if (text.isEmpty()) ToolResult(false, "Nothing to say.") else ToolResult(true, text.take(600))
        }
        "save_memory" -> {
            val key = args["key"]?.toString().orEmpty()
            val value = args["value"]?.toString().orEmpty()
            when (db.saveFact(key, value)) {
                SaveResult.SAVED -> ToolResult(true, "Saved: $key.")
                SaveResult.REJECTED_SECRET -> ToolResult(false, "Not saved: that looks like a secret or password.")
                SaveResult.EMPTY -> ToolResult(false, "Both key and value are required.")
            }
        }
        "search_memory" -> {
            val q = args["query"]?.toString().orEmpty()
            val facts = if (q.isBlank()) db.listFacts(5) else db.searchFacts(q, 5)
            if (facts.isEmpty()) ToolResult(true, "I don't remember anything about that yet.")
            else ToolResult(true, facts.joinToString("\n") { "- ${it.key}: ${it.value}" })
        }
        "list_skills" -> {
            val installed = skills.installed()
            val builtIn = skills.builtIns().map { "${it.id} (built-in v${it.version})" }
            val extra = installed.map { "${it.id} (v${it.version}, ${it.license})" }
            ToolResult(true, (builtIn + extra).joinToString("\n"))
        }
        else -> ToolResult(false, "Unknown tool: $name")
    }

    private suspend fun withService(block: (ChomuAccessibilityService) -> ToolResult): ToolResult {
        val service = ChomuAccessibilityService.instance
            ?: return ToolResult(false, "Screen control is off. Enable CHOMU Screen Control in Settings > Accessibility.")
        return withContext(Dispatchers.Main.immediate) {
            runCatching { block(service) }.getOrElse { ToolResult(false, "Screen action failed: ${it.message ?: "unknown error"}") }
        }
    }

    private fun getStatus(): ToolResult {
        val accessible = ChomuAccessibilityService.instance != null
        val s = prefs.state.value
        return ToolResult(
            true,
            "CHOMU is ready. Screen control: ${if (accessible) "on" else "off"} · Gemini key: ${if (s.hasGeminiKey) "set" else "missing"} · " +
                "Cartesia key: ${if (s.hasCartesiaKey) "set" else "missing"} · Memory facts: ${db.listFacts(200).size} · " +
                "Installed skills: ${skills.installed().size} · MCP port: ${s.mcpPort}",
            data = mapOf(
                "accessibility" to accessible.toString(),
                "hasGeminiKey" to s.hasGeminiKey.toString(),
                "hasCartesiaKey" to s.hasCartesiaKey.toString(),
                "mcpPort" to s.mcpPort.toString()
            )
        )
    }

    private suspend fun openApp(query: String): ToolResult = withContext(Dispatchers.Main.immediate) {
        val q = query.trim()
        if (q.isEmpty()) return@withContext ToolResult(false, "Which app should I open?")
        val pm = context.packageManager
        var intent: Intent? = if (q.contains('.')) pm.getLaunchIntentForPackage(q) else null
        if (intent == null) {
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = runCatching { pm.queryIntentActivities(launcher, 0) }.getOrDefault(emptyList())
            val best = resolved.map { ri ->
                val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault("")
                Triple(ri, label, maxOf(TextTools.matchScore(q, label), TextTools.matchScore(q, ri.activityInfo.packageName.substringAfterLast('.'))))
            }.maxByOrNull { it.third }
            if (best != null && best.third >= 0.72f) {
                intent = pm.getLaunchIntentForPackage(best.first.activityInfo.packageName)
            }
        }
        val launch = intent
        if (launch == null) return@withContext ToolResult(false, "I could not find an app called \"$q\".")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return@withContext runCatching {
            context.startActivity(launch)
            ToolResult(true, "Opening $q.")
        }.getOrElse { ToolResult(false, "Could not open $q: ${it.message}") }
    }

    private fun toggleFlash(enable: Boolean?): ToolResult {
        return runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull { cid ->
                cm.getCameraCharacteristics(cid).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ToolResult(false, "This device has no flashlight.")
            val target = enable ?: !flashOn
            cm.setTorchMode(id, target)
            flashOn = target
            ToolResult(true, if (target) "Flashlight on." else "Flashlight off.")
        }.getOrElse { ToolResult(false, "Flashlight failed: ${it.message}") }
    }

    private var flashOn = false

    companion object {
        fun resultToJson(result: ToolResult): String = buildJsonObject {
            put("ok", result.ok)
            put("message", result.message)
            if (result.needsConfirmation) put("needs_confirmation", true)
            if (result.data.isNotEmpty()) {
                put("data", buildJsonObject { for ((k, v) in result.data) put(k, v) })
            }
        }.toString()
    }
}
