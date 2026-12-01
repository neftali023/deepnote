package com.nefto.notavozia.data

import android.util.Base64
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.File
import java.util.concurrent.TimeUnit

// ---------- Gemini (Google AI Studio, nivel gratuito) ----------
// Modelo configurable en un solo lugar. gemini-2.5-flash YA NO funciona con
// claves nuevas: Google lo retiró para nuevos usuarios y devuelve HTTP 404
// (verificado nov 2026). Su reemplazo oficial es gemini-3.5-flash-lite.
// Si este también se retira, cambia solo esta constante.
/** Modelo de Gemini usado para transcribir y resumir (configurable). */
const val GEMINI_MODEL = "gemini-3.5-flash-lite"

/** Modelo de respaldo si el principal devuelve 404 (modelo retirado). */
private const val GEMINI_FALLBACK_MODEL = "gemini-3.5-flash"

/**
 * Modelo dedicado de transcripción con diarización (identificar personas).
 * Se llama por REST como los demás modelos de Gemini, pero con
 * `audioTranscriptionConfig` (idioma + diarization: true). Soporta hasta
 * 8 hablantes y hasta 1 hora por petición (30 minutos con diarización
 * activa, según la documentación de Google). Su cuota gratis es MUCHO
 * menor que la de gemini-3.5-flash-lite (unas 25 llamadas/día y 2 por
 * minuto, según un wrapper verificado): por eso la identificación de
 * personas es opcional y viene apagada por defecto.
 */
const val GEMINI_TRANSCRIBE_MODEL = "gemini-3.5-transcribe"

// El audio se envía como inlineData base64; Gemini acepta hasta 20 MB por
// ese medio. Los audios largos se dividen antes en segmentos de 15 minutos
// (AudioChunker, en NotesRepository), así que este límite solo protege a
// cada segmento individual.
private const val MAX_INLINE_AUDIO_BYTES = 20L * 1024 * 1024

data class GeminiInlineData(
    @SerializedName("mimeType") val mimeType: String,
    @SerializedName("data") val data: String
)

data class GeminiPart(
    @SerializedName("text") val text: String? = null,
    @SerializedName("inlineData") val inlineData: GeminiInlineData? = null,
    // El modelo gemini-3.5-transcribe puede devolver la transcripción con
    // diarización en este campo en vez de en "text": si no se lee, las
    // etiquetas de persona se pierden aunque el modelo sí las haya dado.
    @SerializedName("audioTranscription") val audioTranscription: JsonElement? = null
)

data class GeminiContent(
    @SerializedName("parts") val parts: List<GeminiPart>
)

data class GeminiAudioTranscriptionConfig(
    @SerializedName("languageCodes") val languageCodes: List<String> = listOf("es-MX"),
    @SerializedName("diarization") val diarization: Boolean = true
)

data class GeminiGenerationConfig(
    @SerializedName("temperature") val temperature: Double = 0.3,
    @SerializedName("audioTranscriptionConfig") val audioTranscriptionConfig: GeminiAudioTranscriptionConfig? = null
)

data class GeminiRequest(
    @SerializedName("contents") val contents: List<GeminiContent>,
    @SerializedName("generationConfig") val generationConfig: GeminiGenerationConfig? = null
)

data class GeminiCandidate(
    @SerializedName("content") val content: GeminiContent?,
    @SerializedName("finishReason") val finishReason: String? = null
)

data class GeminiResponse(
    @SerializedName("candidates") val candidates: List<GeminiCandidate> = emptyList()
) {
    fun text(): String =
        candidates.firstOrNull()?.content?.parts
            ?.mapNotNull { part ->
                part.text ?: part.audioTranscription?.let { extractAudioTranscription(it) }
            }?.joinToString("")?.trim().orEmpty()
}

/**
 * Saca el texto de un campo "audioTranscription" del modelo de
 * transcripción: puede venir como texto directo, como objeto con
 * "transcription"/"text", o como lista de segmentos con hablante y texto
 * (en ese caso se reconstruye como "[Speaker N]: texto").
 */
private fun extractAudioTranscription(element: JsonElement): String? {
    when (element) {
        is JsonPrimitive -> if (element.isString) return element.asString
        is JsonObject -> {
            val direct = element.get("transcription") ?: element.get("text")
            if (direct is JsonPrimitive && direct.isString) return direct.asString
            val segments = element.get("utterances") ?: element.get("segments")
            if (segments is JsonArray) {
                val lines = segments.mapNotNull { item ->
                    if (item !is JsonObject) return@mapNotNull null
                    val speaker = (item.get("speaker") ?: item.get("speakerLabel")
                        ?: item.get("speakerId"))?.let { (it as? JsonPrimitive)?.asString }
                    val text = (item.get("transcription") ?: item.get("text"))
                        ?.let { (it as? JsonPrimitive)?.asString }?.trim().orEmpty()
                    if (text.isBlank()) null
                    else if (speaker.isNullOrBlank()) text else "[$speaker]: $text"
                }
                if (lines.isNotEmpty()) return lines.joinToString("\n")
            }
            val joined = element.entrySet()
                .mapNotNull { extractAudioTranscription(it.value) }
                .filter { it.isNotBlank() }.joinToString("\n")
            return joined.ifBlank { null }
        }
        is JsonArray -> {
            val joined = element.mapNotNull { extractAudioTranscription(it) }
                .filter { it.isNotBlank() }.joinToString("\n")
            return joined.ifBlank { null }
        }
        else -> return null
    }
    return null
}

interface GeminiApi {
    @POST("v1beta/models/{model}:generateContent")
    suspend fun generateContent(
        @Path("model") model: String,
        @Query("key") apiKey: String,
        @Body request: GeminiRequest
    ): GeminiResponse
}

/**
 * Transcribe y resume con Google Gemini (clave gratuita de Google AI Studio).
 * La clave se pasa como query param `key=`, que es como lo pide la API
 * de Google AI Studio; nunca se escribe en el código.
 */
class GeminiService(private val apiKey: String) {

    private val api: GeminiApi by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(300, TimeUnit.SECONDS)
            .build()
        Retrofit.Builder()
            .baseUrl("https://generativelanguage.googleapis.com/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GeminiApi::class.java)
    }

    /** Llama a generateContent; si el modelo principal devuelve 404 (retirado), reintenta una vez con el modelo de respaldo. Un 401/403 se convierte en InvalidApiKeyException y un 429 se clasifica en límite diario o por minuto (RateLimitClassifier). */
    private suspend fun generate(request: GeminiRequest): GeminiResponse {
        return try {
            try {
                api.generateContent(GEMINI_MODEL, apiKey, request)
            } catch (e: HttpException) {
                if (e.code() == 404) {
                    api.generateContent(GEMINI_FALLBACK_MODEL, apiKey, request)
                } else {
                    throw e
                }
            }
        } catch (e: HttpException) {
            throw RateLimitClassifier.fromHttpException(e)
        }
    }

    private fun mimeTypeFor(file: File): String = when (file.extension.lowercase()) {        "mp3" -> "audio/mpeg"
        "wav" -> "audio/wav"
        "m4a" -> "audio/mp4"
        else -> "audio/mp4"
    }

    /** Transcribe un archivo de audio con Gemini, en español, literal. */
    suspend fun transcribeAudio(file: File): Result<String> {
        if (!file.exists()) {
            return Result.failure(IllegalStateException("No hay archivo de audio para transcribir."))
        }
        if (file.length() > MAX_INLINE_AUDIO_BYTES) {
            return Result.failure(
                IllegalStateException(
                    "Un segmento del audio supera los 20 MB que acepta Gemini. " +
                        "Prueba con un audio más corto o cambia al proveedor OpenAI en Ajustes."
                )
            )
        }
        return try {
            val base64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            val request = GeminiRequest(
                contents = listOf(
                    GeminiContent(
                        parts = listOf(
                            GeminiPart(
                                text = "Transcribe este audio en español, palabra por palabra, " +
                                    "de forma literal. Devuelve SOLO la transcripción, sin " +
                                    "introducciones, sin resúmenes ni explicaciones."
                            ),
                            GeminiPart(
                                inlineData = GeminiInlineData(mimeTypeFor(file), base64)
                            )
                        )
                    )
                )
            )
            val text = generate(request).text()
            if (text.isBlank()) {
                Result.failure(IllegalStateException("Gemini devolvió una transcripción vacía."))
            } else {
                Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Transcribe con identificación de personas (diarización) usando el
     * modelo dedicado gemini-3.5-transcribe. Las etiquetas de hablante que
     * devuelve se normalizan a "[Persona 1]: ...", "[Persona 2]: ..." (el
     * primer hablante es Persona 1). Si la respuesta no trae etiquetas,
     * el texto se devuelve tal cual, sin inventar personas.
     *
     * Plan B ante 404: si gemini-3.5-transcribe no está disponible
     * (modelo retirado o no habilitado para la clave), se reintenta UNA
     * vez transcribiendo normal con gemini-3.5-flash-lite y se antepone
     * al texto el aviso de que no se pudo dividir a las personas; el
     * aviso viaja dentro del transcript para que también lo vea el
     * resumen. Solo en ese camino y solo ante 404. Un 401/403 se
     * convierte en InvalidApiKeyException y un 429 se clasifica en
     * límite diario o por minuto (RateLimitClassifier).
     */
    suspend fun transcribeWithDiarization(file: File): Result<String> {
        if (!file.exists()) {
            return Result.failure(IllegalStateException("No hay archivo de audio para transcribir."))
        }
        if (file.length() > MAX_INLINE_AUDIO_BYTES) {
            return Result.failure(
                IllegalStateException(
                    "Un segmento del audio supera los 20 MB que acepta Gemini. " +
                        "Prueba con un audio más corto o cambia al proveedor OpenAI en Ajustes."
                )
            )
        }
        return try {
            val base64 = Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            val request = GeminiRequest(
                contents = listOf(
                    GeminiContent(
                        parts = listOf(
                            GeminiPart(
                                text = "Transcribe este audio en español, palabra por palabra, " +
                                    "de forma literal, separando a cada persona que habla."
                            ),
                            GeminiPart(
                                inlineData = GeminiInlineData(mimeTypeFor(file), base64)
                            )
                        )
                    )
                ),
                generationConfig = GeminiGenerationConfig(
                    audioTranscriptionConfig = GeminiAudioTranscriptionConfig()
                )
            )
            val response = try {
                api.generateContent(GEMINI_TRANSCRIBE_MODEL, apiKey, request)
            } catch (e: HttpException) {
                if (e.code() == 404) {
                    // Plan B (solo ante 404): el modelo de personas no
                    // está disponible; transcribir normal una vez y
                    // avisar al inicio del propio texto.
                    return transcribeAudio(file).map { plainText ->
                        "Nota: no se pudo dividir a las personas en esta transcripción " +
                            "(modelo no disponible), se transcribió sin división.\n\n$plainText"
                    }
                }
                throw RateLimitClassifier.fromHttpException(e)
            }
            val text = normalizeSpeakerLabels(response.text())
            if (text.isBlank()) {
                Result.failure(IllegalStateException("Gemini devolvió una transcripción vacía."))
            } else {
                Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Resume una transcripción en 6 secciones: resumen, puntos clave, decisiones, tareas, pendientes y organización. */
    suspend fun summarize(transcript: String, withSpeakers: Boolean = false): Result<SummaryResult> {
        return try {
            val speakerInstruction = if (withSpeakers) {
                "\nSi la transcripción trae etiquetas [Persona N], en Tareas, Decisiones y Pendientes indica a qué persona corresponde cada punto (por ejemplo: 'Persona 2: ...').\n"
            } else {
                ""
            }
            val prompt = """
                Eres un asistente que resume notas de voz en español.
                A partir de la siguiente transcripción, responde SOLO con este formato exacto, sin texto adicional:$speakerInstruction
                RESUMEN:
                <2-4 frases con lo más importante>
                PUNTOS CLAVE:
                - <punto>
                - <punto>
                DECISIONES:
                - <decisión o "Ninguna">
                TAREAS:
                - <acción concreta, con responsable si se menciona> [<fecha y hora si se menciona, formato AAAA-MM-DD HH:MM, o "sin fecha" si no se mencionó>]
                - <tarea o "Ninguna">
                PENDIENTES:
                - <cosa que quedó abierta o por resolver, sin responsable ni fecha clara, o "Ninguna">
                ORGANIZACIÓN:
                - <cómo se organiza el trabajo: orden, prioridades, responsables o pasos siguientes, o "Ninguna">

                Reglas de clasificación: TAREAS son solo acciones concretas que alguien debe hacer; PENDIENTES son temas abiertos o por resolver, no acciones; ORGANIZACIÓN describe el orden y las prioridades, no repite las tareas.
                Cada tarea lleva al final, entre corchetes, su fecha y hora si se mencionó en el audio (formato AAAA-MM-DD HH:MM, por ejemplo [2026-12-05 10:00]); si no se mencionó ninguna fecha, escribe [sin fecha].

                Transcripción:
                $transcript
            """.trimIndent()
            val request = GeminiRequest(
                contents = listOf(
                    GeminiContent(parts = listOf(GeminiPart(text = prompt)))
                ),
                generationConfig = GeminiGenerationConfig(temperature = 0.3)
            )
            val content = generate(request).text()
            if (content.isBlank()) {
                Result.failure(IllegalStateException("Gemini devolvió un resumen vacío."))
            } else {
                // Mismo formato de 6 secciones que usa OpenAI: se reutiliza su parser.
                Result.success(OpenAiService("").parseSummary(content))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Clasifica una nota personal en un solo tipo: "Tarea", "Lista" o
     * "Idea". Pide al modelo que responda solo con una palabra; si la
     * llamada falla o la respuesta no es uno de los tres tipos, cae a
     * la clasificación por palabras clave (sin IA).
     */
    suspend fun classifyPersonalNote(texto: String): String {
        return try {
            val prompt = "Clasifica esta nota personal en una sola palabra, " +
                "sin explicaciones ni puntuación: Tarea, Lista o Idea.\n" +
                "Tarea: algo que hay que hacer (comprar, llamar, pagar…).\n" +
                "Lista: una lista de cosas (compras, pendientes, nombres…).\n" +
                "Idea: una idea o algo que se le ocurrió a la persona.\n\n" +
                "Nota: $texto"
            val request = GeminiRequest(
                contents = listOf(
                    GeminiContent(parts = listOf(GeminiPart(text = prompt)))
                ),
                generationConfig = GeminiGenerationConfig(temperature = 0.1)
            )
            val answer = generate(request).text().trim()
                .split(Regex("\\s+")).firstOrNull().orEmpty()
                .trim('.', ',', ':', ';', '"', '\'')
            when {
                answer.equals(PersonalNoteTypes.TAREA, ignoreCase = true) -> PersonalNoteTypes.TAREA
                answer.equals(PersonalNoteTypes.LISTA, ignoreCase = true) -> PersonalNoteTypes.LISTA
                answer.equals(PersonalNoteTypes.IDEA, ignoreCase = true) -> PersonalNoteTypes.IDEA
                else -> PersonalNoteTypes.classifyByKeywords(texto)
            }
        } catch (_: Exception) {
            PersonalNoteTypes.classifyByKeywords(texto)
        }
    }
}

/**
 * Normaliza las etiquetas de hablante que devuelven los modelos de
 * transcripción con diarización a un solo formato: "[Persona 1]: ...",
 * "[Persona 2]: ...". El primer hablante (Speaker 0 / spk:0) es
 * Persona 1. Cubre los formatos vistos: "Speaker 0:", "Speaker_0:",
 * "spk:0", "spk 0:", "SPEAKER-1:", "Hablante 2:" y variantes con
 * negritas (**Speaker 0:**). Las líneas que ya vienen como
 * "[Persona N]:" no se tocan. Si no hay etiquetas, el texto queda igual.
 */
fun normalizeSpeakerLabels(text: String): String {
    if (text.isBlank()) return text
    // "Speaker 0:" / "Speaker_0:" / "spk:0" / "Hablante 2:" al inicio de
    // línea o tras un salto, con o sin ** de negrita y con : o - después.
    val labelPattern = Regex(
        "(?im)(^|\\n)\\s*(?:\\*\\*)?(?:speaker|spk|hablante|persona)\\s*[-_:]?\\s*(\\d+)\\s*(?:\\*\\*)?\\s*[:\\-]"
    )
    var result = labelPattern.replace(text) { match ->
        val number = match.groupValues[2].toIntOrNull() ?: 0
        // Si ya era "Persona N", conservar el número tal cual (Persona 1
        // sigue siendo Persona 1); en los demás casos, Speaker 0 -> 1.
        val person = if (match.value.contains("persona", ignoreCase = true)) number
        else number + 1
        "${match.groupValues[1]}[Persona $person]:"
    }
    // "Speaker 0" sin dos puntos al inicio de línea (por si el modelo lo
    // devuelve así): solo si va seguido de texto en la misma línea.
    val barePattern = Regex(
        "(?im)(^|\\n)\\s*(?:\\*\\*)?(?:speaker|spk)\\s*[-_:]?\\s*(\\d+)\\s*(?:\\*\\*)?\\s+"
    )
    result = barePattern.replace(result) { match ->
        val number = match.groupValues[2].toIntOrNull() ?: 0
        "${match.groupValues[1]}[Persona ${number + 1}]: "
    }
    return result
}
