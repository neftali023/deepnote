package com.nefto.notavozia.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.provider.CalendarContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Task
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nefto.notavozia.data.Note
import com.nefto.notavozia.data.NoteCategories
import com.nefto.notavozia.data.NotePdfExporter
import com.nefto.notavozia.receivers.TaskReminderScheduler
import com.nefto.notavozia.ui.theme.GlassBorder
import com.nefto.notavozia.ui.theme.GlassFill
import com.nefto.notavozia.viewmodel.NoteDetailViewModel
import com.nefto.notavozia.viewmodel.RecordUiState
import com.nefto.notavozia.viewmodel.RecordViewModel
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun NoteDetailScreen(
    noteId: Long,
    recordViewModel: RecordViewModel,
    onBack: () -> Unit,
    detailViewModel: NoteDetailViewModel = viewModel()
) {
    // onBack se conserva en la firma (lo usa la barra superior de
    // MainActivity); esta pantalla ya no dibuja su propio botón de volver.
    val context = LocalContext.current
    val note by detailViewModel.note.collectAsState()
    val recordState by recordViewModel.state.collectAsState()

    LaunchedEffect(noteId) { detailViewModel.load(noteId) }
    // Después de reintentar la transcripción, recargar la nota actualizada.
    LaunchedEffect(recordState) {
        if (recordState is RecordUiState.Idle) detailViewModel.refresh(noteId)
    }

    var isPlaying by remember { mutableStateOf(false) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    // Velocidad de reproducción: 1x -> 1.5x -> 2x -> 1x.
    var speed by remember { mutableStateOf(1f) }
    var showCategoryMenu by remember { mutableStateOf(false) }
    var calendarMessage by remember { mutableStateOf<String?>(null) }
    var pdfMessage by remember { mutableStateOf<String?>(null) }
    var showEditTranscript by remember { mutableStateOf(false) }

    // Recordatorio por tarea: la tarea que espera el permiso de
    // notificaciones, la que espera fecha y la que espera hora.
    var reminderMessage by remember { mutableStateOf<String?>(null) }
    var pendingReminderTask by remember { mutableStateOf<String?>(null) }
    var datePickerTask by remember { mutableStateOf<String?>(null) }
    var timePickerTask by remember { mutableStateOf<String?>(null) }
    var pickedDateMillis by remember { mutableStateOf<Long?>(null) }

    // Permiso de notificaciones (Android 13+): solo se pide cuando se
    // programa el primer recordatorio. Si se niega, se avisa y no se
    // programa nada.
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val task = pendingReminderTask
        pendingReminderTask = null
        if (task == null) return@rememberLauncherForActivityResult
        if (granted) {
            datePickerTask = task
        } else {
            reminderMessage = "Sin el permiso de notificaciones no se puede programar el recordatorio."
        }
    }

    // Empieza el flujo de recordatorio de una tarea: pide el permiso si
    // falta y si no, abre el selector de fecha.
    fun startReminderFlow(task: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingReminderTask = task
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            datePickerTask = task
        }
    }

    // Selector del sistema para guardar el PDF exportado.
    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        val noteToExport = note ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        try {
            val tmpDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
            val tmp = File(tmpDir, "nota_${noteToExport.id}.pdf")
            tmp.outputStream().use { out -> NotePdfExporter.exportPdf(noteToExport, out) }
            context.contentResolver.openOutputStream(uri)?.use { out ->
                tmp.inputStream().copyTo(out)
            } ?: throw IllegalStateException("No se pudo escribir el PDF.")
            pdfMessage = "PDF guardado."
        } catch (e: Exception) {
            pdfMessage = "No se pudo crear el PDF: ${e.message}"
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            try { player?.release() } catch (_: Exception) { /* ignorar */ }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState())
    ) {
        val current = note
        if (current == null) {
            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            return@Column
        }

        // Portada: título grande + chips de fecha, duración y estado IA.
        Text(
            current.title,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InfoChip(formatDate(current.createdAt))
            InfoChip(formatDuration(current.durationMs))
            if (current.summary.isNotBlank()) {
                InfoChip("Resumen IA", tinted = true)
            }
        }
        Spacer(Modifier.height(12.dp))

        // Categoría de la nota, con menú para cambiarla.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        categoryIcon(current.category),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        current.category,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Box {
                OutlinedButton(
                    onClick = { showCategoryMenu = true },
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Text("Cambiar categoría")
                    Icon(
                        Icons.Default.ArrowDropDown,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                DropdownMenu(
                    expanded = showCategoryMenu,
                    onDismissRequest = { showCategoryMenu = false }
                ) {
                    NoteCategories.ALL.forEach { category ->
                        DropdownMenuItem(
                            text = { Text(category) },
                            leadingIcon = {
                                Icon(
                                    categoryIcon(category),
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            onClick = {
                                detailViewModel.updateCategory(current.id, category)
                                showCategoryMenu = false
                            }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))

        // Fijar nota y etiquetas.
        var tagsText by remember(current.id) { mutableStateOf(current.tags) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(
                onClick = { detailViewModel.togglePin(current.id) },
                shape = RoundedCornerShape(20.dp)
            ) {
                Icon(
                    Icons.Default.PushPin,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(if (current.pinned) "Quitar fijado" else "Fijar nota")
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = tagsText,
                onValueChange = { tagsText = it },
                modifier = Modifier.weight(1f),
                label = { Text("Etiquetas, separadas por coma") },
                placeholder = { Text("ej. trabajo, personal") },
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = GlassFill,
                    unfocusedContainerColor = GlassFill,
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = GlassBorder
                )
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { detailViewModel.updateTags(current.id, tagsText) },
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Text("Guardar")
            }
        }
        Spacer(Modifier.height(16.dp))

        if (current.audioPath != null) {
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = GlassFill),
                border = BorderStroke(1.dp, GlassBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledIconButton(
                        onClick = {
                            if (isPlaying) {
                                try { player?.stop() } catch (_: Exception) { /* ignorar */ }
                                player?.release()
                                player = null
                                isPlaying = false
                            } else {
                                try {
                                    val mp = MediaPlayer().apply {
                                        setDataSource(current.audioPath)
                                        prepare()
                                        // Velocidad elegida (1x, 1.5x o 2x).
                                        try {
                                            playbackParams = PlaybackParams().setSpeed(speed)
                                        } catch (_: Exception) { /* el dispositivo no lo soporta */ }
                                        setOnCompletionListener {
                                            isPlaying = false
                                            release()
                                            player = null
                                        }
                                        start()
                                    }
                                    player = mp
                                    isPlaying = true
                                } catch (_: Exception) {
                                    isPlaying = false
                                }
                            }
                        },
                        modifier = Modifier.size(56.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            if (isPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Audio original",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            if (isPlaying) "Reproduciendo…" else "Escuchar audio",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            formatDuration(current.durationMs),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // Velocidad de reproducción: 1x -> 1.5x -> 2x -> 1x.
                    OutlinedButton(
                        onClick = {
                            speed = when (speed) {
                                1f -> 1.5f
                                1.5f -> 2f
                                else -> 1f
                            }
                            player?.let {
                                try {
                                    it.playbackParams = PlaybackParams().setSpeed(speed)
                                } catch (_: Exception) { /* no soportado */ }
                            }
                        },
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Text(
                            if (speed == 1f) "1x" else "${speed}x",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        if (current.summary.isBlank() && current.transcript.isBlank()) {
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = GlassFill),
                border = BorderStroke(1.dp, GlassBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        "Esta nota aún no tiene transcripción.",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Se guardó el audio, pero la IA no pudo procesarla todavía.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { recordViewModel.retryProcess(current) { detailViewModel.refresh(noteId) } },
                        enabled = recordState !is RecordUiState.Working,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        )
                    ) { Text("Transcribir con IA") }
                    Spacer(Modifier.height(12.dp))
                    TranscriptionEstimateText(
                        durationMs = current.durationMs,
                        category = current.category,
                        provider = recordViewModel.provider
                    )
                    if (recordState is RecordUiState.Working) {
                        Spacer(Modifier.height(12.dp))
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Text((recordState as RecordUiState.Working).message)
                    }
                    if (recordState is RecordUiState.Error) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            (recordState as RecordUiState.Error).message,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        } else {
            SectionCard("Resumen", current.summary, Icons.Default.Summarize, listStyle = ListStyle.Paragraph)
            ReadAloudButton(summary = current.summary, transcript = current.transcript)
            SectionCard("Puntos clave", current.keyPoints, Icons.Default.List, listStyle = ListStyle.Bullets)
            SectionCard("Decisiones", current.decisions, Icons.Default.CheckCircle, listStyle = ListStyle.Checks)
            TasksSection(
                body = current.actionItems,
                completedTasks = current.completedTasks,
                onCalendarClick = { task ->
                    openCalendarEvent(
                        context = context,
                        taskLine = task,
                        noteTitle = current.title,
                        onNoCalendar = { calendarMessage = "No se encontró una app de calendario" }
                    )
                },
                onToggleTaskDone = { task ->
                    detailViewModel.toggleTaskDone(current.id, task)
                },
                onReminderClick = { task -> startReminderFlow(task) }
            )
            calendarMessage?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                )
            }
            reminderMessage?.let { message ->
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                )
            }
            // Selector de fecha y hora del recordatorio: primero la fecha,
            // luego la hora; al confirmar se programa la alarma.
            datePickerTask?.let { task ->
                ReminderDatePickerDialog(
                    onDatePicked = { millis ->
                        pickedDateMillis = millis
                        datePickerTask = null
                        timePickerTask = task
                    },
                    onDismiss = { datePickerTask = null }
                )
            }
            timePickerTask?.let { task ->
                ReminderTimePickerDialog(
                    onTimePicked = { hour, minute ->
                        timePickerTask = null
                        val dateMillis = pickedDateMillis
                        pickedDateMillis = null
                        if (dateMillis != null) {
                            val date = Instant.ofEpochMilli(dateMillis)
                                .atZone(ZoneId.systemDefault()).toLocalDate()
                            val dateTime = date.atTime(hour, minute)
                            val trigger = dateTime.atZone(ZoneId.systemDefault())
                                .toInstant().toEpochMilli()
                            if (trigger <= System.currentTimeMillis()) {
                                reminderMessage = "Elige una fecha y hora futuras."
                            } else {
                                // El recordatorio usa el texto limpio de la
                                // tarea, sin la fecha entre corchetes.
                                val (clean, _) = parseTaskDate(task)
                                val text = clean.ifBlank { task.trim() }
                                TaskReminderScheduler.schedule(
                                    context, current.id, text, current.title, trigger
                                )
                                reminderMessage = "Recordatorio programado para " +
                                    dateTime.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm"))
                            }
                        }
                    },
                    onDismiss = { timePickerTask = null }
                )
            }
            SectionCard("Pendientes", current.pendingItems, Icons.Default.HourglassEmpty, listStyle = ListStyle.Bullets)
            SectionCard("Organización", current.organization, Icons.Default.Sort, listStyle = ListStyle.Bullets)
            SectionCard("Transcripción", current.transcript, Icons.Default.Description, listStyle = ListStyle.Paragraph)
            EditTranscriptButton(onClick = { showEditTranscript = true })
            if (showEditTranscript) {
                EditTranscriptDialog(
                    note = current,
                    viewModel = detailViewModel,
                    onDismiss = { showEditTranscript = false }
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        // Compartir la nota como texto (título, fecha, transcripción y resumen).
        Button(
            onClick = {
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, current.title)
                    putExtra(Intent.EXTRA_TEXT, buildExportText(current))
                }
                context.startActivity(Intent.createChooser(intent, "Compartir nota"))
            },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Icon(Icons.Default.Share, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Compartir")
        }
        Spacer(Modifier.height(8.dp))
        WhatsAppButton(note = current)
        Spacer(Modifier.height(8.dp))
        // Exportar la nota como PDF (título, resumen, tareas y transcripción).
        OutlinedButton(
            onClick = { pdfLauncher.launch("nota_${current.id}.pdf") },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp)
        ) {
            Icon(Icons.Default.PictureAsPdf, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Exportar PDF")
        }
        pdfMessage?.let { message ->
            Spacer(Modifier.height(8.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth()
            )
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = {
                val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
                val file = File(exportDir, "nota_${current.id}.txt")
                file.writeText(buildExportText(current))
                val uri = FileProvider.getUriForFile(
                    context, "com.nefto.notavozia.fileprovider", file
                )
                val intent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, current.title)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(intent, "Exportar nota"))
            },
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Icon(Icons.Default.Share, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Exportar como TXT")
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Comparte la nota como archivo de texto con resumen y transcripción.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun InfoChip(text: String, tinted: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (tinted) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.primaryContainer
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = if (tinted) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        )
    }
}

private enum class ListStyle { Paragraph, Bullets, Checks }

/** Limpia una línea de viñeta/numeración que venga del texto de la IA. */
private fun cleanLine(line: String): String {
    var text = line.trim()
    text = text.removePrefix("- ").removePrefix("• ").removePrefix("* ")
    // Quita numeración tipo "1. " o "1) " al inicio.
    val dot = text.indexOf(". ")
    if (dot in 1..3 && text.substring(0, dot).all { it.isDigit() }) {
        text = text.substring(dot + 2).trim()
    }
    return text
}

private fun splitLines(body: String): List<String> =
    body.lines().map { cleanLine(it) }.filter { it.isNotBlank() }

/**
 * Separa el texto de una tarea de su fecha entre corchetes, si la tiene.
 * Devuelve el texto limpio y la fecha/hora, o null si no hay fecha
 * ([sin fecha] o sin corchetes). Una fecha sin hora se programa a las 9:00.
 */
private fun parseTaskDate(line: String): Pair<String, LocalDateTime?> {
    val trimmed = line.trim()
    val match = Regex("""\[(.*?)\]\s*$""").find(trimmed) ?: return trimmed to null
    val inside = match.groupValues[1].trim()
    val clean = trimmed.removeSuffix(match.value).trim()
    if (inside.equals("sin fecha", ignoreCase = true)) return clean to null
    val dateTime = try {
        LocalDateTime.parse(inside, DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
    } catch (_: Exception) {
        try {
            LocalDate.parse(inside, DateTimeFormatter.ofPattern("yyyy-MM-dd")).atTime(9, 0)
        } catch (_: Exception) {
            null
        }
    }
    return clean to dateTime
}

/**
 * Abre la app de Calendario del teléfono con un evento nuevo ya rellenado
 * con la tarea. Usa Intent.ACTION_INSERT: no necesita permisos ni cuentas
 * de Google, es el calendario del propio teléfono. Si no hay app de
 * calendario, llama a onNoCalendar para mostrar el aviso en pantalla.
 */
private fun openCalendarEvent(
    context: android.content.Context,
    taskLine: String,
    noteTitle: String,
    onNoCalendar: () -> Unit
) {
    val (title, dateTime) = parseTaskDate(taskLine)
    val intent = Intent(Intent.ACTION_INSERT).apply {
        data = CalendarContract.Events.CONTENT_URI
        putExtra(CalendarContract.Events.TITLE, title.ifBlank { taskLine.trim() })
        putExtra(CalendarContract.Events.DESCRIPTION, "Nota: $noteTitle")
        dateTime?.let {
            val begin = it.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, begin + 60 * 60 * 1000)
        }
    }
    if (intent.resolveActivity(context.packageManager) != null) {
        context.startActivity(intent)
    } else {
        onNoCalendar()
    }
}

/**
 * Tarjeta de tareas: cada tarea con su check para marcarla como hecha,
 * su botón de calendario y su campana para programar un recordatorio.
 * Las tareas hechas se muestran tachadas y atenuadas.
 */
@Composable
private fun TasksSection(
    body: String,
    completedTasks: String,
    onCalendarClick: (String) -> Unit,
    onToggleTaskDone: (String) -> Unit,
    onReminderClick: (String) -> Unit
) {
    if (body.isBlank()) return
    val doneSet = completedTasks.lines()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .toSet()
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = GlassFill),
        border = BorderStroke(1.dp, GlassBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        Icons.Default.Task,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(8.dp).size(20.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "Tareas",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(12.dp))
            val lines = splitLines(body)
            if (lines.size <= 1) {
                val singleLine = lines.firstOrNull() ?: body.trim()
                TaskRow(
                    line = singleLine,
                    done = doneSet.contains(singleLine),
                    onToggleTaskDone = onToggleTaskDone,
                    onCalendarClick = { onCalendarClick(body.trim()) },
                    onReminderClick = onReminderClick
                )
            } else {
                lines.forEach { line ->
                    val (clean, dateTime) = parseTaskDate(line)
                    TaskRow(
                        line = line,
                        cleanText = clean,
                        dateTime = dateTime,
                        done = doneSet.contains(line),
                        onToggleTaskDone = onToggleTaskDone,
                        onCalendarClick = onCalendarClick,
                        onReminderClick = onReminderClick
                    )
                }
            }
        }
    }
}

/** Una fila de tarea: check, texto (tachado si está hecha), fecha, campana y calendario. */
@Composable
private fun TaskRow(
    line: String,
    cleanText: String = line,
    dateTime: LocalDateTime? = null,
    done: Boolean,
    onToggleTaskDone: (String) -> Unit,
    onCalendarClick: (String) -> Unit,
    onReminderClick: (String) -> Unit
) {
    Row(
        modifier = Modifier.padding(bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = { onToggleTaskDone(line) }) {
            Icon(
                if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (done) "Marcar como pendiente" else "Marcar como hecha",
                tint = if (done) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                cleanText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    textDecoration = if (done) TextDecoration.LineThrough
                    else TextDecoration.None
                ),
                color = if (done) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface
            )
            dateTime?.let {
                Text(
                    "Fecha: " + it.format(DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        IconButton(onClick = { onReminderClick(line) }) {
            Icon(
                Icons.Default.NotificationsNone,
                contentDescription = "Programar recordatorio",
                tint = MaterialTheme.colorScheme.primary
            )
        }
        IconButton(onClick = { onCalendarClick(line) }) {
            Icon(
                Icons.Default.Event,
                contentDescription = "Agregar al calendario",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}

/** Diálogo de Material 3 para elegir la fecha del recordatorio. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderDatePickerDialog(
    onDatePicked: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberDatePickerState()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { state.selectedDateMillis?.let { onDatePicked(it) } },
                enabled = state.selectedDateMillis != null
            ) { Text("Siguiente") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    ) {
        DatePicker(state = state)
    }
}

/** Diálogo de Material 3 para elegir la hora del recordatorio (24 h). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReminderTimePickerDialog(
    onTimePicked: (hour: Int, minute: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val state = rememberTimePickerState(is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = { onTimePicked(state.hour, state.minute) }) {
                Text("Programar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
        text = { TimePicker(state = state) }
    )
}

/**
 * Resalta en negrita las etiquetas "[Persona N]:" de una transcripción
 * con diarización; el resto del texto queda normal. Sin etiquetas,
 * devuelve el texto tal cual.
 */
private fun annotatedWithSpeakers(body: String): AnnotatedString {
    val pattern = Regex("\\[Persona \\d+\\]:")
    return buildAnnotatedString {
        var lastIndex = 0
        for (match in pattern.findAll(body)) {
            if (match.range.first > lastIndex) {
                append(body.substring(lastIndex, match.range.first))
            }
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                append(match.value)
            }
            lastIndex = match.range.last + 1
        }
        if (lastIndex < body.length) {
            append(body.substring(lastIndex))
        }
    }
}

@Composable
private fun SectionCard(title: String, body: String, icon: ImageVector, listStyle: ListStyle) {
    if (body.isBlank()) return
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = GlassFill),
        border = BorderStroke(1.dp, GlassBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(8.dp).size(20.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(12.dp))
            when (listStyle) {
                ListStyle.Paragraph -> Text(
                    annotatedWithSpeakers(body),
                    style = MaterialTheme.typography.bodyMedium
                )
                ListStyle.Bullets -> {
                    val lines = splitLines(body)
                    if (lines.size <= 1) {
                        Text(body, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        lines.forEach { line ->
                            Row(modifier = Modifier.padding(bottom = 8.dp)) {
                                Text(
                                    "•",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(line, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                ListStyle.Checks -> {
                    val lines = splitLines(body)
                    if (lines.size <= 1) {
                        Text(body, style = MaterialTheme.typography.bodyMedium)
                    } else {
                        lines.forEach { line ->
                            Row(
                                modifier = Modifier.padding(bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(line, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

fun buildExportText(note: Note): String = buildString {
    appendLine(note.title)
    appendLine(formatDate(note.createdAt))
    appendLine("Categoría: ${note.category}")
    if (note.tags.isNotBlank()) {
        appendLine("Etiquetas: ${note.tags}")
    }
    appendLine()
    appendLine("RESUMEN")
    appendLine(note.summary)
    appendLine()
    appendLine("PUNTOS CLAVE")
    appendLine(note.keyPoints)
    appendLine()
    appendLine("DECISIONES")
    appendLine(note.decisions)
    appendLine()
    appendLine("TAREAS")
    appendLine(note.actionItems)
    appendLine()
    if (note.pendingItems.isNotBlank()) {
        appendLine("PENDIENTES")
        appendLine(note.pendingItems)
        appendLine()
    }
    if (note.organization.isNotBlank()) {
        appendLine("ORGANIZACIÓN")
        appendLine(note.organization)
        appendLine()
    }
    appendLine("TRANSCRIPCIÓN")
    appendLine(note.transcript)
}
