package com.englishtutor.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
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
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import java.util.Locale
import kotlin.math.sqrt

class MainActivity : ComponentActivity(), TextToSpeech.OnInitListener {

    private val sampleRate = 16000
    private val maxSeconds = 25

    // Sentences for the student/tester to read aloud
    private val testSentences = listOf(
        "Hello",
        "My name is Sajid",
        "How are you today",
        "I go to school every day",
        "Where is the market",
        "Can you help me please",
        "I want to buy two kilos of apples",
        "What time does the bus leave",
        "She go to school yesterday",
        "Thank you very much"
    )

    // ---- Voice output ----
    private var tts: TextToSpeech? = null
    private var ttsReady by mutableStateOf(false)

    // ---- Voice input (Whisper via sherpa-onnx) ----
    private var recognizer: OfflineRecognizer? = null
    private var modelReady by mutableStateOf(false)
    private var recording by mutableStateOf(false)
    private var decoding by mutableStateOf(false)
    @Volatile private var keepRecording = false

    // ---- Screen state ----
    private var status by mutableStateOf("Loading the speech model. The first start can take up to a minute...")
    private var heardText by mutableStateOf("")
    private var sentenceIndex by mutableStateOf(0)
    private var log by mutableStateOf(listOf<String>())
    private var deviceInfo by mutableStateOf("")

    private val micPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) startRecording()
            else status = "Microphone permission denied. Allow it in Settings > Apps > English Tutor."
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        readDeviceInfo()
        loadModelInBackground()

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp)
                            .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("English Tutor", fontSize = 28.sp)
                        Text("Day 3 (new): Whisper listening test", fontSize = 15.sp)
                        Text(deviceInfo, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))

                        Text(
                            "Read this aloud:",
                            fontSize = 14.sp,
                            modifier = Modifier.padding(top = 20.dp)
                        )
                        Text(
                            "\"" + testSentences[sentenceIndex] + "\"",
                            fontSize = 24.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Button(
                            onClick = {
                                sentenceIndex = (sentenceIndex + 1) % testSentences.size
                                heardText = ""
                            },
                            modifier = Modifier.padding(top = 8.dp)
                        ) { Text("Next sentence") }

                        Button(
                            onClick = { toggleRecording() },
                            enabled = modelReady && !decoding,
                            modifier = Modifier
                                .padding(top = 20.dp)
                                .fillMaxWidth()
                        ) {
                            Text(
                                when {
                                    recording -> "Tap to stop"
                                    decoding -> "Thinking..."
                                    else -> "Tap and speak"
                                },
                                fontSize = 20.sp
                            )
                        }

                        Text("The app heard:", fontSize = 14.sp, modifier = Modifier.padding(top = 20.dp))
                        Text(
                            heardText.ifEmpty { "..." },
                            fontSize = 24.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp)
                        )

                        Button(
                            onClick = { speak(heardText) },
                            enabled = ttsReady && heardText.isNotBlank(),
                            modifier = Modifier.padding(top = 12.dp)
                        ) { Text("Say it back") }

                        Text(
                            status,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 16.dp)
                        )

                        if (log.isNotEmpty()) {
                            Text("History:", fontSize = 14.sp, modifier = Modifier.padding(top = 20.dp))
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                log.forEach { Text(it, fontSize = 13.sp) }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun readDeviceInfo() {
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val gb = mi.totalMem / 1_000_000_000.0
        deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} | RAM ${"%.1f".format(gb)} GB"
    }

    // ---------- Load Whisper ----------
    private fun loadModelInBackground() {
        Thread {
            try {
                val config = OfflineRecognizerConfig(
                    featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                    modelConfig = OfflineModelConfig(
                        whisper = OfflineWhisperModelConfig(
                            encoder = "whisper/encoder.onnx",
                            decoder = "whisper/decoder.onnx",
                            language = "en",
                            task = "transcribe",
                        ),
                        tokens = "whisper/tokens.txt",
                        numThreads = 2,
                        debug = false,
                        provider = "cpu",
                        modelType = "whisper",
                    ),
                )
                val start = SystemClock.elapsedRealtime()
                recognizer = OfflineRecognizer(assetManager = assets, config = config)
                val sec = (SystemClock.elapsedRealtime() - start) / 1000.0
                modelReady = true
                status = "Ready (model loaded in ${"%.1f".format(sec)} s). Tap and speak, then tap to stop."
            } catch (e: Throwable) {
                status = "Could not load the speech model: ${e.message}"
            }
        }.start()
    }

    // ---------- Recording ----------
    private fun toggleRecording() {
        if (recording) {
            keepRecording = false
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) startRecording() else micPermission.launch(Manifest.permission.RECORD_AUDIO)
    }

    @SuppressLint("MissingPermission")
    private fun startRecording() {
        tts?.stop()
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            maxOf(minBuf, sampleRate * 2)
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            status = "Could not open the microphone."
            return
        }

        val maxSamples = sampleRate * maxSeconds
        val samples = FloatArray(maxSamples)
        var count = 0
        keepRecording = true
        recording = true
        heardText = ""
        status = "Listening... speak now, then tap to stop."
        record.startRecording()

        Thread {
            val buf = ShortArray(1600)
            while (keepRecording && count < maxSamples) {
                val n = record.read(buf, 0, buf.size)
                if (n <= 0) break
                var i = 0
                while (i < n && count < maxSamples) {
                    samples[count++] = buf[i] / 32768f
                    i++
                }
            }
            record.stop()
            record.release()
            keepRecording = false
            recording = false
            transcribe(samples, count)
        }.start()
    }

    // ---------- Recognising ----------
    private fun transcribe(samples: FloatArray, count: Int) {
        val rec = recognizer ?: return
        val seconds = count / sampleRate.toDouble()
        if (count < sampleRate / 2) {
            status = "That was too short. Tap and speak again."
            return
        }
        var sum = 0.0
        for (i in 0 until count) sum += samples[i] * samples[i]
        val rms = sqrt(sum / count)
        if (rms < 0.003) {
            status = "I could not hear anything. Speak closer to the phone."
            return
        }

        decoding = true
        status = "Thinking..."
        try {
            val start = SystemClock.elapsedRealtime()
            val stream = rec.createStream()
            stream.acceptWaveform(samples.copyOf(count), sampleRate)
            rec.decode(stream)
            val text = rec.getResult(stream).text.trim()
            stream.release()
            val ms = SystemClock.elapsedRealtime() - start

            heardText = text
            status = "Audio ${"%.1f".format(seconds)} s, recognised in ${ms} ms."
            val wanted = testSentences[sentenceIndex]
            log = (listOf("Target: $wanted  |  Heard: $text  (${ms} ms)") + log).take(12)
        } catch (e: Throwable) {
            status = "Recognition error: ${e.message}"
        } finally {
            decoding = false
        }
    }

    // ---------- Speaking ----------
    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            val r = tts?.setLanguage(Locale.US)
            ttsReady = !(r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED)
        }
    }

    private fun speak(text: String) {
        if (text.isBlank()) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "say-back")
    }

    override fun onDestroy() {
        keepRecording = false
        tts?.stop()
        tts?.shutdown()
        recognizer?.release()
        super.onDestroy()
    }
}
