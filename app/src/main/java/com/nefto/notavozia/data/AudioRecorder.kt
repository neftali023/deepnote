package com.nefto.notavozia.data

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import java.io.File

/**
 * Grabación de audio con MediaRecorder.
 * Formato: MPEG-4 / AAC (.m4a), calidad media para voz: mono, 32 kHz,
 * 64 kbps (~28 MB por hora). Duración máxima: 2 horas (7_200_000 ms);
 * al llegar, la grabación se detiene sola. Compatible con la API de
 * transcripción de OpenAI y con Gemini.
 * Los archivos se guardan en filesDir/recordings/.
 */
class AudioRecorder(private val context: Context) {

    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var startedAtMs: Long = 0L

    val isRecording: Boolean get() = recorder != null
    private var pausedAtMs: Long = 0L
    private var totalPausedMs: Long = 0L
    val isPaused: Boolean get() = pausedAtMs > 0L

    /** Pausa la grabación (API 24+). El temporizador de la UI también se pausa. */
    fun pause() {
        val rec = recorder ?: return
        try {
            rec.pause()
            pausedAtMs = System.currentTimeMillis()
        } catch (_: Exception) { /* el dispositivo no permite pausar: se sigue grabando */ }
    }

    /** Reanuda una grabación pausada. */
    fun resume() {
        val rec = recorder ?: return
        try {
            rec.resume()
            if (pausedAtMs > 0L) {
                totalPausedMs += System.currentTimeMillis() - pausedAtMs
                pausedAtMs = 0L
            }
        } catch (_: Exception) { /* no estaba pausada */ }
    }

    /** Duración máxima de una nota: 2 horas. */
    companion object {
        const val MAX_DURATION_MS = 7_200_000L
    }

    fun recordingsDir(): File =
        File(context.filesDir, "recordings").apply { if (!exists()) mkdirs() }

    fun newRecordingFile(): File =
        File(recordingsDir(), "nota_${System.currentTimeMillis()}.m4a")

    fun start(): File {
        val file = newRecordingFile()
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        rec.setAudioSource(MediaRecorder.AudioSource.MIC)
        rec.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        rec.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        // Calidad media para voz: mono, 32 kHz, 64 kbps (~28 MB por hora).
        rec.setAudioChannels(1)
        rec.setAudioEncodingBitRate(64_000)
        rec.setAudioSamplingRate(32_000)
        // La grabación se detiene sola a las 2 horas.
        rec.setMaxDuration(MAX_DURATION_MS.toInt())
        rec.setOutputFile(file.absolutePath)
        rec.prepare()
        rec.start()
        recorder = rec
        currentFile = file
        startedAtMs = System.currentTimeMillis()
        return file
    }

    /** Detiene la grabación y devuelve el archivo con su duración en ms (sin contar la pausa). */
    fun stop(): Pair<File, Long>? {
        val rec = recorder ?: return null
        return try {
            // Si estaba pausada, reanudar antes de detener para que el
            // archivo quede bien cerrado en todos los dispositivos.
            if (isPaused) resume()
            rec.stop()
            rec.release()
            val file = currentFile
            val duration = System.currentTimeMillis() - startedAtMs - totalPausedMs
            recorder = null
            currentFile = null
            pausedAtMs = 0L
            totalPausedMs = 0L
            if (file != null) file to duration else null
        } catch (e: Exception) {
            try { rec.release() } catch (_: Exception) { /* ya liberado */ }
            recorder = null
            // Si la grabación ya se había detenido sola al llegar a las 2 horas,
            // el archivo quedó cerrado y válido: devolverlo en vez de perder la nota.
            val file = currentFile
            currentFile = null
            pausedAtMs = 0L
            totalPausedMs = 0L
            if (file != null && file.exists() && file.length() > 0) {
                file to MAX_DURATION_MS
            } else {
                null
            }
        }
    }

    fun cancel() {
        try { recorder?.release() } catch (_: Exception) { /* ignorar */ }
        recorder = null
        currentFile?.delete()
        currentFile = null
    }
}
