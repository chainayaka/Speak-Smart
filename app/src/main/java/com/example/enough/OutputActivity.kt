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

class OutputActivity : AppCompatActivity() {

    private lateinit var transcriptTextView: TextView
    private lateinit var analysisTextView: TextView
    private lateinit var practicePromptsTextView: TextView
    private lateinit var generatePromptsButton: Button
    private lateinit var startRecordingButton: Button
    private lateinit var stopButton: Button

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
            startRecordingFlow()
        } else {
            Toast.makeText(this, "Microphone permission is required to start recording.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_output)

        transcriptTextView = findViewById(R.id.textViewTranscript)
        analysisTextView = findViewById(R.id.textViewAnalysis)
        practicePromptsTextView = findViewById(R.id.textViewPracticePrompts)
        generatePromptsButton = findViewById(R.id.buttonGeneratePrompts)
        startRecordingButton = findViewById(R.id.buttonStartRecording)
        stopButton = findViewById(R.id.buttonStop)

        val transcript = intent.getStringExtra("transcript") ?: ""
        val duration = intent.getDoubleExtra("duration", 0.1)
        val confidences = intent.getFloatArrayExtra("confidences")

        updateAnalysis(transcript, duration, confidences)

        setupSpeechRecognizer()

        startRecordingButton.setOnClickListener { requestPermissionAndStart() }
        stopButton.setOnClickListener { stopRecordingAndAnalyze() }
        stopButton.isEnabled = false
    }

    private fun updateAnalysis(transcript: String, duration: Double, confidences: FloatArray?) {
        transcriptTextView.text = transcript

        val analysisResult = AudioAnalyzer.analyze(transcript, duration, confidences)
        val analysisText = """
            Duration: ${String.format(Locale.US, "%.1f", duration)}s
            Words/min: ${String.format(Locale.US, "%.0f", analysisResult.wordsPerMinute)}
            Filler words: ${analysisResult.fillerCount}
            Estimated confidence: ${String.format(Locale.US, "%.0f", analysisResult.confidenceScore * 100)}%
            Tone: ${analysisResult.tone}

            Feedback:
            ${analysisResult.feedback}
            """.trimIndent()
        analysisTextView.text = analysisText

        generatePromptsButton.setOnClickListener {
            val prompts = AudioAnalyzer.generatePrompts(analysisResult, transcript, 5)
            val promptsText = prompts.mapIndexed { index, prompt -> "${index + 1}. $prompt" }.joinToString("\n\n")
            practicePromptsTextView.text = promptsText
        }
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
                        startListening()
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    latestConfidences = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)

                    if (matches != null && matches.isNotEmpty()) {
                        val newText = matches[0].trim()
                        fullTranscript = if (fullTranscript.isEmpty()) newText else "$fullTranscript $newText"
                        transcriptTextView.text = fullTranscript
                    }

                    if (listening) {
                        startListening()
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (partial != null && partial.isNotEmpty()) {
                        transcriptTextView.text = if (fullTranscript.isEmpty()) partial[0] else "$fullTranscript ${partial[0]}"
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
            startRecordingButton.isEnabled = false
            stopButton.isEnabled = false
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
        transcriptTextView.text = "(Listening...)"
        analysisTextView.text = "(Analysis will appear after you stop recording)"
        practicePromptsTextView.text = "(Press 'Generate Prompts' to get practice prompts)"

        listening = true
        startListening()
        recordStartTime = System.currentTimeMillis()

        startRecordingButton.isEnabled = false
        stopButton.isEnabled = true
        Toast.makeText(this, "Recording started", Toast.LENGTH_SHORT).show()
    }

    private fun stopRecordingAndAnalyze() {
        if (!listening) return

        listening = false
        try {
            speechRecognizer.stopListening()
        } catch (ignored: Exception) {}

        val durationMs = System.currentTimeMillis() - recordStartTime
        val durationSec = (durationMs / 1000.0).coerceAtLeast(0.1)

        var transcript = transcriptTextView.text.toString()
        if (transcript == "(Listening...)" || transcript.trim().isEmpty()) {
            transcript = "(No transcript captured)"
        }

        updateAnalysis(transcript, durationSec, latestConfidences)

        startRecordingButton.isEnabled = true
        stopButton.isEnabled = false
        Toast.makeText(this, "Recording stopped & analyzed", Toast.LENGTH_SHORT).show()
    }

    override fun onStop() {
        super.onStop()
        if (listening) {
            stopRecordingAndAnalyze()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::speechRecognizer.isInitialized) {
            speechRecognizer.destroy()
        }
    }
}