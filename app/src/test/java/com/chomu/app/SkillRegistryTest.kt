package com.chomu.app

import com.chomu.app.skills.RegistryParseResult
import com.chomu.app.skills.SkillRegistryParser
import com.chomu.app.skills.SkillRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillRegistryTest {

    private val hash = "a".repeat(64)

    private fun registry(skills: String = """[{"id":"chomu-core","name":"Core","version":"1.0.0","description":"d","entry":"skills/chomu-core/SKILL.md","license":"MIT","source":"original","tags":["core"],"sha256":"$hash","min_app_version":"1.0.0"}]""") = """
        {
          "schema_version": 1,
          "name": "CHOMU-SKILLS",
          "version": "1.0.0",
          "updated_at": "2027-01-01",
          "min_app_version": "1.0.0",
          "repository": "https://github.com/akashtyagi534-tech/CHOMU-SKILLS",
          "raw_base_url": "https://raw.githubusercontent.com/akashtyagi534-tech/CHOMU-SKILLS/main/",
          "skills": $skills
        }
    """.trimIndent()

    private fun errorOf(raw: String, appVersion: String = "1.0.0"): String {
        val result = SkillRegistryParser.parse(raw, appVersion)
        assertTrue("expected error but got $result", result is RegistryParseResult.Error)
        return (result as RegistryParseResult.Error).message
    }

    @Test fun validRegistryParses() {
        val result = SkillRegistryParser.parse(registry(), "1.0.0")
        assertTrue(result is RegistryParseResult.Ok)
        val reg = (result as RegistryParseResult.Ok).registry
        assertEquals("CHOMU-SKILLS", reg.name)
        assertEquals(1, reg.skills.size)
        assertEquals("chomu-core", reg.skills[0].id)
        assertEquals("skills/chomu-core/SKILL.md", reg.skills[0].entry)
        assertEquals(listOf("core"), reg.skills[0].tags)
    }

    @Test fun rejectsBadSchemaAndJson() {
        assertTrue(errorOf("not json").contains("valid JSON"))
        assertTrue(errorOf("""{"skills":[]}""").contains("schema_version"))
        assertTrue(errorOf("""{"schema_version":2,"skills":[]}""").contains("Unsupported"))
        assertTrue(errorOf("""{"schema_version":1}""").contains("skills"))
    }

    @Test fun rejectsUnsafeEntriesAndBadIds() {
        assertTrue(errorOf(registry("""[{"id":"xx","entry":"../secret.md"}]""")).contains("Unsafe"))
        assertTrue(errorOf(registry("""[{"id":"Bad ID","entry":"a.md"}]""")).contains("Invalid skill id"))
        assertTrue(errorOf(registry("""[{"id":"ok","entry":"/abs.md"}]""")).contains("Unsafe"))
        assertTrue(errorOf(registry("""[{"id":"ok","entry":"a.md","sha256":"xyz"}]""")).contains("sha256"))
    }

    @Test fun rejectsDuplicateIdsAndMalformedSkills() {
        assertTrue(errorOf(registry("""[{"id":"dup","entry":"a.md"},{"id":"dup","entry":"b.md"}]""")).contains("Duplicate"))
        assertTrue(errorOf(registry("""[{"entry":"a.md"}]""")).contains("malformed"))
    }

    @Test fun filtersSkillsNeedingNewerAppOrRejectsRegistryForNewerApp() {
        val newerSkill = registry("""[{"id":"future","entry":"a.md","min_app_version":"2.0.0"}]""")
        val filtered = SkillRegistryParser.parse(newerSkill, "1.0.0")
        assertTrue(filtered is RegistryParseResult.Ok)
        assertEquals(0, (filtered as RegistryParseResult.Ok).registry.skills.size)

        val newerRegistry = registry().replace("\"min_app_version\": \"1.0.0\",\n  \"repository\"", "\"min_app_version\": \"2.0.0\",\n  \"repository\"")
        assertTrue(errorOf(newerRegistry, "1.0.0").contains("requires app version 2.0.0"))
    }

    @Test fun registryBaseUrlNormalization() {
        assertEquals(
            "https://raw.githubusercontent.com/u/r/main/",
            SkillRegistryParser.registryBaseUrl("https://raw.githubusercontent.com/u/r/main/registry.json")
        )
        assertEquals(
            "https://example.com/base/",
            SkillRegistryParser.registryBaseUrl("https://example.com/base")
        )
        assertEquals(
            "https://example.com/base/",
            SkillRegistryParser.registryBaseUrl("https://example.com/base/")
        )
    }

    @Test fun skillRowUpdateDetection() {
        val updatable = SkillRow("a", "A", "2.0.0", "d", "MIT", "s", "1.0.0", "2.0.0", false)
        assertTrue(updatable.updateAvailable)
        val current = SkillRow("a", "A", "1.0.0", "d", "MIT", "s", "1.0.0", "1.0.0", false)
        assertFalse(current.updateAvailable)
        val fresh = SkillRow("a", "A", "1.0.0", "d", "MIT", "s", null, "1.0.0", false)
        assertFalse(fresh.updateAvailable)
    }
}
