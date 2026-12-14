package com.roopesh.pocketmedic.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Shared text-to-speech so answers can be read aloud anywhere. */
object Speaker {
    private var tts: TextToSpeech? = null
    private var ready = false

    fun init(context: Context) {
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) tts?.language = Locale.US
        }
    }

    fun speak(text: String) {
        if (!ready) return
        val plain = text.replace("*", "").replace("#", "")
        tts?.speak(plain, TextToSpeech.QUEUE_FLUSH, null, "answer")
    }

    fun stop() {
        tts?.stop()
    }
}

/**
 * Listens to the microphone and turns speech into text, on the phone when it has an offline recognizer.
 * Must be used from the main thread.
 */
class SpeechListener(private val context: Context) {
    var transcript by mutableStateOf("")
        private set
    var isListening by mutableStateOf(false)
        private set
    var problem by mutableStateOf<String?>(null)
    val levels = mutableStateListOf(*Array(9) { 0.1f })

    private var recognizer: SpeechRecognizer? = null
    private var onFinal: ((String) -> Unit)? = null

    fun start(onFinal: (String) -> Unit) {
        this.onFinal = onFinal
        transcript = ""
        problem = null
        val r = recognizer ?: create() ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            // Give people time to describe a symptom before the recognizer decides they're done.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
        }
        isListening = true
        r.startListening(intent)
    }

    /** Stops listening; the final text arrives through the callback given to [start]. */
    fun stop() {
        recognizer?.stopListening()
    }

    fun release() {
        recognizer?.destroy()
        recognizer = null
        isListening = false
        resetLevels()
    }

    private fun create(): SpeechRecognizer? {
        val r = when {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context) ->
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
            SpeechRecognizer.isRecognitionAvailable(context) -> SpeechRecognizer.createSpeechRecognizer(context)
            else -> {
                problem = "Speech recognition isn't available on this phone."
                return null
            }
        }
        r.setRecognitionListener(listener)
        recognizer = r
        return r
    }

    private fun resetLevels() {
        for (i in levels.indices) levels[i] = 0.1f
    }

    private fun finish(text: String) {
        isListening = false
        resetLevels()
        onFinal?.invoke(text)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {
            // rmsdB runs from about -2 (quiet) to 10 (loud).
            levels.removeAt(0)
            levels.add(((rmsdB + 2f) / 12f).coerceIn(0.08f, 1f))
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onError(error: Int) {
            if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                problem = "Allow the microphone in Settings to talk to PocketMedic."
            } else if (error != SpeechRecognizer.ERROR_NO_MATCH && error != SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                problem = "Couldn't hear that (error $error). Tap to try again."
            }
            finish(transcript)
        }
        override fun onResults(results: Bundle?) {
            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { transcript = it }
            finish(transcript)
        }
        override fun onPartialResults(partialResults: Bundle?) {
            partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                ?.takeIf { it.isNotBlank() }?.let { transcript = it }
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
