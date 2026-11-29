package com.repdoc.scanner

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.repdoc.scanner.data.Document
import com.repdoc.scanner.data.DocumentRepository
import com.repdoc.scanner.data.Folder
import com.repdoc.scanner.data.SearchHit
import com.repdoc.scanner.util.LockManager
import com.repdoc.scanner.util.DocumentFilter
import com.repdoc.scanner.util.ImageProcessor
import com.repdoc.scanner.util.NativeFilters
import com.repdoc.scanner.util.OcrEngine
import com.repdoc.scanner.util.OcrLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = DocumentRepository(application)
    val documents: StateFlow<List<Document>> = repository.documents
    val folders: StateFlow<List<Folder>> = repository.folders

    var pendingBitmap by mutableStateOf<Bitmap?>(null)
    var pendingBitmaps by mutableStateOf<List<Bitmap>>(emptyList())
    var pendingIndex by mutableStateOf(0)
    var activeDocumentId by mutableStateOf<String?>(null)
    var selectedFilter by mutableStateOf(DocumentFilter.MAGIC_COLOR)
    var autoSave by mutableStateOf(
        application.getSharedPreferences("repdoc_settings", Context.MODE_PRIVATE)
            .getBoolean("auto_save", true)
    )
    private val settingsPrefs =
        application.getSharedPreferences("repdoc_settings", Context.MODE_PRIVATE)
    var batchAutoBorder by mutableStateOf(
        settingsPrefs.getBoolean("batch_auto_border", true)
    )
    var batchDefaultFilter by mutableStateOf(
        DocumentFilter.entries.firstOrNull {
            it.name == settingsPrefs.getString("batch_default_filter", null)
        } ?: DocumentFilter.MAGIC_COLOR
    )
    var editingDocumentId by mutableStateOf<String?>(null)
    var editingPageId by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
    var batchOcrRunning by mutableStateOf(false)
    var batchOcrProgress by mutableStateOf<Pair<Int, Int>?>(null)
    var batchEditProgress by mutableStateOf<Pair<Int, Int>?>(null)

    init {
        viewModelScope.launch(Dispatchers.Default) {
            NativeFilters.initialize(application)
        }
        viewModelScope.launch {
            repository.reloadFolders()
            repository.reload()
        }
    }

    fun document(id: String): Document? = repository.document(id)

    fun updateAutoSave(enabled: Boolean) {
        autoSave = enabled
        getApplication<Application>()
            .getSharedPreferences("repdoc_settings", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("auto_save", enabled)
            .apply()
    }

    fun updateBatchAutoBorder(enabled: Boolean) {
        batchAutoBorder = enabled
        settingsPrefs.edit().putBoolean("batch_auto_border", enabled).apply()
    }

    fun updateBatchDefaultFilter(filter: DocumentFilter) {
        batchDefaultFilter = filter
        settingsPrefs.edit().putString("batch_default_filter", filter.name).apply()
    }

    fun reload() {
        viewModelScope.launch { repository.reload() }
    }

    suspend fun createDocument(): Document {
        val doc = repository.createDocument()
        activeDocumentId = doc.id
        return doc
    }

    fun savePage(bitmap: Bitmap, filter: DocumentFilter, onSaved: (Document) -> Unit) {
        viewModelScope.launch {
            busy = true
            try {
                val filtered = withContext(Dispatchers.Default) {
                    NativeFilters.apply(bitmap, filter)
                }
                val editDocumentId = editingDocumentId
                val editPageId = editingPageId
                val updated = if (editDocumentId != null && editPageId != null) {
                    repository.replacePageImage(
                        editDocumentId,
                        editPageId,
                        filtered,
                        original = bitmap,
                        filterName = filter.name,
                        updateFilter = true
                    )
                } else {
                    val id = activeDocumentId ?: createDocument().id
                    repository.addPage(
                        id,
                        filtered,
                        original = bitmap,
                        filterName = filter.name
                    )
                }
                editingDocumentId = null
                editingPageId = null
                if (updated != null) {
                    onSaved(updated)
                }
            } finally {
                busy = false
            }
        }
    }

    fun startEditingPage(
        documentId: String,
        pageId: String,
        bitmap: Bitmap,
        filterName: String? = null
    ) {
        activeDocumentId = documentId
        editingDocumentId = documentId
        editingPageId = pageId
        pendingBitmap = bitmap
        pendingBitmaps = emptyList()
        pendingIndex = 0
        selectedFilter = DocumentFilter.entries.firstOrNull { it.name == filterName }
            ?: DocumentFilter.ORIGINAL
    }

    fun startImport(bitmaps: List<Bitmap>) {
        if (bitmaps.isEmpty()) return
        pendingBitmaps = bitmaps
        pendingIndex = 0
        pendingBitmap = bitmaps.first()
        selectedFilter = batchDefaultFilter
        editingDocumentId = null
        editingPageId = null
    }

    fun advancePending(): Bitmap? {
        if (pendingIndex + 1 < pendingBitmaps.size) {
            pendingIndex += 1
            pendingBitmap = pendingBitmaps[pendingIndex]
            selectedFilter = batchDefaultFilter
            return pendingBitmap
        }
        pendingBitmaps = emptyList()
        pendingIndex = 0
        pendingBitmap = null
        return null
    }

    fun beginNewPage() {
        pendingBitmap = null
        pendingBitmaps = emptyList()
        pendingIndex = 0
        selectedFilter = DocumentFilter.MAGIC_COLOR
        editingDocumentId = null
        editingPageId = null
    }

    fun addImportedPage(bitmap: Bitmap, filter: DocumentFilter, onSaved: (Document) -> Unit) {
        savePage(bitmap, filter, onSaved)
    }

    fun rename(id: String, name: String) {
        viewModelScope.launch { repository.renameDocument(id, name) }
    }

    fun delete(id: String) {
        if (activeDocumentId == id) activeDocumentId = null
        viewModelScope.launch { repository.deleteDocument(id) }
    }

    fun updateOcr(id: String, pageId: String, text: String): Job =
        viewModelScope.launch { repository.updatePageOcr(id, pageId, text) }

    fun updateAnnotations(id: String, pageId: String, annotationsJson: String?): Job =
        viewModelScope.launch { repository.updatePageAnnotations(id, pageId, annotationsJson) }

    /**
     * Runs OCR over every page of a document, one page at a time, saving each
     * page's text as it finishes. Runs in viewModelScope, so it keeps going
     * while the app is in the foreground even if the OCR screen is left.
     * Progress is exposed as [batchOcrProgress] (done, total).
     */
    fun runBatchOcr(documentId: String, language: OcrLanguage) {
        if (batchOcrRunning) return
        viewModelScope.launch {
            batchOcrRunning = true
            try {
                val pages = repository.document(documentId)?.pages.orEmpty()
                batchOcrProgress = 0 to pages.size
                var done = 0
                for (page in pages) {
                    val bitmap = withContext(Dispatchers.IO) {
                        ImageProcessor.decodeFile(page.imagePath, 2400)
                    }
                    if (bitmap != null) {
                        val text = runCatching {
                            OcrEngine.recognize(getApplication(), bitmap, language)
                        }.getOrDefault("")
                        if (text.isNotBlank()) {
                            repository.updatePageOcr(documentId, page.id, text)
                        }
                        bitmap.recycle()
                    }
                    done++
                    batchOcrProgress = done to pages.size
                }
            } finally {
                batchOcrRunning = false
            }
        }
    }

    /** All pages' OCR text joined with page separators, for TXT export. */
    fun combinedOcrText(documentId: String): String {
        val doc = repository.document(documentId) ?: return ""
        return doc.pages.mapIndexed { index, page ->
            "--- Page ${index + 1} ---\n${page.ocrText.orEmpty()}"
        }.joinToString("\n\n")
    }

    fun deletePage(documentId: String, pageId: String) {
        viewModelScope.launch { repository.deletePage(documentId, pageId) }
    }

    fun movePage(documentId: String, pageId: String, toIndex: Int) {
        viewModelScope.launch { repository.movePage(documentId, pageId, toIndex) }
    }

    fun duplicatePage(documentId: String, pageId: String) {
        viewModelScope.launch { repository.duplicatePage(documentId, pageId) }
    }

    fun applyFilterToPage(documentId: String, pageId: String, filter: DocumentFilter) {
        viewModelScope.launch {
            busy = true
            try {
                applyFilterInternal(documentId, pageId, filter)
            } finally {
                busy = false
            }
        }
    }

    fun replacePageImage(
        documentId: String,
        pageId: String,
        bitmap: Bitmap,
        filter: DocumentFilter = DocumentFilter.ORIGINAL
    ) {
        viewModelScope.launch {
            busy = true
            try {
                val output = if (filter == DocumentFilter.ORIGINAL) {
                    bitmap
                } else {
                    withContext(Dispatchers.Default) {
                        NativeFilters.apply(bitmap, filter)
                    }
                }
                repository.replacePageImage(
                    documentId,
                    pageId,
                    output,
                    original = bitmap,
                    filterName = filter.name,
                    updateFilter = true
                )
            } finally {
                busy = false
            }
        }
    }

    /**
     * Draws [text] over one page. The clean original in originalImagePath
     * is kept (updateOriginal = false), so removing the filter restores the
     * page without the watermark.
     */
    fun applyWatermarkToPage(documentId: String, pageId: String, text: String) {
        viewModelScope.launch {
            busy = true
            try {
                val doc = repository.documents.value.firstOrNull { it.id == documentId }
                    ?: return@launch
                val page = doc.pages.firstOrNull { it.id == pageId } ?: return@launch
                val marked = withContext(Dispatchers.Default) {
                    val source = ImageProcessor.decodeFile(page.imagePath) ?: return@withContext null
                    try {
                        ImageProcessor.addWatermark(source, text)
                    } finally {
                        source.recycle()
                    }
                } ?: return@launch
                try {
                    repository.replacePageImage(
                        documentId,
                        pageId,
                        marked,
                        updateOriginal = false,
                        filterName = page.filterName,
                        updateFilter = false
                    )
                } finally {
                    marked.recycle()
                }
            } finally {
                busy = false
            }
        }
    }

    /** Same as [applyWatermarkToPage], for every page of the document. */
    fun applyWatermarkToAllPages(documentId: String, text: String) {
        viewModelScope.launch {
            busy = true
            try {
                val doc = repository.documents.value.firstOrNull { it.id == documentId }
                    ?: return@launch
                for (page in doc.pages) {
                    val marked = withContext(Dispatchers.Default) {
                        val source = ImageProcessor.decodeFile(page.imagePath)
                            ?: return@withContext null
                        try {
                            ImageProcessor.addWatermark(source, text)
                        } finally {
                            source.recycle()
                        }
                    } ?: continue
                    try {
                        repository.replacePageImage(
                            documentId,
                            page.id,
                            marked,
                            updateOriginal = false,
                            filterName = page.filterName,
                            updateFilter = false
                        )
                    } finally {
                        marked.recycle()
                    }
                }
            } finally {
                busy = false
            }
        }
    }

    fun rotatePage(documentId: String, pageId: String, degrees: Int = 90) {
        viewModelScope.launch {
            busy = true
            try {
                rotatePageInternal(documentId, pageId, degrees)
            } finally {
                busy = false
            }
        }
    }

    /** Rotates several pages one by one, exposing (done, total) progress. */
    fun rotatePages(documentId: String, pageIds: List<String>, degrees: Int = 90) {
        viewModelScope.launch {
            busy = true
            try {
                batchEditProgress = 0 to pageIds.size
                var done = 0
                for (pageId in pageIds) {
                    rotatePageInternal(documentId, pageId, degrees)
                    done++
                    batchEditProgress = done to pageIds.size
                }
            } finally {
                busy = false
                batchEditProgress = null
            }
        }
    }

    private suspend fun rotatePageInternal(
        documentId: String,
        pageId: String,
        degrees: Int
    ) {
        val page = repository.document(documentId)?.pages?.firstOrNull { it.id == pageId }
        if (page != null) {
            val bitmap = withContext(Dispatchers.IO) {
                ImageProcessor.decodeFile(page.imagePath)
            }
            if (bitmap != null) {
                val rotated = withContext(Dispatchers.Default) {
                    ImageProcessor.rotate(bitmap, degrees)
                }
                val originalPath = page.originalImagePath?.takeIf { File(it).isFile }
                val rotatedOriginal = originalPath?.let { path ->
                    withContext(Dispatchers.IO) { ImageProcessor.decodeFile(path) }
                        ?.let { original ->
                            withContext(Dispatchers.Default) {
                                ImageProcessor.rotate(original, degrees)
                            }
                        }
                }
                repository.replacePageImage(
                    documentId,
                    pageId,
                    rotated,
                    original = rotatedOriginal,
                    updateOriginal = originalPath == null || rotatedOriginal != null
                )
            }
        }
    }

    /** Applies one filter to several pages, exposing (done, total) progress. */
    fun applyFilterToPages(
        documentId: String,
        pageIds: List<String>,
        filter: DocumentFilter
    ) {
        viewModelScope.launch {
            busy = true
            try {
                batchEditProgress = 0 to pageIds.size
                var done = 0
                for (pageId in pageIds) {
                    applyFilterInternal(documentId, pageId, filter)
                    done++
                    batchEditProgress = done to pageIds.size
                }
            } finally {
                busy = false
                batchEditProgress = null
            }
        }
    }

    private suspend fun applyFilterInternal(
        documentId: String,
        pageId: String,
        filter: DocumentFilter
    ) {
        val page = repository.document(documentId)?.pages?.firstOrNull { it.id == pageId }
        if (page != null) {
            val basePath = page.originalImagePath?.takeIf { File(it).isFile } ?: page.imagePath
            val bitmap = withContext(Dispatchers.IO) {
                ImageProcessor.decodeFile(basePath)
            }
            if (bitmap != null) {
                val filtered = withContext(Dispatchers.Default) {
                    NativeFilters.apply(bitmap, filter)
                }
                repository.replacePageImage(
                    documentId,
                    pageId,
                    filtered,
                    updateOriginal = false,
                    filterName = filter.name,
                    updateFilter = true
                )
            }
        }
    }

    fun deletePages(documentId: String, pageIds: List<String>) {
        viewModelScope.launch {
            for (pageId in pageIds) {
                repository.deletePage(documentId, pageId)
            }
        }
    }

    fun createFolder(name: String) {
        viewModelScope.launch { repository.createFolder(name) }
    }

    fun renameFolder(folderId: String, name: String) {
        viewModelScope.launch { repository.renameFolder(folderId, name) }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch { repository.deleteFolder(folderId) }
    }

    fun moveDocumentToFolder(documentId: String, folderId: String?) {
        viewModelScope.launch { repository.moveDocumentToFolder(documentId, folderId) }
    }

    fun search(query: String, folderId: String? = null, tag: String? = null): List<SearchHit> =
        repository.search(query, folderId, tag)

    var selectedTag by mutableStateOf<String?>(null)

    fun updateTags(id: String, tags: List<String>) {
        viewModelScope.launch { repository.updateTags(id, tags) }
    }

    /** Session-only unlocks: cleared when the app process dies. */
    var unlockedDocumentIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var unlockedFolderIds by mutableStateOf<Set<String>>(emptySet())
        private set

    fun unlockDocument(id: String) {
        unlockedDocumentIds = unlockedDocumentIds + id
    }

    fun unlockFolder(id: String) {
        unlockedFolderIds = unlockedFolderIds + id
    }

    fun setDocumentLock(id: String, pin: String?) {
        viewModelScope.launch {
            val hash = pin?.takeIf { it.isNotBlank() }?.let { LockManager.hashPin(id, it) }
            repository.setDocumentLock(id, hash)
            if (hash == null) unlockedDocumentIds = unlockedDocumentIds - id
        }
    }

    fun setFolderLock(id: String, pin: String?) {
        viewModelScope.launch {
            val hash = pin?.takeIf { it.isNotBlank() }?.let { LockManager.hashPin(id, it) }
            repository.setFolderLock(id, hash)
            if (hash == null) unlockedFolderIds = unlockedFolderIds - id
        }
    }

    fun resetPending() {
        pendingBitmap = null
        pendingBitmaps = emptyList()
        pendingIndex = 0
        selectedFilter = DocumentFilter.MAGIC_COLOR
        editingDocumentId = null
        editingPageId = null
    }
}
