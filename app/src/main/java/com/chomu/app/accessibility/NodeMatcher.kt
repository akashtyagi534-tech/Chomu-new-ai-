package com.chomu.app.accessibility

import com.chomu.app.core.TextTools
import com.chomu.app.core.UiNodeInfo

sealed class MatchResult {
    data class Selected(val node: UiNodeInfo, val score: Float) : MatchResult()
    data class Ambiguous(val candidates: List<UiNodeInfo>) : MatchResult()
    object NotFound : MatchResult()
}

/** Pure on-screen label matcher with strict tie rejection. */
object NodeMatcher {
    const val THRESHOLD = 0.72f

    private data class Scored(val node: UiNodeInfo, val score: Float)

    fun bestMatch(query: String, nodes: List<UiNodeInfo>): MatchResult {
        if (query.isBlank()) return MatchResult.NotFound
        val scored = ArrayList<Scored>()
        for (n in nodes) {
            if (n.sensitive) continue
            var score = maxOf(
                TextTools.matchScore(query, n.label),
                TextTools.matchScore(query, n.description)
            )
            if (score > 0f && n.clickable) score = (score + 0.02f).coerceAtMost(1f)
            if (score >= THRESHOLD) scored += Scored(n, score)
        }
        if (scored.isEmpty()) return MatchResult.NotFound
        scored.sortWith(compareByDescending<Scored> { it.score }
            .thenByDescending { it.node.clickable }
            .thenBy { it.node.index })
        val best = scored.first()
        val close = scored.filter { best.score - it.score < 0.03f }
        if (close.size > 1) {
            val distinctLabels = close.map { TextTools.normalize(it.node.label).ifEmpty { TextTools.normalize(it.node.description) } }.distinct()
            if (distinctLabels.size > 1) {
                return MatchResult.Ambiguous(close.take(6).map { it.node })
            }
        }
        return MatchResult.Selected(best.node, best.score)
    }

    /** Actionable nodes for "show numbers": labelled, clickable, editable or focused. */
    fun numberedCandidates(nodes: List<UiNodeInfo>, limit: Int = 12): List<UiNodeInfo> {
        return nodes.filter { !it.sensitive && (it.clickable || it.editable || it.focused) && (it.label.isNotBlank() || it.description.isNotBlank()) }
            .distinctBy { TextTools.normalize(it.label.ifBlank { it.description }) + "|" + it.bounds }
            .take(limit)
    }
}
