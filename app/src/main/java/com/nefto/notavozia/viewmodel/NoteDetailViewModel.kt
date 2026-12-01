package com.nefto.notavozia.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nefto.notavozia.data.AppDatabase
import com.nefto.notavozia.data.Note
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class NoteDetailViewModel(app: Application) : AndroidViewModel(app) {

    private val dao = AppDatabase.get(app).noteDao()

    private val _note = MutableStateFlow<Note?>(null)
    val note: StateFlow<Note?> = _note

    fun load(noteId: Long) {
        viewModelScope.launch { _note.value = dao.getById(noteId) }
    }

    fun refresh(noteId: Long) = load(noteId)

    /** Cambia la categoría de la nota (Reunión / Personal / Llamada). */
    fun updateCategory(noteId: Long, category: String) {
        viewModelScope.launch {
            dao.updateCategory(noteId, category)
            _note.value = dao.getById(noteId)
        }
    }

    /** Fija o quita el fijado de la nota (las fijadas van arriba en la lista). */
    fun togglePin(noteId: Long) {
        viewModelScope.launch {
            val current = dao.getById(noteId) ?: return@launch
            dao.updatePinned(noteId, !current.pinned)
            _note.value = dao.getById(noteId)
        }
    }

    /** Marca o desmarca una tarea como hecha y recarga la nota. */
    fun toggleTaskDone(noteId: Long, taskText: String) {
        viewModelScope.launch {
            val current = dao.getById(noteId) ?: return@launch
            val clean = taskText.trim()
            if (clean.isBlank()) return@launch
            val done = current.completedTasks.lines()
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .toMutableSet()
            if (done.contains(clean)) done.remove(clean) else done.add(clean)
            dao.updateCompletedTasks(noteId, done.joinToString("\n"))
            _note.value = dao.getById(noteId)
        }
    }

    /** Guarda las etiquetas de la nota (separadas por coma). */
    fun updateTags(noteId: Long, tags: String) {
        viewModelScope.launch {
            // Limpia espacios y comas sobrantes: "trabajo,  personal," -> "trabajo, personal".
            val clean = tags.split(",")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .joinToString(", ")
            dao.updateTags(noteId, clean)
            _note.value = dao.getById(noteId)
        }
    }

    /**
     * Guarda una transcripción editada a mano. Solo cambia el campo
     * `transcript`: el resumen y el resto del análisis de IA no se
     * regeneran, se quedan como están.
     */
    fun updateTranscript(noteId: Long, transcript: String) {
        viewModelScope.launch {
            dao.updateTranscript(noteId, transcript)
            _note.value = dao.getById(noteId)
        }
    }
}
