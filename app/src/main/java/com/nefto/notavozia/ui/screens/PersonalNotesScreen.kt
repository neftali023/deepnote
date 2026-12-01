package com.nefto.notavozia.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.nefto.notavozia.data.PersonalNote
import com.nefto.notavozia.data.PersonalNoteTypes
import com.nefto.notavozia.ui.theme.GlassBorder
import com.nefto.notavozia.ui.theme.GlassFill
import com.nefto.notavozia.viewmodel.PersonalNotesViewModel

/**
 * Notas personales: cosas que hacer, listas e ideas, dictadas con el
 * micrófono o escritas a mano. No son notas de voz: no tienen audio ni
 * resumen por IA, solo se clasifican automáticamente en Tarea, Lista o
 * Idea. Sin diarización: son notas de una sola persona.
 */
@Composable
fun PersonalNotesScreen(viewModel: PersonalNotesViewModel) {
    val notes by viewModel.notes.collectAsState()
    val typeFilter by viewModel.typeFilter.collectAsState()
    val typedText by viewModel.typedText.collectAsState()
    val isDictating by viewModel.isDictating.collectAsState()
    val liveText by viewModel.liveText.collectAsState()
    val error by viewModel.error.collectAsState()
    val deleting by viewModel.deleting.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            "Notas personales",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Dicta o escribe algo que hacer, una lista o una idea.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        // Filtro por tipo: Todas / Tarea / Lista / Idea.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val filters = listOf(PersonalNoteTypes.TODAS) + PersonalNoteTypes.ALL
            for (filter in filters) {
                FilterChip(
                    selected = typeFilter == filter,
                    onClick = { viewModel.setTypeFilter(filter) },
                    label = { Text(filter) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        if (notes.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    "Aún no tienes notas personales",
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "Toca el micrófono y dicta una tarea, una lista o una idea.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(notes, key = { it.id }) { note ->
                    PersonalNoteRow(
                        note = note,
                        onToggleHecho = { viewModel.toggleHecho(note) },
                        onDelete = { viewModel.askDelete(note) }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Dictado en vivo: texto parcial mientras se dicta y botón para parar.
        if (isDictating) {
            Card(
                colors = CardDefaults.cardColors(containerColor = GlassFill),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Escuchando…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        liveText.ifBlank { "Di tu nota…" },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { viewModel.stopDictation() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Detener dictado")
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        error?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(8.dp))
        }

        // Captura: escribir a mano con botón guardar, o dictar con el micrófono.
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = typedText,
                onValueChange = { viewModel.setTypedText(it) },
                placeholder = { Text("Escribe una nota…") },
                singleLine = false,
                maxLines = 3,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = GlassBorder
                )
            )
            Spacer(Modifier.width(8.dp))
            IconButton(
                onClick = { viewModel.saveTypedNote() },
                enabled = typedText.isNotBlank(),
                modifier = Modifier
                    .size(48.dp)
            ) {
                Icon(
                    Icons.Default.Send,
                    contentDescription = "Guardar nota",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.width(4.dp))
            Surface(
                onClick = {
                    if (isDictating) viewModel.stopDictation()
                    else if (viewModel.speechAvailable) viewModel.startDictation()
                },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp)
            ) {
                Icon(
                    Icons.Default.Mic,
                    contentDescription = if (isDictating) "Detener dictado" else "Dictar nota",
                    tint = Color.White,
                    modifier = Modifier
                        .size(56.dp)
                        .padding(14.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    // Confirmación antes de borrar una nota personal.
    deleting?.let { note ->
        AlertDialog(
            onDismissRequest = { viewModel.cancelDelete() },
            title = { Text("Borrar nota") },
            text = { Text("¿Borrar esta nota personal? No se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = { viewModel.confirmDelete() }) {
                    Text("Borrar", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.cancelDelete() }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun PersonalNoteRow(
    note: PersonalNote,
    onToggleHecho: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = GlassFill),
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = note.hecho,
                onCheckedChange = { onToggleHecho() }
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    note.texto,
                    style = MaterialTheme.typography.bodyMedium,
                    textDecoration = if (note.hecho) TextDecoration.LineThrough else null,
                    color = if (note.hecho) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                    ) {
                        Text(
                            note.tipo,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        formatDate(note.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Borrar nota",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
