package com.youramon.pantrymon

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.youramon.pantrymon.model.ThemeMode
import com.youramon.pantrymon.ui.navigation.PantrymonAppShell
import com.youramon.pantrymon.ui.theme.PantrymonTheme

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PantrymonApp).container

        setContent {
            val themeMode by container.settingsStore.themeMode.collectAsState(initial = ThemeMode.SYSTEM)
            LaunchedEffect(Unit) {
                container.healthConnectManager.refresh()
            }
            PantrymonTheme(themeMode = themeMode) {
                PantrymonAppShell(container = container)
            }
        }
    }
}
