package com.youramon.pantrymon.ui.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.os.LocaleListCompat
import com.youramon.pantrymon.R

/** [tag] is empty for the device language. Keep in sync with res/xml/locales_config.xml. */
enum class AppLanguage(val tag: String) {
    SYSTEM(""),
    GERMAN("de"),
    ENGLISH("en");

    companion object {
        fun current(): AppLanguage {
            val language = AppCompatDelegate.getApplicationLocales()[0]?.language
            return entries.firstOrNull { it != SYSTEM && it.tag == language } ?: SYSTEM
        }

        /** AppCompat stores the choice and recreates the activity in the new language. */
        fun apply(language: AppLanguage) =
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(language.tag))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppLanguageChips() {
    val current = AppLanguage.current()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppLanguage.entries.forEach { language ->
            FilterChip(
                selected = language == current,
                onClick = { if (language != current) AppLanguage.apply(language) },
                label = {
                    Text(
                        when (language) {
                            AppLanguage.SYSTEM -> stringResource(R.string.theme_system)
                            // A language is listed under its own name, so it can be found in any UI language.
                            AppLanguage.GERMAN -> "Deutsch"
                            AppLanguage.ENGLISH -> "English"
                        }
                    )
                }
            )
        }
    }
}
