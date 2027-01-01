package com.chomu.app

import com.chomu.app.core.TextTools
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TextToolsTest {

    @Test fun normalizeCollapsesWhitespaceAndCase() {
        assertEquals("hello, world", TextTools.normalize("  Hello,   WORLD! "))
        assertEquals("", TextTools.normalize(null))
        assertEquals("", TextTools.normalize("   "))
        assertEquals("search", TextTools.normalize("Search."))
    }

    @Test fun stripRoleRemovesUiRoleSuffixes() {
        assertEquals("send", TextTools.stripRole("Send button"))
        assertEquals("search", TextTools.stripRole("Search tab"))
        assertEquals("", TextTools.stripRole("बटन"))
        assertEquals("home", TextTools.stripRole("Home"))
    }

    @Test fun sensitiveLabelDetection() {
        assertTrue(TextTools.isSensitiveLabel("Send"))
        assertTrue(TextTools.isSensitiveLabel("Send message"))
        assertTrue(TextTools.isSensitiveLabel("Delete account"))
        assertTrue(TextTools.isSensitiveLabel("Pay now"))
        assertTrue(TextTools.isSensitiveLabel("भेजें"))
        assertFalse(TextTools.isSensitiveLabel("Messenger"))
        assertFalse(TextTools.isSensitiveLabel("Search"))
        assertFalse(TextTools.isSensitiveLabel(""))
    }

    @Test fun sensitiveFieldDetection() {
        assertTrue(TextTools.isSensitiveField("Enter OTP"))
        assertTrue(TextTools.isSensitiveField("Password"))
        assertTrue(TextTools.isSensitiveField("CVV"))
        assertFalse(TextTools.isSensitiveField("Username"))
        assertFalse(TextTools.isSensitiveField(null))
    }

    @Test fun secretDetection() {
        assertTrue(TextTools.looksLikeSecret("password", "anything"))
        assertTrue(TextTools.looksLikeSecret("api_key", "abc"))
        assertTrue(TextTools.looksLikeSecret("note", "AIza" + "A".repeat(30)))
        assertTrue(TextTools.looksLikeSecret("note", "4111 1111 1111 1111"))
        assertTrue(TextTools.looksLikeSecret("note", "otp: 123456"))
        assertFalse(TextTools.looksLikeSecret("name", "Akash"))
        assertFalse(TextTools.looksLikeSecret("favourite", "blue"))
    }

    @Test fun maskSecretKeepsLastFour() {
        assertEquals("••••7890", TextTools.maskSecret("sk-1234567890"))
        assertEquals("••••ab", TextTools.maskSecret("ab"))
        assertEquals("", TextTools.maskSecret("  "))
    }

    @Test fun levenshteinDistance() {
        assertEquals(0, TextTools.levenshtein("same", "same"))
        assertEquals(3, TextTools.levenshtein("kitten", "sitting"))
        assertEquals(4, TextTools.levenshtein("", "test"))
    }

    @Test fun matchScoreOrdering() {
        assertEquals(1.0f, TextTools.matchScore("Search", "Search"))
        assertEquals(0.97f, TextTools.matchScore("search button", "Search"))
        assertEquals(0.90f, TextTools.matchScore("set", "Settings"))
        assertEquals(0.78f, TextTools.matchScore("settngs", "settings"), 0.0001f)
        assertEquals(0f, TextTools.matchScore("zzz", "Search"), 0.0001f)
        assertEquals(0f, TextTools.matchScore("", "Search"), 0.0001f)
    }

    @Test fun sha256KnownVector() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            TextTools.sha256Hex("abc")
        )
    }

    @Test fun compareVersions() {
        assertEquals(0, TextTools.compareVersions("v1.2.0", "1.2.0"))
        assertTrue(TextTools.compareVersions("1.10.0", "1.9.9") > 0)
        assertTrue(TextTools.compareVersions("1.0.0", "1.0.1") < 0)
        assertTrue(TextTools.compareVersions("2.0.0", "1.99.99") > 0)
    }

    @Test fun safeRelativePath() {
        assertTrue(TextTools.isSafeRelativePath("skills/chomu-core/SKILL.md"))
        assertFalse(TextTools.isSafeRelativePath("../secret"))
        assertFalse(TextTools.isSafeRelativePath("/etc/passwd"))
        assertFalse(TextTools.isSafeRelativePath("a//b"))
        assertFalse(TextTools.isSafeRelativePath("https://example.com/x"))
        assertFalse(TextTools.isSafeRelativePath("a\\b"))
        assertFalse(TextTools.isSafeRelativePath(""))
    }

    @Test fun languageDetection() {
        assertEquals("hi", TextTools.detectLanguage("नमस्ते कैसे हो"))
        assertEquals("hinglish", TextTools.detectLanguage("mujhe batao kya hai"))
        assertEquals("en", TextTools.detectLanguage("hello there"))
    }
}
