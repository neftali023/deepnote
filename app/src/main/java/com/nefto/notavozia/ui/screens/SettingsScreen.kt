package com.nefto.notavozia.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Paid
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nefto.notavozia.BuildConfig
import com.nefto.notavozia.data.AiProviders
import com.nefto.notavozia.data.ApiKeyStore
import com.nefto.notavozia.data.AppDatabase
import com.nefto.notavozia.data.DriveSyncManager
import com.nefto.notavozia.data.NotePdfExporter
import com.nefto.notavozia.data.VersionHistory
import kotlinx.coroutines.launch
import com.nefto.notavozia.ui.theme.GlassBorder
import com.nefto.notavozia.ui.theme.GlassFill
import com.nefto.notavozia.ui.theme.IosTrackGray
import com.nefto.notavozia.security.isBiometricAvailable
import com.nefto.notavozia.viewmodel.SettingsViewModel

@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val key by viewModel.key.collectAsState()
    val hasOpenAiKey by viewModel.hasOpenAiKey.collectAsState()
    val saved by viewModel.saved.collectAsState()
    val provider by viewModel.provider.collectAsState()
    val geminiKey by viewModel.geminiKey.collectAsState()
    val hasGeminiKey by viewModel.hasGeminiKey.collectAsState()
    val geminiSaved by viewModel.geminiSaved.collectAsState()
    val backupMessage by viewModel.backupMessage.collectAsState()
    val backupWorking by viewModel.backupWorking.collectAsState()
    val autoBackupInfo by viewModel.autoBackupInfo.collectAsState()

    // Bloqueo con huella: la preferencia se guarda cifrada en ApiKeyStore,
    // junto a las claves. No pasa por SettingsViewModel (no se toca aquí).
    val context = LocalContext.current
    val apiKeyStore = remember { ApiKeyStore(context) }
    var fingerprintLock by remember { mutableStateOf(apiKeyStore.isFingerprintLockEnabled()) }
    var fingerprintMessage by remember { mutableStateOf<String?>(null) }

    // Selectores del sistema para el respaldo: el usuario elige dónde
    // guardarlo (Google Drive, Dropbox, carpeta local…) o desde dónde restaurarlo.
    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> uri?.let { viewModel.exportBackup(it) } }
    val openBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let { viewModel.importBackup(it) } }

    // Sincronización con Google Drive: el interruptor pide el inicio de
    // sesión; si se cancela o falla, queda apagado y se muestra el error.
    val scope = rememberCoroutineScope()
    val driveSyncManager = remember { DriveSyncManager(context) }
    var driveState by remember { mutableStateOf(driveSyncManager.getState()) }
    var driveWorking by remember { mutableStateOf(false) }
    val signInLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        scope.launch {
            val signInResult = driveSyncManager.handleSignInResult(
                result.resultCode, result.data
            )
            if (signInResult.isSuccess) {
                driveSyncManager.setSyncEnabled(true)
            } else {
                driveSyncManager.setSyncEnabled(false)
            }
            driveState = driveSyncManager.getState()
        }
    }

    // Exportar todo en PDF: un solo PDF con todas las notas, con el
    // selector de archivo del sistema.
    var pdfWorking by remember { mutableStateOf(false) }
    var pdfMessage by remember { mutableStateOf<String?>(null) }
    val exportAllPdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        uri?.let { chosen ->
            scope.launch {
                pdfWorking = true
                pdfMessage = null
                try {
                    val notes = AppDatabase.get(context).noteDao().getAll()
                    context.contentResolver.openOutputStream(chosen)?.use { out ->
                        NotePdfExporter.exportAllPdf(notes, out)
                    } ?: throw IllegalStateException("No se pudo escribir el PDF.")
                    pdfMessage = if (notes.size == 1) {
                        "PDF exportado con 1 nota."
                    } else {
                        "PDF exportado con ${notes.size} notas."
                    }
                } catch (e: Exception) {
                    pdfMessage = "No se pudo exportar el PDF: ${e.message}"
                } finally {
                    pdfWorking = false
                }
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Text(
            "Ajustes",
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "Tu clave y cómo funciona DeepNote",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))

        SettingsCard(title = "Proveedor de IA", icon = Icons.Default.Key) {
            Text(
                "Elige qué IA transcribe y resume tus notas. Puedes cambiarlo cuando quieras; " +
                    "cada proveedor usa su propia clave.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth()) {
                ProviderOption(
                    label = "OpenAI",
                    subtitle = "De pago por uso",
                    selected = provider != AiProviders.GEMINI,
                    onClick = { viewModel.setProvider(AiProviders.OPENAI) },
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                ProviderOption(
                    label = "Gemini",
                    subtitle = "Gratis, con límites",
                    selected = provider == AiProviders.GEMINI,
                    onClick = { viewModel.setProvider(AiProviders.GEMINI) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                if (provider == AiProviders.GEMINI) {
                    "Gemini (gemini-3.5-flash-lite) es gratis en Google AI Studio, con límites de uso. " +
                        "Necesitas su clave, que se consigue sin tarjeta."
                } else {
                    "OpenAI usa gpt-transcribe para transcribir y gpt-4o-mini para resumir. " +
                        "Es de pago por uso, con saldo prepago."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsCard(title = "Clave de OpenAI", icon = Icons.Default.Key) {
            // Estado de la clave: guardada o sin configurar.
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (hasOpenAiKey) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (hasOpenAiKey) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (hasOpenAiKey) "Clave configurada" else "Sin clave configurada",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (hasOpenAiKey) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "La transcripción (gpt-transcribe) y el resumen (gpt-4o-mini) usan tu propia clave " +
                    "de OpenAI. Se guarda solo en este teléfono, cifrada, y nunca se sube a ningún repositorio.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            if (hasOpenAiKey) {
                // Clave guardada y bloqueada: no se puede ver de ninguna manera.
                LockedKeyState(onDelete = viewModel::clear)
            } else {
                OutlinedTextField(
                    value = key,
                    onValueChange = viewModel::setKey,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("sk-…") },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = GlassFill,
                        unfocusedContainerColor = GlassFill,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = GlassBorder
                    )
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = viewModel::save,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text("Guardar clave")
                }
                if (saved) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Clave guardada.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        SettingsCard(title = "Clave de Gemini (gratis)", icon = Icons.Default.Key) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (hasGeminiKey) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = if (hasGeminiKey) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        if (hasGeminiKey) "Clave configurada" else "Sin clave configurada",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (hasGeminiKey) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "La clave de Gemini se consigue gratis en Google AI Studio, sin tarjeta. " +
                    "Se guarda solo en este teléfono, cifrada, y nunca se sube a ningún repositorio.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            if (hasGeminiKey) {
                // Clave guardada y bloqueada: no se puede ver de ninguna manera.
                LockedKeyState(onDelete = viewModel::clearGemini)
            } else {
                OutlinedTextField(
                    value = geminiKey,
                    onValueChange = viewModel::setGeminiKey,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("AIza…") },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = GlassFill,
                        unfocusedContainerColor = GlassFill,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = GlassBorder
                    )
                )
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = viewModel::saveGemini,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text("Guardar clave de Gemini")
                }
                if (geminiSaved) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Clave guardada.",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        SettingsCard(title = "Respaldo", icon = Icons.Default.CloudUpload) {
            Text(
                "Guarda todas tus notas y audios en un archivo ZIP. Tú eliges dónde " +
                    "guardarlo desde el selector del sistema: Google Drive, Dropbox, " +
                    "otra nube o una carpeta del teléfono.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "El respaldo es manual y tú decides cuándo hacerlo. Si quieres " +
                    "que el respaldo se suba solo a Google Drive después de cada " +
                    "nota transcrita, activa la sincronización en la tarjeta " +
                    "«Sincronización con Google Drive» de abajo (hay que configurar " +
                    "una sola vez la credencial en Google Cloud, ver el README).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    createBackupLauncher.launch("notavozia-respaldo.zip")
                },
                enabled = !backupWorking,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(28.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(Icons.Default.CloudUpload, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Crear respaldo")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { openBackupLauncher.launch(arrayOf("application/zip")) },
                enabled = !backupWorking,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Restaurar respaldo")
            }
            if (backupWorking) {
                Spacer(Modifier.height(12.dp))
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            backupMessage?.let { message ->
                Spacer(Modifier.height(12.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Restaurar no borra tus notas actuales: las del respaldo se agregan.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            // Respaldo automático local: se actualiza solo después de cada
            // nota transcrita con éxito y se guarda en la carpeta privada
            // de la app. No es una copia en la nube.
            Text(
                "Respaldo automático (en este teléfono)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            // Copia local: el smart cast no funciona sobre la propiedad
            // de un StateFlow (delegate), así que se guarda en una val.
            val lastBackupMs = autoBackupInfo.lastBackupMs
            Text(
                if (lastBackupMs != null) {
                    "Último respaldo automático: " +
                        java.text.SimpleDateFormat(
                            "d MMM yyyy, HH:mm",
                            java.util.Locale("es", "MX")
                        ).format(java.util.Date(lastBackupMs))
                } else {
                    "Aún no hay respaldo automático: se crea solo al transcribir tu primera nota."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            autoBackupInfo.error?.let { error ->
                Spacer(Modifier.height(8.dp))
                Text(
                    "El último respaldo automático falló: $error",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = viewModel::restoreAutoBackup,
                enabled = !backupWorking && autoBackupInfo.lastBackupMs != null,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Icon(Icons.Default.CloudDownload, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Restaurar último respaldo automático")
            }
        }

        SettingsCard(title = "Sincronización con Google Drive", icon = Icons.Default.CloudSync) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Sincronización automática en Drive",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Sube el respaldo automático a tu Google Drive cada vez " +
                            "que se transcribe una nota.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = driveState.enabled,
                    onCheckedChange = { checked ->
                        if (checked) {
                            if (driveSyncManager.isSignedIn()) {
                                driveSyncManager.setSyncEnabled(true)
                                driveState = driveSyncManager.getState()
                            } else {
                                // Al activar se pide el inicio de sesión: si
                                // se cancela o falla, el interruptor queda
                                // apagado y se muestra el error.
                                signInLauncher.launch(driveSyncManager.getSignInIntent())
                            }
                        } else {
                            driveSyncManager.signOut()
                            driveState = driveState.copy(
                                enabled = false,
                                accountLabel = null,
                                error = null
                            )
                        }
                    },
                    // Interruptor estilo iOS: pulgar blanco, violeta activo,
                    // gris oscuro apagado.
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        uncheckedThumbColor = Color.White,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                        uncheckedTrackColor = IosTrackGray,
                        checkedBorderColor = Color.Transparent,
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                if (driveState.accountLabel != null) {
                    "Conectado como ${driveState.accountLabel}"
                } else {
                    "Sin iniciar sesión"
                },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
                color = if (driveState.accountLabel != null) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
            Spacer(Modifier.height(4.dp))
            val lastSyncMs = driveState.lastSyncMs
            Text(
                if (lastSyncMs != null) {
                    "Última sincronización: " +
                        java.text.SimpleDateFormat(
                            "d MMM yyyy, HH:mm",
                            java.util.Locale("es", "MX")
                        ).format(java.util.Date(lastSyncMs))
                } else {
                    "Aún no se ha sincronizado nada en Drive."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            driveState.error?.let { error ->
                Spacer(Modifier.height(8.dp))
                Text(
                    error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(Modifier.height(16.dp))
            OutlinedButton(
                onClick = {
                    scope.launch {
                        driveWorking = true
                        driveSyncManager.uploadAutoBackupNow()
                        driveState = driveSyncManager.getState()
                        driveWorking = false
                    }
                },
                enabled = !driveWorking && driveState.enabled &&
                    driveState.accountLabel != null,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(28.dp)
            ) {
                Icon(Icons.Default.CloudSync, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Sincronizar ahora")
            }
            if (driveWorking) {
                Spacer(Modifier.height(12.dp))
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "El respaldo se guarda en la carpeta de datos de la app en " +
                    "Drive, que solo esta app puede ver: no aparece en tu lista " +
                    "de archivos de Drive. Para que funcione, hay que configurar " +
                    "una sola vez la credencial OAuth en Google Cloud " +
                    "(ver el README). Sin ella, el inicio de sesión muestra un " +
                    "error y la sincronización queda apagada.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsCard(title = "Exportar todo en PDF", icon = Icons.Default.PictureAsPdf) {
            Text(
                "Genera un solo PDF con todas tus notas: título, fecha, " +
                    "categoría, resumen y transcripción de cada una. Tú eliges " +
                    "dónde guardarlo desde el selector del sistema.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = {
                    exportAllPdfLauncher.launch("deepnote-todas-las-notas.pdf")
                },
                enabled = !pdfWorking,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(28.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Exportar todo en PDF")
            }
            if (pdfWorking) {
                Spacer(Modifier.height(12.dp))
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            pdfMessage?.let { message ->
                Spacer(Modifier.height(12.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        SettingsCard(title = "Cómo conseguir la clave", icon = Icons.Default.HelpOutline) {
            Text(
                "Gemini (gratis):",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            SettingsStep(1, "Entra a aistudio.google.com con tu cuenta de Google")
            SettingsStep(2, "Pulsa \"Get API key\" y luego \"Create API key\"")
            SettingsStep(3, "Copia la clave (empieza con AIza…) y pégala arriba")
            SettingsStep(4, "No necesitas tarjeta: el nivel gratuito tiene límites de uso")
            Spacer(Modifier.height(12.dp))
            Text(
                "OpenAI (de pago):",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            SettingsStep(1, "Crea una cuenta en platform.openai.com")
            SettingsStep(2, "En API keys, crea una clave nueva")
            SettingsStep(3, "Recarga saldo (prepago) en tu cuenta de OpenAI")
            SettingsStep(4, "Pégala en la tarjeta de OpenAI y guarda")
        }

        SettingsCard(title = "Costos", icon = Icons.Default.Paid) {
            Text(
                "Gemini es gratis en Google AI Studio, con límites de uso (peticiones por minuto " +
                    "y por día). Si se acaban los límites, espera o cambia a OpenAI.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "OpenAI (gpt-transcribe y gpt-4o-mini) es de pago por uso: cobra por minuto " +
                    "transcrito y por texto procesado. Tú pagas directamente a OpenAI; " +
                    "esta app no cobra nada ni vende tus audios.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Identificar personas usa el modelo Gemini 3.5 Transcribe, con cuota gratis más baja (unas 25 transcripciones al día).",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Text(
                "Con OpenAI, una nota de 1 hora cuesta alrededor de $5.35 MXN en total.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold
            )
        }

        SettingsCard(title = "Privacidad", icon = Icons.Default.Lock) {
            Text(
                "Pide permiso antes de grabar a otras personas. El audio solo se envía " +
                    "al proveedor de IA que elijas (OpenAI o Gemini) cuando tú pulsas " +
                    "transcribir; las notas quedan guardadas en tu teléfono.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsCard(title = "Seguridad", icon = Icons.Default.Fingerprint) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Bloquear con huella",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Pide tu huella cada vez que se abre la app.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = fingerprintLock,
                    onCheckedChange = { checked ->
                        if (checked && !isBiometricAvailable(context)) {
                            // Sin huella configurada en el teléfono: no se activa.
                            fingerprintMessage = "Este teléfono no tiene huella configurada"
                        } else {
                            apiKeyStore.setFingerprintLockEnabled(checked)
                            fingerprintLock = checked
                            fingerprintMessage = null
                        }
                    },
                    // Interruptor estilo iOS: pulgar blanco, violeta activo,
                    // gris oscuro apagado.
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        uncheckedThumbColor = Color.White,
                        checkedTrackColor = MaterialTheme.colorScheme.primary,
                        uncheckedTrackColor = IosTrackGray,
                        checkedBorderColor = Color.Transparent,
                        uncheckedBorderColor = Color.Transparent
                    )
                )
            }
            fingerprintMessage?.let { message ->
                Spacer(Modifier.height(8.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        SettingsCard(title = "Sin clave", icon = Icons.Default.Mic) {
            Text(
                "Sin clave puedes usar el dictado rápido en vivo, que transcribe con el " +
                    "reconocedor de voz de Android, pero no genera resumen por IA.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SettingsCard(title = "Historial de versiones", icon = Icons.Default.History) {
            VersionHistory.ENTRIES.forEachIndexed { index, entry ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "v${entry.version}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        entry.date,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (index == 0) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                "Actual",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                entry.changes.forEach { change ->
                    Row(modifier = Modifier.padding(bottom = 6.dp)) {
                        Text(
                            "•",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            change,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (index < VersionHistory.ENTRIES.lastIndex) {
                    Spacer(Modifier.height(12.dp))
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "Desarrollada por Nefto",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "DeepNote · v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
    }
}

/**
 * Estado de una clave ya guardada: por seguridad no se muestra el campo ni
 * ningún botón para verla, ni siquiera con puntos. Solo se puede borrarla,
 * y al hacerlo reaparece el campo vacío para ingresar una nueva.
 */
@Composable
private fun LockedKeyState(onDelete: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            Icons.Default.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Clave guardada y protegida",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                "Por seguridad, la clave no se puede ver. Solo puedes borrarla para ingresar una nueva.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    OutlinedButton(
        onClick = onDelete,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(28.dp)
    ) {
        Text("Borrar clave")
    }
}

@Composable
private fun ProviderOption(
    label: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primary
        else GlassFill,
        border = if (selected) null else BorderStroke(1.dp, GlassBorder),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp)
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = GlassFill),
        border = BorderStroke(1.dp, GlassBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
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
            content()
        }
    }
}

@Composable
private fun SettingsStep(number: Int, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(bottom = 10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Text(
                number.toString(),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
