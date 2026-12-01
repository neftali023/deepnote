package com.nefto.notavozia.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Categorías en las que se clasifica una nota de voz. */
object NoteCategories {
    const val REUNION = "Reunión"
    const val PERSONAL = "Personal"
    const val LLAMADA = "Llamada"
    const val TODAS = "Todas"
    val ALL = listOf(REUNION, PERSONAL, LLAMADA)

    /**
     * True si la categoría se transcribe dividiendo a las personas
     * (Persona 1, Persona 2…): Reunión y Llamada. Personal nunca
     * divide a las personas: transcripción normal, sin diarización.
     */
    fun dividePersonas(category: String): Boolean =
        category == REUNION || category == LLAMADA
}

/** Una nota de voz con su transcripción y su resumen generado por IA. */
@Entity(tableName = "notes")
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long,
    val audioPath: String?,        // ruta del archivo de audio, o null si es dictado sin guardar audio
    val durationMs: Long,
    val transcript: String,        // transcripción completa (con marcas [mm:ss] cuando hay)
    val summary: String,           // resumen generado por IA (vacío si aún no se generó)
    val keyPoints: String,         // puntos clave, uno por línea
    val decisions: String,         // decisiones, una por línea
    val actionItems: String,       // tareas/acciones, una por línea
    val pendingItems: String = "",  // pendientes (abiertos, por resolver), uno por línea
    val organization: String = "",  // organización del trabajo, una por línea
    val category: String = NoteCategories.PERSONAL, // Reunión / Personal / Llamada
    val pinned: Boolean = false,    // nota fijada: va arriba de la lista
    val tags: String = "",           // etiquetas separadas por coma
    val completedTasks: String = "", // tareas marcadas como hechas, una por línea (igual que actionItems)
    val deletedAt: Long = 0          // papelera: 0 = no borrada; si no, fecha (ms) en que se movió a la papelera
)

@Dao
interface NoteDao {
    // Las fijadas van primero, luego por fecha (las más recientes arriba).
    // Las notas en la papelera (deletedAt != 0) no aparecen en la lista.
    @Query("SELECT * FROM notes WHERE deletedAt = 0 ORDER BY pinned DESC, createdAt DESC")
    fun observeAll(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE deletedAt = 0 AND (title LIKE '%' || :query || '%' OR transcript LIKE '%' || :query || '%' OR summary LIKE '%' || :query || '%') ORDER BY pinned DESC, createdAt DESC")
    fun search(query: String): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE deletedAt = 0 AND (:category = 'Todas' OR category = :category) AND (:tag = '' OR tags LIKE '%' || :tag || '%') AND (:query = '' OR title LIKE '%' || :query || '%' OR transcript LIKE '%' || :query || '%' OR summary LIKE '%' || :query || '%') ORDER BY pinned DESC, createdAt DESC")
    fun searchFiltered(query: String, category: String, tag: String): Flow<List<Note>>

    /** Todas las etiquetas usadas, para los chips de filtro de la lista. */
    @Query("SELECT tags FROM notes WHERE deletedAt = 0")
    fun observeAllTags(): Flow<List<String>>

    @Query("SELECT * FROM notes WHERE id = :id")
    suspend fun getById(id: Long): Note?

    @Query("SELECT * FROM notes WHERE deletedAt = 0 ORDER BY pinned DESC, createdAt DESC")
    suspend fun getAll(): List<Note>

    /** Nota que usa un archivo de audio (para no duplicar una grabación recuperada). */
    @Query("SELECT * FROM notes WHERE audioPath = :audioPath LIMIT 1")
    suspend fun getByAudioPath(audioPath: String): Note?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: Note): Long

    @Query("UPDATE notes SET pinned = :pinned WHERE id = :id")
    suspend fun updatePinned(id: Long, pinned: Boolean)

    @Query("UPDATE notes SET tags = :tags WHERE id = :id")
    suspend fun updateTags(id: Long, tags: String)

    /** Guarda una transcripción editada a mano (el resumen no se regenera). */
    @Query("UPDATE notes SET transcript = :transcript WHERE id = :id")
    suspend fun updateTranscript(id: Long, transcript: String)

    /** Guarda las tareas marcadas como hechas (una por línea). */
    @Query("UPDATE notes SET completedTasks = :completedTasks WHERE id = :id")
    suspend fun updateCompletedTasks(id: Long, completedTasks: String)

    @Query("UPDATE notes SET transcript = :transcript, summary = :summary, keyPoints = :keyPoints, decisions = :decisions, actionItems = :actionItems, pendingItems = :pendingItems, organization = :organization WHERE id = :id")
    suspend fun updateAiResult(
        id: Long,
        transcript: String,
        summary: String,
        keyPoints: String,
        decisions: String,
        actionItems: String,
        pendingItems: String,
        organization: String
    )

    @Query("UPDATE notes SET category = :category WHERE id = :id")
    suspend fun updateCategory(id: Long, category: String)

    // ---------- Papelera (borrado suave) ----------

    /** Notas en la papelera, las borradas más recientemente arriba. */
    @Query("SELECT * FROM notes WHERE deletedAt != 0 ORDER BY deletedAt DESC")
    fun observeTrash(): Flow<List<Note>>

    /** Mueve una nota a la papelera (deletedAt = fecha del borrado). */
    @Query("UPDATE notes SET deletedAt = :deletedAt WHERE id = :id")
    suspend fun updateDeletedAt(id: Long, deletedAt: Long)

    /** Saca una nota de la papelera. */
    @Query("UPDATE notes SET deletedAt = 0 WHERE id = :id")
    suspend fun restore(id: Long)

    /** Borra una nota para siempre (también de la papelera). */
    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deleteForever(id: Long)

    /** Notas de la papelera borradas antes de una fecha (para la limpieza automática). */
    @Query("SELECT * FROM notes WHERE deletedAt != 0 AND deletedAt < :before")
    suspend fun getTrashOlderThan(before: Long): List<Note>

    /** Borra para siempre las notas de la papelera anteriores a una fecha. */
    @Query("DELETE FROM notes WHERE deletedAt != 0 AND deletedAt < :before")
    suspend fun purgeOld(before: Long)

    @Delete
    suspend fun delete(note: Note)
}
