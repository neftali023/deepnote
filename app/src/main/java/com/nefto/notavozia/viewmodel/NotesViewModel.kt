package com.nefto.notavozia.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nefto.notavozia.data.ApiKeyStore
import com.nefto.notavozia.data.AppDatabase
import com.nefto.notavozia.data.Note
import com.nefto.notavozia.data.NoteCategories
import com.nefto.notavozia.data.NotesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class NotesViewModel(app: Application) : AndroidViewModel(app) {

    private val db = AppDatabase.get(app)
    private val repository = NotesRepository(app, db.noteDao(), ApiKeyStore(app))

    init {
        // Limpieza automática: las notas que llevan más de 30 días en
        // la papelera se borran para siempre al abrir la lista.
        viewModelScope.launch { repository.purgeOld() }
    }

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query

    // Filtro por categoría de la lista (Todas / Reunión / Personal / Llamada).
    private val _categoryFilter = MutableStateFlow(NoteCategories.TODAS)
    val categoryFilter: StateFlow<String> = _categoryFilter

    // Filtro por etiqueta ("" = todas). Las etiquetas vienen de las notas.
    private val _tagFilter = MutableStateFlow("")
    val tagFilter: StateFlow<String> = _tagFilter

    /** Todas las etiquetas usadas, ordenadas, para los chips de filtro. */
    val allTags: StateFlow<List<String>> = repository.observeAllTags()
        .map { raw ->
            raw.flatMap { it.split(",") }
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val notes: StateFlow<List<Note>> = combine(_query, _categoryFilter, _tagFilter) { q, c, t -> Triple(q, c, t) }
        .flatMapLatest { (q, c, t) -> repository.search(q, c, t) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Notas en la papelera (borradas, se pueden restaurar durante 30 días). */
    val trash: StateFlow<List<Note>> = repository.observeTrash()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _deleting = MutableStateFlow<Note?>(null)
    val deleting: StateFlow<Note?> = _deleting

    // Última nota movida a la papelera, para el "Deshacer" del Snackbar.
    private val _lastDeleted = MutableStateFlow<Note?>(null)
    val lastDeleted: StateFlow<Note?> = _lastDeleted

    // Nota que se va a borrar para siempre desde la papelera (diálogo de confirmación).
    private val _deletingForever = MutableStateFlow<Note?>(null)
    val deletingForever: StateFlow<Note?> = _deletingForever

    // La papelera se abre desde el icono pequeño junto al engrane de la
    // barra superior (solo en Mi audio); el estado vive aquí para que la
    // barra, que está en MainActivity, pueda abrirla.
    private val _showTrash = MutableStateFlow(false)
    val showTrash: StateFlow<Boolean> = _showTrash

    fun openTrash() { _showTrash.value = true }

    fun closeTrash() { _showTrash.value = false }

    fun setQuery(q: String) { _query.value = q }

    fun setCategoryFilter(category: String) { _categoryFilter.value = category }

    fun setTagFilter(tag: String) { _tagFilter.value = tag }

    fun askDelete(note: Note) { _deleting.value = note }

    fun cancelDelete() { _deleting.value = null }

    /** Mueve la nota a la papelera (borrado suave, se puede deshacer). */
    fun confirmDelete() {
        val note = _deleting.value ?: return
        _deleting.value = null
        _lastDeleted.value = note
        viewModelScope.launch { repository.delete(note) }
    }

    /** Restaura la última nota borrada (botón "Deshacer" del Snackbar). */
    fun undoDelete() {
        val note = _lastDeleted.value ?: return
        _lastDeleted.value = null
        viewModelScope.launch { repository.restore(note) }
    }

    /** Descarta el aviso de "Deshacer" sin restaurar la nota. */
    fun clearLastDeleted() { _lastDeleted.value = null }

    /** Saca una nota de la papelera. */
    fun restore(note: Note) {
        viewModelScope.launch { repository.restore(note) }
    }

    fun askDeleteForever(note: Note) { _deletingForever.value = note }

    fun cancelDeleteForever() { _deletingForever.value = null }

    /** Borra una nota de la papelera para siempre, incluido su audio. */
    fun confirmDeleteForever() {
        val note = _deletingForever.value ?: return
        _deletingForever.value = null
        if (_lastDeleted.value?.id == note.id) _lastDeleted.value = null
        viewModelScope.launch { repository.deleteForever(note) }
    }
}
