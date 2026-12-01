package com.nefto.notavozia.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Respaldo de notas con Storage Access Framework (SAF), sin librerías
 * nuevas y sin credenciales de Google: el usuario elige dónde guardar el
 * ZIP (Google Drive, Dropbox, carpeta local…) desde el selector del sistema.
 *
 * NO es sincronización automática con la API de Google Drive: eso requeriría
 * credenciales de Google Cloud y una cuenta vinculada, que este proyecto no
 * tiene. El respaldo es manual: "Crear respaldo" y "Restaurar respaldo".
 *
 * Formato del ZIP:
 * - notes.json: arreglo con id original, título, fecha, duración, categoría,
 *   transcripción, resumen, puntos clave, decisiones, tareas y el nombre del
 *   archivo de audio dentro del ZIP (o null).
 * - audio/<nombre>.m4a: una copia de cada audio que exista en el teléfono.
 *
 * Restaurar: inserta las notas (con id nuevo) y copia los audios del ZIP a
 * la carpeta de grabaciones. Si un audio no está en el ZIP, la nota se
 * restaura igual, solo con su texto. No borra las notas que ya existen.
 */
class BackupManager(
    private val context: Context,
    private val dao: NoteDao
) {
    data class RestoreResult(val notesRestored: Int, val audiosRestored: Int)

    private fun recordingsDir(): File =
        File(context.filesDir, "recordings").apply { if (!exists()) mkdirs() }

    private fun noteToJson(note: Note, audioName: String?): JSONObject = JSONObject().apply {
        put("title", note.title)
        put("createdAt", note.createdAt)
        put("durationMs", note.durationMs)
        put("category", note.category)
        put("transcript", note.transcript)
        put("summary", note.summary)
        put("keyPoints", note.keyPoints)
        put("decisions", note.decisions)
        put("actionItems", note.actionItems)
        put("pendingItems", note.pendingItems)
        put("organization", note.organization)
        put("pinned", note.pinned)
        put("tags", note.tags)
        put("audio", audioName ?: JSONObject.NULL)
    }

    /** Escribe el ZIP de respaldo completo en el flujo dado. Devuelve el número de notas. */
    private suspend fun writeBackupZip(out: java.io.OutputStream): Int {
        val notes = dao.getAll()
        val audioNames = mutableMapOf<Long, String>()
        ZipOutputStream(out).use { zip ->
            // Primero los audios, para saber qué nombre lleva cada uno.
            for (note in notes) {
                val file = note.audioPath?.let { File(it) }
                if (file != null && file.exists()) {
                    val name = "audio/${note.id}_${file.name}"
                    audioNames[note.id] = name
                    zip.putNextEntry(ZipEntry(name))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            val array = JSONArray()
            for (note in notes) array.put(noteToJson(note, audioNames[note.id]))
            zip.putNextEntry(ZipEntry("notes.json"))
            zip.write(array.toString(2).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return notes.size
    }

    /** Exporta todas las notas + audios a un ZIP en el [uri] elegido por el usuario. */
    suspend fun exportBackup(uri: Uri): Int = withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            writeBackupZip(out)
        } ?: throw IllegalStateException("No se pudo escribir el respaldo.")
    }

    /** Exporta el respaldo a un archivo local (respaldo automático). */
    suspend fun exportBackupToFile(file: File): Int = withContext(Dispatchers.IO) {
        file.parentFile?.mkdirs()
        file.outputStream().use { out -> writeBackupZip(out) }
    }

    /** Lee un ZIP de respaldo desde el flujo dado y restaura sus notas y audios. */
    private suspend fun readBackupZip(input: java.io.InputStream): RestoreResult {
        var notesRestored = 0
        var audiosRestored = 0
        val restoredAudio = mutableMapOf<String, String>()
        var notesJson: String? = null
        ZipInputStream(input).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    if (entry.name == "notes.json") {
                        notesJson = zip.readBytes().toString(Charsets.UTF_8)
                    } else if (entry.name.startsWith("audio/")) {
                        val dest = File(recordingsDir(), File(entry.name).name)
                        dest.outputStream().use { zip.copyTo(it) }
                        restoredAudio[entry.name] = dest.absolutePath
                        audiosRestored++
                    }
                }
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        val json = notesJson
            ?: throw IllegalStateException("Ese ZIP no es un respaldo de DeepNote (falta notes.json).")
        val array = JSONArray(json)
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val audioName = if (obj.isNull("audio")) null else obj.optString("audio")
            val audioPath = audioName?.let { restoredAudio[it] }
            dao.insert(
                Note(
                    title = obj.optString("title", "Nota restaurada"),
                    createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                    audioPath = audioPath,
                    durationMs = obj.optLong("durationMs", 0L),
                    transcript = obj.optString("transcript", ""),
                    summary = obj.optString("summary", ""),
                    keyPoints = obj.optString("keyPoints", ""),
                    decisions = obj.optString("decisions", ""),
                    actionItems = obj.optString("actionItems", ""),
                    pendingItems = obj.optString("pendingItems", ""),
                    organization = obj.optString("organization", ""),
                    category = obj.optString("category", NoteCategories.PERSONAL),
                    pinned = obj.optBoolean("pinned", false),
                    tags = obj.optString("tags", "")
                )
            )
            notesRestored++
        }
        return RestoreResult(notesRestored, audiosRestored)
    }

    /** Restaura notas y audios desde un ZIP creado por [exportBackup]. */
    suspend fun importBackup(uri: Uri): RestoreResult = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { input ->
            readBackupZip(input)
        } ?: throw IllegalStateException("No se pudo leer el respaldo.")
    }

    /** Restaura notas y audios desde un archivo ZIP local (respaldo automático). */
    suspend fun importBackupFromFile(file: File): RestoreResult = withContext(Dispatchers.IO) {
        if (!file.exists()) throw IllegalStateException("No hay respaldo automático guardado.")
        file.inputStream().use { input -> readBackupZip(input) }
    }

    // ---------- Respaldo automático local ----------

    /** Archivo del respaldo automático, en la carpeta privada de la app. */
    fun autoBackupFile(): File =
        File(context.filesDir, "auto-backup/notavozia-auto.zip")

    private fun backupPrefs() =
        context.getSharedPreferences("notavozia_backup", Context.MODE_PRIVATE)

    /**
     * Crea/actualiza el respaldo automático con todas las notas y audios.
     * Nunca lanza: si falla, guarda el motivo para mostrarlo en Ajustes y
     * devuelve false. La nota que lo disparó no se ve afectada.
     */
    suspend fun exportAutoBackup(): Boolean = withContext(Dispatchers.IO) {
        try {
            exportBackupToFile(autoBackupFile())
            backupPrefs().edit()
                .putLong("auto_backup_last", System.currentTimeMillis())
                .remove("auto_backup_error")
                .apply()
            true
        } catch (e: Exception) {
            backupPrefs().edit()
                .putString("auto_backup_error", e.message ?: "Error desconocido")
                .apply()
            false
        }
    }

    /** Último respaldo automático: (fecha en ms o null si no hay, mensaje de error o null). */
    fun getAutoBackupInfo(): Pair<Long?, String?> {
        val file = autoBackupFile()
        val last = if (file.exists()) {
            backupPrefs().getLong("auto_backup_last", file.lastModified())
        } else {
            null
        }
        val error = backupPrefs().getString("auto_backup_error", null)
        return last to error
    }

    /** Restaura el último respaldo automático guardado en la app. */
    suspend fun importAutoBackup(): RestoreResult =
        importBackupFromFile(autoBackupFile())
}
