package com.chomu.app

import com.chomu.app.core.RiskLevel
import com.chomu.app.core.SafetyGate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyGateTest {

    @Test fun classifyUsesSensitiveLabels() {
        val gate = SafetyGate()
        assertEquals(RiskLevel.SENSITIVE, gate.classify("Send"))
        assertEquals(RiskLevel.SENSITIVE, gate.classify("Delete account"))
        assertEquals(RiskLevel.LOW, gate.classify("Search"))
        assertEquals(RiskLevel.LOW, gate.classify(null))
    }

    @Test fun approvalIsSingleUse() {
        val gate = SafetyGate(idGenerator = { "abc" })
        val approval = gate.requireApproval("tap_text", "Send", "Tap \"Send\"?")
        assertEquals("abc", approval.id)
        assertEquals("Tap \"Send\"?", approval.summary)
        assertNotNull(gate.current())
        assertNull(gate.consume("wrong"))
        assertNotNull(gate.current())
        assertNotNull(gate.consume("abc"))
        assertNull(gate.current())
        assertNull(gate.consume("abc"))
    }

    @Test fun approvalExpires() {
        var now = 1_000L
        val gate = SafetyGate(ttlMs = 100L, clock = { now }, idGenerator = { "x" })
        gate.requireApproval("type_text", "abc", "Type and submit")
        now = 1_050L
        assertNotNull(gate.current())
        now = 1_200L
        assertNull(gate.current())
        assertNull(gate.consume("x"))
    }

    @Test fun cancelClearsPending() {
        val gate = SafetyGate()
        gate.requireApproval("tap_text", "Pay", "Tap Pay?")
        assertTrue(gate.cancel())
        assertFalse(gate.cancel())
        assertNull(gate.current())
    }

    @Test fun affirmativeAndNegativeParsing() {
        val gate = SafetyGate()
        assertTrue(gate.isAffirmative("yes"))
        assertTrue(gate.isAffirmative("Yes please"))
        assertTrue(gate.isAffirmative("haan"))
        assertTrue(gate.isAffirmative("haan ji"))
        assertTrue(gate.isAffirmative("हाँ"))
        assertTrue(gate.isAffirmative("ok"))
        assertFalse(gate.isAffirmative("no"))
        assertTrue(gate.isNegative("no"))
        assertTrue(gate.isNegative("no thanks"))
        assertTrue(gate.isNegative("nahi"))
        assertTrue(gate.isNegative("cancel"))
        assertTrue(gate.isNegative("मत करो"))
        assertFalse(gate.isNegative("yes"))
    }
}
