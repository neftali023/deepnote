package com.nefto.notavozia.data

import retrofit2.HttpException

/**
 * Errores de límite de uso (HTTP 429) de las APIs de IA.
 *
 * Se distinguen dos casos porque el mensaje al usuario es distinto:
 * - Límite diario: ya no se puede transcribir más hoy; hay que esperar
 *   a mañana (o cambiar de proveedor en Ajustes).
 * - Límite por minuto: basta esperar unos segundos y reintentar.
 *
 * Gemini indica el tipo en el cuerpo del error 429:
 * "GenerateRequestsPerDayPerProjectPerModel" (diario) frente a
 * "GenerateRequestsPerMinutePerProjectPerModel" (por minuto). OpenAI
 * usa el mismo patrón ("requests per day" / "per day limit" frente a
 * "per minute"). La marca viaja en la propia excepción (no depende de
 * que Retrofit conserve el cuerpo del error hasta el ViewModel).
 */
class DailyLimitException : Exception("LIMITE_DIARIO")

class PerMinuteLimitException : Exception("LIMITE_POR_MINUTO")

/**
 * Clave de IA inválida, caducada o sin permiso (HTTP 401 o 403).
 * La marca viaja en la propia excepción para que el ViewModel no dependa
 * de que el mensaje del error conserve el código o el texto de la API
 * (que no siempre llega igual).
 */
class InvalidApiKeyException : Exception("CLAVE_INVALIDA")

object RateLimitClassifier {

    /** True si el cuerpo del error 429 habla de límite diario. */
    fun isDailyLimit(body: String?): Boolean {
        val text = body.orEmpty()
        return text.contains("GenerateRequestsPerDay", ignoreCase = true) ||
            text.contains("requests per day", ignoreCase = true) ||
            text.contains("per day limit", ignoreCase = true) ||
            text.contains("daily limit", ignoreCase = true)
    }

    /** True si el cuerpo del error 429 habla de límite por minuto. */
    fun isPerMinuteLimit(body: String?): Boolean {
        val text = body.orEmpty()
        return text.contains("GenerateRequestsPerMinute", ignoreCase = true) ||
            text.contains("requests per minute", ignoreCase = true) ||
            text.contains("per minute", ignoreCase = true)
    }

    /**
     * Convierte un HttpException 401 o 403 (clave inválida, caducada o
     * sin permiso) en InvalidApiKeyException. Cualquier otro código se
     * devuelve tal cual.
     */
    fun fromAuthError(e: HttpException): Throwable =
        if (e.code() == 401 || e.code() == 403) InvalidApiKeyException() else e

    /**
     * Convierte un HttpException en la excepción que corresponde: 401/403
     * en clave inválida, 429 en la excepción de límite que corresponde.
     * Un 429 sin cuerpo que lo precise se trata como límite por minuto
     * (es el caso más común); solo el marcador diario lo convierte en
     * límite diario. Cualquier otro código se devuelve tal cual.
     */
    fun fromHttpException(e: HttpException): Throwable {
        if (e.code() == 401 || e.code() == 403) return InvalidApiKeyException()
        if (e.code() != 429) return e
        val body = try {
            e.response()?.errorBody()?.string()
        } catch (_: Exception) {
            null
        }
        return when {
            isDailyLimit(body) -> DailyLimitException()
            else -> PerMinuteLimitException()
        }
    }

    /** True si el mensaje es el marcador de clave inválida. */
    fun isInvalidApiKeyMessage(message: String?): Boolean =
        message?.contains("CLAVE_INVALIDA", ignoreCase = true) == true

    /** Clasifica por el mensaje, por si el error llega ya como texto. */
    fun isDailyMessage(message: String?): Boolean =
        message?.contains("LIMITE_DIARIO", ignoreCase = true) == true ||
            isDailyLimit(message)

    fun isPerMinuteMessage(message: String?): Boolean =
        message?.contains("LIMITE_POR_MINUTO", ignoreCase = true) == true
}
