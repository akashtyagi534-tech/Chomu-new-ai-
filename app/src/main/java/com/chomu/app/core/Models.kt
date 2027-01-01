package com.chomu.app.core

import kotlinx.serialization.Serializable

enum class VoiceState { IDLE, LISTENING, THINKING, SPEAKING, ERROR }

enum class ChatRole { USER, ASSISTANT, SYSTEM }

@Serializable
data class ChatMessage(
    val id: Long = System.nanoTime(),
    val role: String,
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val toolName: String? = null
)

data class UiNodeInfo(
    val index: Int,
    val label: String,
    val description: String,
    val className: String,
    val clickable: Boolean,
    val editable: Boolean,
    val focused: Boolean,
    val sensitive: Boolean,
    val bounds: String,
    val centerX: Int,
    val centerY: Int
)

data class ScreenSnapshot(
    val packageName: String,
    val windowTitle: String,
    val digest: String,
    val nodes: List<UiNodeInfo>,
    val timestamp: Long = System.currentTimeMillis()
)

data class ToolResult(
    val ok: Boolean,
    val message: String,
    val data: Map<String, String> = emptyMap(),
    val needsConfirmation: Boolean = false
)

@Serializable
data class SkillSummary(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val license: String,
    val source: String,
    val tags: List<String> = emptyList()
)

data class MemoryFact(
    val id: Long,
    val key: String,
    val value: String,
    val createdAt: Long,
    val updatedAt: Long
)

enum class RiskLevel { LOW, SENSITIVE }

data class PendingApproval(
    val id: String,
    val tool: String,
    val summary: String,
    val createdAtMs: Long,
    val expiresAtMs: Long,
    val argsJson: String = "{}"
)

data class AppSettings(
    val userName: String = "",
    val language: String = "auto",
    val hasGeminiKey: Boolean = false,
    val geminiKeyHint: String = "",
    val hasCartesiaKey: Boolean = false,
    val cartesiaKeyHint: String = "",
    val geminiTextModel: String = "gemini-2.5-flash",
    val geminiLiveModel: String = "gemini-2.0-flash-live-001",
    val geminiVoice: String = "Kore",
    val cartesiaModel: String = "sonic-2",
    val cartesiaVoiceId: String = "a0e99841-438c-4a64-b695-e035902adad6",
    val cartesiaVersion: String = "2025-04-16",
    val ttsEngine: String = "auto",
    val speakReplies: Boolean = true,
    val customInstructions: String = "",
    val skillsRegistryUrl: String = DEFAULT_REGISTRY_URL,
    val mcpToken: String = "",
    val mcpPort: Int = 8789,
    val liveToolsEnabled: Boolean = true,
    val overlayHint: Boolean = true
) {
    companion object {
        const val DEFAULT_REGISTRY_URL =
            "https://raw.githubusercontent.com/akashtyagi534-tech/CHOMU-SKILLS/main/registry.json"
        const val RELEASES_API_URL =
            "https://api.github.com/repos/akashtyagi534-tech/Chomu-new-ai-/releases/latest"
        const val RELEASES_PAGE_URL =
            "https://github.com/akashtyagi534-tech/Chomu-new-ai-/releases/latest"
    }
}
