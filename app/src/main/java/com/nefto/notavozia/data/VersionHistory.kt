package com.nefto.notavozia.data

/** Una entrada del historial de versiones que se muestra en Ajustes. */
data class VersionEntry(
    val version: String,
    val date: String,
    val changes: List<String>
)

/**
 * Historial de versiones de NotaVoz IA, de la más reciente a la más antigua.
 * Es la misma información que CHANGELOG.md en la raíz del proyecto; si se
 * añade una versión, hay que actualizar los dos archivos.
 */
object VersionHistory {
    val ENTRIES = listOf(
        VersionEntry(
            version = "1.13.0",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Notas personales: pestaña Personal con dictado y clasificación en Tarea, Lista o Idea",
                "Tareas del resumen con check y recordatorio con alarma",
                "Editar la transcripción, leer el resumen en voz alta y enviar por WhatsApp",
                "Sincronización automática en Google Drive y exportar todas las notas en un PDF"
            )
        ),
        VersionEntry(
            version = "1.12.3",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Sin icono DN en la barra superior; importar audio al final de Mi audio; papelera como icono pequeño junto al engrane, solo en Mi audio"
            )
        ),
        VersionEntry(
            version = "1.12.2",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Corrección de compilación: referencia incorrecta a AiProviders en la estimación de transcripción"
            )
        ),
        VersionEntry(
            version = "1.12.1",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Corrección de compilación: faltaba el import de border en la lista de notas"
            )
        ),
        VersionEntry(
            version = "1.12.0",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Recuperación de grabaciones incompletas, papelera con restauración y aviso de poco espacio",
                "Clave inválida con mensaje claro, plan B si el modelo de personas no está disponible y estimación antes de transcribir",
                "Widget para grabar con un toque y bloqueo con huella",
                "Rediseño visual estilo iOS: cristal, títulos grandes, barra flotante y listas agrupadas",
                "Orientación fija en vertical"
            )
        ),
        VersionEntry(
            version = "1.11.3",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Corrección de compilación: faltaba el import del icono de calendario en el detalle de la nota"
            )
        ),
        VersionEntry(
            version = "1.11.2",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Fondo negro OLED en toda la app, botones y acentos siguen en violeta"
            )
        ),
        VersionEntry(
            version = "1.11.1",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Nuevo nombre: la app ahora se llama DeepNote"
            )
        ),
        VersionEntry(
            version = "1.11.0",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Categorías nuevas: solo Reunión, Personal y Llamada (las notas viejas se migran solas)",
                "La diarización la decide la categoría: Reunión y Llamada siempre dividen a las personas; Personal nunca",
                "El selector de categoría en Grabar se puede cambiar incluso mientras se graba",
                "\"Importar audio\" se movió de Grabar a la parte superior de \"Mis notas\""
            )
        ),
        VersionEntry(
            version = "1.10.5",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "La identificación de personas ahora siempre está activada, sin interruptor para desactivarla"
            )
        ),
        VersionEntry(
            version = "1.10.4",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Corrección de diarización: se lee también el campo audioTranscription de Gemini y el interruptor 'Identificar personas' ahora está también en el detalle de la nota"
            )
        ),
        VersionEntry(
            version = "1.10.3",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Corrección: en RecordViewModel faltaba el import de ApiKeyStore"
            )
        ),
        VersionEntry(
            version = "1.10.2",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Corrección: BuildConfig no se generaba y el smart cast de lastBackupMs fallaba en Ajustes"
            )
        ),
        VersionEntry(
            version = "1.10.1",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Corrección: en Note.kt sobraba un '>' en getAll() y no compilaba"
            )
        ),
        VersionEntry(
            version = "1.10.0",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Grabación con servicio en primer plano: sigue con la pantalla apagada, con notificación y botón Detener",
                "Reintento automático de transcripción hasta 3 veces si falla la red o el límite por minuto",
                "Respaldo automático local después de cada nota transcrita, restaurable desde Ajustes",
                "Fijar notas (van arriba en la lista) y etiquetas con filtro en la lista",
                "Tarjeta de estadísticas: notas, horas de audio y notas con resumen de IA",
                "Compartir nota, exportar PDF y velocidad de audio 1x / 1.5x / 2x"
            )
        ),
        VersionEntry(
            version = "1.9.1",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Corrección: el botón de calendario de las tareas no compilaba (EXTRA_EVENT_BEGIN_TIME/END_TIME van en CalendarContract, no en CalendarContract.Events)"
            )
        ),
        VersionEntry(
            version = "1.9.0",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Identificación de personas (Persona 1, 2, 3) con Gemini 3.5 Transcribe, sin nombres"
            )
        ),
        VersionEntry(
            version = "1.8.1",
            date = "30 de noviembre de 2026",
            changes = listOf(
                "Resumen con IA ampliado: ahora distingue Tareas, Pendientes y Organización",
                "Cada tarea tiene un botón de calendario para crear el evento en el calendario del teléfono",
                "Proveedor Gemini gratis (gemini-3.5-flash-lite) como alternativa a OpenAI",
                "Claves de API bloqueadas por seguridad: una vez guardadas no se pueden ver, solo borrar",
                "Grabación en calidad media (AAC, 64 kbps) con notas de hasta 2 horas, transcritas por segmentos",
                "Botón rojo de grabar 25% más pequeño",
                "Aviso claro cuando se alcanza el límite diario gratis (error 429)",
                "Crédito: Desarrollada por Nefto"
            )
        ),
        VersionEntry(
            version = "1.0.0",
            date = "28 de noviembre de 2026",
            changes = listOf(
                "Primera versión: grabación de voz, importación de audios y dictado en vivo",
                "Transcripción con IA (OpenAI) y resumen en puntos clave, decisiones y tareas",
                "Búsqueda de notas, reproducción de audio y exportación como TXT",
                "Clave de API guardada cifrada solo en el teléfono"
            )
        )
    )
}
