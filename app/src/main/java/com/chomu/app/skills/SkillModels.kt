package com.chomu.app.skills

import com.chomu.app.core.TextTools
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

@Serializable
data class RegistrySkill(
    val id: String,
    val name: String = "",
    val version: String = "1.0.0",
    val description: String = "",
    val entry: String,
    val license: String = "UNKNOWN",
    val source: String = "unknown",
    val tags: List<String> = emptyList(),
    val sha256: String = "",
    val min_app_version: String = "1.0.0"
)

@Serializable
data class SkillRegistry(
    val schema_version: Int = 1,
    val name: String = "CHOMU-SKILLS",
    val version: String = "1.0.0",
    val updated_at: String = "",
    val min_app_version: String = "1.0.0",
    val repository: String = "",
    val raw_base_url: String = "",
    val skills: List<RegistrySkill> = emptyList()
)

@Serializable
data class InstalledSkill(
    val id: String,
    val version: String,
    val name: String,
    val description: String,
    val license: String,
    val source: String,
    val installedAt: Long,
    val sha256: String
)

sealed class RegistryParseResult {
    data class Ok(val registry: SkillRegistry) : RegistryParseResult()
    data class Error(val message: String) : RegistryParseResult()
}

/** Strict parser for the versioned CHOMU-SKILLS registry (schema_version 1). */
object SkillRegistryParser {
    const val SUPPORTED_SCHEMA = 1
    private val ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{1,63}$")
    private val json = Json { ignoreUnknownKeys = true }

    fun parse(raw: String, appVersion: String = "1.0.0"): RegistryParseResult {
        val root: JsonElement = runCatching { json.parseToJsonElement(raw) }.getOrElse {
            return RegistryParseResult.Error("Registry is not valid JSON")
        }
        val obj = runCatching { root.jsonObject }.getOrNull()
            ?: return RegistryParseResult.Error("Registry root must be an object")
        val schema = obj["schema_version"]?.jsonPrimitive?.intOrNull
            ?: return RegistryParseResult.Error("Missing schema_version")
        if (schema != SUPPORTED_SCHEMA) {
            return RegistryParseResult.Error("Unsupported registry schema_version $schema (app supports $SUPPORTED_SCHEMA)")
        }
        val appMin = obj["min_app_version"]?.jsonPrimitive?.contentOrNullSafe() ?: "1.0.0"
        if (TextTools.compareVersions(appVersion, appMin) < 0) {
            return RegistryParseResult.Error("Registry requires app version $appMin or newer")
        }
        val arr = obj["skills"]?.jsonArray
            ?: return RegistryParseResult.Error("Missing skills array")
        if (arr.size > MAX_SKILLS) return RegistryParseResult.Error("Registry lists too many skills")

        val skills = ArrayList<RegistrySkill>()
        val seen = HashSet<String>()
        for ((i, el) in arr.withIndex()) {
            val s = runCatching { json.decodeFromJsonElement(RegistrySkill.serializer(), el) }.getOrElse {
                return RegistryParseResult.Error("Skill #$i is malformed")
            }
            if (!ID_REGEX.matches(s.id)) return RegistryParseResult.Error("Invalid skill id: ${s.id}")
            if (!seen.add(s.id)) return RegistryParseResult.Error("Duplicate skill id: ${s.id}")
            if (!TextTools.isSafeRelativePath(s.entry)) {
                return RegistryParseResult.Error("Unsafe entry path for ${s.id}")
            }
            if (s.sha256.isNotEmpty() && !Regex("^[0-9a-fA-F]{64}$").matches(s.sha256)) {
                return RegistryParseResult.Error("Invalid sha256 for ${s.id}")
            }
            if (TextTools.compareVersions(appVersion, s.min_app_version) < 0) continue
            skills += s
        }
        val registry = SkillRegistry(
            schema_version = schema,
            name = obj["name"]?.jsonPrimitive?.contentOrNullSafe() ?: "CHOMU-SKILLS",
            version = obj["version"]?.jsonPrimitive?.contentOrNullSafe() ?: "1.0.0",
            updated_at = obj["updated_at"]?.jsonPrimitive?.contentOrNullSafe() ?: "",
            min_app_version = appMin,
            repository = obj["repository"]?.jsonPrimitive?.contentOrNullSafe() ?: "",
            raw_base_url = obj["raw_base_url"]?.jsonPrimitive?.contentOrNullSafe() ?: "",
            skills = skills
        )
        return RegistryParseResult.Ok(registry)
    }

    fun registryBaseUrl(registryUrl: String): String {
        val clean = registryUrl.trim()
        return when {
            clean.endsWith("/registry.json") -> clean.removeSuffix("registry.json")
            clean.endsWith("/") -> clean
            else -> if (clean.endsWith("/")) clean else "$clean/"
        }
    }

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? =
        if (this is kotlinx.serialization.json.JsonNull) null else content

    private const val MAX_SKILLS = 500
}
