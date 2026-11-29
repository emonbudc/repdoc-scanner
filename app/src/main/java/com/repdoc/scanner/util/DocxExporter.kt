package com.repdoc.scanner.util

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Minimal hand-written OOXML (.docx) writer — no Apache POI, so the APK
 * does not grow by ~15–20 MB. A .docx is a ZIP of XML parts; Word,
 * Google Docs and WPS open this layout fine. Text only: paragraphs are
 * split on line breaks, pages are separated by a page break.
 */
object DocxExporter {

    private const val CONTENT_TYPES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main"/></Types>"""

    private const val RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/></Relationships>"""

    /** Builds a .docx from one text per page. Returns true on success. */
    fun export(pages: List<String>, output: File): Boolean {
        if (pages.isEmpty()) return false
        return runCatching {
            output.parentFile?.mkdirs()
            ZipOutputStream(output.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("[Content_Types].xml"))
                zip.write(CONTENT_TYPES.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("_rels/.rels"))
                zip.write(RELS.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("word/document.xml"))
                zip.write(buildDocument(pages).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            true
        }.getOrDefault(false)
    }

    /** Single text (one page). */
    fun exportText(text: String, output: File): Boolean = export(listOf(text), output)

    private fun buildDocument(pages: List<String>): String {
        val body = StringBuilder()
        pages.forEachIndexed { pageIndex, pageText ->
            if (pageIndex > 0) {
                body.append("<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>")
            }
            val lines = pageText.split('\n')
            if (lines.isEmpty()) {
                body.append("<w:p/>")
            } else {
                lines.forEach { line ->
                    if (line.isBlank()) {
                        body.append("<w:p/>")
                    } else {
                        body.append("<w:p><w:r><w:t xml:space=\"preserve\">")
                        body.append(escape(line))
                        body.append("</w:t></w:r></w:p>")
                    }
                }
            }
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>$body</w:body></w:document>"""
    }

    internal fun escape(text: String): String {
        val out = StringBuilder(text.length)
        text.forEach { ch ->
            when (ch) {
                '&' -> out.append("&amp;")
                '<' -> out.append("&lt;")
                '>' -> out.append("&gt;")
                '"' -> out.append("&quot;")
                '\'' -> out.append("&apos;")
                else -> out.append(ch)
            }
        }
        return out.toString()
    }
}
