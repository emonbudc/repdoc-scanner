package com.repdoc.scanner.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.repdoc.scanner.AppViewModel
import com.repdoc.scanner.util.DocxExporter
import com.repdoc.scanner.util.ExportUtils
import com.repdoc.scanner.util.ImageProcessor
import com.repdoc.scanner.util.OcrEngine
import com.repdoc.scanner.util.OcrLanguage
import com.repdoc.scanner.util.XlsxExporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val Brand = Color(0xFF00B796)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OcrScreen(
    documentId: String,
    pageId: String,
    viewModel: AppViewModel,
    onBack: () -> Unit,
    autoRun: Boolean = false,
    onEdit: (android.graphics.Bitmap) -> Unit
) {
    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val document = documents.firstOrNull { it.id == documentId }
    val page = document?.pages?.firstOrNull { it.id == pageId }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var text by remember(page?.ocrText) { mutableStateOf(page?.ocrText.orEmpty()) }
    var recognizing by remember { mutableStateOf(false) }
    var bitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    var language by remember { mutableStateOf(OcrLanguage.BANGLA_ENGLISH) }
    var languageMenu by remember { mutableStateOf(false) }
    var autoStarted by remember(pageId) { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var editedText by remember { mutableStateOf("") }
    val batchRunning = viewModel.batchOcrRunning
    val batchProgress = viewModel.batchOcrProgress
    val pageCount = document?.pages?.size ?: 0
    val pagesWithText = document?.pages?.count { !it.ocrText.isNullOrBlank() } ?: 0

    LaunchedEffect(pageId) {
        if (page == null) return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) { ImageProcessor.decodeFile(page.imagePath, 2400) }
    }

    fun recognize() {
        val image = bitmap ?: return
        if (recognizing) return
        recognizing = true
        scope.launch {
            val result = runCatching {
                OcrEngine.recognize(context, image, language)
            }.getOrDefault("")
            recognizing = false
            if (result.isNotBlank()) {
                text = result
                viewModel.updateOcr(documentId, pageId, result)
            }
        }
    }

    LaunchedEffect(pageId, autoRun, bitmap, text) {
        if (autoRun && !autoStarted && bitmap != null && text.isBlank()) {
            autoStarted = true
            recognize()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Page text") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Box {
                        TextButton(onClick = { languageMenu = true }) {
                            Text(language.shortLabel, color = MaterialTheme.colorScheme.onSurface)
                        }
                        DropdownMenu(
                            expanded = languageMenu,
                            onDismissRequest = { languageMenu = false }
                        ) {
                            OcrLanguage.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    onClick = {
                                        language = option
                                        languageMenu = false
                                    }
                                )
                            }
                        }
                    }
                    IconButton(
                        onClick = { recognize() },
                        enabled = bitmap != null && !recognizing
                    ) {
                        Icon(Icons.Outlined.TextFields, contentDescription = "Recognize text")
                    }
                    IconButton(
                        onClick = { bitmap?.let(onEdit) },
                        enabled = bitmap != null
                    ) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit page")
                    }
                    IconButton(
                        onClick = { clipboard.setText(AnnotatedString(text)) },
                        enabled = text.isNotBlank()
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy text")
                    }
                    IconButton(
                        onClick = {
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share text"))
                        },
                        enabled = text.isNotBlank()
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "Share text")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
        ) {
            val image = bitmap
            if (image != null) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Image(
                        bitmap = image.asImageBitmap(),
                        contentDescription = "Page image",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .padding(16.dp)
                            .clickable { if (!recognizing) recognize() }
                    )
                    if (text.isBlank() && !recognizing) {
                        Text(
                            "Tap image to recognize",
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            color = Color.White
                        )
                    }
                }
            }
            if (recognizing) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Brand)
                        Spacer(Modifier.height(10.dp))
                        Text("Recognizing ${language.label}…")
                    }
                }
            } else if (text.isBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "No text recognized yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    Button(
                        onClick = { recognize() },
                        enabled = bitmap != null,
                        colors = ButtonDefaults.buttonColors(containerColor = Brand)
                    ) {
                        Text("Recognize text")
                    }
                }
            } else if (editing) {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .padding(horizontal = 20.dp),
                    label = { Text("Correct the text") }
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            text = editedText
                            viewModel.updateOcr(documentId, pageId, editedText)
                            editing = false
                        },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand)
                    ) {
                        Text("Save corrections")
                    }
                    OutlinedButton(
                        onClick = { editing = false },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                }
            } else {
                SelectionContainer {
                    Text(
                        text = text,
                        modifier = Modifier.padding(20.dp),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            editedText = text
                            editing = true
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Correct text")
                    }
                }
            }
            // Batch OCR + TXT export for the whole document.
            Spacer(Modifier.height(20.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                Text(
                    text = "Batch OCR",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "$pagesWithText of $pageCount pages have text",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                if (batchProgress != null && (batchRunning || batchProgress.first > 0)) {
                    val (done, total) = batchProgress
                    LinearProgressIndicator(
                        progress = { if (total > 0) done.toFloat() / total else 0f },
                        modifier = Modifier.fillMaxWidth(),
                        color = Brand
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (batchRunning) "Recognizing page $done of $total…"
                        else "Done: $done of $total pages",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = { viewModel.runBatchOcr(documentId, language) },
                        enabled = !batchRunning && pageCount > 0,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand)
                    ) {
                        Text("OCR all pages")
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val combined = withContext(Dispatchers.Default) {
                                    viewModel.combinedOcrText(documentId)
                                }
                                if (combined.isBlank()) {
                                    Toast.makeText(
                                        context,
                                        "No OCR text to export yet",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    return@launch
                                }
                                val safeName = (document?.name ?: "Document")
                                    .replace(Regex("[^A-Za-z0-9._ -]"), "_")
                                    .ifBlank { "Document" }
                                val uri = withContext(Dispatchers.IO) {
                                    ExportUtils.saveText(context, combined, "$safeName.txt")
                                }
                                Toast.makeText(
                                    context,
                                    if (uri != null) "Saved $safeName.txt to Downloads"
                                    else "Could not save TXT file",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        enabled = pagesWithText > 0,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Export TXT")
                    }
                }
                Spacer(Modifier.height(10.dp))
                // Word / Excel export for this page's OCR text.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val safeName = (document?.name ?: "Document")
                                    .replace(Regex("[^A-Za-z0-9._ -]"), "_")
                                    .ifBlank { "Document" }
                                val temp = withContext(Dispatchers.IO) {
                                    File(context.cacheDir, "page_${System.currentTimeMillis()}.docx")
                                        .also { DocxExporter.exportText(text, it) }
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
                        enabled = text.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Export Word")
                    }
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                val safeName = (document?.name ?: "Document")
                                    .replace(Regex("[^A-Za-z0-9._ -]"), "_")
                                    .ifBlank { "Document" }
                                val temp = withContext(Dispatchers.IO) {
                                    File(context.cacheDir, "page_${System.currentTimeMillis()}.xlsx")
                                        .also { XlsxExporter.export(text, it) }
                                }
                                val uri = withContext(Dispatchers.IO) {
                                    ExportUtils.saveToDownloads(
                                        context,
                                        temp,
                                        "$safeName.xlsx",
                                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                                    )
                                }
                                temp.delete()
                                Toast.makeText(
                                    context,
                                    if (uri != null) "Saved $safeName.xlsx to Downloads"
                                    else "Could not save Excel file",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        enabled = text.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Export Excel")
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
