package com.example.enough

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.util.Locale

class SpeechActivity : AppCompatActivity() {

    private lateinit var startSpeakingButton: Button
    private lateinit var analyzeButton: Button
    private lateinit var speechTextView: TextView

    private lateinit var speechRecognizer: SpeechRecognizer
    private lateinit var speechRecognizerIntent: Intent
    private var listening = false

    private var recordStartTime: Long = 0
    private var latestConfidences: FloatArray? = null
    private var fullTranscript = ""

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            // Permission granted, now we can start recording.
            startRecordingFlow()
        } else {
            Toast.makeText(this, "Microphone permission is required to start recording.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_speech)

        startSpeakingButton = findViewById(R.id.buttonStartSpeaking)
        analyzeButton = findViewById(R.id.buttonAnalyzeSpeech)
        speechTextView = findViewById(R.id.textViewSpeech)

        setupSpeechRecognizer()

        startSpeakingButton.setOnClickListener { requestPermissionAndStart() }
        analyzeButton.setOnClickListener { stopRecordingAndAnalyze() }
        analyzeButton.isEnabled = false
    }

    private fun setupSpeechRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    if (listening && (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
                        // Keep listening if there's a pause in speech
                        startListening()
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    latestConfidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)

                    if (matches != null && matches.isNotEmpty()) {
                        val newText = matches[0].trim()
                        // Append new results to the full transcript
                        fullTranscript = if (fullTranscript.isEmpty()) newText else "$fullTranscript $newText"
                        speechTextView.text = fullTranscript
                    }

                    // Continue listening in a loop
                    if (listening) {
                        startListening()
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (partial != null && partial.isNotEmpty()) {
                        // Show partial results in real-time
                        speechTextView.text = if (fullTranscript.isEmpty()) partial[0] else "$fullTranscript ${partial[0]}"
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            speechRecognizerIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, true)
            }
        } else {
            Toast.makeText(this, "Speech recognition not available on this device.", Toast.LENGTH_LONG).show()
        }
    }

    private fun startListening() {
        if (::speechRecognizer.isInitialized) {
            try {
                speechRecognizer.startListening(speechRecognizerIntent)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun requestPermissionAndStart() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            startRecordingFlow()
        }
    }

    private fun startRecordingFlow() {
        fullTranscript = ""
        speechTextView.text = "(Listening...)"

        listening = true
        startListening()
        recordStartTime = System.currentTimeMillis()

        startSpeakingButton.isEnabled = false
        analyzeButton.isEnabled = true
        Toast.makeText(this, "Recording started", Toast.LENGTH_SHORT).show()
    }

    private fun stopRecordingAndAnalyze() {
        listening = false
        try {
            speechRecognizer.stopListening()
        } catch (ignored: Exception) {}

        val durationMs = System.currentTimeMillis() - recordStartTime
        val durationSec = (durationMs / 1000.0).coerceAtLeast(0.1)

        var transcript = speechTextView.text.toString()
        if (transcript == "(Listening...)" || transcript.trim().isEmpty()) {
            transcript = "(No transcript captured)"
            speechTextView.text = transcript
        }

        val intent = Intent(this, OutputActivity::class.java).apply {
            putExtra("transcript", transcript)
            putExtra("duration", durationSec)
            putExtra("confidences", latestConfidences)
        }
        startActivity(intent)

        startSpeakingButton.isEnabled = true
        analyzeButton.isEnabled = false
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::speechRecognizer.isInitialized) {
            speechRecognizer.destroy()
        }
    }
}