package com.youramon.pantrymon

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.youramon.pantrymon.ui.navigation.PantrymonAppShell
import com.youramon.pantrymon.ui.theme.PantrymonTheme

class MainActivity : AppCompatActivity() {
    override fun onStart() {
        super.onStart()
        (application as PantrymonApp).container.syncManager.onForeground()
    }

    override fun onStop() {
        (application as PantrymonApp).container.syncManager.onBackground()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as PantrymonApp).container

        setContent {
            val themeMode by container.settingsStore.themeMode.collectAsState(initial = null)
            val themeColor by container.settingsStore.themeColor.collectAsState(initial = null)
            LaunchedEffect(Unit) {
                container.healthConnectManager.refresh()
            }
            // Wait the moment until both are loaded, otherwise the app would flash up in the default colors.
            PantrymonTheme(themeMode = themeMode ?: return@setContent, themeColor = themeColor ?: return@setContent) {
                PantrymonAppShell(container = container)
            }
        }
    }
}
