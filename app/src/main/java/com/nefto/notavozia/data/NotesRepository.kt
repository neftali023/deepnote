package com.nefto.notavozia.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import retrofit2.HttpException
import java.io.File
import java.io.IOException

/**
 * Orquesta el flujo nota -> transcripción -> resumen.
 * El audio solo se envía al proveedor de IA elegido en Ajustes
 * (OpenAI o Gemini) cuando el usuario pulsa "Transcribir con IA".
 */
class NotesRepository(
    private val context: Context,
    private val dao: NoteDao,
    private val apiKeyStore: ApiKeyStore
) {
    private val backupManager = BackupManager(context, dao)

    fun observeAll(): Flow<List<Note>> = dao.observeAll()

    fun search(query: String): Flow<List<Note>> =
        if (query.isBlank()) dao.observeAll() else dao.search(query)

    fun search(query: String, category: String): Flow<List<Note>> =
        search(query, category, "")

    fun search(query: String, category: String, tag: String): Flow<List<Note>> =
        dao.searchFiltered(query, category, tag)

    /** Todas las etiquetas usadas en las notas (para los chips de filtro). */
    fun observeAllTags(): Flow<List<String>> = dao.observeAllTags()

    // ---------- Reintento automático de transcripción ----------

    /** Esperas entre reintentos: 2 s, 5 s y 10 s (hasta 3 reintentos). */
    private val retryDelaysMs = longArrayOf(2_000L, 5_000L, 10_000L)

    /** El límite diario NO se reintenta: esperar no lo arregla. */
    private fun isDailyFailure(e: Throwable): Boolean =
        e is DailyLimitException || RateLimitClassifier.isDailyMessage(e.message)

    /** Se reintenta: sin conexión, timeout y límite por minuto (429 no diario). */
    private fun isRetryable(e: Throwable): Boolean = when {
        isDailyFailure(e) -> false
        e is PerMinuteLimitException -> true
        e is HttpException -> e.code() == 429 || e.code() in 500..599
        e is IOException -> true
        e.message?.contains("Unable to resolve", ignoreCase = true) == true -> true
        e.message?.contains("timeout", ignoreCase = true) == true -> true
        else -> false
    }

    /** Reintenta un bloque que devuelve Result (Gemini) hasta 3 veces si el fallo es reintentable. */
    private suspend fun <T> retryResult(block: suspend () -> Result<T>): Result<T> {
        var attempt = 0
        while (true) {
            val result = block()
            if (result.isSuccess) return result
            val e = result.exceptionOrNull() ?: return result
            if (attempt >= 3 || !isRetryable(e)) return result
            delay(retryDelaysMs[attempt])
            attempt++
        }
    }

    /** Reintenta un bloque que lanza excepciones (OpenAI) hasta 3 veces si el fallo es reintentable. */
    private suspend fun <T> retryThrowing(block: suspend () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: Exception) {
                if (attempt >= 3 || !isRetryable(e)) throw e
                delay(retryDelaysMs[attempt])
                attempt++
            }
        }
    }

    suspend fun getById(id: Long): Note? = dao.getById(id)

    suspend fun getAllOnce(): List<Note> = dao.getAll()

    /** Nota que usa un archivo de audio (para no duplicar una grabación recuperada). */
    suspend fun getByAudioPath(audioPath: String): Note? = dao.getByAudioPath(audioPath)

    // ---------- Papelera (borrado suave) ----------

    /** Notas en la papelera. */
    fun observeTrash(): Flow<List<Note>> = dao.observeTrash()

    /**
     * Borrar una nota la mueve a la papelera (no se borra el audio:
     * se puede restaurar). El borrado definitivo es deleteForever.
     */
    suspend fun delete(note: Note) {
        dao.updateDeletedAt(note.id, System.currentTimeMillis())
    }

    /** Saca una nota de la papelera. */
    suspend fun restore(note: Note) {
        dao.restore(note.id)
    }

    /** Borra una nota para siempre, incluido su archivo de audio. */
    suspend fun deleteForever(note: Note) {
        dao.deleteForever(note.id)
        note.audioPath?.let { File(it).delete() }
    }

    /**
     * Limpieza automática: borra para siempre las notas que llevan más
     * de 30 días en la papelera, incluidos sus archivos de audio.
     */
    suspend fun purgeOld() {
        val before = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        val old = dao.getTrashOlderThan(before)
        old.forEach { note -> note.audioPath?.let { File(it).delete() } }
        dao.purgeOld(before)
    }

    suspend fun createNote(
        title: String,
        audioPath: String?,
        durationMs: Long,
        transcript: String = "",
        category: String = NoteCategories.PERSONAL
    ): Long = dao.insert(
        Note(
            title = title,
            createdAt = System.currentTimeMillis(),
            audioPath = audioPath,
            durationMs = durationMs,
            transcript = transcript,
            summary = "",
            keyPoints = "",
            decisions = "",
            actionItems = "",
            category = category
        )
    )

    /** Copia un archivo de audio importado (content://) a la carpeta de grabaciones. */
    suspend fun importAudio(uri: Uri): File? = withContext(Dispatchers.IO) {
        try {
            val dir = File(context.filesDir, "recordings").apply { if (!exists()) mkdirs() }
            val ext = when (context.contentResolver.getType(uri)) {
                "audio/mpeg" -> "mp3"
                "audio/wav", "audio/x-wav" -> "wav"
                "audio/mp4", "audio/x-m4a" -> "m4a"
                else -> "m4a"
            }
            val dest = File(dir, "importada_${System.currentTimeMillis()}.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.takeIf { it.exists() && it.length() > 0 }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Transcribe y resume con el proveedor elegido en Ajustes:
     * OpenAI (gpt-transcribe + gpt-4o-mini, de pago) o Gemini
     * (gemini-3.5-flash-lite, gratis con límites). Devuelve Result.failure si
     * el proveedor elegido no tiene clave o si la API responde con error.
     *
     * Audios largos (hasta 2 horas): se dividen en segmentos de 15 minutos
     * con AudioChunker, cada segmento se transcribe por separado con el
     * mismo proveedor y las transcripciones se concatenan en orden; el
     * resumen se hace una sola vez sobre el texto completo. Los segmentos
     * temporales se borran al terminar, haya éxito o error.
     *
     * Identificar personas ([identifySpeakers] = true): la transcripción
     * usa el modelo dedicado gemini-3.5-transcribe con diarización y las
     * etiquetas se normalizan a "[Persona 1]: ...". gpt-transcribe no hace
     * diarización: si el proveedor es OpenAI, la transcripción se hace con
     * Gemini (si hay clave de Gemini guardada) y el resumen sigue con
     * OpenAI; sin clave de Gemini, falla con un error claro.
     * Continuidad: con diarización, un audio de 30 minutos o menos se
     * transcribe en UNA sola llamada (sin trocear) para que las personas
     * sean consistentes; si dura más, se trocea como siempre y se añade
     * una línea de aviso al inicio de la transcripción.
     */
    suspend fun transcribeAndSummarize(
        note: Note,
        identifySpeakers: Boolean = false
    ): Result<Note> = withContext(Dispatchers.IO) {
        val audioFile = note.audioPath?.let { File(it) }
        if (audioFile == null || !audioFile.exists()) {
            return@withContext Result.failure(
                IllegalStateException("No hay archivo de audio para transcribir.")
            )
        }
        // Segmentos a transcribir: el archivo original si cabe, o sus partes.
        // Con diarización y 30 minutos o menos, una sola llamada (sin
        // trocear) para que Persona 1, Persona 2… sean las mismas en todo
        // el audio; el troceado reiniciaría las etiquetas en cada segmento.
        val segments: List<File>
        var chunked = false
        try {
            segments = if (identifySpeakers) {
                val durationMs = AudioChunker.durationMs(audioFile)
                if (durationMs in 1..(30 * 60 * 1000L) &&
                    audioFile.length() <= AudioChunker.MAX_INLINE_BYTES
                ) {
                    listOf(audioFile)
                } else {
                    val parts = AudioChunker.splitIfNeeded(audioFile, context.cacheDir)
                    chunked = parts.size > 1
                    parts
                }
            } else {
                val parts = AudioChunker.splitIfNeeded(audioFile, context.cacheDir)
                chunked = parts.size > 1
                parts
            }
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        try {
            var transcript: String
            val summary: SummaryResult
            if (apiKeyStore.getProvider() == AiProviders.GEMINI) {
                val geminiKey = apiKeyStore.getGeminiApiKey()
                    ?: return@withContext Result.failure(
                        IllegalStateException(
                            "Necesitas una clave de Gemini (gratis). " +
                                "Ve a Ajustes, elige Gemini y agrégala."
                        )
                    )
                val service = GeminiService(geminiKey)
                val parts = mutableListOf<String>()
                for (segment in segments) {
                    // Reintento automático si falla la red o el límite por minuto.
                    val result = retryResult {
                        if (identifySpeakers) {
                            service.transcribeWithDiarization(segment)
                        } else {
                            service.transcribeAudio(segment)
                        }
                    }
                    parts += result.getOrElse { e ->
                        return@withContext Result.failure(e)
                    }
                }
                transcript = parts.joinToString("\n").trim()
                if (transcript.isBlank()) {
                    return@withContext Result.failure(
                        IllegalStateException("Gemini devolvió una transcripción vacía.")
                    )
                }
                if (identifySpeakers && chunked) {
                    transcript = "Nota: en audios de más de 30 minutos, " +
                        "las etiquetas de persona pueden reiniciarse en cada segmento.\n" +
                        transcript
                }
                summary = retryResult {
                    service.summarize(
                        transcript,
                        withSpeakers = identifySpeakers && transcript.contains("[Persona ")
                    )
                }.getOrElse { e ->
                    return@withContext Result.failure(e)
                }
            } else {
                val apiKey = apiKeyStore.getApiKey()
                    ?: return@withContext Result.failure(
                        IllegalStateException("Necesitas una clave de OpenAI. Ve a Ajustes y agrégala.")
                    )
                val openAiService = OpenAiService(apiKey)
                // Con OpenAI no hay diarización: si hay que identificar
                // personas, la transcripción se hace con Gemini (su modelo
                // dedicado) y el resumen sigue con OpenAI como siempre.
                val geminiService = if (identifySpeakers) {
                    val geminiKey = apiKeyStore.getGeminiApiKey()
                        ?: return@withContext Result.failure(
                            IllegalStateException(
                                "Para identificar personas necesitas la clave de Gemini en Ajustes."
                            )
                        )
                    GeminiService(geminiKey)
                } else {
                    null
                }
                val parts = mutableListOf<String>()
                for (segment in segments) {
                    if (geminiService != null) {
                        parts += retryResult {
                            geminiService.transcribeWithDiarization(segment)
                        }.getOrElse { e ->
                            return@withContext Result.failure(e)
                        }
                    } else {
                        val mime = when (segment.extension.lowercase()) {
                            "mp3" -> "audio/mpeg"
                            "wav" -> "audio/wav"
                            "m4a" -> "audio/mp4"
                            else -> "audio/mp4"
                        }
                        val part = MultipartBody.Part.createFormData(
                            "file",
                            segment.name,
                            segment.asRequestBody(mime.toMediaTypeOrNull())
                        )
                        // Reintento automático si falla la red o el límite por minuto.
                        parts += retryThrowing { openAiService.transcribeAudio(part) }
                    }
                }
                transcript = parts.joinToString("\n").trim()
                if (transcript.isBlank()) {
                    return@withContext Result.failure(
                        IllegalStateException("La IA devolvió una transcripción vacía.")
                    )
                }
                if (identifySpeakers && chunked) {
                    transcript = "Nota: en audios de más de 30 minutos, " +
                        "las etiquetas de persona pueden reiniciarse en cada segmento.\n" +
                        transcript
                }
                summary = retryThrowing {
                    openAiService.summarize(
                        transcript,
                        withSpeakers = identifySpeakers && transcript.contains("[Persona ")
                    )
                }
            }
            dao.updateAiResult(
                id = note.id,
                transcript = transcript,
                summary = summary.summary,
                keyPoints = summary.keyPoints.joinToString("\n"),
                decisions = summary.decisions.joinToString("\n"),
                actionItems = summary.actionItems.joinToString("\n"),
                pendingItems = summary.pendingItems.joinToString("\n"),
                organization = summary.organization.joinToString("\n")
            )
            // Respaldo automático local (ZIP en la carpeta privada de la app):
            // si falla, no rompe la nota; el fallo queda registrado para Ajustes.
            if (backupManager.exportAutoBackup()) {
                // Sincronización con Google Drive (GRUPO D): si está activa
                // en Ajustes, sube el ZIP nuevo a la carpeta de datos de la
                // app en Drive. Nunca lanza ni rompe la nota: cualquier
                // fallo queda registrado para mostrarse en Ajustes.
                DriveSyncManager(context).syncAutoBackupIfEnabled()
            }
            Result.success(dao.getById(note.id) ?: note)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            AudioChunker.deleteChunks(segments, audioFile)
        }
    }
}
