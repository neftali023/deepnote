package com.nefto.notavozia.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nefto.notavozia.data.AiProviders
import com.nefto.notavozia.data.ApiKeyStore
import com.nefto.notavozia.data.AppDatabase
import com.nefto.notavozia.data.BackupManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SettingsViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ApiKeyStore(app)
    private val backupManager = BackupManager(app, AppDatabase.get(app).noteDao())

    // El campo de texto NUNCA carga la clave guardada: solo guarda lo que el
    // usuario está escribiendo (empieza vacío). Una vez guardada, la clave no
    // se puede ver de ninguna manera; solo borrarla para ingresar una nueva.
    private val _key = MutableStateFlow("")
    val key: StateFlow<String> = _key

    private val _hasOpenAiKey = MutableStateFlow(store.hasApiKey())
    val hasOpenAiKey: StateFlow<Boolean> = _hasOpenAiKey

    private val _saved = MutableStateFlow(false)
    val saved: StateFlow<Boolean> = _saved

    // Proveedor de IA elegido ("openai" / "gemini") y clave de Gemini.
    private val _provider = MutableStateFlow(store.getProvider())
    val provider: StateFlow<String> = _provider

    private val _geminiKey = MutableStateFlow("")
    val geminiKey: StateFlow<String> = _geminiKey

    private val _hasGeminiKey = MutableStateFlow(store.hasGeminiApiKey())
    val hasGeminiKey: StateFlow<Boolean> = _hasGeminiKey

    private val _geminiSaved = MutableStateFlow(false)
    val geminiSaved: StateFlow<Boolean> = _geminiSaved

    fun setProvider(value: String) {
        _provider.value = value
        store.saveProvider(value)
        _saved.value = false
        _geminiSaved.value = false
    }

    fun setGeminiKey(value: String) {
        _geminiKey.value = value
        _geminiSaved.value = false
    }

    fun saveGemini() {
        store.saveGeminiApiKey(_geminiKey.value)
        _geminiKey.value = ""
        _hasGeminiKey.value = true
        _geminiSaved.value = true
    }

    fun clearGemini() {
        store.clearGeminiApiKey()
        _geminiKey.value = ""
        _hasGeminiKey.value = false
        _geminiSaved.value = false
    }

    fun isGeminiSelected(): Boolean = _provider.value == AiProviders.GEMINI

    // Estado del respaldo manual (ZIP con notas + audios, vía selector del sistema).
    private val _backupMessage = MutableStateFlow<String?>(null)
    val backupMessage: StateFlow<String?> = _backupMessage

    private val _backupWorking = MutableStateFlow(false)
    val backupWorking: StateFlow<Boolean> = _backupWorking

    fun setKey(value: String) {
        _key.value = value
        _saved.value = false
    }

    fun save() {
        store.saveApiKey(_key.value)
        _key.value = ""
        _hasOpenAiKey.value = true
        _saved.value = true
    }

    fun clear() {
        store.clearApiKey()
        _key.value = ""
        _hasOpenAiKey.value = false
        _saved.value = false
    }

    /** Crea el respaldo (ZIP) en la ubicación que el usuario eligió. */
    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            _backupWorking.value = true
            _backupMessage.value = null
            try {
                val count = backupManager.exportBackup(uri)
                _backupMessage.value = "Respaldo creado con $count notas y sus audios."
            } catch (e: Exception) {
                _backupMessage.value = "No se pudo crear el respaldo: ${e.message}"
            } finally {
                _backupWorking.value = false
            }
        }
    }

    /** Restaura notas y audios desde un ZIP de respaldo. No borra las notas actuales. */
    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            _backupWorking.value = true
            _backupMessage.value = null
            try {
                val result = backupManager.importBackup(uri)
                _backupMessage.value =
                    "Respaldo restaurado: ${result.notesRestored} notas y ${result.audiosRestored} audios."
            } catch (e: Exception) {
                _backupMessage.value = "No se pudo restaurar el respaldo: ${e.message}"
            } finally {
                _backupWorking.value = false
            }
        }
    }

    // ---------- Respaldo automático local ----------

    /** (fecha del último respaldo automático en ms o null, mensaje de error o null). */
    data class AutoBackupInfo(val lastBackupMs: Long?, val error: String?)

    private val _autoBackupInfo = MutableStateFlow(
        backupManager.getAutoBackupInfo().let { (last, error) ->
            AutoBackupInfo(last, error)
        }
    )
    val autoBackupInfo: StateFlow<AutoBackupInfo> = _autoBackupInfo

    private fun refreshAutoBackupInfo() {
        val (last, error) = backupManager.getAutoBackupInfo()
        _autoBackupInfo.value = AutoBackupInfo(last, error)
    }

    /** Restaura el último respaldo automático guardado en la carpeta privada de la app. */
    fun restoreAutoBackup() {
        viewModelScope.launch {
            _backupWorking.value = true
            _backupMessage.value = null
            try {
                val result = backupManager.importAutoBackup()
                _backupMessage.value =
                    "Respaldo automático restaurado: ${result.notesRestored} notas y ${result.audiosRestored} audios."
            } catch (e: Exception) {
                _backupMessage.value = "No se pudo restaurar el respaldo automático: ${e.message}"
            } finally {
                _backupWorking.value = false
                refreshAutoBackupInfo()
            }
        }
    }
}
