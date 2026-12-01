package com.nefto.notavozia.data

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Guarda las claves de IA del usuario en EncryptedSharedPreferences.
 * Las claves NUNCA se escriben en el código ni se suben al repositorio:
 * las introduce el propio usuario en Ajustes.
 * Proveedor por defecto: OpenAI, para no romper a quien ya lo usa.
 */
object AiProviders {
    const val OPENAI = "openai"
    const val GEMINI = "gemini"
}

class ApiKeyStore(context: Context) {

    private val masterKey = MasterKey.Builder(context)
        .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
        .build()

    private val prefs = EncryptedSharedPreferences.create(
        context,
        "notavozia_secrets",
        masterKey,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    fun getApiKey(): String? = prefs.getString(KEY_OPENAI, null)?.takeIf { it.isNotBlank() }

    fun hasApiKey(): Boolean = getApiKey() != null

    fun saveApiKey(key: String) {
        prefs.edit().putString(KEY_OPENAI, key.trim()).apply()
    }

    fun clearApiKey() {
        prefs.edit().remove(KEY_OPENAI).apply()
    }

    // ---------- Clave de Gemini (Google AI Studio, gratis) ----------

    fun getGeminiApiKey(): String? =
        prefs.getString(KEY_GEMINI, null)?.takeIf { it.isNotBlank() }

    fun hasGeminiApiKey(): Boolean = getGeminiApiKey() != null

    fun saveGeminiApiKey(key: String) {
        prefs.edit().putString(KEY_GEMINI, key.trim()).apply()
    }

    fun clearGeminiApiKey() {
        prefs.edit().remove(KEY_GEMINI).apply()
    }

    // ---------- Proveedor de IA elegido ----------

    /** "openai" o "gemini". Por defecto OpenAI. */
    fun getProvider(): String =
        prefs.getString(KEY_PROVIDER, AiProviders.OPENAI) ?: AiProviders.OPENAI

    fun saveProvider(provider: String) {
        val value = if (provider == AiProviders.GEMINI) AiProviders.GEMINI else AiProviders.OPENAI
        prefs.edit().putString(KEY_PROVIDER, value).apply()
    }

    /** True si el proveedor elegido tiene su clave guardada. */
    fun hasKeyForSelectedProvider(): Boolean =
        if (getProvider() == AiProviders.GEMINI) hasGeminiApiKey() else hasApiKey()

    // ---------- Bloqueo con huella ----------

    /** True si la app debe pedir la huella al abrirse. Por defecto, no. */
    fun isFingerprintLockEnabled(): Boolean =
        prefs.getBoolean(KEY_FINGERPRINT_LOCK, false)

    fun setFingerprintLockEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_FINGERPRINT_LOCK, enabled).apply()
    }

    companion object {
        private const val KEY_OPENAI = "openai_api_key"
        private const val KEY_GEMINI = "gemini_api_key"
        private const val KEY_PROVIDER = "ai_provider"
        private const val KEY_FINGERPRINT_LOCK = "fingerprint_lock"
    }
}
