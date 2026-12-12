package com.youramon.pantryramon.integration

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.util.Locale

class SpeechDictationLauncher(
    private val launchIntent: () -> Boolean
) {
    fun launch(): Boolean = launchIntent()
}

@Composable
fun rememberSpeechDictationLauncher(
    prompt: String,
    onTextRecognized: (String) -> Unit,
    onUnavailable: () -> Unit = {}
): SpeechDictationLauncher {
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val text = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (text.isNotEmpty()) {
                onTextRecognized(text)
            }
        }
    }

    return remember(prompt, launcher) {
        SpeechDictationLauncher {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PROMPT, prompt)
            }
            val started = runCatching { launcher.launch(intent) }.isSuccess
            if (!started) onUnavailable()
            started
        }
    }
}
