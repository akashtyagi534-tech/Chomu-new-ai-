package com.chomu.app

import com.chomu.app.brain.CommandRouter
import com.chomu.app.brain.RoutedAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandRouterTest {

    @Test fun openAppEnglishAndHindi() {
        assertEquals(RoutedAction.OpenApp("YouTube"), CommandRouter.route("open YouTube"))
        assertEquals(RoutedAction.OpenApp("WhatsApp"), CommandRouter.route("kholo WhatsApp"))
        assertEquals(RoutedAction.OpenApp("Settings"), CommandRouter.route("please open Settings."))
    }

    @Test fun tapCommands() {
        assertEquals(RoutedAction.TapText("Search"), CommandRouter.route("tap Search"))
        assertEquals(RoutedAction.TapText("Search"), CommandRouter.route("click Search button"))
        assertEquals(RoutedAction.TapText("Search"), CommandRouter.route("Search par click karo"))
        assertEquals(RoutedAction.TapText("Send"), CommandRouter.route("dabao Send"))
        assertEquals(RoutedAction.ShowNumbers, CommandRouter.route("show numbers"))
        assertEquals(RoutedAction.ShowNumbers, CommandRouter.route("dikhao numbers"))
    }

    @Test fun tapNumberCommands() {
        assertEquals(RoutedAction.TapNumber(3), CommandRouter.route("tap number 3"))
        assertEquals(RoutedAction.TapNumber(2), CommandRouter.route("tap 2"))
        assertEquals(RoutedAction.TapNumber(3), CommandRouter.route("tap teen"))
        assertEquals(RoutedAction.TapNumber(5), CommandRouter.route("dabao paanch"))
        assertEquals(RoutedAction.TapNumber(1), CommandRouter.route("टैप करो एक"))
    }

    @Test fun typeCommands() {
        assertEquals(RoutedAction.TypeText("hello world", false), CommandRouter.route("type hello world"))
        assertEquals(RoutedAction.TypeText("hello", true), CommandRouter.route("type hello and send"))
        assertEquals(RoutedAction.TypeText("namaste", false), CommandRouter.route("likho namaste"))
    }

    @Test fun scrollCommands() {
        assertEquals(RoutedAction.Scroll("down"), CommandRouter.route("scroll down"))
        assertEquals(RoutedAction.Scroll("up"), CommandRouter.route("scroll up"))
        assertEquals(RoutedAction.Scroll("down"), CommandRouter.route("scroll karo"))
    }

    @Test fun flashlightCommands() {
        assertEquals(RoutedAction.Flash(true), CommandRouter.route("turn flashlight on"))
        assertEquals(RoutedAction.Flash(false), CommandRouter.route("flashlight off"))
        assertEquals(RoutedAction.Flash(null), CommandRouter.route("torch"))
        assertEquals(RoutedAction.Flash(true), CommandRouter.route("torch chalu"))
    }

    @Test fun memoryCommands() {
        val save = CommandRouter.route("remember my name is Akash")
        assertTrue(save is RoutedAction.SaveMemory)
        save as RoutedAction.SaveMemory
        assertEquals("my name is Akash", save.value)
        assertEquals("my name is Akash", save.key)

        val recall = CommandRouter.route("what do you remember about my name")
        assertEquals(RoutedAction.SearchMemory("my name"), recall)

        val hindiSave = CommandRouter.route("yaad rakho that I like tea")
        assertTrue(hindiSave is RoutedAction.SaveMemory)
        assertEquals("I like tea", (hindiSave as RoutedAction.SaveMemory).value)
    }

    @Test fun speakAndGlobalActions() {
        assertEquals(RoutedAction.Speak("hello"), CommandRouter.route("say hello"))
        assertEquals(RoutedAction.Speak("namaste"), CommandRouter.route("bolo namaste"))
        assertEquals(RoutedAction.GlobalAction("back"), CommandRouter.route("go back"))
        assertEquals(RoutedAction.GlobalAction("back"), CommandRouter.route("back karo"))
        assertEquals(RoutedAction.GlobalAction("home"), CommandRouter.route("home"))
        assertEquals(RoutedAction.GlobalAction("recents"), CommandRouter.route("recent apps"))
        assertEquals(RoutedAction.GlobalAction("notifications"), CommandRouter.route("notifications"))
        assertEquals(RoutedAction.GlobalAction("quick_settings"), CommandRouter.route("quick settings"))
        assertEquals(RoutedAction.GlobalAction("lock_screen"), CommandRouter.route("lock screen"))
    }

    @Test fun conversationalInputFallsThroughToChat() {
        assertEquals(RoutedAction.Chat("hello there"), CommandRouter.route("hello there"))
        assertEquals(RoutedAction.Chat("what is the capital of France"), CommandRouter.route("what is the capital of France"))
        assertEquals(RoutedAction.Chat(""), CommandRouter.route("   "))
    }
}
