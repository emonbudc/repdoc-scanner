package com.repdoc.scanner.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import com.repdoc.scanner.AppViewModel
import com.repdoc.scanner.data.Document
import com.repdoc.scanner.ui.screens.CameraScreen
import com.repdoc.scanner.ui.screens.ScanMode
import com.repdoc.scanner.ui.screens.CropScreen
import com.repdoc.scanner.ui.screens.DocumentScreen
import com.repdoc.scanner.ui.screens.FilterScreen
import com.repdoc.scanner.ui.screens.GalleryScreen
import com.repdoc.scanner.ui.screens.HomeScreen
import com.repdoc.scanner.ui.screens.IdCardScreen
import com.repdoc.scanner.ui.screens.OcrScreen
import com.repdoc.scanner.ui.screens.OfficeViewerScreen
import com.repdoc.scanner.ui.screens.PageViewerScreen
import com.repdoc.scanner.ui.screens.PassportScreen
import com.repdoc.scanner.ui.screens.PdfToolType
import com.repdoc.scanner.ui.screens.PdfToolsScreen
import com.repdoc.scanner.ui.screens.QrScreen
import com.repdoc.scanner.ui.widget.RepdocWidgetProvider
import com.repdoc.scanner.util.DocxExporter
import com.repdoc.scanner.util.ExportUtils
import com.repdoc.scanner.util.ImageExporter
import com.repdoc.scanner.util.ImageProcessor
import com.repdoc.scanner.util.PdfExporter
import com.repdoc.scanner.util.PdfImporter
import com.repdoc.scanner.util.Stitcher
import com.repdoc.scanner.worker.BatchScanWorker
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ImportExportType { IMAGE, PDF }

sealed interface Screen {
    data object Home : Screen
    data object Camera : Screen
    data object Crop : Screen
    data object Filter : Screen
    data object IdCard : Screen
    data object Passport : Screen
    data object Gallery : Screen
    data object Qr : Screen
    data class OfficeViewer(val uri: Uri, val name: String) : Screen
    data class PdfTools(val tool: PdfToolType) : Screen
    data class Document(val id: String) : Screen
    data class PageViewer(val documentId: String, val pageId: String) : Screen
    data class Ocr(val documentId: String, val pageId: String, val autoRun: Boolean = false) : Screen
}

@Composable
fun RepdocApp(
    viewModel: AppViewModel = viewModel(),
    startTarget: String? = null,
    startDocId: String? = null,
    startNonce: Int = 0
) {
    val context = LocalContext.current
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val folders by viewModel.folders.collectAsStateWithLifecycle()
    var screen by remember { mutableStateOf<Screen>(Screen.Home) }
    var cameraMode by remember { mutableStateOf(ScanMode.DOCUMENT) }
    var importExportType by remember { mutableStateOf<ImportExportType?>(null) }
    val scope = rememberCoroutineScope()

    // Widget / shortcut deep links (phase 3, 4.4): open the requested screen.
    // startNonce bumps on every new intent so a repeated tap still navigates.
    LaunchedEffect(startNonce) {
        when (startTarget) {
            RepdocWidgetProvider.TARGET_SCAN -> {
                cameraMode = ScanMode.DOCUMENT
                viewModel.beginNewPage()
                viewModel.activeDocumentId = null
                screen = Screen.Camera
            }
            RepdocWidgetProvider.TARGET_QR -> screen = Screen.Qr
            RepdocWidgetProvider.TARGET_DOC -> {
                val id = startDocId
                if (id != null) {
                    viewModel.activeDocumentId = id
                    screen = Screen.Document(id)
                }
            }
            RepdocWidgetProvider.TARGET_SEARCH -> screen = Screen.Home
        }
    }

    // Keep the widget's recent-document slot fresh.
    LaunchedEffect(documents) {
        val recent = documents.maxByOrNull { it.updatedAt }
        RepdocWidgetProvider.updateRecent(context, recent?.name, recent?.id)
    }

    // Background batch progress (phase 3, 4.5): poll WorkManager.
    var backgroundProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(Unit) {
        val workManager = WorkManager.getInstance(context)
        while (true) {
            val infos = withContext(Dispatchers.IO) {
                runCatching { workManager.getWorkInfosByTag(BatchScanWorker.TAG).get() }
                    .getOrNull()
            }.orEmpty()
            val running = infos.firstOrNull { !it.state.isFinished }
            backgroundProgress = running?.let {
                val done = it.progress.getInt(BatchScanWorker.KEY_DONE, 0)
                val total = it.progress.getInt(BatchScanWorker.KEY_TOTAL, 0)
                if (total > 0) done to total else null
            }
            delay(2000)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* work proceeds either way; only the notification is hidden */ }

    /** Enqueues gallery images for background processing (phase 3, 4.5). */
    fun enqueueBackgroundImport(uris: List<Uri>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val dataBuilder = androidx.work.Data.Builder()
            .putStringArray(
                BatchScanWorker.KEY_URIS,
                uris.map { it.toString() }.toTypedArray()
            )
        viewModel.activeDocumentId?.let {
            dataBuilder.putString(BatchScanWorker.KEY_DOCUMENT_ID, it)
        }
        val request = OneTimeWorkRequestBuilder<BatchScanWorker>()
            .setInputData(dataBuilder.build())
            .addTag(BatchScanWorker.TAG)
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .build()
        WorkManager.getInstance(context).enqueue(request)
        Toast.makeText(
            context,
            "Background processing started — ${uris.size} images",
            Toast.LENGTH_SHORT
        ).show()
    }

    fun goBack() {
        screen = when (val current = screen) {
            Screen.Home -> Screen.Home
            Screen.Camera -> currentDocumentScreen(viewModel)
            Screen.Crop -> {
                viewModel.resetPending()
                currentDocumentScreen(viewModel)
            }
            Screen.Filter -> Screen.Crop
            Screen.IdCard -> Screen.Home
            Screen.Passport -> Screen.Home
            Screen.Gallery -> currentDocumentScreen(viewModel)
            Screen.Qr -> Screen.Home
            is Screen.OfficeViewer -> Screen.Home
            is Screen.PdfTools -> Screen.Home
            is Screen.Document -> Screen.Home
            is Screen.PageViewer -> Screen.Document(current.documentId)
            is Screen.Ocr -> Screen.Document(current.documentId)
        }
    }

    fun exportImported(document: Document, type: ImportExportType) {
        scope.launch {
            val safeName = document.name.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "Document" }
            val result = withContext(Dispatchers.IO) {
                var saved = 0
                val shareUris = ArrayList<Uri>()
                when (type) {
                    ImportExportType.IMAGE -> {
                        val files = ImageExporter.export(context, document)
                        files.forEachIndexed { index, file ->
                            val uri = ExportUtils.saveToDownloads(
                                context,
                                file,
                                "${safeName}_page_${index + 1}.jpg",
                                "image/jpeg"
                            )
                            if (uri != null) {
                                saved++
                            } else {
                                shareUris.add(
                                    FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file
                                    )
                                )
                            }
                        }
                    }
                    ImportExportType.PDF -> {
                        val file = PdfExporter.export(context, document)
                        if (file != null) {
                            val uri = ExportUtils.saveToDownloads(
                                context,
                                file,
                                "${safeName}.pdf",
                                "application/pdf"
                            )
                            if (uri != null) {
                                saved++
                            } else {
                                shareUris.add(
                                    FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        file
                                    )
                                )
                            }
                        }
                    }
                }
                Pair(saved, shareUris)
            }
            val saved = result.first
            val shareUris = result.second
            if (saved > 0) {
                Toast.makeText(
                    context,
                    if (type == ImportExportType.PDF) {
                        "Edited PDF saved to Downloads"
                    } else {
                        "Edited image${if (saved == 1) "" else "s"} saved to Downloads"
                    },
                    Toast.LENGTH_SHORT
                ).show()
            }
            if (saved == 0 && shareUris.isNotEmpty()) {
                val intent = if (type == ImportExportType.PDF) {
                    Intent(Intent.ACTION_SEND).apply {
                        this.type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, shareUris.first())
                    }
                } else {
                    Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                        this.type = "image/jpeg"
                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, shareUris)
                    }
                }
                intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(intent, "Share export"))
            }
        }
    }

    fun saveCurrent(bitmap: Bitmap) {
        viewModel.savePage(bitmap, viewModel.selectedFilter) { doc ->
            val next = viewModel.advancePending()
            if (next != null) {
                screen = Screen.Crop
            } else {
                viewModel.resetPending()
                if (cameraMode == ScanMode.RECEIPT) {
                    // Receipt mode: jump straight to OCR so the parsed
                    // total / date card shows up right away.
                    cameraMode = ScanMode.DOCUMENT
                    val lastPage = doc.pages.lastOrNull()
                    screen = if (lastPage != null) {
                        Screen.Ocr(doc.id, lastPage.id, autoRun = true)
                    } else {
                        Screen.Document(doc.id)
                    }
                    return@savePage
                }
                screen = Screen.Document(doc.id)
                val exportType = importExportType
                if (exportType != null) {
                    importExportType = null
                    exportImported(doc, exportType)
                }
            }
        }
    }

    fun editPage(documentId: String, pageId: String) {
        scope.launch {
            val page = viewModel.document(documentId)?.pages?.firstOrNull { it.id == pageId }
                ?: return@launch
            val path = page.originalImagePath ?: page.imagePath
            val bitmap = withContext(Dispatchers.IO) {
                ImageProcessor.decodeFile(path)
            }
            if (bitmap != null) {
                viewModel.startEditingPage(documentId, pageId, bitmap, page.filterName)
                screen = Screen.Crop
            }
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val bitmaps = withContext(Dispatchers.IO) { PdfImporter.import(context, uri) }
                if (bitmaps.isEmpty()) {
                    Toast.makeText(context, "Could not read PDF", Toast.LENGTH_SHORT).show()
                } else {
                    importExportType = ImportExportType.PDF
                    viewModel.startImport(bitmaps)
                    screen = Screen.Crop
                }
            }
        }
    }

    // Office file picker (phase 3, 4.6): Word / Excel / PowerPoint.
    val officeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val fileName = com.repdoc.scanner.util.PdfTools.displayName(context, uri)
            screen = Screen.OfficeViewer(uri, fileName)
        }
    }

    fun openOfficePicker() {
        officeLauncher.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            )
        )
    }

    fun importPdf() {
        importExportType = null
        viewModel.beginNewPage()
        viewModel.activeDocumentId = null
        pdfLauncher.launch(arrayOf("application/pdf"))
    }

    BackHandler(enabled = screen != Screen.Home) { goBack() }

    when (val current = screen) {
        Screen.Home -> HomeScreen(
            documents = documents,
            folders = folders,
            onOpen = { id ->
                viewModel.activeDocumentId = id
                screen = Screen.Document(id)
            },
            onOpenPage = { documentId, pageId ->
                viewModel.activeDocumentId = documentId
                screen = Screen.Ocr(documentId, pageId, autoRun = true)
            },
            onScan = {
                cameraMode = ScanMode.DOCUMENT
                viewModel.beginNewPage()
                viewModel.activeDocumentId = null
                screen = Screen.Camera
            },
            onReceiptScan = {
                cameraMode = ScanMode.RECEIPT
                viewModel.beginNewPage()
                viewModel.activeDocumentId = null
                screen = Screen.Camera
            },
            onImportImage = {
                importExportType = null
                viewModel.beginNewPage()
                viewModel.activeDocumentId = null
                screen = Screen.Gallery
            },
            onImportPdf = { importPdf() },
            onIdCard = {
                viewModel.beginNewPage()
                viewModel.activeDocumentId = null
                screen = Screen.IdCard
            },
            onPassport = {
                viewModel.beginNewPage()
                viewModel.activeDocumentId = null
                screen = Screen.Passport
            },
            onQr = { screen = Screen.Qr },
            onOffice = { openOfficePicker() },
            onPdfTool = { tool -> screen = Screen.PdfTools(tool) },
            onShareDocument = { doc ->
                scope.launch {
                    val file = withContext(Dispatchers.IO) { PdfExporter.export(context, doc) }
                    if (file == null) {
                        Toast.makeText(context, "Could not create PDF", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val downloadsUri = withContext(Dispatchers.IO) {
                        ExportUtils.saveToDownloads(context, file, file.name, "application/pdf")
                    }
                    val uri = downloadsUri
                        ?: FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file
                        )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share PDF"))
                }
            },
            onExportWord = { doc ->
                scope.launch {
                    val texts = withContext(Dispatchers.IO) {
                        doc.pages.mapNotNull { it.ocrText?.takeIf { text -> text.isNotBlank() } }
                    }
                    if (texts.isEmpty()) {
                        Toast.makeText(
                            context,
                            "No OCR text yet — run OCR first",
                            Toast.LENGTH_SHORT
                        ).show()
                        return@launch
                    }
                    val safeName = doc.name
                        .replace(Regex("[^A-Za-z0-9._ -]"), "_")
                        .ifBlank { "Document" }
                    val temp = withContext(Dispatchers.IO) {
                        File(context.cacheDir, "doc_${System.currentTimeMillis()}.docx")
                            .also { DocxExporter.export(texts, it) }
                    }
                    val uri = withContext(Dispatchers.IO) {
                        ExportUtils.saveToDownloads(
                            context,
                            temp,
                            "$safeName.docx",
                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                        )
                    }
                    temp.delete()
                    Toast.makeText(
                        context,
                        if (uri != null) "Saved $safeName.docx to Downloads"
                        else "Could not save Word file",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onDelete = viewModel::delete,
            onExportPdfs = { ids ->
                scope.launch {
                    var saved = 0
                    withContext(Dispatchers.IO) {
                        for (id in ids) {
                            val doc = viewModel.document(id) ?: continue
                            val file = PdfExporter.export(context, doc) ?: continue
                            val uri = ExportUtils.saveToDownloads(
                                context, file, file.name, "application/pdf"
                            )
                            if (uri != null) saved++
                        }
                    }
                    Toast.makeText(
                        context,
                        if (saved > 0) "Saved $saved PDFs to Downloads"
                        else "Could not export PDFs",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onRename = viewModel::rename,
            onCreateFolder = { name -> viewModel.createFolder(name) },
            onRenameFolder = { id, name -> viewModel.renameFolder(id, name) },
            onDeleteFolder = { id -> viewModel.deleteFolder(id) },
            onMoveDocument = { id, folderId -> viewModel.moveDocumentToFolder(id, folderId) },
            onSearch = { query, folderId, tag -> viewModel.search(query, folderId, tag) },
            backgroundProgress = backgroundProgress,
            autoSave = viewModel.autoSave,
            onAutoSaveChange = viewModel::updateAutoSave,
            batchAutoBorder = viewModel.batchAutoBorder,
            onBatchAutoBorderChange = viewModel::updateBatchAutoBorder,
            batchDefaultFilter = viewModel.batchDefaultFilter,
            onBatchDefaultFilterChange = viewModel::updateBatchDefaultFilter,
            selectedTag = viewModel.selectedTag,
            onSelectTag = { viewModel.selectedTag = it },
            unlockedDocumentIds = viewModel.unlockedDocumentIds,
            unlockedFolderIds = viewModel.unlockedFolderIds,
            onUnlockDocument = viewModel::unlockDocument,
            onUnlockFolder = viewModel::unlockFolder,
            onSetFolderLock = viewModel::setFolderLock
        )

        Screen.Camera -> CameraScreen(
            initialMode = cameraMode,
            onClose = { goBack() },
            onCaptured = { paths ->
                scope.launch {
                    var truncated = false
                    val bitmaps = withContext(Dispatchers.IO) {
                        val loaded = ArrayList<Bitmap>()
                        var totalBytes = 0L
                        val budget = 384L * 1024 * 1024
                        try {
                            for (path in paths) {
                                val bitmap = ImageProcessor.decodeFile(path) ?: continue
                                val bytes = bitmap.allocationByteCount.toLong()
                                if (loaded.isNotEmpty() && totalBytes + bytes > budget) {
                                    bitmap.recycle()
                                    truncated = true
                                    break
                                }
                                loaded.add(bitmap)
                                totalBytes += bytes
                            }
                        } finally {
                            paths.forEach { File(it).delete() }
                        }
                        loaded
                    }
                    if (bitmaps.isNotEmpty()) {
                        if (truncated) {
                            Toast.makeText(
                                context,
                                "Imported first ${bitmaps.size} captures",
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            Toast.makeText(
                                context,
                                if (bitmaps.size == 1) "1 page captured"
                                else "${bitmaps.size} pages captured",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        viewModel.startImport(bitmaps)
                        screen = Screen.Crop
                    } else {
                        Toast.makeText(context, "Could not read captures", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onImport = {
                importExportType = null
                viewModel.beginNewPage()
                screen = Screen.Gallery
            }
        )

        Screen.Crop -> {
            val bitmap = viewModel.pendingBitmap
            if (bitmap == null) {
                LaunchedEffect(Unit) { screen = Screen.Home }
            } else {
                CropScreen(
                    bitmap = bitmap,
                    onBack = { goBack() },
                    autoDetect = viewModel.batchAutoBorder,
                    onDone = { cropped ->
                        viewModel.pendingBitmap = cropped
                        if (viewModel.editingPageId == null) {
                            viewModel.selectedFilter =
                                com.repdoc.scanner.util.DocumentFilter.MAGIC_COLOR
                        }
                        if (viewModel.autoSave) {
                            saveCurrent(cropped)
                        } else {
                            screen = Screen.Filter
                        }
                    }
                )
            }
        }

        Screen.Filter -> {
            val bitmap = viewModel.pendingBitmap
            if (bitmap == null) {
                LaunchedEffect(Unit) { screen = Screen.Home }
            } else {
                FilterScreen(
                    bitmap = bitmap,
                    selectedFilter = viewModel.selectedFilter,
                    busy = viewModel.busy,
                    onSelect = { viewModel.selectedFilter = it },
                    onBack = { screen = Screen.Crop },
                    onSave = { saveCurrent(bitmap) },
                    onErase = { viewModel.pendingBitmap = it }
                )
            }
        }

        Screen.IdCard -> IdCardScreen(
            onBack = { screen = Screen.Home },
            onCreate = { combined ->
                viewModel.pendingBitmap = combined
                viewModel.selectedFilter = com.repdoc.scanner.util.DocumentFilter.ORIGINAL
                saveCurrent(combined)
            }
        )

        Screen.Passport -> PassportScreen(
            onBack = { screen = Screen.Home },
            onCreate = { combined ->
                viewModel.pendingBitmap = combined
                viewModel.selectedFilter = com.repdoc.scanner.util.DocumentFilter.ORIGINAL
                saveCurrent(combined)
            }
        )

        Screen.Gallery -> GalleryScreen(
            onBack = { screen = currentDocumentScreen(viewModel) },
            onBackground = { uris -> enqueueBackgroundImport(uris) },
            onStitch = { uris: List<Uri> ->
                scope.launch {
                    val stitched = withContext(Dispatchers.IO) {
                        val bitmaps = uris.mapNotNull {
                            ImageProcessor.decodeBitmap(context, it, 2400)
                        }
                        val result = Stitcher.stitchAll(bitmaps)
                        bitmaps.forEach { if (it !== result) it.recycle() }
                        result
                    }
                    if (stitched == null) {
                        Toast.makeText(
                            context,
                            "Could not stitch these images",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        importExportType = ImportExportType.IMAGE
                        viewModel.startImport(listOf(stitched))
                        screen = Screen.Crop
                    }
                }
            },
            onImport = { uris: List<Uri> ->
                scope.launch {
                    var truncated = false
                    val bitmaps = withContext(Dispatchers.IO) {
                        val loaded = ArrayList<Bitmap>()
                        var totalBytes = 0L
                        val budget = 384L * 1024 * 1024
                        for (uri in uris) {
                            val bitmap = ImageProcessor.decodeBitmap(context, uri, 2400)
                                ?: continue
                            val bytes = bitmap.allocationByteCount.toLong()
                            if (loaded.isNotEmpty() && totalBytes + bytes > budget) {
                                bitmap.recycle()
                                truncated = true
                                break
                            }
                            loaded.add(bitmap)
                            totalBytes += bytes
                        }
                        loaded
                    }
                    if (bitmaps.isEmpty()) {
                        Toast.makeText(context, "Could not read selected images", Toast.LENGTH_SHORT).show()
                    } else {
                        if (truncated) {
                            Toast.makeText(
                                context,
                                "Imported first ${bitmaps.size} images",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                        importExportType = ImportExportType.IMAGE
                        viewModel.startImport(bitmaps)
                        screen = Screen.Crop
                    }
                }
            }
        )

        Screen.Qr -> QrScreen(
            onBack = { screen = Screen.Home },
            onScan = {
                cameraMode = ScanMode.QR
                viewModel.beginNewPage()
                viewModel.activeDocumentId = null
                screen = Screen.Camera
            }
        )

        is Screen.OfficeViewer -> OfficeViewerScreen(
            name = current.name,
            uri = current.uri,
            onBack = { screen = Screen.Home }
        )

        is Screen.PdfTools -> PdfToolsScreen(
            tool = current.tool,
            onBack = { screen = Screen.Home }
        )

        is Screen.Document -> DocumentScreen(
            documentId = current.id,
            viewModel = viewModel,
            onBack = { screen = Screen.Home },
            onAddPage = {
                cameraMode = ScanMode.DOCUMENT
                viewModel.beginNewPage()
                viewModel.activeDocumentId = current.id
                screen = Screen.Camera
            },
            onImportPage = {
                importExportType = null
                viewModel.beginNewPage()
                viewModel.activeDocumentId = current.id
                screen = Screen.Gallery
            },
            onImportPdf = {
                viewModel.beginNewPage()
                viewModel.activeDocumentId = current.id
                pdfLauncher.launch(arrayOf("application/pdf"))
            },
            onOpenPage = { pageId -> screen = Screen.PageViewer(current.id, pageId) },
            onEditPage = { pageId -> editPage(current.id, pageId) },
            onDeleted = { screen = Screen.Home }
        )

        is Screen.PageViewer -> PageViewerScreen(
            documentId = current.documentId,
            pageId = current.pageId,
            viewModel = viewModel,
            onBack = { screen = Screen.Document(current.documentId) },
            onPageChanged = { pageId -> screen = Screen.PageViewer(current.documentId, pageId) },
            onOpenText = { pageId ->
                screen = Screen.Ocr(current.documentId, pageId, autoRun = true)
            }
        )

        is Screen.Ocr -> OcrScreen(
            documentId = current.documentId,
            pageId = current.pageId,
            viewModel = viewModel,
            onBack = { screen = Screen.Document(current.documentId) },
            autoRun = current.autoRun,
            onEdit = { _ -> editPage(current.documentId, current.pageId) }
        )
    }
}

private fun currentDocumentScreen(viewModel: AppViewModel): Screen {
    val id = viewModel.activeDocumentId
    return if (id != null) Screen.Document(id) else Screen.Home
}
