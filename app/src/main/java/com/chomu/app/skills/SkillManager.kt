package com.chomu.app.skills

import android.content.Context
import com.chomu.app.BuildConfig
import com.chomu.app.core.ChomuPrefs
import com.chomu.app.core.SkillSummary
import com.chomu.app.core.TextTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

data class SkillRow(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val license: String,
    val source: String,
    val installedVersion: String?,
    val availableVersion: String?,
    val builtIn: Boolean
) {
    val updateAvailable: Boolean
        get() = availableVersion != null && installedVersion != null &&
            TextTools.compareVersions(availableVersion, installedVersion) > 0
}

/**
 * Manages the versioned skills registry: fetch, SHA-256 verification, per-version on-device
 * install and prompt-context assembly. Skill files are data, never executable code.
 */
class SkillManager(private val context: Context, private val prefs: ChomuPrefs) {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
    private val rootDir: File get() = File(context.filesDir, "skills")
    private val indexFile: File get() = File(rootDir, "installed.json")

    fun builtIns(): List<SkillSummary> = BUILT_INS

    @Synchronized
    fun installed(): List<InstalledSkill> {
        if (!indexFile.isFile) return emptyList()
        return runCatching {
            json.decodeFromString<List<InstalledSkill>>(indexFile.readText())
        }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun writeIndex(items: List<InstalledSkill>) {
        rootDir.mkdirs()
        indexFile.writeText(json.encodeToString(items))
    }

    suspend fun fetchRegistry(url: String = prefs.state.value.skillsRegistryUrl): Result<SkillRegistry> =
        withContext(Dispatchers.IO) {
            runCatching {
                val request = Request.Builder().url(url).header("Accept", "application/json").build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) error("Registry HTTP ${resp.code}")
                    val body = resp.body?.string() ?: error("Empty registry response")
                    when (val parsed = SkillRegistryParser.parse(body, BuildConfig.VERSION_NAME)) {
                        is RegistryParseResult.Ok -> parsed.registry
                        is RegistryParseResult.Error -> error(parsed.message)
                    }
                }
            }
        }

    suspend fun install(skill: RegistrySkill, registry: SkillRegistry): Result<InstalledSkill> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(Regex("^[a-z0-9][a-z0-9._-]{1,63}$").matches(skill.id)) { "Invalid skill id" }
                require(TextTools.isSafeRelativePath(skill.entry)) { "Unsafe entry path" }
                val base = registry.raw_base_url.ifBlank {
                    SkillRegistryParser.registryBaseUrl(prefs.state.value.skillsRegistryUrl)
                }.let { if (it.endsWith("/")) it else "$it/" }
                val url = base + skill.entry
                val request = Request.Builder().url(url).build()
                client.newCall(request).execute().use { resp ->
                    if (!resp.isSuccessful) error("Skill download HTTP ${resp.code}")
                    val body = resp.body?.string() ?: error("Empty skill file")
                    if (skill.sha256.isNotEmpty()) {
                        val actual = TextTools.sha256Hex(body)
                        if (!actual.equals(skill.sha256, ignoreCase = true)) {
                            error("SHA-256 mismatch for ${skill.id}")
                        }
                    }
                    val targetDir = File(rootDir, "skills/${skill.id}/${skill.version}")
                    if (!targetDir.canonicalPath.startsWith(rootDir.canonicalPath + File.separator)) {
                        error("Refusing to write outside skills directory")
                    }
                    targetDir.mkdirs()
                    File(targetDir, "SKILL.md").writeText(body)
                    val installed = InstalledSkill(
                        id = skill.id,
                        version = skill.version,
                        name = skill.name.ifBlank { skill.id },
                        description = skill.description,
                        license = skill.license,
                        source = skill.source,
                        installedAt = System.currentTimeMillis(),
                        sha256 = TextTools.sha256Hex(body)
                    )
                    val current = installed().filterNot { it.id == installed.id } + installed
                    writeIndex(current)
                    installed
                }
            }
        }

    fun skillText(id: String, installedVersion: String? = null): String? {
        val item = installed().firstOrNull { it.id == id } ?: return null
        if (installedVersion != null && item.version != installedVersion) return null
        val file = File(rootDir, "skills/${item.id}/${item.version}/SKILL.md")
        if (!file.isFile) return null
        return runCatching { file.readText() }.getOrNull()
    }

    fun uninstall(id: String) {
        val remaining = installed().filterNot { it.id == id }
        writeIndex(remaining)
        runCatching { File(rootDir, "skills/$id").deleteRecursively() }
    }

    fun rows(registry: SkillRegistry?): List<SkillRow> {
        val installedById = installed().associateBy { it.id }
        val registryById = registry?.skills?.associateBy { it.id }.orEmpty()
        val out = ArrayList<SkillRow>()
        for (b in builtIns()) {
            out += SkillRow(
                id = b.id, name = b.name, version = b.version, description = b.description,
                license = b.license, source = "built-in", installedVersion = b.version,
                availableVersion = registryById[b.id]?.version, builtIn = true
            )
        }
        val ids = (registryById.keys + installedById.keys).filterNot { id -> builtIns().any { it.id == id } }.sorted()
        for (id in ids) {
            val r = registryById[id]
            val i = installedById[id]
            out += SkillRow(
                id = id,
                name = r?.name?.ifBlank { id } ?: i!!.name,
                version = r?.version ?: i!!.version,
                description = r?.description?.takeIf { it.isNotBlank() } ?: i!!.description,
                license = r?.license ?: i!!.license,
                source = r?.source ?: i!!.source,
                installedVersion = i?.version,
                availableVersion = r?.version,
                builtIn = false
            )
        }
        return out
    }

    /** Trusted skill instructions injected into the system prompt (size-capped). */
    fun promptContext(maxChars: Int = 6000): String {
        val items = installed().sortedByDescending { it.installedAt }
        if (items.isEmpty()) return ""
        val sb = StringBuilder()
        for (item in items) {
            if (sb.length >= maxChars) break
            val text = skillText(item.id)?.take(2200) ?: continue
            sb.append("\n\n### Skill: ${item.name} (v${item.version})\n")
            sb.append(text)
        }
        return sb.toString().take(maxChars)
    }

    companion object {
        val BUILT_INS = listOf(
            SkillSummary("chomu-core", "CHOMU Core", "1.0.0", "Core persona, tool use and safety rules.", "MIT", "built-in", listOf("core", "safety")),
            SkillSummary("chomu-voice", "CHOMU Voice", "1.0.0", "Voice pipeline and audio troubleshooting.", "MIT", "built-in", listOf("voice")),
            SkillSummary("chomu-screen-control", "CHOMU Screen Control", "1.0.0", "Accessibility snapshot loop, matching and safety gate.", "MIT", "built-in", listOf("accessibility")),
            SkillSummary("chomu-mcp-bridge", "CHOMU MCP Bridge", "1.0.0", "Loopback MCP bridge reference.", "MIT", "built-in", listOf("mcp")),
            SkillSummary("chomu-memory", "CHOMU Memory", "1.0.0", "What to remember and what to redact.", "MIT", "built-in", listOf("memory")),
            SkillSummary("chomu-skills-authoring", "CHOMU Skill Authoring", "1.0.0", "How to write skills for CHOMU-SKILLS.", "MIT", "built-in", listOf("skills"))
        )
    }
}
