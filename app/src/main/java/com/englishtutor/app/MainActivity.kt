package com.englishtutor.app

import android.os.Bundle
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var ttsReady by mutableStateOf(false)
    private var status by mutableStateOf("Starting voice engine...")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = "English Tutor",
                            fontSize = 32.sp,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Day 2 test: the app is running!",
                            fontSize = 18.sp,
                            modifier = Modifier.padding(top = 12.dp),
                            textAlign = TextAlign.Center
                        )
                        // Urdu display test
                        Text(
                            text = "اردو میں خوش آمدید",
                            fontSize = 24.sp,
                            modifier = Modifier.padding(top = 24.dp),
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = { speak() },
                            enabled = ttsReady,
                            modifier = Modifier.padding(top = 32.dp)
                        ) {
                            Text("Tap to hear the tutor", fontSize = 18.sp)
                        }
                        Text(
                            text = status,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 16.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            val langResult = tts?.setLanguage(Locale.US)
            if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                langResult == TextToSpeech.LANG_NOT_SUPPORTED
            ) {
                status = "English voice is missing on this phone. Install it in Settings > Text-to-speech."
            } else {
                ttsReady = true
                status = "Voice ready."
            }
        } else {
            status = "Voice engine failed to start."
        }
    }

    private fun speak() {
        tts?.speak(
            "Hello! Welcome to your English lesson. Let us begin.",
            TextToSpeech.QUEUE_FLUSH,
            null,
            "day2-test"
        )
    }

    override fun onDestroy() {
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
