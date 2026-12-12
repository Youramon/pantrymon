package com.youramon.pantryramon

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.youramon.pantryramon.model.ThemeMode
import com.youramon.pantryramon.ui.navigation.PantryRamonAppShell
import com.youramon.pantryramon.ui.theme.PantryRamonTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PantryRamonApp).container

        setContent {
            val themeMode by container.settingsStore.themeMode.collectAsState(initial = ThemeMode.SYSTEM)
            LaunchedEffect(Unit) {
                container.healthConnectManager.refresh()
            }
            PantryRamonTheme(themeMode = themeMode) {
                PantryRamonAppShell(container = container)
            }
        }
    }
}
