package com.chomu.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chomu.app.ui.ChomuAmber
import com.chomu.app.ui.ChomuBg
import com.chomu.app.ui.ChomuMuted
import com.chomu.app.ui.ChomuSurface
import com.chomu.app.ui.ChomuTheme
import com.chomu.app.ui.HomeScreen
import com.chomu.app.ui.MemoryScreen
import com.chomu.app.ui.SettingsScreen
import com.chomu.app.ui.SkillsScreen

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val app = application as ChomuApplication
        setContent {
            ChomuTheme {
                ChomuApp(app)
            }
        }
    }
}

private data class TabItem(val label: String, val index: Int, val icon: @Composable () -> Unit)

@Composable
private fun ChomuApp(app: ChomuApplication) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(
        TabItem("Home", 0) { Icon(Icons.Rounded.Home, contentDescription = "Home") },
        TabItem("Skills", 1) { Icon(Icons.Rounded.AutoAwesome, contentDescription = "Skills") },
        TabItem("Memory", 2) { Icon(Icons.Rounded.Psychology, contentDescription = "Memory") },
        TabItem("Settings", 3) { Icon(Icons.Rounded.Settings, contentDescription = "Settings") }
    )
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ChomuBg,
        bottomBar = {
            NavigationBar(containerColor = ChomuSurface, tonalElevation = 0.dp) {
                tabs.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item.index,
                        onClick = { tab = item.index },
                        icon = item.icon,
                        label = { Text(item.label, style = MaterialTheme.typography.labelSmall) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = ChomuAmber,
                            selectedTextColor = ChomuAmber,
                            indicatorColor = ChomuAmber.copy(alpha = 0.16f),
                            unselectedIconColor = ChomuMuted,
                            unselectedTextColor = ChomuMuted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                0 -> HomeScreen(app, onOpenSettings = { tab = 3 })
                1 -> SkillsScreen(app)
                2 -> MemoryScreen(app)
                else -> SettingsScreen(app)
            }
        }
    }
}

