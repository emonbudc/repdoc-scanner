package com.repdoc.scanner.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.repdoc.scanner.R
import com.repdoc.scanner.util.DocxExporter
import com.repdoc.scanner.util.ExportUtils
import com.repdoc.scanner.util.ImageProcessor
import com.repdoc.scanner.util.OcrEngine
import com.repdoc.scanner.util.OcrLanguage
import com.repdoc.scanner.util.PdfImporter
import com.repdoc.scanner.util.PdfTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val Brand = Color(0xFF00B796)
private val Muted = Color(0xFF9C9C9C)

enum class PdfToolType(
    val title: String,
    val subtitle: String,
    @DrawableRes val icon: Int
) {
    TO_IMAGE("PDF to images", "Save each page as JPEG", R.drawable.ic_pdf_to_image),
    MERGE("Merge PDFs", "Combine PDFs into one file", R.drawable.ic_pdf_merge),
    REORDER("Reorder PDF", "Change page order", R.drawable.ic_pdf_reorder),
    SPLIT("Split PDF", "Extract selected pages", R.drawable.ic_pdf_split),
    BOOK_SPLIT("Split book PDF", "Split each spread into two pages", R.drawable.ic_book),
    COMPRESS("Compress PDF", "Make the file smaller", R.drawable.ic_pdf_compress),
    WATERMARK("Watermark PDF", "Add text to every page", R.drawable.ic_pdf_watermark),
    PDF_TO_WORD("PDF to Word", "OCR pages into a .docx", R.drawable.ic_word)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfToolsScreen(
    tool: PdfToolType,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var pages by remember { mutableStateOf<List<Bitmap>>(emptyList()) }
    var uris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var names by remember { mutableStateOf<List<String>>(emptyList()) }
    var pageCounts by remember { mutableStateOf<List<Int>>(emptyList()) }
    var sourceName by remember { mutableStateOf("PDF") }
    var status by remember { mutableStateOf<String?>(null) }
    var openedPicker by remember { mutableStateOf(false) }
    var selectedPages by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var quality by remember { mutableStateOf(60) }
    var originalSize by remember { mutableStateOf(-1L) }
    var compressedSize by remember { mutableStateOf<Long?>(null) }
    var watermarkText by remember { mutableStateOf("Scanned with Repdoc Scanner") }

    fun reset() {
        pages = emptyList()
        uris = emptyList()
        names = emptyList()
        pageCounts = emptyList()
        status = null
        selectedPages = emptySet()
        originalSize = -1L
        compressedSize = null
    }

    val singlePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            status = null
            val name = withContext(Dispatchers.IO) { PdfTools.displayName(context, uri) }
            val size = withContext(Dispatchers.IO) { PdfTools.fileSize(context, uri) }
            val rendered = withContext(Dispatchers.IO) {
                when (tool) {
                    PdfToolType.TO_IMAGE -> PdfImporter.import(context, uri, 100, 2200)
                    PdfToolType.REORDER -> PdfImporter.import(context, uri, 100, 1400)
                    PdfToolType.SPLIT -> PdfImporter.import(context, uri, 100, 2200)
                    PdfToolType.BOOK_SPLIT -> PdfImporter.import(context, uri, 100, 2200)
                    PdfToolType.PDF_TO_WORD -> PdfImporter.import(context, uri, 100, 2200)
                    PdfToolType.COMPRESS -> emptyList()
                    PdfToolType.WATERMARK -> emptyList()
                    PdfToolType.MERGE -> emptyList()
                }
            }
            sourceName = name.removeSuffix(".pdf").ifBlank { "PDF" }
            pages = rendered
            uris = listOf(uri)
            names = listOf(name)
            originalSize = size
            compressedSize = null
            if (rendered.isEmpty() && tool != PdfToolType.COMPRESS &&
                tool != PdfToolType.WATERMARK
            ) {
                Toast.makeText(context, "Could not read PDF", Toast.LENGTH_SHORT).show()
            }
            busy = false
        }
    }

    val multiplePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { picked ->
        if (picked.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            status = null
            val displayNames = withContext(Dispatchers.IO) {
                picked.map { PdfTools.displayName(context, it) }
            }
            val counts = withContext(Dispatchers.IO) {
                picked.map { PdfTools.pageCount(context, it) }
            }
            uris = picked
            names = displayNames
            pageCounts = counts
            pages = emptyList()
            busy = false
        }
    }

    fun openPicker() {
        when (tool) {
            PdfToolType.MERGE -> multiplePicker.launch(arrayOf("application/pdf"))
            else -> singlePicker.launch(arrayOf("application/pdf"))
        }
    }

    LaunchedEffect(tool) {
        if (!openedPicker) {
            openedPicker = true
            openPicker()
        }
    }

    fun movePage(from: Int, to: Int) {
        if (to !in pages.indices) return
        val updated = pages.toMutableList()
        val page = updated.removeAt(from)
        updated.add(to, page)
        pages = updated
    }

    fun saveImages() {
        scope.launch {
            busy = true
            val saved = withContext(Dispatchers.IO) {
                PdfTools.saveImages(context, pages, sourceName)
            }
            busy = false
            status = if (saved > 0) "Saved $saved images to Downloads" else "Could not save images"
        }
    }

    fun mergePdfs() {
        scope.launch {
            busy = true
            val temp = File(context.cacheDir, "merged_${System.currentTimeMillis()}.pdf")
            val count = withContext(Dispatchers.IO) {
                PdfTools.merge(context, uris, temp)
            }
            if (count > 0) {
                val name = "Merged_${System.currentTimeMillis()}.pdf"
                val saved = withContext(Dispatchers.IO) {
                    ExportUtils.saveToDownloads(context, temp, name, "application/pdf")
                }
                status = if (saved != null) "Merged $count pages to Downloads" else "Could not save merged PDF"
            } else {
                status = "Could not merge these PDFs"
            }
            temp.delete()
            busy = false
        }
    }

    fun saveReordered() {
        scope.launch {
            busy = true
            val temp = File(context.cacheDir, "reordered_${System.currentTimeMillis()}.pdf")
            val created = withContext(Dispatchers.IO) {
                PdfTools.createPdf(pages, temp)
            }
            if (created) {
                val name = "${sourceName}_reordered.pdf"
                val saved = withContext(Dispatchers.IO) {
                    ExportUtils.saveToDownloads(context, temp, name, "application/pdf")
                }
                status = if (saved != null) "Saved reordered PDF to Downloads" else "Could not save PDF"
            } else {
                status = "Could not create PDF"
            }
            temp.delete()
            busy = false
        }
    }

    fun saveSplit() {
        scope.launch {
            busy = true
            val uri = uris.firstOrNull()
            val temp = File(context.cacheDir, "split_${System.currentTimeMillis()}.pdf")
            val count = withContext(Dispatchers.IO) {
                if (uri != null) PdfTools.split(context, uri, selectedPages.sorted(), temp)
                else 0
            }
            if (count > 0) {
                val name = "${sourceName}_split.pdf"
                val saved = withContext(Dispatchers.IO) {
                    ExportUtils.saveToDownloads(context, temp, name, "application/pdf")
                }
                status = if (saved != null) "Saved split PDF ($count pages) to Downloads"
                else "Could not save PDF"
            } else {
                status = "Could not split this PDF"
            }
            temp.delete()
            busy = false
        }
    }

    /** Splits every spread page of a book PDF into two pages and writes a
     *  new PDF with twice the pages. Pages that do not split stay whole. */
    fun saveBookSplit() {
        scope.launch {
            busy = true
            val temp = File(context.cacheDir, "book_split_${System.currentTimeMillis()}.pdf")
            val created = withContext(Dispatchers.IO) {
                val splitPages = ArrayList<Bitmap>()
                val createdHalves = ArrayList<Bitmap>()
                try {
                    for (page in pages) {
                        val pair = ImageProcessor.splitBookPage(page)
                        if (pair != null) {
                            splitPages.add(pair.first)
                            splitPages.add(pair.second)
                            createdHalves.add(pair.first)
                            createdHalves.add(pair.second)
                        } else {
                            splitPages.add(page)
                        }
                    }
                    PdfTools.createPdf(splitPages, temp)
                } finally {
                    createdHalves.forEach { it.recycle() }
                }
            }
            if (created) {
                val name = "${sourceName}_book_split.pdf"
                val saved = withContext(Dispatchers.IO) {
                    ExportUtils.saveToDownloads(context, temp, name, "application/pdf")
                }
                status = if (saved != null) "Book PDF split and saved to Downloads"
                else "Could not save PDF"
            } else {
                status = "Could not split this book PDF"
            }
            temp.delete()
            busy = false
        }
    }

    fun compressPdf() {
        scope.launch {
            busy = true
            val uri = uris.firstOrNull()
            val temp = File(context.cacheDir, "compressed_${System.currentTimeMillis()}.pdf")
            val size = withContext(Dispatchers.IO) {
                if (uri != null) PdfTools.compress(context, uri, quality, temp) else 0L
            }
            if (size > 0) {
                compressedSize = size
                val name = "${sourceName}_compressed.pdf"
                val saved = withContext(Dispatchers.IO) {
                    ExportUtils.saveToDownloads(context, temp, name, "application/pdf")
                }
                status = if (saved != null) {
                    if (originalSize > 0 && size >= originalSize) {
                        "Already small: ${formatSize(originalSize)} → ${formatSize(size)}"
                    } else {
                        "Compressed to ${formatSize(size)} and saved to Downloads"
                    }
                } else "Could not save PDF"
            } else {
                status = "Could not compress this PDF"
            }
            temp.delete()
            busy = false
        }
    }

    /** OCRs every rendered page (Bangla + English) and writes one .docx. */
    fun saveAsWord() {
        scope.launch {
            busy = true
            status = "Reading text from ${pages.size} pages…"
            val texts = withContext(Dispatchers.IO) {
                pages.map { page ->
                    runCatching {
                        OcrEngine.recognize(context, page, OcrLanguage.BANGLA_ENGLISH)
                    }.getOrDefault("")
                }
            }
            val temp = File(context.cacheDir, "pdf_word_${System.currentTimeMillis()}.docx")
            val ok = withContext(Dispatchers.IO) {
                DocxExporter.export(texts, temp)
            }
            if (ok) {
                val name = "${sourceName}.docx"
                val saved = withContext(Dispatchers.IO) {
                    ExportUtils.saveToDownloads(
                        context,
                        temp,
                        name,
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                    )
                }
                val nonEmpty = texts.count { it.isNotBlank() }
                status = if (saved != null) {
                    "Saved $name to Downloads ($nonEmpty of ${texts.size} pages had text)"
                } else "Could not save Word file"
            } else {
                status = "Could not create Word file"
            }
            temp.delete()
            busy = false
        }
    }

    fun saveWatermark() {
        scope.launch {
            busy = true
            val uri = uris.firstOrNull()
            val temp = File(context.cacheDir, "watermarked_${System.currentTimeMillis()}.pdf")
            val ok = withContext(Dispatchers.IO) {
                if (uri != null) PdfTools.addWatermarkToPdf(context, uri, watermarkText, temp)
                else false
            }
            if (ok) {
                val name = "${sourceName}_watermarked.pdf"
                val saved = withContext(Dispatchers.IO) {
                    ExportUtils.saveToDownloads(context, temp, name, "application/pdf")
                }
                status = if (saved != null) "Watermarked PDF saved to Downloads"
                else "Could not save PDF"
            } else {
                status = "Could not add a watermark to this PDF"
            }
            temp.delete()
            busy = false
        }
    }

    val canSave = when (tool) {
        PdfToolType.TO_IMAGE -> pages.isNotEmpty()
        PdfToolType.MERGE -> uris.isNotEmpty()
        PdfToolType.REORDER -> pages.isNotEmpty()
        PdfToolType.SPLIT -> selectedPages.isNotEmpty()
        PdfToolType.BOOK_SPLIT -> pages.isNotEmpty()
        PdfToolType.COMPRESS -> uris.isNotEmpty()
        PdfToolType.WATERMARK -> uris.isNotEmpty() && watermarkText.isNotBlank()
        PdfToolType.PDF_TO_WORD -> pages.isNotEmpty()
    }
    val actionLabel = when (tool) {
        PdfToolType.TO_IMAGE -> "Save ${pages.size} images"
        PdfToolType.MERGE -> "Merge ${uris.size} PDFs"
        PdfToolType.REORDER -> "Save reordered PDF"
        PdfToolType.SPLIT -> "Save ${selectedPages.size} pages as PDF"
        PdfToolType.BOOK_SPLIT -> "Split book PDF (${pages.size} → ${pages.size * 2} pages)"
        PdfToolType.COMPRESS -> "Compress PDF"
        PdfToolType.WATERMARK -> "Add watermark"
        PdfToolType.PDF_TO_WORD -> "Save as Word (.docx)"
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(tool.title, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        reset()
                        openPicker()
                    }) {
                        Icon(Icons.Outlined.FolderOpen, contentDescription = "Choose PDF")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 8.dp) {
                Column(modifier = Modifier.padding(12.dp)) {
                    status?.let {
                        Text(it, fontSize = 12.sp, color = if (it.startsWith("Could")) Color(0xFFD34A4A) else Brand)
                        Spacer(Modifier.height(6.dp))
                    }
                    Button(
                        onClick = {
                            when (tool) {
                                PdfToolType.TO_IMAGE -> saveImages()
                                PdfToolType.MERGE -> mergePdfs()
                                PdfToolType.REORDER -> saveReordered()
                                PdfToolType.SPLIT -> saveSplit()
                                PdfToolType.BOOK_SPLIT -> saveBookSplit()
                                PdfToolType.COMPRESS -> compressPdf()
                                PdfToolType.WATERMARK -> saveWatermark()
                                PdfToolType.PDF_TO_WORD -> saveAsWord()
                            }
                        },
                        enabled = canSave && !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand)
                    ) {
                        Text(actionLabel, fontSize = 14.sp)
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
            when {
                busy -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Brand)
                }
                tool == PdfToolType.MERGE && uris.isNotEmpty() -> MergeContent(
                    names = names,
                    pageCounts = pageCounts
                )
                tool == PdfToolType.REORDER && pages.isNotEmpty() -> ReorderContent(
                    pages = pages,
                    onMove = ::movePage
                )
                tool == PdfToolType.SPLIT && pages.isNotEmpty() -> SplitContent(
                    pages = pages,
                    selected = selectedPages,
                    onToggle = { index ->
                        selectedPages = if (selectedPages.contains(index)) {
                            selectedPages - index
                        } else {
                            selectedPages + index
                        }
                    }
                )
                tool == PdfToolType.BOOK_SPLIT && pages.isNotEmpty() -> BookSplitContent(
                    pages = pages
                )
                tool == PdfToolType.COMPRESS && uris.isNotEmpty() -> CompressContent(
                    originalSize = originalSize,
                    compressedSize = compressedSize,
                    quality = quality,
                    onQualityChange = { quality = it }
                )
                tool == PdfToolType.WATERMARK && uris.isNotEmpty() -> WatermarkContent(
                    text = watermarkText,
                    onTextChange = { watermarkText = it }
                )
                pages.isNotEmpty() -> ImageGrid(pages)
                else -> EmptyPdfContent(
                    tool = tool,
                    onPick = { openPicker() }
                )
            }
        }
    }
}

@Composable
private fun EmptyPdfContent(tool: PdfToolType, onPick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            Icons.Outlined.PictureAsPdf,
            contentDescription = null,
            tint = Muted,
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(tool.subtitle, fontSize = 14.sp, color = Muted)
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = onPick,
            colors = ButtonDefaults.buttonColors(containerColor = Brand)
        ) {
            Text(if (tool == PdfToolType.MERGE) "Choose PDFs" else "Choose PDF")
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes < 0) return "Unknown"
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return "%.1f KB".format(kb)
    return "%.1f MB".format(kb / 1024.0)
}

@Composable
private fun WatermarkContent(
    text: String,
    onTextChange: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
    ) {
        Text(
            text = "Watermark text",
            fontSize = 12.sp,
            color = Muted
        )
        Spacer(Modifier.height(8.dp))
        TextField(
            value = text,
            onValueChange = onTextChange,
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = "The text is drawn semi-transparent at the bottom-right " +
                "of every page, in white with a dark shadow so it stays " +
                "readable on light and dark pages.",
            fontSize = 12.sp,
            color = Muted
        )
    }
}

@Composable
private fun CompressContent(
    originalSize: Long,
    compressedSize: Long?,
    quality: Int,
    onQualityChange: (Int) -> Unit
) {
    val options = listOf("Large" to 85, "Medium" to 60, "Small" to 40)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(20.dp)
    ) {
        Text(
            text = "Original size",
            fontSize = 12.sp,
            color = Muted
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = formatSize(originalSize),
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        compressedSize?.let { size ->
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Compressed size: ${formatSize(size)}",
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = Brand
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = "Quality",
            fontSize = 12.sp,
            color = Muted
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { (label, value) ->
                val selected = quality == value
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (selected) Brand
                            else MaterialTheme.colorScheme.surface
                        )
                        .border(
                            1.dp,
                            if (selected) Brand else MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(50)
                        )
                        .clickable { onQualityChange(value) }
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) Color.White
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Pages are re-rendered as images at the chosen quality. " +
                "Small gives the tiniest file; Large keeps the most detail.",
            fontSize = 12.sp,
            color = Muted
        )
    }
}

/** Book split: every spread page becomes two pages in the new PDF. */
@Composable
private fun BookSplitContent(pages: List<Bitmap>) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Each spread is split at the fold — ${pages.size} pages become " +
                "${pages.size * 2}. Pages that do not split stay whole.",
            fontSize = 12.sp,
            color = Muted,
            modifier = Modifier.padding(16.dp)
        )
        ImageGrid(pages)
    }
}

@Composable
private fun SplitContent(
    pages: List<Bitmap>,
    selected: Set<Int>,
    onToggle: (Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Tap pages to select them for the new PDF (${selected.size} selected)",
            fontSize = 12.sp,
            color = Muted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(pages) { index, bitmap ->
                val isSelected = selected.contains(index)
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) Brand
                            else MaterialTheme.colorScheme.outlineVariant,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable { onToggle(index) }
                        .padding(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(0.72f)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Page ${index + 1}",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Brand.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = Brand,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Page ${index + 1}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
            }
        }
    }
}

@Composable
private fun ImageGrid(pages: List<Bitmap>) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(pages) { index, bitmap ->
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Page ${index + 1}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "Page ${index + 1}",
                    fontSize = 11.sp,
                    color = Muted,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
            }
        }
    }
}

@Composable
private fun ReorderContent(pages: List<Bitmap>, onMove: (Int, Int) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        itemsIndexed(pages) { index, bitmap ->
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.72f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = "Page ${index + 1}",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Page ${index + 1}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onMove(index, index - 1) },
                        enabled = index > 0,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                    }
                    IconButton(
                        onClick = { onMove(index, index + 1) },
                        enabled = index < pages.lastIndex,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun MergeContent(names: List<String>, pageCounts: List<Int>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                "The PDFs are merged in this order. Use Choose PDF to pick them again.",
                fontSize = 12.sp,
                color = Muted
            )
        }
        items(names.size) { index ->
            val name = names[index]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Outlined.PictureAsPdf,
                    contentDescription = null,
                    tint = Brand,
                    modifier = Modifier.size(28.dp)
                )
                Spacer(Modifier.size(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${pageCounts.getOrNull(index) ?: 0} pages",
                        fontSize = 11.sp,
                        color = Muted
                    )
                }
            }
        }
        item {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            Spacer(Modifier.height(6.dp))
            Text(
                "Total: ${pageCounts.sum()} pages",
                fontSize = 13.sp,
                color = Muted
            )
        }
    }
}
