package com.nefto.notavozia.data

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import java.io.File
import java.nio.ByteBuffer

/**
 * Divide un audio .m4a en segmentos de como máximo 15 minutos, para que
 * cada segmento quepa en el límite inline de las APIs (Gemini: 20 MB,
 * OpenAI: 25 MB) sin bajar la calidad de grabación.
 *
 * A 64 kbps (calidad media), 15 minutos son ~7 MB; una nota de 2 horas
 * (~57 MB) se divide en 8 segmentos. El troceado es solo reempaquetado
 * (MediaExtractor -> MediaMuxer): no re-codifica, no necesita librerías
 * nuevas ni ffmpeg, y cada segmento es un .m4a válido.
 *
 * Uso: [splitIfNeeded] devuelve la lista de archivos a transcribir
 * (el original si ya cabe, o los segmentos temporales). Los temporales
 * se borran con [deleteChunks] al terminar, haya éxito o error.
 */
object AudioChunker {

    /** Duración máxima de cada segmento: 15 minutos. */
    const val MAX_SEGMENT_DURATION_MS = 15 * 60 * 1000L

    /**
     * Tamaño máximo que se envía en una sola petición. Por debajo del
     * límite inline de Gemini (20 MB) y de OpenAI (25 MB).
     */
    const val MAX_INLINE_BYTES = 18L * 1024 * 1024

    /** True si el audio es demasiado grande para una sola petición. */
    fun needsChunking(file: File): Boolean = file.length() > MAX_INLINE_BYTES

    /**
     * Devuelve los archivos a transcribir: una lista con el archivo
     * original si cabe en una petición, o los segmentos temporales
     * si hay que trocearlo. Solo se trocean contenedores .m4a/.mp4;
     * otros formatos (mp3, wav importados) se devuelven tal cual y
     * es la API quien rechaza si superan su límite.
     */
    fun splitIfNeeded(file: File, cacheDir: File): List<File> {
        if (!needsChunking(file)) return listOf(file)
        if (file.extension.lowercase() !in setOf("m4a", "mp4")) return listOf(file)
        return split(file, cacheDir)
    }

    /** Borra los segmentos temporales (nunca borra el archivo original). */
    fun deleteChunks(files: List<File>, original: File) {
        for (f in files) {
            if (f != original && f.exists()) {
                try { f.delete() } catch (_: Exception) { /* ignorar */ }
            }
        }
    }

    /** Duración del audio en milisegundos, o -1 si no se pudo leer. */
    fun durationMs(file: File): Long {
        val us = durationUs(file)
        return if (us < 0) -1L else us / 1_000L
    }

    /** Duración del audio en microsegundos, o -1 si no se pudo leer. */
    private fun durationUs(file: File): Long {
        // Primero por el formato de la pista de audio.
        try {
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(file.absolutePath)
                for (i in 0 until extractor.trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/") && format.containsKey(MediaFormat.KEY_DURATION)) {
                        return format.getLong(MediaFormat.KEY_DURATION)
                    }
                }
            } finally {
                extractor.release()
            }
        } catch (_: Exception) { /* probar con el retriever */ }
        // Respaldo: metadatos del archivo.
        return try {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull()?.let { it * 1_000L } ?: -1L
            } finally {
                retriever.release()
            }
        } catch (_: Exception) {
            -1L
        }
    }

    /** Divide el archivo en segmentos de [MAX_SEGMENT_DURATION_MS]. */
    private fun split(file: File, cacheDir: File): List<File> {
        val duration = durationUs(file)
        if (duration <= 0) {
            throw IllegalStateException(
                "No se pudo leer la duración del audio para dividirlo en partes."
            )
        }
        val segmentUs = MAX_SEGMENT_DURATION_MS * 1_000L
        val chunksDir = File(cacheDir, "chunks").apply { if (!exists()) mkdirs() }
        val segments = mutableListOf<File>()
        var startUs = 0L
        var index = 0
        try {
            while (startUs < duration) {
                val endUs = minOf(startUs + segmentUs, duration)
                val out = File(chunksDir, "chunk_${System.currentTimeMillis()}_$index.m4a")
                writeSegment(file, out, startUs, endUs)
                segments.add(out)
                startUs = endUs
                index++
            }
        } catch (e: Exception) {
            // No dejar segmentos a medias si algo falla.
            for (f in segments) {
                try { f.delete() } catch (_: Exception) { /* ignorar */ }
            }
            throw e
        }
        if (segments.isEmpty()) {
            throw IllegalStateException("No se pudo dividir el audio en partes.")
        }
        return segments
    }

    /**
     * Copia el tramo [startUs, endUs) de la pista de audio a un .m4a nuevo,
     * sin re-codificar. Los tiempos de presentación se rebajan a 0 al
     * inicio de cada segmento.
     */
    private fun writeSegment(input: File, output: File, startUs: Long, endUs: Long) {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(input.absolutePath)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) {
                throw IllegalStateException("El archivo no tiene pista de audio.")
            }
            extractor.selectTrack(trackIndex)
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            muxer = MediaMuxer(output.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxerTrack = muxer.addTrack(format)
            muxer.start()

            val bufferSize = try {
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE)
            } catch (_: Exception) {
                256 * 1024
            }.coerceAtLeast(64 * 1024)
            val buffer = ByteBuffer.allocate(bufferSize)
            val info = MediaCodec.BufferInfo()
            while (true) {
                val read = extractor.readSampleData(buffer, 0)
                if (read < 0) break
                val sampleTime = extractor.sampleTime
                if (sampleTime >= endUs) break
                info.set(0, read, maxOf(0L, sampleTime - startUs), extractor.sampleFlags)
                muxer.writeSampleData(muxerTrack, buffer, info)
                if (!extractor.advance()) break
            }
        } finally {
            try { muxer?.stop() } catch (_: Exception) { /* sin muestras o ya parado */ }
            try { muxer?.release() } catch (_: Exception) { /* ignorar */ }
            extractor.release()
        }
        if (!output.exists() || output.length() == 0L) {
            try { output.delete() } catch (_: Exception) { /* ignorar */ }
            throw IllegalStateException("El segmento de audio quedó vacío.")
        }
    }
}
