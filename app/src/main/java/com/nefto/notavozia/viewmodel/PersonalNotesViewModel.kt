package com.nefto.notavozia.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nefto.notavozia.data.ApiKeyStore
import com.nefto.notavozia.data.AppDatabase
import com.nefto.notavozia.data.GeminiService
import com.nefto.notavozia.data.PersonalNote
import com.nefto.notavozia.data.PersonalNoteTypes
import com.nefto.notavozia.data.SpeechTranscriber
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class PersonalNotesViewModel(app: Application) : AndroidViewModel(app) {

    private val db = AppDatabase.get(app)
    private val dao = db.personalNoteDao()
    private val apiKeyStore = ApiKeyStore(app)
    private val transcriber = SpeechTranscriber(app)

    // Filtro por tipo de la lista (Todas / Tarea / Lista / Idea).
    private val _typeFilter = MutableStateFlow(PersonalNoteTypes.TODAS)
    val typeFilter: StateFlow<String> = _typeFilter

    // Texto escrito a mano en el campo de la pantalla.
    private val _typedText = MutableStateFlow("")
    val typedText: StateFlow<String> = _typedText

    /** True mientras se está dictando en vivo con el micrófono. */
    private val _isDictating = MutableStateFlow(false)
    val isDictating: StateFlow<Boolean> = _isDictating

    /** Texto parcial del dictado, para mostrarlo en vivo mientras se dicta. */
    private val _liveText = MutableStateFlow("")
    val liveText: StateFlow<String> = _liveText

    /** True si el reconocedor de voz de Android está disponible. */
    val speechAvailable: Boolean get() = transcriber.isAvailable()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    // Nota que se va a borrar (diálogo de confirmación).
    private val _deleting = MutableStateFlow<PersonalNote?>(null)
    val deleting: StateFlow<PersonalNote?> = _deleting

    val notes: StateFlow<List<PersonalNote>> = combine(
        dao.observeAll(), _typeFilter
    ) { all, filter ->
        if (filter == PersonalNoteTypes.TODAS) all else all.filter { it.tipo == filter }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setTypeFilter(tipo: String) { _typeFilter.value = tipo }

    fun setTypedText(text: String) { _typedText.value = text }

    fun clearError() { _error.value = null }

    /**
     * Clasifica el texto y guarda la nota. Con clave de Gemini, la
     * clasificación la hace el modelo (con respaldo a palabras clave
     * si falla); sin clave, se clasifica por palabras clave.
     */
    fun addNote(texto: String) {
        val clean = texto.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val tipo = classify(clean)
            dao.insert(
                PersonalNote(
                    texto = clean,
                    tipo = tipo,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    /** Guarda la nota escrita a mano y limpia el campo. */
    fun saveTypedNote() {
        val clean = _typedText.value.trim()
        if (clean.isBlank()) return
        _typedText.value = ""
        addNote(clean)
    }

    private suspend fun classify(texto: String): String {
        val geminiKey = apiKeyStore.getGeminiApiKey()
        return if (geminiKey != null) {
            GeminiService(geminiKey).classifyPersonalNote(texto)
        } else {
            PersonalNoteTypes.classifyByKeywords(texto)
        }
    }

    /** Dictado en vivo con el micrófono: al terminar, guarda la nota dictada. */
    fun startDictation() {
        _liveText.value = ""
        _error.value = null
        _isDictating.value = true
        transcriber.listenOnce(
            onPartial = { _liveText.value = it },
            onResult = { text ->
                _isDictating.value = false
                if (text.isNullOrBlank()) {
                    _error.value = "No se entendió nada. Intenta de nuevo, más cerca del micrófono."
                } else {
                    addNote(text)
                }
            }
        )
    }

    /** Detiene el dictado en curso (no se guarda nada). */
    fun stopDictation() {
        transcriber.stop()
        _isDictating.value = false
    }

    fun toggleHecho(note: PersonalNote) {
        viewModelScope.launch { dao.updateHecho(note.id, !note.hecho) }
    }

    fun askDelete(note: PersonalNote) { _deleting.value = note }

    fun cancelDelete() { _deleting.value = null }

    fun confirmDelete() {
        val note = _deleting.value ?: return
        _deleting.value = null
        viewModelScope.launch { dao.delete(note.id) }
    }
}
