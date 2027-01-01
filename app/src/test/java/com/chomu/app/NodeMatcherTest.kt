package com.chomu.app

import com.chomu.app.accessibility.MatchResult
import com.chomu.app.accessibility.NodeMatcher
import com.chomu.app.core.UiNodeInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NodeMatcherTest {

    private fun node(
        index: Int,
        label: String,
        clickable: Boolean = true,
        description: String = "",
        editable: Boolean = false,
        focused: Boolean = false,
        sensitive: Boolean = false
    ) = UiNodeInfo(
        index = index,
        label = label,
        description = description,
        className = "TextView",
        clickable = clickable,
        editable = editable,
        focused = focused,
        sensitive = sensitive,
        bounds = "0,0,100,100",
        centerX = 50,
        centerY = 50
    )

    @Test fun exactMatchWins() {
        val nodes = listOf(node(0, "Settings"), node(1, "Search"))
        val result = NodeMatcher.bestMatch("Search", nodes)
        assertTrue(result is MatchResult.Selected)
        assertEquals(1, (result as MatchResult.Selected).node.index)
    }

    @Test fun roleStrippedTieIsAmbiguous() {
        val nodes = listOf(node(0, "Search button"), node(1, "Search tab"))
        val result = NodeMatcher.bestMatch("search", nodes)
        assertTrue(result is MatchResult.Ambiguous)
        assertEquals(2, (result as MatchResult.Ambiguous).candidates.size)
    }

    @Test fun sensitiveNodesAreNeverMatched() {
        val result = NodeMatcher.bestMatch("Send", listOf(node(0, "Send", sensitive = true)))
        assertEquals(MatchResult.NotFound, result)
    }

    @Test fun descriptionIsUsedAsFallback() {
        val result = NodeMatcher.bestMatch("Profile", listOf(node(0, "", description = "Profile")))
        assertTrue(result is MatchResult.Selected)
        assertEquals(0, (result as MatchResult.Selected).node.index)
    }

    @Test fun clickableTieBreakPrefersClickableNode() {
        val nodes = listOf(node(0, "Help", clickable = false), node(1, "Help", clickable = true))
        val result = NodeMatcher.bestMatch("Help", nodes)
        assertTrue(result is MatchResult.Selected)
        assertEquals(1, (result as MatchResult.Selected).node.index)
    }

    @Test fun unrelatedQueryIsNotFound() {
        val result = NodeMatcher.bestMatch("zzzz", listOf(node(0, "Search"), node(1, "Settings")))
        assertEquals(MatchResult.NotFound, result)
    }

    @Test fun numberedCandidatesFilterAndDedupe() {
        val nodes = listOf(
            node(0, "Send", sensitive = true),
            node(1, "Search", clickable = true),
            node(2, "Search", clickable = true),
            node(3, "Unlabeled", clickable = true).copy(label = ""),
            node(4, "Email", editable = true, clickable = false)
        )
        val candidates = NodeMatcher.numberedCandidates(nodes, 12)
        assertEquals(listOf(1, 4), candidates.map { it.index })
    }
}
