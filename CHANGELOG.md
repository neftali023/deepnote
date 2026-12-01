# Historial de versiones — DeepNote

## 1.13.0 — 30 de noviembre de 2026
- Notas personales: tercera pestaña "Personal" con dictado en vivo y clasificación automática en Tarea, Lista o Idea.
- Tareas del resumen con check y recordatorio con alarma y notificación que abre la nota.
- Editar la transcripción a mano, leer el resumen en voz alta y enviar la nota directo por WhatsApp.
- Sincronización automática del respaldo en Google Drive y exportar todas las notas en un solo PDF.

## 1.12.3 — 30 de noviembre de 2026
- Se quitó el icono DN de la barra superior; el botón de importar audio bajó al final de Mi audio; la papelera ahora es un icono pequeño junto al engrane, solo en Mi audio.

## 1.12.2 — 30 de noviembre de 2026
- Corrección de compilación: en la estimación de transcripción se usaba `ApiKeyStore.AiProviders` y `AiProviders` es un objeto independiente, no está dentro de `ApiKeyStore`.

## 1.12.1 — 30 de noviembre de 2026
- Corrección de compilación: faltaba el import de `border` en la lista de notas (efecto cristal del estado vacío).

## 1.12.0 — 30 de noviembre de 2026
- Que no se pierda nada: recuperación de grabaciones incompletas al abrir la app; papelera con Restaurar y Eliminar para siempre (se eliminan solas a los 30 días) y Deshacer al borrar; aviso si quedan menos de 100 MB libres antes de grabar.
- Que no falle la IA: mensaje claro si la clave es inválida o caducó ("La clave de IA es inválida o caducó. Revísala en Ajustes."); si el modelo de personas no está disponible, se transcribe normal y se avisa en el texto; estimación de duración y costo antes de transcribir.
- Que sea más fácil de usar: la búsqueda ya encontraba texto dentro de la transcripción y el resumen; widget en la pantalla principal para grabar con un toque; bloqueo con huella en Ajustes.
- Rediseño visual estilo iOS: cristal, títulos grandes, barra flotante y listas agrupadas.
- Orientación fija en vertical.

## 1.11.3 — 30 de noviembre de 2026
- Corrección de compilación: faltaba el import del icono de calendario (`Event`) en el detalle de la nota.

## 1.11.2 — 30 de noviembre de 2026
- Fondo negro OLED en toda la app (negro puro #000000), siempre, aunque el teléfono esté en modo claro. Botones y acentos siguen en violeta #5B2EE5 y el botón de grabar sigue en rojo.

## 1.11.1 — 30 de noviembre de 2026
- Nuevo nombre: la app ahora se llama DeepNote (solo cambia el nombre visible; el paquete sigue siendo el mismo).

## 1.11.0 — 30 de noviembre de 2026
- Categorías nuevas: solo Reunión, Personal y Llamada ("Estándar" pasa a ser Personal y "Música" pasa a ser Llamada; las notas viejas se migran solas).
- La diarización ahora la decide la categoría: Reunión y Llamada siempre dividen a las personas; Personal nunca. Ya no hay interruptor.
- El selector de categoría en Grabar se puede cambiar incluso mientras se graba; la categoría al detener es la que se guarda y la que decide la diarización.
- "Importar audio" se movió de Grabar a la parte superior de "Mis notas" (mismo flujo: se importa y se procesa con IA con la categoría seleccionada, por defecto Personal).

## 1.10.5 — 30 de noviembre de 2026
- La identificación de personas ahora siempre está activada y se quitó el interruptor para desactivarla (de Grabar y del detalle).

## 1.10.4 — 30 de noviembre de 2026
- Corrección de diarización: el modelo gemini-3.5-transcribe puede devolver la transcripción en el campo `audioTranscription` en vez de en `text`, y esas etiquetas se perdían; ahora se lee también ese campo. Además, el interruptor "Identificar personas" ahora también está en el detalle de la nota, junto al botón "Transcribir con IA" (antes solo estaba en Grabar y venía apagado por defecto).

## 1.10.3 — 30 de noviembre de 2026
- Corrección: en RecordViewModel faltaba el import de ApiKeyStore ("Unresolved reference 'ApiKeyStore'").

## 1.10.2 — 30 de noviembre de 2026
- Corrección: BuildConfig no se generaba (faltaba `buildConfig = true` en build.gradle.kts) y el smart cast de `lastBackupMs` fallaba en Ajustes.

## 1.10.1 — 30 de noviembre de 2026
- Corrección: en Note.kt sobraba un `>` en `getAll(): List<Note>>` y no compilaba ("Expecting member declaration").

## 1.10.0 — 30 de noviembre de 2026
- Para que no se pierda nada: grabación con servicio en primer plano (sigue con la pantalla apagada, con notificación y botón Detener), reintento automático de transcripción hasta 3 veces si falla la red o el límite por minuto, y respaldo automático local después de cada nota transcrita (restaurable desde Ajustes).
- Para organizarte: fijar notas (van arriba en la lista), etiquetas con filtro en la lista, y tarjeta de estadísticas (notas, horas de audio y notas con resumen de IA). Los recordatorios se siguen cubriendo con el botón de calendario de cada tarea.
- Para compartir: botón Compartir (texto), Exportar PDF y velocidad de reproducción 1x / 1.5x / 2x en el audio.

## 1.9.1 — 30 de noviembre de 2026
- Corrección: el botón de calendario de las tareas no compilaba (EXTRA_EVENT_BEGIN_TIME/END_TIME van en CalendarContract, no en CalendarContract.Events).

## 1.9.0 — 30 de noviembre de 2026
- Identificación de personas (Persona 1, 2, 3) con Gemini 3.5 Transcribe, sin nombres.

## 1.8.1 — 30 de noviembre de 2026
- Resumen con IA ampliado: ahora distingue Tareas, Pendientes y Organización.
- Cada tarea tiene un botón de calendario para crear el evento en el calendario del teléfono.
- Proveedor Gemini gratis (gemini-3.5-flash-lite) como alternativa a OpenAI.
- Claves de API bloqueadas por seguridad: una vez guardadas no se pueden ver, solo borrar.
- Grabación en calidad media (AAC, 64 kbps) con notas de hasta 2 horas, transcritas por segmentos.
- Botón rojo de grabar 25% más pequeño.
- Aviso claro cuando se alcanza el límite diario gratis (error 429).
- Crédito: Desarrollada por Nefto.

## 1.0.0 — 28 de noviembre de 2026
- Primera versión: grabación de voz, importación de audios y dictado en vivo.
- Transcripción con IA (OpenAI) y resumen en puntos clave, decisiones y tareas.
- Búsqueda de notas, reproducción de audio y exportación como TXT.
- Clave de API guardada cifrada solo en el teléfono.
