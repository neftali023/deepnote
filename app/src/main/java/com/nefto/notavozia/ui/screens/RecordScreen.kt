package com.nefto.notavozia.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.KeyboardVoice
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.nefto.notavozia.data.NoteCategories
import com.nefto.notavozia.ui.theme.GlassBorder
import com.nefto.notavozia.ui.theme.GlassFill
import com.nefto.notavozia.ui.theme.GlassFillStrong
import com.nefto.notavozia.ui.theme.IosTrackGray
import com.nefto.notavozia.viewmodel.RecordUiState
import com.nefto.notavozia.viewmodel.RecordViewModel
import kotlinx.coroutines.delay

// Rojo del botón de grabar (estilo VoiceTap, solo para grabar; el resto
// de la app sigue en violeta #5B2EE5 de NotaVoz).
private val RecordRed = Color(0xFFE53935)
private val RecordRedLight = Color(0xFFFF6B4A)
// Violeta de la app, para el segmento seleccionado del control segmentado.
private val SegmentViolet = Color(0xFF5B2EE5)

private fun modeDescription(mode: String): String = when (mode) {
    NoteCategories.REUNION -> "Ideal para reuniones con varias voces"
    NoteCategories.LLAMADA -> "Graba con el micrófono y la llamada en altavoz"
    else -> "Notas personales, dictado y recordatorios"
}

@Composable
fun RecordScreen(
    viewModel: RecordViewModel,
    onDone: (Long) -> Unit,
    onOpenSettings: () -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val liveText by viewModel.liveText.collectAsState()
    val mode by viewModel.mode.collectAsState()
    val autoTranscribe by viewModel.autoTranscribe.collectAsState()
    var permissionDenied by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startRecording() else permissionDenied = true
    }

    LaunchedEffect(state) {
        if (state is RecordUiState.Done) onDone((state as RecordUiState.Done).noteId)
    }

    val isRecording = state is RecordUiState.Recording
    val isPaused = state is RecordUiState.Paused
    val isDictating = state is RecordUiState.Dictating
    val isWorking = state is RecordUiState.Working
    val isActive = isRecording || isDictating || isPaused

    // Temporizador local de la pantalla (solo UI): cuenta mientras graba o
    // dicta; se congela en pausa (sin reiniciarse) y se reinicia al terminar.
    var elapsedSeconds by remember { mutableStateOf(0L) }
    LaunchedEffect(state) {
        if (state is RecordUiState.Idle) {
            elapsedSeconds = 0L
            return@LaunchedEffect
        }
        if (state is RecordUiState.Recording || state is RecordUiState.Dictating) {
            while (true) {
                delay(1000L)
                elapsedSeconds++
            }
        }
        // En pausa, trabajando o error: el valor se conserva tal cual.
    }
    val timerText = "%02d:%02d".format(elapsedSeconds / 60, elapsedSeconds % 60)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Interruptor "Transcripción automática" en tarjeta de cristal.
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = GlassFill,
            border = BorderStroke(1.dp, GlassBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "T",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Transcripción automática",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Transcribir grabaciones después de grabar",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = autoTranscribe,
                    onCheckedChange = viewModel::setAutoTranscribe,
                    enabled = !isActive && !isWorking,
                    // Interruptor estilo iOS: píldora alargada, pulgar
                    // blanco, violeta cuando está activo y gris oscuro si no.
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        uncheckedThumbColor = Color.White,
                        checkedTrackColor = SegmentViolet,
                        uncheckedTrackColor = IosTrackGray,
                        checkedBorderColor = Color.Transparent,
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        // La identificación de personas siempre está activada: la
        // transcripción separa quién habla (Persona 1, Persona 2…), sin
        // nombres, solo por la voz.
        Spacer(Modifier.height(20.dp))

        // Temporizador en píldora de cristal con pausa y parar, solo al grabar.
        if (isRecording || isPaused) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = GlassFillStrong,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier.padding(bottom = 20.dp)
            ) {
                Row(
                    modifier = Modifier.padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        timerText,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Spacer(Modifier.width(12.dp))
                    IconButton(
                        onClick = {
                            if (isRecording) viewModel.pauseRecording()
                            else viewModel.resumeRecording()
                        }
                    ) {
                        Icon(
                            if (isRecording) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isRecording) "Pausar" else "Reanudar",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    IconButton(onClick = viewModel::stopRecordingAndProcess) {
                        Icon(
                            Icons.Default.Stop,
                            contentDescription = "Parar y guardar",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        } else {
            Text(
                if (isDictating) timerText else "00:00",
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = if (isDictating) RecordRed else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
        }

        if (isDictating && liveText.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = GlassFill,
                border = BorderStroke(1.dp, GlassBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    liveText,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(16.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
        }

        // Círculo grande con degradado rojo y micrófono blanco.
        Box(
            modifier = Modifier.size(225.dp),
            contentAlignment = Alignment.Center
        ) {
            // Anillos exteriores suaves, como en el diseño de referencia.
            Box(
                modifier = Modifier
                    .size(225.dp)
                    .clip(CircleShape)
                    .background(RecordRed.copy(alpha = 0.08f))
            )
            Box(
                modifier = Modifier
                    .size(195.dp)
                    .clip(CircleShape)
                    .background(RecordRed.copy(alpha = 0.10f))
            )
            Box(
                modifier = Modifier
                    .size(168.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(RecordRedLight, RecordRed, Color(0xFFC62828))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                FilledIconButton(
                    onClick = {
                        when {
                            isRecording -> viewModel.stopRecordingAndProcess()
                            isPaused -> viewModel.resumeRecording()
                            isDictating -> viewModel.stopDictation()
                            else -> {
                                if (ContextCompat.checkSelfPermission(
                                        context, Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                ) {
                                    viewModel.startRecording()
                                } else {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        }
                    },
                    enabled = !isWorking,
                    modifier = Modifier.size(168.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = Color.Transparent,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = when {
                            isRecording -> Icons.Default.Stop
                            isPaused -> Icons.Default.PlayArrow
                            isDictating -> Icons.Default.Stop
                            else -> Icons.Default.Mic
                        },
                        contentDescription = if (isRecording) "Detener grabación" else "Grabar",
                        modifier = Modifier.size(72.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        // Ondas de audio: animadas mientras graba, estáticas si no.
        AnimatedWaveform(active = isRecording)
        Spacer(Modifier.height(12.dp))

        Text(
            when {
                isRecording -> "Grabando… pulsa parar cuando termines"
                isPaused -> "Grabación en pausa"
                isDictating -> "Dictando… habla ahora"
                else -> "Pulsa el micrófono para grabar"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))

        // Selector de categoría en píldora: Reunión / Personal / Llamada.
        // Se puede cambiar incluso mientras se graba: solo cambia _mode y
        // no afecta a la grabación en curso; la categoría que esté elegida
        // al detener la grabación es la que se guarda en la nota y la que
        // decide si la transcripción divide a las personas.
        ModeSelector(
            mode = mode,
            enabled = !isWorking,
            onSelect = viewModel::setMode
        )
        Spacer(Modifier.height(8.dp))
        Text(
            modeDescription(mode),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (mode == NoteCategories.LLAMADA) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Android no permite capturar el audio de la llamada directamente; " +
                    "este modo graba con el micrófono con la llamada en altavoz.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(16.dp))

        if (isWorking) {
            // Estimación de la transcripción que está en curso (solo si
            // hay duración grabada; al importar un audio es 0).
            if (elapsedSeconds > 0L) {
                TranscriptionEstimateText(
                    durationMs = elapsedSeconds * 1000L,
                    category = mode,
                    provider = viewModel.provider
                )
                Spacer(Modifier.height(16.dp))
            }
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = GlassFill),
                border = BorderStroke(1.dp, GlassBorder),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        (state as RecordUiState.Working).message,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        when (val s = state) {
            is RecordUiState.Error -> {
                Card(
                    shape = RoundedCornerShape(28.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer
                    ),
                    border = BorderStroke(1.dp, GlassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            s.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.height(12.dp))
                        if (s.message.contains("clave", ignoreCase = true)) {
                            Button(
                                onClick = onOpenSettings,
                                shape = RoundedCornerShape(20.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary
                                )
                            ) { Text("Ir a Ajustes y agregar clave") }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = viewModel::reset) { Text("Entendido") }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
            else -> Unit
        }

        if (permissionDenied) {
            Text(
                "Sin permiso de micrófono no se puede grabar. Actívalo en Ajustes del sistema.",
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(16.dp))
        }

        // Acciones secundarias como tarjetas con icono y descripción.
        if (!viewModel.hasApiKey && viewModel.speechAvailable && !isRecording) {
            ActionCard(
                icon = Icons.Default.KeyboardVoice,
                title = "Dictado rápido sin clave",
                subtitle = "Transcribe en vivo, sin resumen por IA",
                enabled = !isWorking,
                onClick = viewModel::startDictation
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Sin clave de IA puedes dictar en vivo, pero no hay resumen por IA.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ModeSelector(
    mode: String,
    enabled: Boolean,
    onSelect: (String) -> Unit
) {
    val options = listOf(
        Triple(NoteCategories.REUNION, "Reunión", Icons.Default.Group),
        Triple(NoteCategories.PERSONAL, "Personal", Icons.Default.Person),
        Triple(NoteCategories.LLAMADA, "Llamada", Icons.Default.Phone)
    )
    // Control segmentado estilo iOS (UISegmentedControl): fondo gris
    // oscuro translúcido y segmento seleccionado en violeta #5B2EE5 con
    // texto blanco en negrita, en vez de chips de Material.
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = GlassFill,
        border = BorderStroke(1.dp, GlassBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (value, label, icon) ->
                val selected = mode == value
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = if (selected) SegmentViolet else Color.Transparent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(24.dp))
                        .clickable(enabled = enabled) { onSelect(value) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = if (selected) Color.White
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = if (selected) Color.White
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimatedWaveform(active: Boolean) {
    // Barras que se animan con una animación infinita mientras se graba
    // y quedan estáticas (bajas) cuando no se está grabando. Solo UI.
    val baseHeights = listOf(14, 26, 40, 22, 48, 30, 18, 44, 26, 14, 36, 20, 46, 28, 16)
    val transition = rememberInfiniteTransition(label = "waveform")
    val scales = baseHeights.indices.map { index ->
        transition.animateFloat(
            initialValue = 0.35f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 500 + index * 45,
                    easing = FastOutSlowInEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "waveBar$index"
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        baseHeights.forEachIndexed { index, h ->
            val scale = if (active) scales[index].value else 0.45f
            Box(
                modifier = Modifier
                    .size(width = 4.dp, height = (h * scale).dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (active) RecordRed.copy(alpha = 0.55f + 0.45f * scale)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
                    )
            )
        }
    }
}

@Composable
private fun ActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = GlassFill),
        border = BorderStroke(1.dp, GlassBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
