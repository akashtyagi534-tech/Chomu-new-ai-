package com.chomu.app

import android.app.Application
import com.chomu.app.brain.AssistantController
import com.chomu.app.brain.ToolExecutor
import com.chomu.app.core.ChomuPrefs
import com.chomu.app.core.SafetyGate
import com.chomu.app.data.MemoryDb
import com.chomu.app.service.ChomuNotifications
import com.chomu.app.skills.SkillManager

class ChomuApplication : Application() {

    lateinit var prefs: ChomuPrefs
        private set
    lateinit var db: MemoryDb
        private set
    lateinit var skills: SkillManager
        private set
    val safety: SafetyGate = SafetyGate()
    lateinit var toolExecutor: ToolExecutor
        private set
    lateinit var controller: AssistantController
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = ChomuPrefs(this)
        db = MemoryDb(this)
        skills = SkillManager(this, prefs)
        toolExecutor = ToolExecutor(this, prefs, db, skills, safety)
        controller = AssistantController(this)
        ChomuNotifications.createChannels(this)
    }

    /** System prompt for Gemini REST and Gemini Live. */
    fun buildSystemPrompt(): String = controller.buildSystemPrompt()

    companion object {
        lateinit var instance: ChomuApplication
            private set
    }
}
