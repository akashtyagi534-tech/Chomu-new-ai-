package com.chomu.app.mcp

import com.chomu.app.brain.ToolExecutor
import com.chomu.app.core.ToolResult
import com.chomu.app.skills.SkillManager
import kotlinx.serialization.json.JsonObject

/** Exposes the shared phone tools over the loopback MCP bridge. */
class ChomuMcpTools(
    private val executor: ToolExecutor,
    private val skills: SkillManager
) : McpToolProvider {

    private val tools: List<McpToolSpec> = listOf(
        McpSchemas.tool("get_status", "Return CHOMU readiness: accessibility, keys, memory and MCP port.", emptyMap()),
        McpSchemas.tool("get_ui_tree", "Read the current screen as a numbered list of visible controls.",
            mapOf("limit" to McpSchemas.prop("integer", "Maximum nodes (default 60)"))),
        McpSchemas.tool("tap_text", "Tap a visible control by label. Sensitive labels (send/pay/delete/call) need user confirmation in the app.",
            mapOf("target" to McpSchemas.prop("string", "Label of the control")), listOf("target")),
        McpSchemas.tool("show_numbers", "Number the tappable controls on screen to disambiguate a match.", emptyMap()),
        McpSchemas.tool("tap_number", "Tap an item number produced by show_numbers.",
            mapOf("number" to McpSchemas.prop("integer", "1-based number")), listOf("number")),
        McpSchemas.tool("tap_normalized", "Tap at a 0-1000 normalized screen coordinate.",
            mapOf("x" to McpSchemas.prop("integer", "0..1000 across width"), "y" to McpSchemas.prop("integer", "0..1000 down height")), listOf("x", "y")),
        McpSchemas.tool("type_text", "Type into the focused or first visible text field.",
            mapOf("text" to McpSchemas.prop("string", "Text to type"), "submit" to McpSchemas.prop("boolean", "Submit after typing (needs confirmation)")), listOf("text")),
        McpSchemas.tool("global_action", "Run back, home, recents, notifications, quick_settings or lock_screen.",
            mapOf("action" to McpSchemas.prop("string", "Action name")), listOf("action")),
        McpSchemas.tool("scroll", "Scroll the screen up or down.",
            mapOf("direction" to McpSchemas.prop("string", "up or down"))),
        McpSchemas.tool("open_app", "Launch an installed app by name or package.",
            mapOf("app" to McpSchemas.prop("string", "App name or package")), listOf("app")),
        McpSchemas.tool("flash_toggle", "Turn the flashlight on/off or toggle it.",
            mapOf("enable" to McpSchemas.prop("boolean", "true=on, false=off, omit=toggle"))),
        McpSchemas.tool("speak", "Return text for CHOMU to show and speak.", mapOf("text" to McpSchemas.prop("string", "Text")), listOf("text")),
        McpSchemas.tool("save_memory", "Save a durable user fact (secrets are rejected).",
            mapOf("key" to McpSchemas.prop("string", "Short label"), "value" to McpSchemas.prop("string", "Value")), listOf("key", "value")),
        McpSchemas.tool("search_memory", "Search saved user facts.",
            mapOf("query" to McpSchemas.prop("string", "Search text"))),
        McpSchemas.tool("list_skills", "List built-in and installed CHOMU skills.", emptyMap())
    )

    override suspend fun listTools(): List<McpToolSpec> = tools

    override suspend fun callTool(name: String, arguments: JsonObject): ToolResult {
        val args = executor.parseArgsFromJson(arguments)
        return executor.execute(name, args)
    }
}
