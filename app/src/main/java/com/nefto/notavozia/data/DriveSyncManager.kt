package com.nefto.notavozia.data

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthException
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInClient
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.auth.api.signin.GoogleSignInStatusCodes
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers.Companion.headersOf
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Sincronización automática del respaldo ZIP en Google Drive.
 *
 * Cómo funciona: el usuario inicia sesión con su cuenta de Google desde
 * Ajustes (Google Sign-In, alcance drive.appdata). Después de cada nota
 * transcrita, el ZIP del respaldo automático se sube a la carpeta de datos
 * de la app en Drive (appDataFolder): una carpeta oculta que solo esta app
 * puede ver, no aparece en la lista de archivos de Drive del usuario.
 * Si ya existe un respaldo con el mismo nombre, se actualiza en vez de
 * crear otro. El token de acceso NO se guarda: se pide nuevo en cada
 * subida con GoogleAuthUtil.
 *
 * HONESTO: esto NO funciona hasta que se haga UNA SOLA VEZ la
 * configuración en Google Cloud (ver README, sección «Sincronización
 * automática con Google Drive»): proyecto, API de Drive activada,
 * pantalla de consentimiento, credencial OAuth de Android con el SHA-1
 * de la app y, si el inicio de sesión falla con el código 10, el ID de
 * cliente web en [WEB_CLIENT_ID] abajo. Sin esa configuración, Google
 * rechaza el inicio de sesión y el interruptor de Ajustes muestra el
 * error exacto en vez de fingir que sincroniza.
 *
 * La sincronización nunca rompe una nota: cualquier fallo se guarda para
 * mostrarse en Ajustes y se devuelve como Result.failure / false.
 */
class DriveSyncManager(private val context: Context) {

    /** Estado visible en Ajustes. */
    data class SyncState(
        val enabled: Boolean,
        /** Nombre o correo de la cuenta, o null si no hay sesión. */
        val accountLabel: String?,
        /** Última subida correcta (ms), o null si aún no hay. */
        val lastSyncMs: Long?,
        /** Último error, o null si todo va bien. */
        val error: String?
    )

    private val prefs =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val backupManager by lazy {
        BackupManager(context, AppDatabase.get(context).noteDao())
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    // ---------- Sesión de Google ----------

    private fun signInClient(): GoogleSignInClient {
        val optionsBuilder = GoogleSignInOptions.Builder(
            GoogleSignInOptions.DEFAULT_SIGN_IN
        )
            .requestEmail()
            .requestScopes(Scope(DRIVE_APPDATA_SCOPE))
        // Este proyecto no usa google-services.json ni Firebase: si el
        // inicio de sesión falla con el código 10, pega aquí el ID de
        // cliente web de OAuth (ver README) y vuelve a compilar.
        if (WEB_CLIENT_ID.isNotBlank()) {
            optionsBuilder.requestIdToken(WEB_CLIENT_ID)
        }
        return GoogleSignIn.getClient(context, optionsBuilder.build())
    }

    /** Intent para iniciar sesión (se lanza desde Ajustes). */
    fun getSignInIntent(): Intent = signInClient().signInIntent

    /** Cuenta con sesión activa, o null. */
    fun getSignedInAccount(): GoogleSignInAccount? =
        GoogleSignIn.getLastSignedInAccount(context)

    fun isSignedIn(): Boolean = getSignedInAccount() != null

    /** True si la sincronización está activada en Ajustes. */
    fun isSyncEnabled(): Boolean = prefs.getBoolean(KEY_ENABLED, false)

    fun getState(): SyncState {
        val account = getSignedInAccount()
        return SyncState(
            enabled = prefs.getBoolean(KEY_ENABLED, false),
            accountLabel = account?.let {
                it.displayName?.takeIf { name -> name.isNotBlank() } ?: it.email
            },
            lastSyncMs = prefs.getLong(KEY_LAST_SYNC, 0L).takeIf { it > 0 },
            error = prefs.getString(KEY_ERROR, null)
        )
    }

    fun setSyncEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    /**
     * Resultado del inicio de sesión: éxito con el nombre/correo de la
     * cuenta, o fracaso con un mensaje claro (cancelado, sin conexión o
     * falta la credencial OAuth en Google Cloud). Si falla, la
     * sincronización queda desactivada: quien llama debe poner el
     * interruptor en apagado.
     */
    fun handleSignInResult(resultCode: Int, data: Intent?): Result<String> {
        if (resultCode != Activity.RESULT_OK || data == null) {
            val msg = "Inicio de sesión cancelado."
            saveError(msg)
            return Result.failure(IllegalStateException(msg))
        }
        return try {
            val account = GoogleSignIn.getSignedInAccountFromIntent(data)
                .getResult(ApiException::class.java)
            val label = account.displayName?.takeIf { it.isNotBlank() }
                ?: account.email
                ?: "Cuenta de Google"
            prefs.edit().remove(KEY_ERROR).apply()
            Result.success(label)
        } catch (e: ApiException) {
            val msg = friendlySignInError(e)
            saveError(msg)
            Result.failure(IllegalStateException(msg))
        } catch (e: Exception) {
            val msg = "No se pudo iniciar sesión con Google: " +
                (e.message ?: "error desconocido")
            saveError(msg)
            Result.failure(IllegalStateException(msg))
        }
    }

    private fun friendlySignInError(e: ApiException): String = when (e.statusCode) {
        GoogleSignInStatusCodes.SIGN_IN_CANCELLED ->
            "Inicio de sesión cancelado."
        GoogleSignInStatusCodes.SIGN_IN_FAILED ->
            "No se pudo iniciar sesión con Google. Revisa tu conexión e inténtalo de nuevo."
        CommonStatusCodes.DEVELOPER_ERROR ->
            "Google rechazó el inicio de sesión (código 10): falta la " +
                "credencial OAuth en Google Cloud. Hay que crear el proyecto, " +
                "activar la API de Drive y registrar la app con su SHA-1 " +
                "(ver README, sección «Sincronización automática con Google Drive»)."
        CommonStatusCodes.NETWORK_ERROR ->
            "Sin conexión a internet: no se pudo iniciar sesión con Google."
        else ->
            "No se pudo iniciar sesión con Google (código ${e.statusCode})."
    }

    /** Cierra la sesión de Google y desactiva la sincronización. */
    fun signOut() {
        try {
            signInClient().signOut()
        } catch (_: Exception) {
            // Si ni siquiera se puede pedir el cierre, las preferencias
            // locales se limpian igual: la app deja de intentar subir.
        }
        prefs.edit()
            .putBoolean(KEY_ENABLED, false)
            .remove(KEY_ERROR)
            .apply()
    }

    // ---------- Subida del respaldo a Drive (API REST v3) ----------

    /**
     * Sube el ZIP del respaldo automático a appDataFolder, creando el
     * archivo si no existe o actualizando su contenido si ya existe.
     * Si no hay ZIP local, lo crea antes. Nunca lanza: devuelve
     * Result.failure con un mensaje claro y guarda el error para Ajustes.
     */
    suspend fun uploadAutoBackupNow(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val account = getSignedInAccount()
                ?: return@withContext Result.failure(
                    IllegalStateException(
                        "Sin sesión de Google: activa la sincronización " +
                            "en Ajustes e inicia sesión."
                    )
                )
            val file = backupManager.autoBackupFile()
            if (!file.exists() && !backupManager.exportAutoBackup()) {
                val msg = "No se pudo crear el respaldo local antes de subirlo."
                saveError(msg)
                return@withContext Result.failure(IllegalStateException(msg))
            }
            var token = accessToken(account)
            val fileId = try {
                uploadOnce(token, file)
            } catch (e: IOException) {
                if (e.message?.contains("401") == true) {
                    // Token caducado o revocado: se limpia y se reintenta
                    // una sola vez con un token nuevo.
                    try {
                        GoogleAuthUtil.clearToken(context, token)
                    } catch (_: Exception) {
                    }
                    token = accessToken(account)
                    uploadOnce(token, file)
                } else {
                    throw e
                }
            }
            prefs.edit()
                .putLong(KEY_LAST_SYNC, System.currentTimeMillis())
                .putString(KEY_FILE_ID, fileId)
                .remove(KEY_ERROR)
                .apply()
            Result.success("Respaldo subido a Google Drive.")
        } catch (e: UserRecoverableAuthException) {
            val msg = "Google pide confirmar el permiso de Drive otra vez: " +
                "desactiva y vuelve a activar la sincronización en Ajustes."
            saveError(msg)
            Result.failure(IllegalStateException(msg))
        } catch (e: Exception) {
            val msg = "No se pudo subir el respaldo a Drive: " +
                friendlyUploadError(e)
            saveError(msg)
            Result.failure(IllegalStateException(msg))
        }
    }

    /**
     * Sube el ZIP nuevo solo si la sincronización está activa. Nunca
     * lanza: si no hay sesión o falla la subida, guarda el error para
     * Ajustes y devuelve false. La nota que lo disparó no se ve afectada.
     * La usa NotesRepository después de cada transcripción.
     */
    suspend fun syncAutoBackupIfEnabled(): Boolean {
        if (!prefs.getBoolean(KEY_ENABLED, false)) return false
        if (!isSignedIn()) {
            saveError(
                "La sincronización está activa pero no hay sesión de " +
                    "Google: inicia sesión en Ajustes."
            )
            return false
        }
        return uploadAutoBackupNow().isSuccess
    }

    private fun friendlyUploadError(e: Exception): String = when {
        e.message?.contains("403") == true ->
            "Google Drive rechazó el acceso (403): revisa que la API de " +
                "Drive esté activada y que el alcance drive.appdata esté en " +
                "la pantalla de consentimiento de Google Cloud."
        e.message?.contains("404") == true ->
            "Google Drive no encontró la carpeta de datos de la app (404)."
        else -> e.message ?: "Error desconocido"
    }

    /** Una subida completa: busca el archivo y lo actualiza, o lo crea. */
    private fun uploadOnce(token: String, file: File): String {
        val existingId = findExistingFileId(token)
        return if (existingId != null) {
            updateFile(token, existingId, file)
        } else {
            createFile(token, file)
        }
    }

    /**
     * Token de acceso con el alcance drive.appdata. Bloquea: llamar solo
     * desde Dispatchers.IO. Puede lanzar UserRecoverableAuthException
     * (Google pide confirmar el permiso) o GoogleAuthException/IO.
     */
    @Throws(IOException::class, GoogleAuthException::class)
    private fun accessToken(account: GoogleSignInAccount): String {
        val androidAccount = account.account
            ?: throw IllegalStateException(
                "La cuenta de Google no tiene identificador de cuenta."
            )
        return GoogleAuthUtil.getToken(
            context,
            androidAccount,
            "oauth2:$DRIVE_APPDATA_SCOPE"
        )
    }

    /** Id del respaldo en Drive, o null si aún no se ha subido nunca. */
    private fun findExistingFileId(token: String): String? {
        val url = DRIVE_FILES_URL.toHttpUrl().newBuilder()
            .addQueryParameter(
                "q",
                "name = '$BACKUP_FILE_NAME' and 'appDataFolder' in parents"
            )
            .addQueryParameter("spaces", "appDataFolder")
            .addQueryParameter("fields", "files(id)")
            .addQueryParameter("pageSize", "1")
            .build()
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $token")
            .get()
            .build()
        http.newCall(request).execute().use { response ->
            val body = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                throw IOException("Drive respondió ${response.code}")
            }
            val files = JSONObject(body).optJSONArray("files") ?: return null
            if (files.length() == 0) return null
            return files.getJSONObject(0).optString("id")
                .takeIf { it.isNotBlank() }
        }
    }

    /** Crea el archivo en appDataFolder (subida multipart). Devuelve su id. */
    private fun createFile(token: String, file: File): String {
        val metadata = JSONObject().apply {
            put("name", BACKUP_FILE_NAME)
            put("parents", JSONArray().put("appDataFolder"))
        }.toString()
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addPart(
                headersOf("Content-Disposition", "form-data; name=\"metadata\""),
                metadata.toRequestBody("application/json".toMediaType())
            )
            .addPart(
                headersOf(
                    "Content-Disposition",
                    "form-data; name=\"file\"; filename=\"${file.name}\""
                ),
                file.asRequestBody("application/zip".toMediaType())
            )
            .build()
        val request = Request.Builder()
            .url("$DRIVE_UPLOAD_URL?uploadType=multipart")
            .header("Authorization", "Bearer $token")
            .post(body)
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                throw IOException("Drive respondió ${response.code}")
            }
            return JSONObject(text).optString("id")
                .takeIf { it.isNotBlank() }
                ?: throw IOException(
                    "Drive no devolvió el identificador del archivo."
                )
        }
    }

    /** Actualiza el contenido del archivo que ya existe. Devuelve su id. */
    private fun updateFile(token: String, fileId: String, file: File): String {
        val request = Request.Builder()
            .url("$DRIVE_UPLOAD_URL/$fileId?uploadType=media")
            .header("Authorization", "Bearer $token")
            .put(file.asRequestBody("application/zip".toMediaType()))
            .build()
        http.newCall(request).execute().use { response ->
            val text = response.body?.string() ?: ""
            if (!response.isSuccessful) {
                throw IOException("Drive respondió ${response.code}")
            }
            return JSONObject(text).optString("id")
                .takeIf { it.isNotBlank() } ?: fileId
        }
    }

    private fun saveError(message: String) {
        prefs.edit().putString(KEY_ERROR, message).apply()
    }

    companion object {
        /** Nombre del ZIP dentro de appDataFolder (siempre el mismo). */
        const val BACKUP_FILE_NAME = "notavozia-auto.zip"

        /**
         * ID de cliente web de OAuth (de Google Cloud), SOLO si hace
         * falta. Este proyecto no usa google-services.json ni Firebase:
         * si el inicio de sesión falla con el código 10, crea en Google
         * Cloud una credencial OAuth de tipo «Aplicación web», copia su
         * «ID de cliente» (termina en .apps.googleusercontent.com) y
         * pégalo aquí entre las comillas. Mientras esté vacío, el inicio
         * de sesión se intenta solo con la credencial OAuth de Android.
         * NUNCA pegues aquí un secreto de cliente: solo el ID de cliente.
         */
        private const val WEB_CLIENT_ID = ""

        /**
         * Alcance de Drive: solo la carpeta de datos de la app. NO es
         * acceso a todo el Drive del usuario: la app no puede ver ni
         * tocar ningún otro archivo.
         * (Es la cadena de DriveScopes.DRIVE_APPDATA, escrita a mano para
         * no añadir otra librería: ese símbolo vive en la librería del
         * cliente de la API de Drive, no en play-services-auth.)
         */
        private const val DRIVE_APPDATA_SCOPE =
            "https://www.googleapis.com/auth/drive.appdata"

        private const val DRIVE_FILES_URL = "https://www.googleapis.com/drive/v3/files"
        private const val DRIVE_UPLOAD_URL =
            "https://www.googleapis.com/upload/drive/v3/files"

        private const val PREFS_NAME = "notavozia_drive_sync"
        private const val KEY_ENABLED = "sync_enabled"
        private const val KEY_LAST_SYNC = "last_sync_ms"
        private const val KEY_ERROR = "last_error"
        private const val KEY_FILE_ID = "drive_file_id"
    }
}
