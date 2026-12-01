package com.nefto.notavozia

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.core.view.WindowCompat
import com.nefto.notavozia.data.ApiKeyStore
import com.nefto.notavozia.receivers.TaskReminderScheduler
import com.nefto.notavozia.security.isBiometricAvailable
import com.nefto.notavozia.security.showBiometricPrompt
import com.nefto.notavozia.ui.screens.NoteDetailScreen
import com.nefto.notavozia.ui.screens.NotesListScreen
import com.nefto.notavozia.ui.screens.PersonalNotesScreen
import com.nefto.notavozia.ui.screens.RecordScreen
import com.nefto.notavozia.ui.screens.SettingsScreen
import com.nefto.notavozia.ui.theme.GlassBorder
import com.nefto.notavozia.ui.theme.GlassFillStrong
import com.nefto.notavozia.ui.theme.NotaVozTheme
import com.nefto.notavozia.viewmodel.NotesViewModel
import com.nefto.notavozia.viewmodel.PersonalNotesViewModel
import com.nefto.notavozia.viewmodel.RecordViewModel
import com.nefto.notavozia.viewmodel.SettingsViewModel

object Routes {
    const val LIST = "list"
    const val RECORD = "record"
    const val PERSONAL = "personal"
    const val DETAIL = "detail/{noteId}"
    const val SETTINGS = "settings"
    fun detail(noteId: Long) = "detail/$noteId"
}

// FragmentActivity (y no ComponentActivity): BiometricPrompt usa fragments
// por dentro y exige una FragmentActivity. Todo lo demás sigue igual:
// setContent, by viewModels() y singleTop funcionan igual.
class MainActivity : FragmentActivity() {

    private val notesViewModel: NotesViewModel by viewModels()
    private val recordViewModel: RecordViewModel by viewModels()
    private val personalNotesViewModel: PersonalNotesViewModel by viewModels()
    private val settingsViewModel: SettingsViewModel by viewModels()

    private val apiKeyStore by lazy { ApiKeyStore(this) }

    /**
     * Contador de peticiones de grabar desde el widget: cada toque del
     * micrófono del widget suma 1. Es un contador (y no un boolean) para
     * que cada toque dispare el efecto aunque la app ya esté abierta.
     */
    private var widgetStartRequest by mutableStateOf(0)

    /** Id de la nota a abrir al tocar una notificación de recordatorio (0 = ninguna). */
    private var openNoteRequest by mutableStateOf(0L)

    /** True cuando la app ya pasó el bloqueo con huella (o no está activado). */
    private var unlocked by mutableStateOf(false)

    companion object {
        /** Extra del widget: al abrir la app, arrancar la grabación. */
        const val EXTRA_START_RECORDING = "start_recording"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Barras del sistema en negro OLED con iconos claros, siempre:
        // la app es oscura aunque el teléfono esté en modo claro.
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        window.statusBarColor = android.graphics.Color.BLACK
        window.navigationBarColor = android.graphics.Color.BLACK
        // Bloqueo con huella: si está activado, el contenido no se muestra
        // hasta pasar la huella; si no, la app abre normal.
        unlocked = !isLockEnabled()
        handleWidgetIntent(intent)
        handleNotificationIntent(intent)
        setContent {
            NotaVozTheme {
                if (unlocked) {
                    AppNav(
                        notesViewModel = notesViewModel,
                        recordViewModel = recordViewModel,
                        personalNotesViewModel = personalNotesViewModel,
                        settingsViewModel = settingsViewModel,
                        widgetStartRequest = widgetStartRequest,
                        hasMicPermission = hasMicPermission(),
                        openNoteRequest = openNoteRequest
                    )
                } else {
                    LockedScreen(onUnlock = { requestUnlock() })
                }
            }
        }
        handleServiceIntent(intent)
        if (!unlocked) requestUnlock()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleServiceIntent(intent)
        // singleTop: el extra del widget llega aquí si la app ya estaba abierta.
        handleWidgetIntent(intent)
        handleNotificationIntent(intent)
    }

    /**
     * La notificación de "Grabando…" trae la acción Detener: si hay una
     * grabación en curso, se detiene y se procesa como si se pulsara el
     * botón rojo. Sin grabación en curso, el intent se ignora.
     */
    private fun handleServiceIntent(intent: Intent?) {
        if (intent?.action == com.nefto.notavozia.data.RecordingService.ACTION_STOP_RECORDING &&
            recordViewModel.isRecording
        ) {
            recordViewModel.stopRecordingAndProcess()
        }
    }

    /** El widget trae "start_recording" = true: se cuenta la petición para arrancarla. */
    private fun handleWidgetIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_START_RECORDING, false) == true) {
            widgetStartRequest++
        }
    }

    /** La notificación de un recordatorio trae el id de la nota para abrir su detalle. */
    private fun handleNotificationIntent(intent: Intent?) {
        val noteId = intent?.getLongExtra(TaskReminderScheduler.EXTRA_NOTE_ID, 0L) ?: 0L
        if (noteId > 0L) openNoteRequest = noteId
    }

    /** True si el bloqueo con huella está activado y el teléfono tiene huella. */
    private fun isLockEnabled(): Boolean =
        apiKeyStore.isFingerprintLockEnabled() && isBiometricAvailable(this)

    /**
     * Pide la huella para desbloquear. Si la huella es correcta, se muestra
     * el contenido; si se cancela, queda la pantalla bloqueada con el botón
     * "Desbloquear" para volver a intentarlo.
     */
    private fun requestUnlock() {
        showBiometricPrompt(
            activity = this,
            onSuccess = { unlocked = true },
            onDismissed = { /* sigue bloqueada */ }
        )
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNav(
    notesViewModel: NotesViewModel,
    recordViewModel: RecordViewModel,
    personalNotesViewModel: PersonalNotesViewModel,
    settingsViewModel: SettingsViewModel,
    // Widget: cuántas veces se pidió grabar desde el widget (cada toque suma 1).
    widgetStartRequest: Int = 0,
    // Widget: true si ya hay permiso de micrófono (sin él, no se arranca).
    hasMicPermission: Boolean = false,
    // Recordatorio: id de la nota a abrir al tocar su notificación (0 = ninguna).
    openNoteRequest: Long = 0
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    // Pestañas principales estilo VoiceTap: Grabar, Mi audio y Personal.
    // La app arranca en Grabar; Mi audio es la lista de notas y Personal
    // son las notas personales (tareas, listas e ideas).
    val isMainTab = route == Routes.LIST || route == Routes.RECORD || route == Routes.PERSONAL

    // Widget: al tocar el micrófono del widget se navega a Grabar y se
    // arranca la grabación directamente, solo con permiso de micrófono
    // concedido y si no hay ya una grabación en curso. Sin permiso, solo
    // se abre la app en Grabar (la pantalla pide el permiso como siempre).
    // El efecto vive dentro de AppNav, así que si la app estaba bloqueada
    // con huella, no se dispara hasta desbloquear.
    LaunchedEffect(widgetStartRequest) {
        if (widgetStartRequest > 0) {
            navController.navigate(Routes.RECORD) {
                popUpTo(Routes.RECORD) { inclusive = true }
                launchSingleTop = true
            }
            if (hasMicPermission && !recordViewModel.isRecording) {
                recordViewModel.startRecording()
            }
        }
    }

    // Recordatorio: al tocar su notificación se abre el detalle de la nota.
    // Vive dentro de AppNav, así que si la app estaba bloqueada con huella,
    // no se dispara hasta desbloquear.
    LaunchedEffect(openNoteRequest) {
        if (openNoteRequest > 0) {
            navController.navigate(Routes.detail(openNoteRequest)) {
                launchSingleTop = true
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground
                ),
                navigationIcon = {
                    // Un solo botón de volver, aquí en la barra superior.
                    if (!isMainTab) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Volver"
                            )
                        }
                    }
                },
                title = {
                    if (isMainTab) {
                        // Marca: nombre y subtítulo, sin el icono DN.
                        androidx.compose.foundation.layout.Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    "DeepNote",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    when (route) {
                                        Routes.LIST -> "Mis audios"
                                        Routes.PERSONAL -> "Tus notas personales"
                                        else -> "Tus notas de voz con IA"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        Text(
                            when (route) {
                                Routes.SETTINGS -> "Ajustes"
                                else -> "Nota"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                },
                actions = {
                    // Papelera: icono pequeño junto al engrane, solo en
                    // Mi audio (en Grabar no se ve).
                    if (route == Routes.LIST) {
                        IconButton(onClick = { notesViewModel.openTrash() }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = "Papelera",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                    if (route != Routes.SETTINGS) {
                        IconButton(onClick = { navController.navigate(Routes.SETTINGS) }) {
                            Icon(
                                Icons.Default.Settings,
                                contentDescription = "Ajustes",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (isMainTab) {
                // Barra inferior flotante estilo iOS: píldora grande de
                // cristal esmerilado con márgenes laterales e inferior, no
                // una barra rectangular pegada. El Scaffold reserva el
                // espacio de esta barra, así que el contenido no queda
                // tapado por ella.
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 16.dp)
                ) {
                    NavigationBar(
                        containerColor = GlassFillStrong,
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(32.dp))
                            .border(BorderStroke(1.dp, GlassBorder), RoundedCornerShape(32.dp))
                    ) {
                    NavigationBarItem(
                        selected = route == Routes.RECORD,
                        onClick = {
                            if (route != Routes.RECORD) {
                                navController.navigate(Routes.RECORD) {
                                    popUpTo(Routes.RECORD) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        },
                        icon = {
                            Icon(
                                Icons.Default.FiberManualRecord,
                                contentDescription = null,
                                tint = if (route == Routes.RECORD) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        label = {
                            Text(
                                "Grabar",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (route == Routes.RECORD) FontWeight.Bold
                                else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            indicatorColor = Color.Transparent
                        )
                    )
                    NavigationBarItem(
                        selected = route == Routes.LIST,
                        onClick = {
                            if (route != Routes.LIST) {
                                navController.navigate(Routes.LIST) {
                                    popUpTo(Routes.RECORD) { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        },
                        icon = {
                            Icon(
                                Icons.Default.Folder,
                                contentDescription = null,
                                tint = if (route == Routes.LIST) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        label = {
                            Text(
                                "Mi audio",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (route == Routes.LIST) FontWeight.Bold
                                else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            indicatorColor = Color.Transparent
                        )
                    )
                    NavigationBarItem(
                        selected = route == Routes.PERSONAL,
                        onClick = {
                            if (route != Routes.PERSONAL) {
                                navController.navigate(Routes.PERSONAL) {
                                    popUpTo(Routes.RECORD) { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        },
                        icon = {
                            Icon(
                                Icons.Default.Person,
                                contentDescription = null,
                                tint = if (route == Routes.PERSONAL) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        label = {
                            Text(
                                "Personal",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (route == Routes.PERSONAL) FontWeight.Bold
                                else FontWeight.Normal
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            indicatorColor = Color.Transparent
                        )
                    )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = navController,
            // La app arranca en Grabar, como en el diseño de referencia.
            startDestination = Routes.RECORD,
            modifier = Modifier.padding(padding)
        ) {
            composable(Routes.LIST) {
                NotesListScreen(
                    viewModel = notesViewModel,
                    recordViewModel = recordViewModel,
                    onOpenNote = { id -> navController.navigate(Routes.detail(id)) }
                )
            }
            composable(Routes.PERSONAL) {
                PersonalNotesScreen(viewModel = personalNotesViewModel)
            }
            composable(Routes.RECORD) {
                RecordScreen(
                    viewModel = recordViewModel,
                    onDone = { id ->
                        recordViewModel.reset()
                        navController.navigate(Routes.detail(id)) {
                            popUpTo(Routes.RECORD)
                        }
                    },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                )
            }
            composable(
                route = Routes.DETAIL,
                arguments = listOf(navArgument("noteId") { type = NavType.LongType })
            ) { entry ->
                val noteId = entry.arguments?.getLong("noteId") ?: 0L
                NoteDetailScreen(
                    noteId = noteId,
                    recordViewModel = recordViewModel,
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(viewModel = settingsViewModel)
            }
        }
    }
}

/**
 * Pantalla bloqueada (bloqueo con huella activado): no muestra ninguna nota
 * ni la navegación, solo el candado y el botón para volver a pedir la huella.
 */
@Composable
private fun LockedScreen(onUnlock: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Default.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(24.dp))
        Text(
            "DeepNote está bloqueada",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "Confirma tu huella para ver tus notas.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onUnlock,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text("Desbloquear")
        }
    }
}
