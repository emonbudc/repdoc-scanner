package com.repdoc.scanner.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.BrandingWatermark
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.RotateRight
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.repdoc.scanner.AppViewModel
import com.repdoc.scanner.R
import com.repdoc.scanner.data.Page
import com.repdoc.scanner.util.DocumentFilter
import com.repdoc.scanner.util.ExportUtils
import com.repdoc.scanner.util.ImageExporter
import com.repdoc.scanner.util.ImageProcessor
import com.repdoc.scanner.util.OcrEngine
import com.repdoc.scanner.util.PdfExporter
import com.repdoc.scanner.util.PdfSigner
import com.repdoc.scanner.util.PptExporter
import com.repdoc.scanner.util.PrintHelper
import com.repdoc.scanner.util.SignatureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val Brand = Color(0xFF00B796)
private val Muted = Color(0xFF9C9C9C)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DocumentScreen(
    documentId: String,
    viewModel: AppViewModel,
    onBack: () -> Unit,
    onAddPage: () -> Unit,
    onImportPage: () -> Unit,
    onImportPdf: () -> Unit,
    onOpenPage: (String) -> Unit,
    onEditPage: (String) -> Unit,
    onDeleted: () -> Unit
) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val document = documents.firstOrNull { it.id == documentId }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var menuOpen by remember { mutableStateOf(false) }
    var renameOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    var ocrBusy by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var exportingImages by remember { mutableStateOf(false) }
    var exportingPpt by remember { mutableStateOf(false) }
    var selectedPage by remember(documentId) { mutableStateOf<Page?>(null) }
    var multiSelected by remember(documentId) { mutableStateOf<Set<String>>(emptySet()) }
    var filterMenuOpen by remember { mutableStateOf(false) }
    var deleteMultiOpen by remember { mutableStateOf(false) }
    var deletePageTarget by remember { mutableStateOf<Page?>(null) }
    var tagDialog by remember { mutableStateOf(false) }
    var setPin by remember { mutableStateOf(false) }
    var removeLock by remember { mutableStateOf(false) }
    var watermarkPage by remember { mutableStateOf<Page?>(null) }
    var watermarkAll by remember { mutableStateOf(false) }
    var signing by remember { mutableStateOf(false) }
    val allTags = remember(documents) {
        documents.flatMap { it.tags }.distinct().sorted()
    }

    if (document == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Document not found")
        }
        return
    }

    if (signing) {
        SignatureScreen(
            onBack = { signing = false },
            onSaved = { bitmap ->
                signing = false
                scope.launch {
                    val sigFile = withContext(Dispatchers.IO) {
                        SignatureStore.save(context, bitmap)
                    }
                    if (sigFile == null) {
                        Toast.makeText(context, "Could not save signature", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val pdf = withContext(Dispatchers.IO) {
                        PdfExporter.export(context, document)
                    }
                    if (pdf == null) {
                        Toast.makeText(context, "Could not create PDF", Toast.LENGTH_SHORT).show()
                        return@launch
                    }
                    val signed = File(
                        context.cacheDir,
                        "${document.name.replace(Regex("[^A-Za-z0-9._ -]"), "_")}_signed.pdf"
                    )
                    val ok = withContext(Dispatchers.IO) {
                        PdfSigner.stampSignature(pdf, sigFile, signed)
                    }
                    if (ok) {
                        val saved = withContext(Dispatchers.IO) {
                            ExportUtils.saveToDownloads(context, signed, signed.name, "application/pdf")
                        }
                        Toast.makeText(
                            context,
                            if (saved != null) "Signed PDF saved to Downloads"
                            else "Could not save signed PDF",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        Toast.makeText(context, "Could not sign PDF", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
        return
    }

    fun exportPdf() {
        if (exporting) return
        exporting = true
        scope.launch {
            val file = withContext(Dispatchers.IO) { PdfExporter.export(context, document) }
            exporting = false
            if (file == null) {
                Toast.makeText(context, "Could not create PDF", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val downloadsUri = withContext(Dispatchers.IO) {
                ExportUtils.saveToDownloads(context, file, file.name, "application/pdf")
            }
            if (downloadsUri != null) {
                Toast.makeText(context, "Saved to Downloads", Toast.LENGTH_SHORT).show()
            }
            val uri = downloadsUri
                ?: FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share PDF"))
        }
    }

    fun exportImages(seal: Boolean = false) {
        if (exportingImages) return
        exportingImages = true
        scope.launch {
            val files = withContext(Dispatchers.IO) {
                ImageExporter.export(context, document, seal)
            }
            exportingImages = false
            if (files.isEmpty()) {
                Toast.makeText(context, "Could not export images", Toast.LENGTH_SHORT).show()
                return@launch
            }
            val safeName = document.name.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "Document" }
            var savedCount = 0
            val savedUris = withContext(Dispatchers.IO) {
                files.mapIndexed { index, file ->
                    val saved = ExportUtils.saveToDownloads(
                        context,
                        file,
                        "${safeName}_page_${index + 1}.jpg",
                        "image/jpeg"
                    )
                    if (saved != null) {
                        savedCount++
                    }
                    if (seal) {
                        val sealFile = File(
                            file.parentFile,
                            ExportUtils.sealFileName(file.name)
                        )
                        if (sealFile.isFile) {
                            ExportUtils.saveToDownloads(
                                context,
                                sealFile,
                                "${safeName}_page_${index + 1}.jpg.auth.txt",
                                "text/plain"
                            )
                        }
                    }
                    saved ?: FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file
                    )
                }
            }
            val uris = ArrayList(savedUris)
            if (savedCount > 0) {
                Toast.makeText(
                    context,
                    "Saved $savedCount image${if (savedCount == 1) "" else "s"} to Downloads",
                    Toast.LENGTH_SHORT
                ).show()
            }
            val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "image/jpeg"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Share images"))
        }
    }

    fun printDocument() {
        scope.launch {
            val file = withContext(Dispatchers.IO) { PdfExporter.export(context, document) }
            if (file == null) {
                Toast.makeText(context, "Could not create PDF", Toast.LENGTH_SHORT).show()
                return@launch
            }
            PrintHelper.printPdf(context, file, document.name)
        }
    }

    /** Slides export (phase 3, 4.7): one slide per page, saved as .pptx. */
    fun exportPpt() {
        if (exportingPpt) return
        exportingPpt = true
        scope.launch {
            val safeName = document.name.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "Document" }
            val temp = File(context.cacheDir, "${safeName}_${System.currentTimeMillis()}.pptx")
            val ok = withContext(Dispatchers.IO) {
                PptExporter.export(context, document, temp)
            }
            exportingPpt = false
            if (!ok) {
                Toast.makeText(context, "Could not create PPT file", Toast.LENGTH_SHORT).show()
                temp.delete()
                return@launch
            }
            val saved = withContext(Dispatchers.IO) {
                ExportUtils.saveToDownloads(
                    context,
                    temp,
                    "$safeName.pptx",
                    "application/vnd.openxmlformats-officedocument.presentationml.presentation"
                )
            }
            temp.delete()
            Toast.makeText(
                context,
                if (saved != null) "Saved $safeName.pptx to Downloads"
                else "Could not save PPT file",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun runOcr() {
        if (ocrBusy || document.pages.isEmpty()) return
        ocrBusy = true
        scope.launch {
            for (page in document.pages) {
                val bitmap = withContext(Dispatchers.IO) {
                    ImageProcessor.decodeFile(page.imagePath, 2200)
                } ?: continue
                val text = runCatching { OcrEngine.recognize(context, bitmap) }.getOrDefault("")
                if (text.isNotBlank()) {
                    viewModel.updateOcr(document.id, page.id, text).join()
                }
            }
            ocrBusy = false
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            multiSelected.isNotEmpty() -> "${multiSelected.size} selected"
                            selectedPage != null -> "1 selected"
                            else -> document.name
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        when {
                            multiSelected.isNotEmpty() -> multiSelected = emptySet()
                            selectedPage != null -> selectedPage = null
                            else -> onBack()
                        }
                    }) {
                        Icon(
                            Icons.Outlined.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    if (selectedPage == null && multiSelected.isEmpty()) {
                        IconButton(onClick = onImportPage) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Import page")
                        }
                        IconButton(onClick = { runOcr() }, enabled = !ocrBusy) {
                            Icon(Icons.Outlined.TextFields, contentDescription = "OCR all")
                        }
                        IconButton(onClick = { exportPdf() }, enabled = !exporting) {
                            Icon(Icons.Outlined.PictureAsPdf, contentDescription = "Export PDF")
                        }
                        IconButton(onClick = { exportImages() }, enabled = !exportingImages) {
                            Icon(Icons.Outlined.Image, contentDescription = "Export images")
                        }
                        Box {
                            IconButton(onClick = { menuOpen = true }) {
                                Icon(Icons.Default.MoreVert, contentDescription = "More")
                            }
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Import PDF") },
                                    onClick = {
                                        menuOpen = false
                                        onImportPdf()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Print") },
                                    onClick = {
                                        menuOpen = false
                                        printDocument()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sign PDF") },
                                    onClick = {
                                        menuOpen = false
                                        signing = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export JPGs (sealed)") },
                                    onClick = {
                                        menuOpen = false
                                        exportImages(seal = true)
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export as PPT (.pptx)") },
                                    onClick = {
                                        menuOpen = false
                                        exportPpt()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Watermark all pages") },
                                    onClick = {
                                        menuOpen = false
                                        watermarkAll = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Edit tags") },
                                    onClick = {
                                        menuOpen = false
                                        tagDialog = true
                                    }
                                )
                                if (document.isLocked) {
                                    DropdownMenuItem(
                                        text = { Text("Remove lock") },
                                        onClick = {
                                            menuOpen = false
                                            removeLock = true
                                        }
                                    )
                                } else {
                                    DropdownMenuItem(
                                        text = { Text("Lock document") },
                                        onClick = {
                                            menuOpen = false
                                            setPin = true
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text("Rename") },
                                    onClick = {
                                        menuOpen = false
                                        renameOpen = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete") },
                                    onClick = {
                                        menuOpen = false
                                        deleteOpen = true
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
                val page = selectedPage
                if (multiSelected.isNotEmpty()) {
                    val ids = multiSelected.toList()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                viewModel.rotatePages(document.id, ids)
                                multiSelected = emptySet()
                            },
                            enabled = !viewModel.busy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Rotate")
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            OutlinedButton(
                                onClick = { filterMenuOpen = true },
                                enabled = !viewModel.busy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Filter")
                            }
                            DropdownMenu(
                                expanded = filterMenuOpen,
                                onDismissRequest = { filterMenuOpen = false }
                            ) {
                                DocumentFilter.entries.forEach { filter ->
                                    DropdownMenuItem(
                                        text = { Text(filter.displayName) },
                                        onClick = {
                                            filterMenuOpen = false
                                            viewModel.applyFilterToPages(document.id, ids, filter)
                                            multiSelected = emptySet()
                                        }
                                    )
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { deleteMultiOpen = true },
                            enabled = !viewModel.busy,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Delete")
                        }
                    }
                } else if (page != null) {
                    val index = document.pages.indexOfFirst { it.id == page.id }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PageAction(Icons.Outlined.ArrowBack, "Left", enabled = index > 0) {
                            viewModel.movePage(document.id, page.id, index - 1)
                            selectedPage = null
                        }
                        PageAction(Icons.Outlined.ArrowForward, "Right", enabled = index < document.pages.lastIndex) {
                            viewModel.movePage(document.id, page.id, index + 1)
                            selectedPage = null
                        }
                        PageAction(Icons.Outlined.RotateRight, "Rotate") {
                            viewModel.rotatePage(document.id, page.id)
                            selectedPage = null
                        }
                        PageAction(Icons.Default.ContentCopy, "Copy") {
                            viewModel.duplicatePage(document.id, page.id)
                            selectedPage = null
                        }
                        PageAction(Icons.Outlined.Delete, "Delete") {
                            deletePageTarget = page
                        }
                        PageAction(Icons.Outlined.BrandingWatermark, "Watermark") {
                            watermarkPage = page
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onImportPage,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Outlined.PhotoLibrary, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Import")
                        }
                        Button(
                            onClick = onAddPage,
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = Brand)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Add page")
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (document.pages.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_capture_add),
                        contentDescription = null,
                        modifier = Modifier.size(96.dp)
                    )
                    Spacer(Modifier.height(16.dp))
                    Text("No pages yet", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Add a page to start building this document.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(document.pages, key = { _, page -> page.id }) { index, page ->
                        PageTile(
                            index = index,
                            page = page,
                            selected = selectedPage?.id == page.id ||
                                page.id in multiSelected,
                            onClick = {
                                if (multiSelected.isNotEmpty()) {
                                    multiSelected = if (page.id in multiSelected) {
                                        multiSelected - page.id
                                    } else {
                                        multiSelected + page.id
                                    }
                                } else if (selectedPage != null) selectedPage = page
                                else onOpenPage(page.id)
                            },
                            onLongClick = {
                                selectedPage = null
                                multiSelected = multiSelected + page.id
                            },
                            onEdit = { onEditPage(page.id) }
                        )
                    }
                }
            }
            if (ocrBusy || exporting || exportingImages || viewModel.busy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Brand)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            when {
                                ocrBusy -> "Recognizing text…"
                                exportingImages -> "Exporting images…"
                                exporting -> "Creating PDF…"
                                viewModel.batchEditProgress != null -> {
                                    val (done, total) = viewModel.batchEditProgress!!
                                    "Editing page $done of $total…"
                                }
                                else -> "Working…"
                            }
                        )
                    }
                }
            }
        }
    }

    if (tagDialog) {
        var editTags by remember(document.id) { mutableStateOf(document.tags) }
        var newTag by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { tagDialog = false },
            title = { Text("Edit tags") },
            text = {
                Column {
                    if (editTags.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            editTags.forEach { tag ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(MaterialTheme.colorScheme.primaryContainer)
                                        .clickable { editTags = editTags - tag }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = "$tag  ✕",
                                        fontSize = 12.sp,
                                        color = Brand
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextField(
                            value = newTag,
                            onValueChange = { newTag = it },
                            singleLine = true,
                            label = { Text("New tag") },
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val clean = newTag.trim()
                                if (clean.isNotBlank() && !editTags.contains(clean)) {
                                    editTags = editTags + clean
                                }
                                newTag = ""
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Brand)
                        ) {
                            Text("Add")
                        }
                    }
                    val suggestions = allTags.filterNot { editTags.contains(it) }
                    if (suggestions.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = "Used before",
                            fontSize = 12.sp,
                            color = Muted
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            suggestions.forEach { tag ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .clickable { editTags = editTags + tag }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(text = tag, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Tap a tag to remove it.",
                        fontSize = 11.sp,
                        color = Muted
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.updateTags(document.id, editTags)
                        tagDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { tagDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (watermarkPage != null || watermarkAll) {
        var text by remember { mutableStateOf("Scanned with Repdoc Scanner") }
        val targetPage = watermarkPage
        AlertDialog(
            onDismissRequest = { watermarkPage = null; watermarkAll = false },
            title = {
                Text(if (watermarkAll) "Watermark all pages" else "Watermark page")
            },
            text = {
                Column {
                    TextField(
                        value = text,
                        onValueChange = { text = it },
                        singleLine = true,
                        label = { Text("Watermark text") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "The clean original is kept, so the watermark can " +
                            "be removed by changing the page filter.",
                        fontSize = 11.sp,
                        color = Muted
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (text.isNotBlank()) {
                            if (watermarkAll) {
                                viewModel.applyWatermarkToAllPages(document.id, text)
                            } else if (targetPage != null) {
                                viewModel.applyWatermarkToPage(document.id, targetPage.id, text)
                            }
                        }
                        watermarkPage = null
                        watermarkAll = false
                    }
                ) { Text("Apply") }
            },
            dismissButton = {
                TextButton(onClick = { watermarkPage = null; watermarkAll = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    if (setPin) {
        SetPinDialog(
            title = "Lock document",
            onSave = { pin ->
                viewModel.setDocumentLock(document.id, pin)
                setPin = false
            },
            onDismiss = { setPin = false }
        )
    }
    if (removeLock) {
        AlertDialog(
            onDismissRequest = { removeLock = false },
            title = { Text("Remove lock?") },
            text = { Text("“${document.name}” will no longer need a PIN to open.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.setDocumentLock(document.id, null)
                        removeLock = false
                    }
                ) { Text("Remove lock") }
            },
            dismissButton = {
                TextButton(onClick = { removeLock = false }) { Text("Cancel") }
            }
        )
    }

    if (renameOpen) {
        var name by remember(document.id) { mutableStateOf(document.name) }
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            title = { Text("Rename document") },
            text = {
                TextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text("Document name") }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.rename(document.id, name)
                        renameOpen = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renameOpen = false }) { Text("Cancel") }
            }
        )
    }

    deletePageTarget?.let { page ->
        AlertDialog(
            onDismissRequest = { deletePageTarget = null },
            title = { Text("Delete page?") },
            text = { Text("This removes the selected page from the document.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deletePage(document.id, page.id)
                        selectedPage = null
                        deletePageTarget = null
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deletePageTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (deleteMultiOpen) {
        val count = multiSelected.size
        AlertDialog(
            onDismissRequest = { deleteMultiOpen = false },
            title = { Text("Delete $count pages?") },
            text = { Text("This removes the selected pages from the document.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deletePages(document.id, multiSelected.toList())
                        multiSelected = emptySet()
                        deleteMultiOpen = false
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteMultiOpen = false }) { Text("Cancel") }
            }
        )
    }

    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text("Delete document?") },
            text = { Text("This removes \"${document.name}\" and all its pages.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.delete(document.id)
                        deleteOpen = false
                        onDeleted()
                    }
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteOpen = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun PageAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            icon,
            contentDescription = label,
            tint = if (enabled) MaterialTheme.colorScheme.onSurface else Muted,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            fontSize = 10.sp,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else Muted
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PageTile(
    index: Int,
    page: Page,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) Brand else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(16.dp)
            )
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.72f)
                .clip(RoundedCornerShape(11.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = File(page.imagePath),
                contentDescription = "Page ${index + 1}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (selected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Brand.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(7.dp)
                    .size(30.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .clickable(onClick = onEdit),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Outlined.Edit,
                    contentDescription = "Edit page",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.55f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "${index + 1}",
                    color = Color.White,
                    fontSize = 11.sp
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Page ${index + 1}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (!page.ocrText.isNullOrBlank()) {
                Icon(
                    Icons.Outlined.TextFields,
                    contentDescription = null,
                    tint = Brand,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
