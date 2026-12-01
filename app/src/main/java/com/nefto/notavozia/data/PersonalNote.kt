package com.nefto.notavozia.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Tipos en los que se clasifica una nota personal. */
object PersonalNoteTypes {
    const val TAREA = "Tarea"
    const val LISTA = "Lista"
    const val IDEA = "Idea"
    const val TODAS = "Todas"
    val ALL = listOf(TAREA, LISTA, IDEA)

    /**
     * Clasificación por palabras clave, sin IA. Se usa cuando no hay
     * clave de Gemini y como respaldo si la llamada a Gemini falla.
     * "comprar", "hacer", "llamar"… -> Tarea; "ideas", "podría",
     * "qué tal"… -> Idea; si no encaja en ninguna, Lista.
     */
    fun classifyByKeywords(texto: String): String {
        val lower = texto.lowercase()
        val tareaKeywords = listOf(
            "comprar", "hacer", "llamar", "enviar", "pagar", "recordar",
            "terminar", "revisar", "entregar", "agendar", "reservar",
            "pedir", "mandar", "hablar", "preguntar", "buscar", "arreglar",
            "tengo que", "debo", "hay que", "no olvidar", "no se me olvide"
        )
        val ideaKeywords = listOf(
            "idea", "ideas", "podría", "podriamos", "podríamos", "qué tal",
            "que tal", "sería", "seria", "imagina", "y si", "tal vez",
            "quizá", "quizas", "quizás", "se me ocurre", "pensé", "pense"
        )
        return when {
            tareaKeywords.any { lower.contains(it) } -> TAREA
            ideaKeywords.any { lower.contains(it) } -> IDEA
            else -> LISTA
        }
    }
}

/**
 * Una nota personal: algo que hacer, una lista o una idea, dictada o
 * escrita a mano. No es una nota de voz: no tiene audio, transcripción
 * con marcas de tiempo ni diarización (son notas de una sola persona).
 */
@Entity(tableName = "personal_notes")
data class PersonalNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val texto: String,
    val tipo: String,              // "Tarea", "Lista" o "Idea"
    val hecho: Boolean = false,
    val createdAt: Long
)

@Dao
interface PersonalNoteDao {
    // Las no hechas van primero, luego por fecha (las más recientes arriba).
    @Query("SELECT * FROM personal_notes ORDER BY hecho ASC, createdAt DESC")
    fun observeAll(): Flow<List<PersonalNote>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(note: PersonalNote): Long

    @Query("UPDATE personal_notes SET hecho = :hecho WHERE id = :id")
    suspend fun updateHecho(id: Long, hecho: Boolean)

    @Query("DELETE FROM personal_notes WHERE id = :id")
    suspend fun delete(id: Long)
}
