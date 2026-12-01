package com.nefto.notavozia.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Message
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nefto.notavozia.data.Note
import com.nefto.notavozia.ui.theme.GlassBorder
import com.nefto.notavozia.ui.theme.GlassFill
import com.nefto.notavozia.viewmodel.NoteDetailViewModel
import java.util.Locale

// ---------------------------------------------------------------------------
// GRUPO C — Editar transcripción, leer en voz alta y WhatsApp (DeepNote 1.13.0)
// ---------------------------------------------------------------------------
// Todo lo de este grupo vive en este archivo para no tocar NoteDetailScreen.kt
// (lo edita otro grupo en paralelo). El coordinador solo tiene que insertar
// los tres botones en NoteDetailScreen.kt, el método updateTranscript en
// NoteDetailViewModel.kt y la consulta updateTranscript en NoteDao (Note.kt).
// Ver el reporte del grupo C para el código exacto de inserción.
// ---------------------------------------------------------------------------

// ===========================================================================
// 1. EDITAR LA TRANSCRIPCIÓN
// ===========================================================================

/**
 * Botón para abrir el editor de la transcripción. Va justo debajo de la
 * tarjeta "Transcripción" del detalle (ver ancla en el reporte del grupo C).
 */
@Composable
fun EditTranscriptButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(48.dp),
        shape = RoundedCornerShape(20.dp)
    ) {
        Icon(
            Icons.Default.Edit,
            contentDescription = null,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text("Editar transcripción")
    }
}

/**
 * Diálogo para corregir la transcripción a mano. Al guardar llama a
 * NoteDetailViewModel.updateTranscript(noteId, texto), que actualiza solo el
 * campo `transcript` en la base de datos y recarga la nota.
 *
 * Aviso importante (se muestra dentro del diálogo): el resumen, los puntos
 * clave, las decisiones y las tareas NO se regeneran; se quedan como están,
 * porque se generaron a partir de la transcripción original.
 */
@Composable
fun EditTranscriptDialog(
    note: Note,
    viewModel: NoteDetailViewModel,
    onDismiss: () -> Unit
) {
    var text by remember(note.id) { mutableStateOf(note.transcript) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Default.Edit,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Editar transcripción") },
        text = {
            Column {
                Text(
                    "El resumen, los puntos clave y las tareas no se regeneran: se quedan como están.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth()
                        .heightIn(min = 160.dp, max = 320.dp),
                    placeholder = { Text("Transcripción…") },
                    minLines = 8,
                    maxLines = 12,
                    shape = RoundedCornerShape(20.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = GlassFill,
                        unfocusedContainerColor = GlassFill,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = GlassBorder
                    )
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    viewModel.updateTranscript(note.id, text)
                    onDismiss()
                },
                // Sin cambios no hay nada que guardar.
                enabled = text != note.transcript,
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                shape = RoundedCornerShape(20.dp)
            ) { Text("Cancelar") }
        },
        shape = RoundedCornerShape(28.dp)
    )
}

// ===========================================================================
// 2. LEER EL RESUMEN EN VOZ ALTA (TextToSpeech del sistema, sin librerías)
// ===========================================================================

/** Id de la última parte leída; al terminar, el motor avisa y se apaga el icono. */
private const val READ_ALOUD_UTTERANCE_ID = "deepnote_read_aloud"

/** Tamaño máximo por trozo al hablar (el motor del sistema recorta textos largos). */
private const val MAX_TTS_CHUNK = 3500

/**
 * Parte un texto largo en trozos que el motor TTS acepta, cortando por
 * frases y, si una frase sola es demasiado larga, por palabras.
 */
private fun chunkForTts(text: String, maxLen: Int): List<String> {
    if (text.length <= maxLen) return listOf(text)
    val sentences = text.split(Regex("(?<=[.!?\\n])\\s+"))
    val chunks = mutableListOf<String>()
    var current = StringBuilder()
    fun flushCurrent() {
        if (current.isNotEmpty()) {
            chunks.add(current.toString())
            current = StringBuilder()
        }
    }
    for (sentence in sentences) {
        if (sentence.length > maxLen) {
            flushCurrent()
            var rest = sentence
            while (rest.length > maxLen) {
                val cut = rest.lastIndexOf(' ', maxLen).takeIf { it > 0 } ?: maxLen
                chunks.add(rest.substring(0, cut).trim())
                rest = rest.substring(cut).trim()
            }
            if (rest.isNotEmpty()) current.append(rest)
        } else {
            if (current.isNotEmpty() && current.length + sentence.length + 1 > maxLen) {
                flushCurrent()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(sentence)
        }
    }
    flushCurrent()
    return chunks
}

/** Lee el texto en trozos: el primero con QUEUE_FLUSH y el resto en cola. */
private fun speakInChunks(tts: TextToSpeech, text: String) {
    val chunks = chunkForTts(text, MAX_TTS_CHUNK)
    chunks.forEachIndexed { index, chunk ->
        val mode = if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
        // Solo el último trozo lleva id: su onDone marca el fin de la lectura.
        val utteranceId = if (index == chunks.lastIndex) READ_ALOUD_UTTERANCE_ID else null
        tts.speak(chunk, mode, null, utteranceId)
    }
}

/**
 * Botón "Leer en voz alta" con el motor TextToSpeech del sistema.
 * Lee `summary` y, si no hay resumen, la transcripción; si no hay nada que
 * leer, avisa con un texto corto. Al volver a pulsar se detiene la lectura.
 * Idioma es-MX, con fallback a es si el teléfono no tiene la voz mexicana.
 * El motor se libera al salir del detalle (DisposableEffect).
 *
 * Va justo debajo de la tarjeta "Resumen" del detalle (ver ancla en el
 * reporte del grupo C).
 */
@Composable
fun ReadAloudButton(
    summary: String,
    transcript: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isSpeaking by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var ttsReady by remember { mutableStateOf(false) }
    var languageOk by remember { mutableStateOf(false) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    val tts = remember {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                engine?.let { t ->
                    // Español de México; si no está, español genérico.
                    var result = t.setLanguage(Locale("es", "MX"))
                    if (result == TextToSpeech.LANG_MISSING_DATA ||
                        result == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        result = t.setLanguage(Locale("es"))
                    }
                    val ok = result == TextToSpeech.LANG_AVAILABLE ||
                        result == TextToSpeech.LANG_COUNTRY_AVAILABLE ||
                        result == TextToSpeech.LANG_COUNTRY_VAR_AVAILABLE
                    mainHandler.post {
                        languageOk = ok
                        ttsReady = true
                    }
                }
            } else {
                mainHandler.post { ttsReady = true }
            }
        }
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { /* leyendo */ }
            override fun onDone(utteranceId: String?) {
                mainHandler.post { isSpeaking = false }
            }

            override fun onError(utteranceId: String?) {
                mainHandler.post { isSpeaking = false }
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                mainHandler.post { isSpeaking = false }
            }
        })
        engine
    }

    // Al salir del detalle se libera el motor (no queda hablando en segundo plano).
    DisposableEffect(Unit) {
        onDispose {
            try { tts.stop() } catch (_: Exception) { /* ignorar */ }
            try { tts.shutdown() } catch (_: Exception) { /* ignorar */ }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = {
                if (isSpeaking) {
                    tts.stop()
                    isSpeaking = false
                    return@OutlinedButton
                }
                val textToRead = when {
                    summary.isNotBlank() -> summary
                    transcript.isNotBlank() -> transcript
                    else -> null
                }
                if (textToRead == null) {
                    message = "No hay nada que leer todavía."
                    return@OutlinedButton
                }
                if (!ttsReady || !languageOk) {
                    message = "La voz en español no está disponible en este teléfono."
                    return@OutlinedButton
                }
                message = null
                speakInChunks(tts, textToRead)
                isSpeaking = true
            },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(20.dp)
        ) {
            Icon(
                if (isSpeaking) Icons.Default.Stop else Icons.Default.VolumeUp,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(if (isSpeaking) "Detener lectura" else "Leer resumen en voz alta")
        }
        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ===========================================================================
// 3. ENVIAR DIRECTO A WHATSAPP
// ===========================================================================

/**
 * Envía la nota a WhatsApp con el mismo texto que "Compartir"
 * (buildExportText: título, resumen, puntos clave, decisiones, tareas y
 * transcripción). Devuelve true si se abrió WhatsApp; si WhatsApp no está
 * instalado, abre el menú normal de compartir y devuelve false para que el
 * botón avise con un texto corto. Sin permisos ni librerías nuevas.
 */
fun shareToWhatsApp(context: Context, note: Note): Boolean {
    val text = buildExportText(note)
    val whatsappIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, note.title)
        putExtra(Intent.EXTRA_TEXT, text)
        setPackage("com.whatsapp")
    }
    val whatsappAvailable = context.packageManager
        .queryIntentActivities(whatsappIntent, PackageManager.MATCH_DEFAULT_ONLY)
        .isNotEmpty()
    return try {
        if (whatsappAvailable) {
            context.startActivity(whatsappIntent)
            true
        } else {
            shareWithChooser(context, note, text)
            false
        }
    } catch (_: ActivityNotFoundException) {
        shareWithChooser(context, note, text)
        false
    }
}

/** Menú normal de compartir (sin paquete), usado si WhatsApp no está instalado. */
private fun shareWithChooser(context: Context, note: Note, text: String) {
    val fallback = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, note.title)
        putExtra(Intent.EXTRA_TEXT, text)
    }
    context.startActivity(Intent.createChooser(fallback, "Compartir nota"))
}

/**
 * Botón "Enviar por WhatsApp". Va justo debajo del botón "Compartir" del
 * detalle (ver ancla en el reporte del grupo C). Si WhatsApp no está
 * instalado, abre el menú de compartir y muestra el aviso debajo del botón.
 */
@Composable
fun WhatsAppButton(
    note: Note,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var message by remember { mutableStateOf<String?>(null) }
    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = {
                val sentToWhatsApp = shareToWhatsApp(context, note)
                message = if (sentToWhatsApp) {
                    null
                } else {
                    "WhatsApp no está instalado. Se abrió el menú para compartir."
                }
            },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp)
        ) {
            Icon(
                Icons.Default.Message,
                contentDescription = null
            )
            Spacer(Modifier.width(8.dp))
            Text("Enviar por WhatsApp")
        }
        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(
                it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
