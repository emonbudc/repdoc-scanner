package com.repdoc.scanner.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import java.io.File
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/**
 * Office viewer / converter (phase 3, 4.6). Hand-written OOXML reader —
 * a .docx/.xlsx/.pptx file is a ZIP of XML parts, so plain text can be read
 * with a pull parser and no Apache POI (the POI spike showed the build
 * passes at +7 MB, but its java.awt paths are a runtime risk on Android and
 * text-only extraction gains nothing over this reader). Limits are honest
 * and shown in the UI: text only — no images, tables-as-layout or exact
 * formatting; PPT gives slide text only, never rendered slides.
 */
object OfficeConverter {

    enum class OfficeType { DOCX, XLSX, PPTX, UNKNOWN }

    data class Section(val title: String, val text: String)
    data class OfficeDocument(val name: String, val type: OfficeType, val sections: List<Section>)

    fun detectType(fileName: String): OfficeType {
        return when {
            fileName.endsWith(".docx", ignoreCase = true) -> OfficeType.DOCX
            fileName.endsWith(".xlsx", ignoreCase = true) -> OfficeType.XLSX
            fileName.endsWith(".pptx", ignoreCase = true) -> OfficeType.PPTX
            else -> OfficeType.UNKNOWN
        }
    }

    /** Reads the text of an office file. Null when the file cannot be opened or parsed. */
    fun extract(context: Context, uri: Uri, displayName: String): OfficeDocument? {
        val type = detectType(displayName)
        if (type == OfficeType.UNKNOWN) return null
        return runCatching {
            val temp = copyToTemp(context, uri) ?: return null
            try {
                ZipFile(temp).use { zip ->
                    val sections = when (type) {
                        OfficeType.DOCX -> extractDocx(zip)
                        OfficeType.XLSX -> extractXlsx(zip)
                        OfficeType.PPTX -> extractPptx(zip)
                        OfficeType.UNKNOWN -> emptyList()
                    }
                    if (sections.isEmpty()) return null
                    OfficeDocument(displayName, type, sections)
                }
            } finally {
                temp.delete()
            }
        }.getOrNull()
    }

    /** Renders the extracted text as a PDF (plain paragraphs on white A4 pages). */
    fun toPdf(context: Context, uri: Uri, displayName: String, output: File): Boolean {
        val doc = extract(context, uri, displayName) ?: return false
        val fullText = buildString {
            doc.sections.forEach { section ->
                append(section.title)
                append('\n')
                append(section.text)
                append("\n\n")
            }
        }.trim()
        if (fullText.isBlank()) return false
        val pages = renderTextPages(fullText)
        return try {
            PdfTools.createPdf(pages, output)
        } finally {
            pages.forEach { it.recycle() }
        }
    }

    // ---- .docx: word/document.xml — paragraphs of <w:t> runs ----

    private fun extractDocx(zip: ZipFile): List<Section> {
        val entry = zip.getEntry("word/document.xml") ?: return emptyList()
        val paragraphs = ArrayList<String>()
        zip.getInputStream(entry).use { stream ->
            val parser = newParser(stream)
            var current = StringBuilder()
            var inParagraph = false
            var event = parser.eventType
            while (event != XmlPullParser.END_DOCUMENT) {
                val name = parser.name ?: ""
                when (event) {
                    XmlPullParser.START_TAG -> {
                        if (name.endsWith("p") && !inParagraph) {
                            inParagraph = true
                            current = StringBuilder()
                        } else if (name.endsWith("tab") && inParagraph) {
                            current.append(' ')
                        } else if (name.endsWith("br") && inParagraph) {
                            current.append('\n')
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inParagraph) current.append(parser.text)
                    }
                    XmlPullParser.END_TAG -> {
                        if (name.endsWith("p") && inParagraph) {
                            inParagraph = false
                            paragraphs.add(current.toString())
                        }
                    }
                }
                event = parser.next()
            }
        }
        val text = paragraphs.joinToString("\n").trim()
        return if (text.isBlank()) emptyList() else listOf(Section("Document", text))
    }

    // ---- .xlsx: sharedStrings.xml + xl/worksheets/sheetN.xml ----

    private fun extractXlsx(zip: ZipFile): List<Section> {
        val sharedStrings = ArrayList<String>()
        zip.getEntry("xl/sharedStrings.xml")?.let { entry ->
            zip.getInputStream(entry).use { stream ->
                val parser = newParser(stream)
                var current = StringBuilder()
                var inString = false
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val name = parser.name ?: ""
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            if (name.endsWith("si")) {
                                inString = true
                                current = StringBuilder()
                            }
                        }
                        XmlPullParser.TEXT -> {
                            if (inString) current.append(parser.text)
                        }
                        XmlPullParser.END_TAG -> {
                            if (name.endsWith("si")) {
                                inString = false
                                sharedStrings.add(current.toString())
                            }
                        }
                    }
                    event = parser.next()
                }
            }
        }
        val sections = ArrayList<Section>()
        val sheetNames = zip.entries().toList()
            .mapNotNull { it.name }
            .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
            .sorted()
        sheetNames.forEachIndexed { sheetIndex, sheetPath ->
            val rows = ArrayList<String>()
            zip.getInputStream(zip.getEntry(sheetPath)).use { stream ->
                val parser = newParser(stream)
                var currentRow = ArrayList<String>()
                var inRow = false
                var cellType: String? = null
                var cellValue = StringBuilder()
                var inValue = false
                var inInline = false
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val name = parser.name ?: ""
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            when {
                                name.endsWith("row") -> {
                                    inRow = true
                                    currentRow = ArrayList()
                                }
                                name.endsWith("c") -> {
                                    cellType = parser.getAttributeValue(null, "t")
                                    cellValue = StringBuilder()
                                }
                                name.endsWith("v") -> inValue = true
                                name.endsWith("is") -> inInline = true
                            }
                        }
                        XmlPullParser.TEXT -> {
                            if (inValue || inInline) cellValue.append(parser.text)
                        }
                        XmlPullParser.END_TAG -> {
                            when {
                                name.endsWith("v") -> inValue = false
                                name.endsWith("is") -> inInline = false
                                name.endsWith("c") -> {
                                    val value = when (cellType) {
                                        "s" -> cellValue.toString().toIntOrNull()
                                            ?.let { sharedStrings.getOrNull(it) } ?: ""
                                        else -> cellValue.toString()
                                    }
                                    currentRow.add(value)
                                }
                                name.endsWith("row") -> {
                                    inRow = false
                                    if (currentRow.any { it.isNotBlank() }) {
                                        rows.add(currentRow.joinToString("  "))
                                    }
                                }
                            }
                        }
                    }
                    event = parser.next()
                }
            }
            val text = rows.joinToString("\n").trim()
            if (text.isNotBlank()) {
                sections.add(Section("Sheet ${sheetIndex + 1}", text))
            }
        }
        return sections
    }

    // ---- .pptx: ppt/slides/slideN.xml — text runs only, no rendering ----

    private fun extractPptx(zip: ZipFile): List<Section> {
        val slidePaths = zip.entries().toList()
            .mapNotNull { it.name }
            .filter { it.startsWith("ppt/slides/slide") && it.endsWith(".xml") }
            .sorted()
        val sections = ArrayList<Section>()
        slidePaths.forEachIndexed { slideIndex, slidePath ->
            val lines = ArrayList<String>()
            zip.getInputStream(zip.getEntry(slidePath)).use { stream ->
                val parser = newParser(stream)
                var current = StringBuilder()
                var inParagraph = false
                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    val name = parser.name ?: ""
                    when (event) {
                        XmlPullParser.START_TAG -> {
                            if (name == "a:p") {
                                inParagraph = true
                                current = StringBuilder()
                            }
                        }
                        XmlPullParser.TEXT -> {
                            if (inParagraph) current.append(parser.text)
                        }
                        XmlPullParser.END_TAG -> {
                            if (name == "a:p") {
                                inParagraph = false
                                val line = current.toString().trim()
                                if (line.isNotBlank()) lines.add(line)
                            }
                        }
                    }
                    event = parser.next()
                }
            }
            val text = lines.joinToString("\n").trim()
            if (text.isNotBlank()) {
                sections.add(Section("Slide ${slideIndex + 1}", text))
            }
        }
        return sections
    }

    // ---- helpers ----

    private fun copyToTemp(context: Context, uri: Uri): File? {
        return runCatching {
            val temp = File(context.cacheDir, "office_${System.currentTimeMillis()}.tmp")
            context.contentResolver.openInputStream(uri)?.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            if (temp.isFile && temp.length() > 0) temp else null
        }.getOrNull()
    }

    private fun newParser(stream: java.io.InputStream): XmlPullParser {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = false
        val parser = factory.newPullParser()
        parser.setInput(stream, "UTF-8")
        return parser
    }

    /** Word-wraps plain text onto white A4 pages (150 dpi) for PDF export. */
    private fun renderTextPages(text: String): List<Bitmap> {
        val pageWidth = 1240
        val pageHeight = 1754
        val margin = 80f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textSize = 36f
        }
        val lineHeight = 56f
        val lines = ArrayList<String>()
        text.split('\n').forEach { paragraph ->
            if (paragraph.isBlank()) {
                lines.add("")
            } else {
                var rest = paragraph
                while (rest.isNotEmpty()) {
                    val count = paint.breakText(rest, true, pageWidth - margin * 2, null)
                    if (count <= 0) {
                        lines.add(rest)
                        break
                    }
                    lines.add(rest.substring(0, count))
                    rest = rest.substring(count)
                }
            }
        }
        val pages = ArrayList<Bitmap>()
        var index = 0
        while (index < lines.size) {
            val bitmap = Bitmap.createBitmap(pageWidth, pageHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            var y = margin + 36f
            while (index < lines.size && y + lineHeight <= pageHeight - margin) {
                canvas.drawText(lines[index], margin, y, paint)
                y += lineHeight
                index++
            }
            pages.add(bitmap)
        }
        if (pages.isEmpty()) {
            val bitmap = Bitmap.createBitmap(pageWidth, pageHeight, Bitmap.Config.ARGB_8888)
            Canvas(bitmap).drawColor(Color.WHITE)
            pages.add(bitmap)
        }
        return pages
    }
}
