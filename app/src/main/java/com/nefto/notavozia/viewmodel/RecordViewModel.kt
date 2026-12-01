package com.nefto.notavozia.viewmodel

import android.app.Application
import android.net.Uri
import android.os.StatFs
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nefto.notavozia.data.DailyLimitException
import com.nefto.notavozia.data.InvalidApiKeyException
import com.nefto.notavozia.data.PerMinuteLimitException
import com.nefto.notavozia.data.RateLimitClassifier
import com.nefto.notavozia.data.RecordingMarker
import com.nefto.notavozia.data.RecordingService
import com.nefto.notavozia.data.ApiKeyStore
import com.nefto.notavozia.data.AppDatabase
import com.nefto.notavozia.data.AudioRecorder
import com.nefto.notavozia.data.Note
import com.nefto.notavozia.data.NoteCategories
import com.nefto.notavozia.data.NotesRepository
import com.nefto.notavozia.data.SpeechTranscriber
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface RecordUiState {
    data object Idle : RecordUiState
    data object Recording : RecordUiState
    data object Paused : RecordUiState        // grabación en pausa (micrófono detenido, se puede reanudar)
    data object Dictating : RecordUiState          // dictado en vivo sin clave
    data class Working(val message: String) : RecordUiState
    data class Done(val noteId: Long) : RecordUiState
    data class Error(val message: String) : RecordUiState
}

class RecordViewModel(app: Application) : AndroidViewModel(app) {

    private val db = AppDatabase.get(app)
    private val apiKeyStore = ApiKeyStore(app)
    private val repository = NotesRepository(app, db.noteDao(), apiKeyStore)
    private val recorder = AudioRecorder(app)
    private val transcriber = SpeechTranscriber(app)
    private val recordingMarker = RecordingMarker(app)

    init {
        // Si la app se cerró o se mató mientras grababa, el marcador
        // quedó guardado: recuperar esa grabación incompleta.
        recoverInterruptedRecording()
    }

    /**
     * Recupera una grabación interrumpida (la app se cerró mientras
     * grababa): si el archivo existe y tiene contenido, crea la nota
     * con ese audio sin transcribir, para que el usuario la pueda
     * transcribir después desde el detalle. Si el archivo está vacío
     * o no existe, se descarta. Sin duplicados: si la nota de ese
     * audio ya existe, no se crea otra. El marcador se borra siempre.
     */
    private fun recoverInterruptedRecording() {
        viewModelScope.launch {
            val (audioPath, startedAtMs) = recordingMarker.load() ?: return@launch
            recordingMarker.clear()
            val file = File(audioPath)
            if (!file.exists() || file.length() <= 0) return@launch
            if (repository.getByAudioPath(audioPath) != null) return@launch
            val durationMs = if (startedAtMs > 0L) {
                (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
            } else {
                0L
            }
            repository.createNote(
                defaultTitle(), file.absolutePath, durationMs, category = _mode.value
            )
        }
    }

    private val _state = MutableStateFlow<RecordUiState>(RecordUiState.Idle)
    val state: StateFlow<RecordUiState> = _state

    private val _liveText = MutableStateFlow("")
    val liveText: StateFlow<String> = _liveText

    /** True si el proveedor de IA elegido en Ajustes tiene su clave guardada. */
    val hasApiKey: Boolean get() = apiKeyStore.hasKeyForSelectedProvider()

    /** Proveedor de IA elegido en Ajustes ("openai" o "gemini"), para la estimación de costo. */
    val provider: String get() = apiKeyStore.getProvider()
    val speechAvailable: Boolean get() = transcriber.isAvailable()

    // Modo de grabación elegido en la pantalla de grabar (Reunión /
    // Personal / Llamada). Se guarda como categoría de la nota y es la
    // categoría la que decide si la transcripción divide a las personas:
    // Reunión y Llamada sí, Personal no.
    private val _mode = MutableStateFlow<String>(NoteCategories.PERSONAL)
    val mode: StateFlow<String> = _mode

    // "Transcripción automática": si está activada, la nota se transcribe y
    // resume con IA justo después de grabar; si no, solo se guarda el audio
    // y se puede transcribir después desde el detalle.
    private val _autoTranscribe = MutableStateFlow(true)
    val autoTranscribe: StateFlow<Boolean> = _autoTranscribe

    // Si la categoría divide a las personas lo decide la categoría de la
    // nota, no un interruptor (ya no existe): Reunión y Llamada dividen,
    // Personal transcribe normal, sin diarización.
    // Ver NoteCategories.dividePersonas.

    fun setMode(mode: String) {
        _mode.value = mode
    }

    fun setAutoTranscribe(value: Boolean) {
        _autoTranscribe.value = value
    }

    private fun defaultTitle(): String =
        SimpleDateFormat("d MMM yyyy, HH:mm", Locale("es", "MX")).format(Date())

    /** True si hay una grabación en curso o en pausa (para detenerla desde la notificación). */
    val isRecording: Boolean
        get() = _state.value == RecordUiState.Recording ||
            _state.value == RecordUiState.Paused

    fun startRecording() {
        // Espacio libre antes de grabar: con menos de 100 MB no se
        // inicia la grabación, para no perderla a medias por falta de
        // espacio.
        val freeBytes = try {
            StatFs(getApplication<Application>().filesDir.absolutePath).availableBytes
        } catch (_: Exception) {
            Long.MAX_VALUE
        }
        if (freeBytes < MIN_FREE_BYTES_TO_RECORD) {
            _state.value = RecordUiState.Error(
                "Poco espacio libre en el teléfono (menos de 100 MB). Libera espacio para grabar."
            )
            return
        }
        try {
            val file = recorder.start()
            // Marcador de grabación en curso: si la app se cierra
            // mientras graba, al volver se recupera el audio.
            recordingMarker.save(file.absolutePath, System.currentTimeMillis())
            // Servicio en primer plano: la grabación sigue aunque se apague
            // la pantalla o la app pase a segundo plano.
            RecordingService.start(getApplication())
            _state.value = RecordUiState.Recording
        } catch (e: Exception) {
            _state.value = RecordUiState.Error("No se pudo iniciar la grabación: ${e.message}")
        }
    }

    /** Pausa la grabación (el audio ya grabado no se pierde). */
    fun pauseRecording() {
        recorder.pause()
        _state.value = RecordUiState.Paused
    }

    /** Reanuda una grabación pausada. */
    fun resumeRecording() {
        recorder.resume()
        _state.value = RecordUiState.Recording
    }

    /** Detiene la grabación, guarda la nota y transcribe+resume con IA (requiere clave). */
    fun stopRecordingAndProcess() {
        RecordingService.stop(getApplication())
        val result = recorder.stop()
        if (result == null) {
            _state.value = RecordUiState.Error("No se pudo guardar la grabación.")
            return
        }
        val (file, duration) = result
        viewModelScope.launch {
            val noteId = repository.createNote(
                defaultTitle(), file.absolutePath, duration, category = _mode.value
            )
            // La grabación terminó bien y la nota ya está guardada:
            // el marcador de grabación en curso ya no hace falta.
            recordingMarker.clear()
            if (!_autoTranscribe.value) {
                // Solo se guarda el audio; la IA se puede correr después
                // desde el detalle de la nota.
                _state.value = RecordUiState.Done(noteId)
                return@launch
            }
            processNote(noteId)
        }
    }

    fun cancelRecording() {
        RecordingService.stop(getApplication())
        recorder.cancel()
        // Grabación cancelada: no hay nada que recuperar.
        recordingMarker.clear()
        _state.value = RecordUiState.Idle
    }

    /** Importa un audio y lo procesa con IA (requiere clave). */
    fun importAudio(uri: Uri) {
        viewModelScope.launch {
            _state.value = RecordUiState.Working("Importando audio…")
            val file = repository.importAudio(uri)
            if (file == null) {
                _state.value = RecordUiState.Error("No se pudo importar ese archivo de audio.")
                return@launch
            }
            val noteId = repository.createNote(
                defaultTitle(), file.absolutePath, 0L, category = _mode.value
            )
            processNote(noteId)
        }
    }

    private suspend fun processNote(noteId: Long) {
        _state.value = RecordUiState.Working("Transcribiendo con IA…")
        val note = repository.getById(noteId) ?: run {
            _state.value = RecordUiState.Error("No se encontró la nota.")
            return
        }
        // La categoría guardada en la nota decide si se divide a las personas.
        repository.transcribeAndSummarize(note, identifySpeakers = NoteCategories.dividePersonas(note.category))
            .onSuccess { _state.value = RecordUiState.Done(it.id) }
            .onFailure { e ->
                // La nota queda guardada con el audio aunque falle la IA: se puede reintentar desde el detalle.
                _state.value = RecordUiState.Error(
                    "La nota se guardó, pero la IA falló: ${friendlyError(e)}"
                )
            }
    }

    /** Reintenta transcribir+resumir una nota existente (desde el detalle). */
    fun retryProcess(note: Note, onDone: (Note?) -> Unit) {
        viewModelScope.launch {
            _state.value = RecordUiState.Working("Transcribiendo con IA…")
            // Al reintentar desde el detalle manda la categoría guardada de
            // la nota, no el modo actual de grabación.
            repository.transcribeAndSummarize(note, identifySpeakers = NoteCategories.dividePersonas(note.category))
                .onSuccess {
                    _state.value = RecordUiState.Idle
                    onDone(it)
                }
                .onFailure { e ->
                    _state.value = RecordUiState.Error(friendlyError(e))
                    onDone(null)
                }
        }
    }

    /** Dictado en vivo sin clave de OpenAI: crea la nota solo con la transcripción. */
    fun startDictation() {
        _liveText.value = ""
        _state.value = RecordUiState.Dictating
        transcriber.listenOnce(
            onPartial = { _liveText.value = it },
            onResult = { text ->
                viewModelScope.launch {
                    if (text.isNullOrBlank()) {
                        _state.value = RecordUiState.Error(
                            "No se entendió nada. Intenta de nuevo, más cerca del micrófono."
                        )
                        return@launch
                    }
                    val noteId = repository.createNote(
                        title = defaultTitle(),
                        audioPath = null,
                        durationMs = 0L,
                        transcript = text,
                        category = _mode.value
                    )
                    _state.value = RecordUiState.Done(noteId)
                }
            }
        )
    }

    fun stopDictation() {
        transcriber.stop()
        _state.value = RecordUiState.Idle
    }

    fun reset() { _state.value = RecordUiState.Idle }

    private fun friendlyError(e: Throwable): String = when {
        // Clave inválida o caducada (401/403 de Gemini/OpenAI): va
        // primero para que no la tape el 429 genérico ni el caso 401 por texto.
        e is InvalidApiKeyException || RateLimitClassifier.isInvalidApiKeyMessage(e.message) ->
            "La clave de IA es inválida o caducó. Revísala en Ajustes."
        // Límite diario (429 diario de Gemini/OpenAI): nota clara, se acabó por hoy.
        e is DailyLimitException || RateLimitClassifier.isDailyMessage(e.message) ->
            "Se ha alcanzado el límite diario de transcripciones gratis. Inténtalo de nuevo mañana o cambia a OpenAI en Ajustes."
        // Límite por minuto (429 no diario): basta esperar unos segundos.
        e is PerMinuteLimitException || RateLimitClassifier.isPerMinuteMessage(e.message) ->
            "Límite por minuto alcanzado. Espera unos segundos e inténtalo de nuevo."
        e is IllegalStateException -> e.message ?: "Falta la clave de IA."
        e.message?.contains("401", ignoreCase = true) == true ||
            e.message?.contains("API key not valid", ignoreCase = true) == true ||
            e.message?.contains("API_KEY_INVALID", ignoreCase = true) == true ->
            "La clave de IA no es válida. Revísala en Ajustes."
        e.message?.contains("429", ignoreCase = true) == true ->
            "La IA devolvió límite de uso (429). Espera un poco o revisa tu saldo/límites."
        e.message?.contains("Unable to resolve", ignoreCase = true) == true ->
            "Sin conexión a internet."
        else -> e.message ?: "Error desconocido."
    }

    companion object {
        /** Espacio libre mínimo para empezar a grabar: 100 MB. */
        private const val MIN_FREE_BYTES_TO_RECORD = 100L * 1024 * 1024
    }
}
