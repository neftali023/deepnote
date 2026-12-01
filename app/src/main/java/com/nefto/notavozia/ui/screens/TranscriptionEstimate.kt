package com.nefto.notavozia.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nefto.notavozia.data.AiProviders
import com.nefto.notavozia.data.NoteCategories
import com.nefto.notavozia.ui.theme.GlassBorder
import com.nefto.notavozia.ui.theme.GlassFill
import java.util.Locale

/**
 * Estimación de lo que costará transcribir un audio con IA, antes de
 * transcribirlo. Muestra la duración del audio y, según el proveedor:
 * - OpenAI: costo aproximado en MXN (~$5.31 por hora).
 * - Gemini: gratis; gasta 1 transcripción del límite diario, que es de
 *   ~25 al día con personas (Reunión y Llamada) o ~250 sin personas
 *   (Personal). Solo se muestra el caso que aplica a la categoría.
 *
 * No transcribe nada: es solo texto informativo para que el usuario
 * decida antes de pulsar "Transcribir con IA".
 */
@Composable
fun TranscriptionEstimateText(
    durationMs: Long,
    category: String,
    provider: String,
    modifier: Modifier = Modifier
) {
    val minutes = durationMs / 60000.0
    val estimateText = if (provider == AiProviders.OPENAI) {
        "Costo aproximado: \$${"%.2f".format(Locale.US, minutes / 60.0 * 5.31)} MXN"
    } else if (NoteCategories.dividePersonas(category)) {
        "Gratis: gasta 1 de tus ~25 transcripciones diarias con personas"
    } else {
        "Gratis: gasta 1 de tus ~250 transcripciones diarias sin personas"
    }
    // Píldora de cristal con la estimación, estilo iOS.
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = GlassFill,
        border = BorderStroke(1.dp, GlassBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Text(
                "Audio: ${formatEstimateMinutes(durationMs)}",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(2.dp))
            Text(
                estimateText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Duración en minutos, por ejemplo "12 min"; menos de un minuto se muestra como "menos de 1 min". */
private fun formatEstimateMinutes(durationMs: Long): String {
    val minutes = durationMs / 60000
    return if (minutes < 1) "menos de 1 min" else "$minutes min"
}
