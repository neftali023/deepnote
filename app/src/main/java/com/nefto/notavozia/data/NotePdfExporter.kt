package com.nefto.notavozia.data

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream

/**
 * Exporta una nota a PDF con android.graphics.pdf.PdfDocument, sin
 * librerías nuevas: título, fecha, categoría, resumen, puntos clave,
 * decisiones, tareas, pendientes, organización y transcripción.
 * El texto se corta en líneas por ancho de página y se pagina solo.
 */
object NotePdfExporter {

    private const val PAGE_WIDTH = 595   // A4 en puntos
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 44f
    private const val CONTENT_WIDTH = PAGE_WIDTH - 2 * MARGIN

    private class Writer(private val pdf: PdfDocument) {
        private var pageNumber = 0
        private var page: PdfDocument.Page? = null
        private var canvas: Canvas? = null
        private var y = MARGIN

        private val titlePaint = Paint().apply {
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        private val headingPaint = Paint().apply {
            textSize = 14f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            isAntiAlias = true
        }
        private val bodyPaint = Paint().apply {
            textSize = 12f
            isAntiAlias = true
        }
        private val smallPaint = Paint().apply {
            textSize = 11f
            isAntiAlias = true
        }
        private val linePaint = Paint().apply {
            color = android.graphics.Color.LTGRAY
            strokeWidth = 1f
            isAntiAlias = true
        }

        init {
            newPage()
        }

        private fun newPage() {
            page?.let { pdf.finishPage(it) }
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            page = pdf.startPage(info)
            canvas = page?.canvas
            y = MARGIN
        }

        /** Cambia de página si no caben [lines] líneas de [lineHeight]. */
        private fun ensureSpace(lines: Int, lineHeight: Float) {
            if (y + lines * lineHeight > PAGE_HEIGHT - MARGIN) newPage()
        }

        /** Corta el texto en líneas que quepan en el ancho del contenido. */
        private fun wrap(text: String, paint: Paint): List<String> {
            val lines = mutableListOf<String>()
            for (raw in text.lines()) {
                var rest = raw
                if (rest.isBlank()) {
                    lines.add("")
                    continue
                }
                while (rest.isNotEmpty()) {
                    val count = paint.breakText(rest, true, CONTENT_WIDTH, null)
                    if (count <= 0) break
                    lines.add(rest.substring(0, count))
                    rest = rest.substring(count).trimStart()
                }
            }
            return lines
        }

        fun drawTitle(text: String) {
            val lines = wrap(text, titlePaint)
            ensureSpace(lines.size + 1, 26f)
            for (line in lines) {
                canvas?.drawText(line, MARGIN, y, titlePaint)
                y += 26f
            }
            y += 6f
        }

        fun drawSmall(text: String) {
            val lines = wrap(text, smallPaint)
            ensureSpace(lines.size + 1, 16f)
            for (line in lines) {
                canvas?.drawText(line, MARGIN, y, smallPaint)
                y += 16f
            }
            y += 4f
        }

        /** Una sección con título y cuerpo; las líneas ya vienen una por línea. */
        fun drawSection(title: String, body: String, bullets: Boolean) {
            if (body.isBlank()) return
            val lines = mutableListOf<String>()
            for (raw in body.lines()) {
                val clean = raw.trim()
                    .removePrefix("- ").removePrefix("• ").removePrefix("* ")
                if (clean.isBlank()) continue
                lines += wrap(if (bullets) "• $clean" else clean, bodyPaint)
            }
            if (lines.isEmpty()) return
            ensureSpace(lines.size + 2, 17f)
            y += 8f
            canvas?.drawText(title, MARGIN, y, headingPaint)
            y += 20f
            for (line in lines) {
                ensureSpace(1, 17f)
                canvas?.drawText(line, MARGIN, y, bodyPaint)
                y += 17f
            }
        }

        /** Línea horizontal fina para separar una nota de la siguiente. */
        fun drawSeparator() {
            ensureSpace(2, 17f)
            y += 8f
            canvas?.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, linePaint)
            y += 16f
        }

        /** Una nota completa: título, fecha, categoría y sus secciones. */
        fun drawNote(note: Note) {
            drawTitle(note.title)
            val date = java.text.SimpleDateFormat(
                "d 'de' MMMM 'de' yyyy, HH:mm",
                java.util.Locale("es", "MX")
            ).format(java.util.Date(note.createdAt))
            drawSmall("$date  ·  Categoría: ${note.category}")
            if (note.tags.isNotBlank()) {
                drawSmall("Etiquetas: ${note.tags}")
            }
            drawSection("RESUMEN", note.summary, bullets = false)
            drawSection("PUNTOS CLAVE", note.keyPoints, bullets = true)
            drawSection("DECISIONES", note.decisions, bullets = true)
            drawSection("TAREAS", note.actionItems, bullets = true)
            drawSection("PENDIENTES", note.pendingItems, bullets = true)
            drawSection("ORGANIZACIÓN", note.organization, bullets = true)
            drawSection("TRANSCRIPCIÓN", note.transcript, bullets = false)
        }

        fun finish() {
            page?.let { pdf.finishPage(it) }
            page = null
        }
    }

    /** Escribe el PDF de la nota en [out]. No cierra el flujo. */
    fun exportPdf(note: Note, out: OutputStream) {
        val pdf = PdfDocument()
        try {
            val writer = Writer(pdf)
            writer.drawNote(note)
            writer.finish()
            pdf.writeTo(out)
        } finally {
            pdf.close()
        }
    }

    /**
     * Escribe UN solo PDF con todas las notas (título, fecha, categoría,
     * resumen y transcripción de cada una), con el mismo estilo y la misma
     * paginación que el PDF de una nota. Las notas vienen ya ordenadas
     * (las más recientes arriba) y se separan con una línea. No cierra [out].
     */
    fun exportAllPdf(notes: List<Note>, out: OutputStream) {
        val pdf = PdfDocument()
        try {
            val writer = Writer(pdf)
            writer.drawTitle("Todas mis notas — DeepNote")
            val today = java.text.SimpleDateFormat(
                "d 'de' MMMM 'de' yyyy",
                java.util.Locale("es", "MX")
            ).format(java.util.Date())
            writer.drawSmall(
                "${notes.size} ${if (notes.size == 1) "nota" else "notas"}" +
                    "  ·  Exportado el $today"
            )
            if (notes.isEmpty()) {
                writer.drawSmall("No hay notas para exportar.")
            }
            notes.forEachIndexed { index, note ->
                if (index > 0) writer.drawSeparator()
                writer.drawNote(note)
            }
            writer.finish()
            pdf.writeTo(out)
        } finally {
            pdf.close()
        }
    }
}
