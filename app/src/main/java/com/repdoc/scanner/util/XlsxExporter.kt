package com.repdoc.scanner.util

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Minimal hand-written OOXML (.xlsx) writer — no Apache POI. A .xlsx is a
 * ZIP of XML parts; Excel and Google Sheets open this layout fine.
 * Each text line becomes one row; tabs (or 2+ spaces) split columns.
 */
object XlsxExporter {

    private const val CONTENT_TYPES = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings"/></Types>"""

    private const val RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>"""

    private const val WORKBOOK = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Sheet1" sheetId="1" r:id="rId1"/></sheets></workbook>"""

    private const val WORKBOOK_RELS = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/></Relationships>"""

    /** Builds a .xlsx from OCR text: one line per row, columns split on tabs. */
    fun export(text: String, output: File): Boolean {
        val rows = text.split('\n').map { line ->
            line.split('\t').flatMap { part ->
                part.split(Regex(" {2,}"))
            }.map { it.trim() }
        }.filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) return false
        return runCatching {
            output.parentFile?.mkdirs()
            val strings = ArrayList<String>()
            val indexOf = HashMap<String, Int>()
            val indexedRows = rows.map { row ->
                row.map { cell ->
                    indexOf.getOrPut(cell) { strings.add(cell); strings.size - 1 }
                }
            }
            ZipOutputStream(output.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("[Content_Types].xml"))
                zip.write(CONTENT_TYPES.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("_rels/.rels"))
                zip.write(RELS.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/workbook.xml"))
                zip.write(WORKBOOK.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/_rels/workbook.xml.rels"))
                zip.write(WORKBOOK_RELS.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/sharedStrings.xml"))
                zip.write(buildSharedStrings(strings).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
                zip.write(buildSheet(indexedRows).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
            true
        }.getOrDefault(false)
    }

    private fun buildSharedStrings(strings: List<String>): String {
        val body = StringBuilder()
        strings.forEach { s ->
            body.append("<si><t xml:space=\"preserve\">")
            body.append(DocxExporter.escape(s))
            body.append("</t></si>")
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${strings.size}" uniqueCount="${strings.size}">$body</sst>"""
    }

    private fun buildSheet(rows: List<List<Int>>): String {
        val body = StringBuilder()
        rows.forEachIndexed { rowIndex, row ->
            body.append("<row r=\"${rowIndex + 1}\">")
            row.forEachIndexed { colIndex, stringIndex ->
                val ref = columnName(colIndex) + (rowIndex + 1)
                body.append("<c r=\"$ref\" t=\"s\"><v>$stringIndex</v></c>")
            }
            body.append("</row>")
        }
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>$body</sheetData></worksheet>"""
    }

    private fun columnName(index: Int): String {
        var i = index
        val out = StringBuilder()
        do {
            out.append(('A'.code + (i % 26)).toChar())
            i = i / 26 - 1
        } while (i >= 0)
        return out.reverse().toString()
    }
}
