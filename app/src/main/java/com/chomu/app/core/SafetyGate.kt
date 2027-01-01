package com.chomu.app.core

import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicReference

/**
 * Single-use approval gate for consequential phone actions (send, pay, delete, call...).
 * An approval is scoped to one tool + target summary and expires after [ttlMs].
 */
class SafetyGate(
    private val ttlMs: Long = 60_000L,
    private val clock: () -> Long = System::currentTimeMillis,
    private val idGenerator: () -> String = { SecureRandom().nextInt(0x7fffffff).toString(36) }
) {
    private val pending = AtomicReference<PendingApproval?>(null)

    fun classify(label: String?): RiskLevel =
        if (TextTools.isSensitiveLabel(label)) RiskLevel.SENSITIVE else RiskLevel.LOW

    fun requireApproval(tool: String, target: String, summary: String, argsJson: String = "{}"): PendingApproval {
        val now = clock()
        val approval = PendingApproval(
            id = idGenerator(),
            tool = tool,
            summary = summary.ifBlank { target },
            createdAtMs = now,
            expiresAtMs = now + ttlMs,
            argsJson = argsJson
        )
        pending.set(approval)
        return approval
    }

    fun current(): PendingApproval? {
        val p = pending.get() ?: return null
        if (clock() > p.expiresAtMs) {
            pending.compareAndSet(p, null)
            return null
        }
        return p
    }

    fun cancel(): Boolean = pending.getAndSet(null) != null

    /** Consumes the pending approval when [approvalId] matches (or is null for "latest"). */
    fun consume(approvalId: String? = null): PendingApproval? {
        val p = pending.get() ?: return null
        if (approvalId != null && p.id != approvalId) return null
        if (clock() > p.expiresAtMs) {
            pending.compareAndSet(p, null)
            return null
        }
        return if (pending.compareAndSet(p, null)) p else null
    }

    fun isAffirmative(text: String): Boolean {
        val n = TextTools.normalize(text)
        return n in AFFIRMATIVE || n.startsWith("yes ") || n.startsWith("haan") || n == "हाँ" || n == "हां"
    }

    fun isNegative(text: String): Boolean {
        val n = TextTools.normalize(text)
        return n in NEGATIVE || n.startsWith("no ") || n.startsWith("nahi") || n == "नहीं"
    }

    companion object {
        private val AFFIRMATIVE = setOf(
            "yes", "y", "yeah", "yep", "ok", "okay", "sure", "confirm", "confirmed", "do it",
            "proceed", "go ahead", "haan", "han", "ha", "theek hai", "thik hai", "kar do",
            "हाँ", "हां", "ठीक है", "करो"
        )
        private val NEGATIVE = setOf(
            "no", "n", "nope", "cancel", "stop", "don't", "dont", "do not", "abort", "nahi",
            "nahin", "na", "mat karo", "रद्द", "नहीं", "मत करो"
        )
    }
}
