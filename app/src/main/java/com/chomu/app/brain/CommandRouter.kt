package com.chomu.app.brain

import com.chomu.app.core.TextTools

sealed class RoutedAction {
    data class OpenApp(val app: String) : RoutedAction()
    data class TapText(val target: String) : RoutedAction()
    data class TapNumber(val number: Int) : RoutedAction()
    object ShowNumbers : RoutedAction()
    data class TypeText(val text: String, val submit: Boolean) : RoutedAction()
    data class GlobalAction(val action: String) : RoutedAction()
    data class Scroll(val direction: String) : RoutedAction()
    data class Flash(val enable: Boolean?) : RoutedAction()
    data class SaveMemory(val key: String, val value: String) : RoutedAction()
    data class SearchMemory(val query: String) : RoutedAction()
    data class Speak(val text: String) : RoutedAction()
    data class Chat(val input: String) : RoutedAction()
}

/**
 * Deterministic fast router for explicit phone commands (English, Hindi and Hinglish).
 * Anything conversational falls through to [RoutedAction.Chat] and is sent to Gemini.
 */
object CommandRouter {

    private val OPEN = Regex("^(?:please\\s+)?(?:open|launch|start|kholo|khol do|chalu karo|खोलो|खोल दो|चालू करो)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val TAP = Regex("^(?:please\\s+)?(?:tap|click|press|hit|select|dabao|daba do|click karo|tap karo|दबाओ|क्लिक करो|टैप करो|क्लिक करें)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val TAP_SUFFIX = Regex("^(.+?)\\s+(?:par|pe|पर|पे)\\s+(?:tap|click|press|karo|करो|क्लिक|टैप)(?:\\s+(?:karo|करो|do|dijiye|दीजिए))?$", RegexOption.IGNORE_CASE)
    private val SHOW_NUMBERS = Regex("^(?:show|dikhao|dikha do|display|दिखाओ|दिखा दो)\\s+(?:me\\s+)?(?:numbers?|number|नंबर|नम्बर)(?:\\s+(?:on screen|karo|करो))?$", RegexOption.IGNORE_CASE)
    private val TAP_NUMBER = Regex("^(?:tap|click|press|select|dabao|चुनो|दबाओ|टैप करो)\\s+(?:number|no\\.?|#|नंबर)?\\s*([0-9]{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|ek|do|teen|char|paanch|chhe|saat|aath|nau|das|एक|दो|तीन|चार|पांच|छह|सात|आठ|नौ|दस)$", RegexOption.IGNORE_CASE)
    private val TYPE = Regex("^(?:please\\s+)?(?:type|enter|likho|likh do|write|टाइप करो|लिखो)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val SCROLL = Regex("^(?:scroll|page)\\s+(up|down|left|right)$|^(?:scroll karo|स्क्रॉल करो)\\s*(up|down|left|right)?$", RegexOption.IGNORE_CASE)
    private val FLASH = Regex("^(?:turn\\s+)?(flashlight|flash|torch)(?:\\s+(on|off|band|chalu|bujha|बंद|चालू))?$|^(?:flashlight|torch)\\s+(on|off|band|chalu)$", RegexOption.IGNORE_CASE)
    private val REMEMBER = Regex("^(?:please\\s+)?(?:remember|yaad rakho|याद रखो)(?:\\s+that|\\s+ki|\\s+कि)?\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val RECALL = Regex("^(?:what do you remember about|do you remember|yaad hai kya|tumhe kya yaad hai)\\s+(.+)$", RegexOption.IGNORE_CASE)
    private val SPEAK = Regex("^(?:say|speak|bolo|bol do|बोलो)\\s+(.+)$", RegexOption.IGNORE_CASE)

    private val GLOBAL_PHRASES = mapOf(
        "back" to "back", "go back" to "back", "back karo" to "back", "wapas" to "back", "वापस" to "back",
        "home" to "home", "go home" to "home", "home screen" to "home", "home karo" to "home", "होम" to "home",
        "recents" to "recents", "recent apps" to "recents", "recent apps dikhao" to "recents",
        "notifications" to "notifications", "notification panel" to "notifications", "notifications kholo" to "notifications",
        "quick settings" to "quick_settings", "quick settings kholo" to "quick_settings",
        "lock screen" to "lock_screen", "screen lock" to "lock_screen"
    )

    private val NUMBER_WORDS = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
        "seven" to 7, "eight" to 8, "nine" to 9, "ten" to 10, "eleven" to 11, "twelve" to 12,
        "ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "paanch" to 5, "chhe" to 6,
        "saat" to 7, "aath" to 8, "nau" to 9, "das" to 10,
        "एक" to 1, "दो" to 2, "तीन" to 3, "चार" to 4, "पांच" to 5, "छह" to 6,
        "सात" to 7, "आठ" to 8, "नौ" to 9, "दस" to 10
    )

    fun route(rawInput: String): RoutedAction {
        val input = rawInput.trim()
        if (input.isEmpty()) return RoutedAction.Chat("")
        val normalized = TextTools.normalize(input)

        GLOBAL_PHRASES[normalized]?.let { return RoutedAction.GlobalAction(it) }

        if (SHOW_NUMBERS.matches(input) || SHOW_NUMBERS.matches(normalized)) {
            return RoutedAction.ShowNumbers
        }

        TAP_NUMBER.find(input)?.let { m ->
            val token = m.groupValues[1].lowercase()
            val n = token.toIntOrNull() ?: NUMBER_WORDS[token]
            if (n != null) return RoutedAction.TapNumber(n)
        }

        SCROLL.find(input)?.let { m ->
            val dir = (m.groupValues[1].ifBlank { m.groupValues[2] }).lowercase().ifBlank { "down" }
            return RoutedAction.Scroll(dir)
        }

        FLASH.find(input)?.let { m ->
            val state = (m.groupValues[2].ifBlank { m.groupValues[3] }).lowercase()
            val enable: Boolean? = when (state) {
                "on", "chalu", "चालू" -> true
                "off", "band", "bujha", "बंद" -> false
                else -> null
            }
            return RoutedAction.Flash(enable)
        }

        REMEMBER.find(input)?.let { m ->
            val fact = m.groupValues[1].trim().trimEnd('.', '।')
            if (fact.length >= 2) {
                val key = fact.substringBefore(':').substringBefore('=').trim().take(48).ifBlank { fact.take(48) }
                return RoutedAction.SaveMemory(key = key, value = fact)
            }
        }

        RECALL.find(input)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.length >= 2) return RoutedAction.SearchMemory(q)
        }

        SPEAK.find(input)?.let { m ->
            val text = m.groupValues[1].trim()
            if (text.length >= 2) return RoutedAction.Speak(text)
        }

        OPEN.find(input)?.let { m ->
            val app = m.groupValues[1].trim().trimEnd('.', '।', '!')
            if (app.isNotBlank()) return RoutedAction.OpenApp(app)
        }

        TAP_SUFFIX.find(input)?.let { m ->
            val target = m.groupValues[1].trim()
            if (target.isNotBlank()) return RoutedAction.TapText(target)
        }

        TAP.find(input)?.let { m ->
            var target = m.groupValues[1].trim()
            target = target.removeSuffix(" button").removeSuffix(" tab").removeSuffix(" बटन").trim()
            target = target.removeSuffix(" par click karo").removeSuffix(" par tap karo").trim()
            // "click karo X" is not handled here; fall through to chat if target looks like a verb phrase
            if (target.isNotBlank() && !target.startsWith("on ")) return RoutedAction.TapText(target)
        }

        TYPE.find(input)?.let { m ->
            var text = m.groupValues[1].trim()
            val lower = text.lowercase()
            var submit = false
            val senders = listOf(" and send", " and search", " and submit", " aur bhej do", " aur search karo")
            for (s in senders) {
                if (lower.endsWith(s)) {
                    submit = true
                    text = text.dropLast(s.length).trim()
                    break
                }
            }
            if (text.isNotBlank()) return RoutedAction.TypeText(text, submit)
        }

        return RoutedAction.Chat(input)
    }
}
