package com.englishtutor.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.util.Locale

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener, RecognitionListener {

    // ---- Voice output (text to speech) ----
    private var tts: TextToSpeech? = null
    private var ttsReady by mutableStateOf(false)

    // ---- Voice input (speech recognition) ----
    private var model: Model? = null
    private var speechService: SpeechService? = null
    private var modelReady by mutableStateOf(false)
    private var listening by mutableStateOf(false)

    // ---- What the screen shows ----
    private var status by mutableStateOf("Loading speech model (first start can take a minute)...")
    private var partialText by mutableStateOf("")
    private var finalText by mutableStateOf("")

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                startListening()
            } else {
                status = "Microphone permission was denied. Allow it in Settings > Apps > English Tutor."
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        loadSpeechModel()

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("English Tutor", fontSize = 30.sp, textAlign = TextAlign.Center)
                        Text(
                            "Day 3 test: listening",
                            fontSize = 16.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Text(
                            "اردو میں خوش آمدید",
                            fontSize = 22.sp,
                            modifier = Modifier.padding(top = 12.dp)
                        )

                        Button(
                            onClick = { toggleListening() },
                            enabled = modelReady,
                            modifier = Modifier
                                .padding(top = 24.dp)
                                .fillMaxWidth()
                        ) {
                            Text(
                                if (listening) "Stop listening" else "Start listening",
                                fontSize = 20.sp
                            )
                        }

                        Text(
                            "You said:",
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 20.dp)
                        )
                        Text(
                            text = (finalText + " " + partialText).trim().ifEmpty { "..." },
                            fontSize = 24.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp)
                        )

                        Row(
                            modifier = Modifier.padding(top = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Button(
                                onClick = { speak(finalText) },
                                enabled = ttsReady && finalText.isNotBlank()
                            ) { Text("Say it back") }
                            Button(
                                onClick = { finalText = ""; partialText = "" }
                            ) { Text("Clear") }
                        }

                        Text(
                            text = status,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 20.dp)
                        )
                    }
                }
            }
        }
    }

    // ---------- Speech model ----------
    private fun loadSpeechModel() {
        StorageService.unpack(
            this, "model-en-us", "model",
            { m ->
                model = m
                modelReady = true
                status = "Ready. Tap Start listening and speak in English."
            },
            { e ->
                status = "Could not load the speech model: ${e.message}"
            }
        )
    }

    // ---------- Listening ----------
    private fun toggleListening() {
        if (listening) {
            stopListening()
            return
        }
        if (!modelReady) return
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) startListening() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    private fun startListening() {
        val m = model ?: return
        try {
            tts?.stop()
            speechService?.shutdown()
            val recognizer = Recognizer(m, 16000.0f)
            speechService = SpeechService(recognizer, 16000.0f)
            speechService?.startListening(this)
            listening = true
            partialText = ""
            status = "Listening... speak now."
        } catch (e: Exception) {
            listening = false
            status = "Could not start the microphone: ${e.message}"
        }
    }

    private fun stopListening() {
        speechService?.stop()
        listening = false
        status = "Stopped. Tap Start listening to talk again."
    }

    // ---------- Vosk callbacks ----------
    override fun onPartialResult(hypothesis: String?) {
        val text = readJson(hypothesis, "partial")
        partialText = text
    }

    override fun onResult(hypothesis: String?) {
        val text = readJson(hypothesis, "text")
        if (text.isNotBlank()) {
            finalText = (finalText + " " + text).trim()
        }
        partialText = ""
    }

    override fun onFinalResult(hypothesis: String?) {
        val text = readJson(hypothesis, "text")
        if (text.isNotBlank()) {
            finalText = (finalText + " " + text).trim()
        }
        partialText = ""
    }

    override fun onError(exception: Exception?) {
        listening = false
        status = "Listening error: ${exception?.message}"
    }

    override fun onTimeout() {
        listening = false
        status = "Timed out. Tap Start listening again."
    }

    private fun readJson(json: String?, key: String): String {
        return try {
            JSONObject(json ?: "{}").optString(key, "")
        } catch (e: Exception) {
            ""
        }
    }

    // ---------- Speaking ----------
    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            val langResult = tts?.setLanguage(Locale.US)
            ttsReady = !(langResult == TextToSpeech.LANG_MISSING_DATA ||
                    langResult == TextToSpeech.LANG_NOT_SUPPORTED)
        }
    }

    private fun speak(text: String) {
        if (text.isBlank()) return
        if (listening) stopListening()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "say-back")
    }

    override fun onDestroy() {
        speechService?.shutdown()
        tts?.stop()
        tts?.shutdown()
        super.onDestroy()
    }
}
