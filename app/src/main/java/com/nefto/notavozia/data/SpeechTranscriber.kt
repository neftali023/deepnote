package com.nefto.notavozia.data

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * Dictado en vivo con el reconocedor de voz de Android (sin clave de API).
 * Es un fallback básico: transcribe lo que se dice en el momento, sin
 * marcas de tiempo ni identificación de hablantes, y sin resumen por IA
 * (el resumen sí necesita la clave de OpenAI).
 * Requiere conexión a internet en la mayoría de dispositivos, porque el
 * reconocimiento lo hace el servicio de voz de Google.
 */
class SpeechTranscriber(private val context: Context) {

    private var recognizer: SpeechRecognizer? = null

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    /**
     * Escucha una vez y devuelve el texto reconocido, o null si no se entendió nada.
     * [onPartial] recibe los resultados parciales para mostrarlos en vivo.
     */
    fun listenOnce(onPartial: (String) -> Unit, onResult: (String?) -> Unit) {
        if (!isAvailable()) {
            onResult(null)
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale("es", "MX").toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        val rec = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                destroy()
                onResult(null)
            }
            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                destroy()
                onResult(text)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                if (text != null) onPartial(text)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        rec.startListening(intent)
    }

    fun stop() {
        try { recognizer?.stopListening() } catch (_: Exception) { /* ignorar */ }
        destroy()
    }

    private fun destroy() {
        try { recognizer?.destroy() } catch (_: Exception) { /* ignorar */ }
        recognizer = null
    }
}
