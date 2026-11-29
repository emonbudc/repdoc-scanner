package com.repdoc.scanner.api

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import com.repdoc.scanner.data.DocumentRepository
import com.repdoc.scanner.util.ImageProcessor
import com.repdoc.scanner.util.OcrEngine
import kotlinx.coroutines.runBlocking

/**
 * Public OCR API (phase 3, 4.10): lets another app signed with the same key
 * list Repdoc documents and ask for a page's OCR text — CamScanner's
 * OpenApiProvider, Repdoc-style. Exported behind a signature-level
 * permission, so only same-signature apps can call it.
 *
 * Authority: com.repdoc.scanner.ocr
 *   query(content://com.repdoc.scanner.ocr/documents)
 *       -> Cursor(_id, name, page_count, updated_at)
 *   query(content://com.repdoc.scanner.ocr/documents/<id>)
 *       -> Cursor(_id, name, page_count, updated_at) for one document
 *   call("ocr", null, Bundle(document_id, page_id))
 *       -> Bundle(text = recognized text, language = "ben+eng")
 */
class RepdocOcrProvider : ContentProvider() {

    private lateinit var repository: DocumentRepository

    override fun onCreate(): Boolean {
        val ctx = context ?: return false
        repository = DocumentRepository(ctx.applicationContext)
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<String>?,
        selection: String?,
        selectionArgs: Array<String>?,
        sortOrder: String?
    ): Cursor? {
        val ctx = context ?: return null
        runBlocking { repository.reload() }
        val cursor = MatrixCursor(arrayOf("_id", "name", "page_count", "updated_at"))
        val id = uri.lastPathSegment?.takeIf { uri.pathSegments.size == 2 }
        val documents = if (id != null) {
            listOfNotNull(repository.document(id))
        } else {
            repository.documents.value
        }
        for (doc in documents) {
            cursor.addRow(
                arrayOf<Any>(
                    doc.id,
                    doc.name,
                    doc.pages.size,
                    doc.updatedAt
                )
            )
        }
        return cursor
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val ctx = context ?: return null
        if (method != "ocr") return null
        val documentId = extras?.getString("document_id") ?: return null
        val pageId = extras.getString("page_id") ?: return null
        return runBlocking {
            repository.reload()
            val page = repository.document(documentId)
                ?.pages?.firstOrNull { it.id == pageId }
                ?: return@runBlocking null
            val bitmap = ImageProcessor.decodeFile(page.imagePath, 2400)
                ?: return@runBlocking null
            val text = runCatching { OcrEngine.recognize(ctx, bitmap) }.getOrDefault("")
            Bundle().apply {
                putString("text", text)
                putString("language", "ben+eng")
            }
        }
    }

    override fun getType(uri: Uri): String? {
        return if (uri.pathSegments.size == 2) {
            "vnd.android.cursor.item/vnd.repdoc.document"
        } else {
            "vnd.android.cursor.dir/vnd.repdoc.document"
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("Read-only provider")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<String>?): Int =
        throw UnsupportedOperationException("Read-only provider")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<String>?
    ): Int = throw UnsupportedOperationException("Read-only provider")

    companion object {
        const val AUTHORITY = "com.repdoc.scanner.ocr"
        const val PERMISSION = "com.repdoc.scanner.permission.OCR_API"
        val DOCUMENTS_URI: Uri = Uri.parse("content://$AUTHORITY/documents")
    }
}
