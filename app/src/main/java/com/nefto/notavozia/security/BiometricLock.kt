package com.nefto.notavozia.security

import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/**
 * Bloqueo con huella de DeepNote.
 *
 * BiometricPrompt necesita una FragmentActivity (usa fragments por dentro),
 * por eso MainActivity extiende FragmentActivity. Solo se usa huella
 * (BIOMETRIC_STRONG): no se acepta el PIN/patrón del sistema como
 * alternativa, para que el desbloqueo sea siempre con la huella.
 */

/** True si el teléfono tiene huella (u otro biométrico fuerte) configurada y lista. */
fun isBiometricAvailable(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(
        BiometricManager.Authenticators.BIOMETRIC_STRONG
    ) == BiometricManager.BIOMETRIC_SUCCESS

/**
 * Muestra el diálogo del sistema para pedir la huella.
 * [onSuccess] solo se llama si la huella es correcta; al cancelar o si
 * falla, se llama a [onDismissed] y la app sigue bloqueada, para que el
 * usuario pueda volver a intentarlo con el botón "Desbloquear".
 */
fun showBiometricPrompt(
    activity: FragmentActivity,
    onSuccess: () -> Unit,
    onDismissed: () -> Unit
) {
    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(
                result: BiometricPrompt.AuthenticationResult
            ) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                // Cancelado por el usuario, botón negativo o error del
                // sensor: la app queda bloqueada hasta reintentarlo.
                onDismissed()
            }
            // onAuthenticationFailed (huella no reconocida) no hace nada:
            // el diálogo del sistema ya permite reintentarlo solo.
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Desbloquear DeepNote")
        .setSubtitle("Confirma tu huella para ver tus notas")
        .setNegativeButtonText("Cancelar")
        .build()
    prompt.authenticate(info)
}
