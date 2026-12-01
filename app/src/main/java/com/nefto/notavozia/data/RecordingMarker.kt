package com.nefto.notavozia.data

import android.content.Context

/**
 * Marcador de grabación en curso, guardado en SharedPreferences.
 *
 * Cuando empieza una grabación se guarda la ruta del audio y la hora de
 * inicio. Si la app se cierra o se mata mientras graba (el marcador no
 * se borró), al volver se puede recuperar la grabación incompleta a
 * partir del archivo. El marcador se borra cuando la grabación termina
 * bien, cuando se cancela o cuando se recupera/descarta el audio.
 */
class RecordingMarker(context: Context) {

    private val prefs = context.getSharedPreferences(
        "recording_in_progress", Context.MODE_PRIVATE
    )

    /** Guarda el marcador al empezar a grabar. */
    fun save(audioPath: String, startedAtMs: Long) {
        prefs.edit()
            .putString(KEY_AUDIO_PATH, audioPath)
            .putLong(KEY_STARTED_AT_MS, startedAtMs)
            .apply()
    }

    /** Devuelve (ruta del audio, hora de inicio) si hay un marcador, o null. */
    fun load(): Pair<String, Long>? {
        val path = prefs.getString(KEY_AUDIO_PATH, null) ?: return null
        return path to prefs.getLong(KEY_STARTED_AT_MS, 0L)
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        private const val KEY_AUDIO_PATH = "audio_path"
        private const val KEY_STARTED_AT_MS = "started_at_ms"
    }
}
