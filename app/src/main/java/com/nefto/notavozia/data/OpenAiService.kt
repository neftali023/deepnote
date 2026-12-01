package com.nefto.notavozia.data

import com.google.gson.annotations.SerializedName
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import java.util.concurrent.TimeUnit

// ---------- Transcripción: gpt-transcribe ----------
// Modelo configurable: gpt-transcribe es el reemplazo actual de OpenAI para
// archivos de audio. whisper-1 se retira de la API el 26 feb 2027, no usarlo.

/** Modelo de transcripción de audio (configurable en un solo lugar). */
const val TRANSCRIPTION_MODEL = "gpt-transcribe"

data class TranscriptionResponse(
    @SerializedName("text") val text: String = ""
)

// ---------- Chat Completions: resumen ----------

data class ChatMessage(
    @SerializedName("role") val role: String,
    @SerializedName("content") val content: String
)

data class ChatRequest(
    @SerializedName("model") val model: String = "gpt-4o-mini",
    @SerializedName("messages") val messages: List<ChatMessage>,
    @SerializedName("temperature") val temperature: Double = 0.3
)

data class ChatChoice(
    @SerializedName("message") val message: ChatMessage?
)

data class ChatResponse(
    @SerializedName("choices") val choices: List<ChatChoice> = emptyList()
)

/** Resultado estructurado del resumen (6 secciones). */
data class SummaryResult(
    val summary: String,
    val keyPoints: List<String>,
    val decisions: List<String>,
    val actionItems: List<String>,
    val pendingItems: List<String> = emptyList(),
    val organization: List<String> = emptyList()
)

interface OpenAiApi {
    @Multipart
    @POST("v1/audio/transcriptions")
    suspend fun transcribe(
        @Header("Authorization") auth: String,
        @Part file: MultipartBody.Part,
        @Part("model") model: RequestBody,
        @Part("language") language: RequestBody,
        @Part("response_format") format: RequestBody
    ): TranscriptionResponse

    @POST("v1/chat/completions")
    suspend fun chat(
        @Header("Authorization") auth: String,
        @Body request: ChatRequest
    ): ChatResponse
}

class OpenAiService(apiKey: String) {

    private val api: OpenAiApi by lazy {
        val client = OkHttpClient.Builder()
            .connectTimeout(60, TimeUnit.SECONDS)
            .readTimeout(300, TimeUnit.SECONDS)
            .writeTimeout(300, TimeUnit.SECONDS)
            .build()
        Retrofit.Builder()
            .baseUrl("https://api.openai.com/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(OpenAiApi::class.java)
    }

    private val auth = "Bearer $apiKey"

    /** Transcribe un archivo de audio con gpt-transcribe, idioma español. Un 401/403 se convierte en InvalidApiKeyException y un 429 se clasifica en límite diario o por minuto (RateLimitClassifier). */
    suspend fun transcribeAudio(filePart: MultipartBody.Part): String {
        return try {
            val model = RequestBody.create(MultipartBody.FORM, TRANSCRIPTION_MODEL)
            val language = RequestBody.create(MultipartBody.FORM, "es")
            val format = RequestBody.create(MultipartBody.FORM, "json")
            api.transcribe(auth, filePart, model, language, format).text.trim()
        } catch (e: HttpException) {
            throw RateLimitClassifier.fromHttpException(e)
        }
    }

    /** Resume una transcripción en 6 secciones: resumen, puntos clave, decisiones, tareas, pendientes y organización. Un 401/403 se convierte en InvalidApiKeyException y un 429 se clasifica en límite diario o por minuto (RateLimitClassifier). */
    suspend fun summarize(transcript: String, withSpeakers: Boolean = false): SummaryResult {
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
        val response = try {
            api.chat(
                auth,
                ChatRequest(
                    messages = listOf(
                        ChatMessage("system", "Resumes transcripciones de audio en español de forma clara y breve."),
                        ChatMessage("user", prompt)
                    )
                )
            )
        } catch (e: HttpException) {
            throw RateLimitClassifier.fromHttpException(e)
        }
        val content = response.choices.firstOrNull()?.message?.content.orEmpty()
        return parseSummary(content)
    }

    /** Extrae las 6 secciones del texto que devuelve el modelo. Las notas viejas sin PENDIENTES u ORGANIZACIÓN devuelven listas vacías. */
    internal fun parseSummary(content: String): SummaryResult {
        fun section(header: String, nextHeaders: List<String>): String {
            val start = content.indexOf(header)
            if (start < 0) return ""
            val bodyStart = start + header.length
            val end = nextHeaders
                .mapNotNull { h -> content.indexOf(h, bodyStart).takeIf { it >= 0 } }
                .minOrNull() ?: content.length
            return content.substring(bodyStart, end).trim()
        }
        fun bullets(text: String): List<String> = text.lines()
            .map { it.trim().removePrefix("-").removePrefix("•").trim() }
            .filter { it.isNotEmpty() && !it.equals("Ninguna", ignoreCase = true) }

        val summary = section("RESUMEN:", listOf("PUNTOS CLAVE:"))
        val keyPoints = bullets(section("PUNTOS CLAVE:", listOf("DECISIONES:", "TAREAS:", "PENDIENTES:", "ORGANIZACIÓN:")))
        val decisions = bullets(section("DECISIONES:", listOf("TAREAS:", "PENDIENTES:", "ORGANIZACIÓN:")))
        val actions = bullets(section("TAREAS:", listOf("PENDIENTES:", "ORGANIZACIÓN:")))
        val pending = bullets(section("PENDIENTES:", listOf("ORGANIZACIÓN:")))
        val organization = bullets(section("ORGANIZACIÓN:", emptyList()))
        return SummaryResult(
            summary = summary.ifBlank { content.take(500) },
            keyPoints = keyPoints,
            decisions = decisions,
            actionItems = actions,
            pendingItems = pending,
            organization = organization
        )
    }
}
