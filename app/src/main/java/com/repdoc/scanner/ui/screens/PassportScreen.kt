package com.repdoc.scanner.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.repdoc.scanner.util.AutoCrop
import com.repdoc.scanner.util.DocumentFilter
import com.repdoc.scanner.util.ImageProcessor
import com.repdoc.scanner.util.NativeFilters
import com.repdoc.scanner.util.PdfImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.min

private val Brand = Color(0xFF00B796)
private val Muted = Color(0xFF9C9C9C)

private enum class PassportSide { LEFT, RIGHT }

/**
 * Passport / certificate mode (phase 3, 4.1): captures the two pages of an
 * open passport — either one page at a time, or a single photo of the open
 * spread (split at the fold with [AutoCrop.detectHalf]) — and places them
 * side by side on one white A4 landscape page. Modelled on IdCardScreen;
 * the result flows through the normal saveCurrent() path.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PassportScreen(
    onBack: () -> Unit,
    onCreate: (Bitmap) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var left by remember { mutableStateOf<Bitmap?>(null) }
    var right by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var captureSide by remember { mutableStateOf(PassportSide.LEFT) }
    var captureFile by remember { mutableStateOf<File?>(null) }
    var gallerySide by remember { mutableStateOf(PassportSide.LEFT) }
    var cropSource by remember { mutableStateOf<Bitmap?>(null) }
    var cropSide by remember { mutableStateOf<PassportSide?>(null) }
    var selectedFilter by remember { mutableStateOf(DocumentFilter.MAGIC_COLOR) }

    fun setSide(side: PassportSide, bitmap: Bitmap) {
        if (side == PassportSide.LEFT) left = bitmap else right = bitmap
    }

    val captureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val file = captureFile
        captureFile = null
        if (!success) {
            file?.delete()
            return@rememberLauncherForActivityResult
        }
        if (file == null || !file.isFile) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val bitmap = withContext(Dispatchers.IO) {
                ImageProcessor.decodeFile(file.absolutePath, 2400)
            }
            if (bitmap != null) {
                cropSource = bitmap
                cropSide = captureSide
            } else {
                Toast.makeText(context, "Could not read captured photo", Toast.LENGTH_SHORT).show()
            }
            file.delete()
            busy = false
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val bitmap = withContext(Dispatchers.IO) {
                ImageProcessor.decodeBitmap(context, uri, 2400)
            }
            if (bitmap != null) {
                cropSource = bitmap
                cropSide = gallerySide
            } else {
                Toast.makeText(context, "Could not open image", Toast.LENGTH_SHORT).show()
            }
            busy = false
        }
    }

    /** One photo of the open passport: detect each half separately and fill both slots. */
    val spreadLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val prepared = withContext(Dispatchers.Default) {
                val bitmap = ImageProcessor.decodeBitmap(context, uri, 2400) ?: return@withContext null
                val scaled = ImageProcessor.scaled(bitmap, 2400)
                val leftPage = prepareSpreadHalf(context, scaled, left = true)
                val rightPage = prepareSpreadHalf(context, scaled, left = false)
                // Do not recycle `scaled`/`bitmap` here: the halves may share
                // their pixel buffer with the source bitmap.
                leftPage to rightPage
            }
            if (prepared != null) {
                left = prepared.first
                right = prepared.second
            } else {
                Toast.makeText(context, "Could not read spread photo", Toast.LENGTH_SHORT).show()
            }
            busy = false
        }
    }

    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val pages = withContext(Dispatchers.IO) {
                PdfImporter.import(context, uri, maxPages = 2, maxDimension = 2400)
            }
            if (pages.isEmpty()) {
                Toast.makeText(context, "Could not read PDF", Toast.LENGTH_SHORT).show()
            } else {
                val prepared = withContext(Dispatchers.Default) {
                    pages.map { prepareBitmap(context, it) }
                }
                left = prepared.getOrNull(0)
                right = prepared.getOrNull(1)
            }
            busy = false
        }
    }

    fun launchCapture(side: PassportSide) {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "passport_${side.name.lowercase()}_${System.currentTimeMillis()}.jpg")
        captureFile = file
        captureSide = side
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        captureLauncher.launch(uri)
    }

    val pendingCrop = cropSource
    val pendingSide = cropSide
    if (pendingCrop != null && pendingSide != null) {
        CropScreen(
            bitmap = pendingCrop,
            onBack = {
                cropSource = null
                cropSide = null
            },
            onDone = { cropped ->
                scope.launch {
                    val clean = withContext(Dispatchers.Default) {
                        ImageProcessor.cleanCardImage(cropped)
                    }
                    setSide(pendingSide, clean)
                    cropSource = null
                    cropSide = null
                }
            }
        )
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Passport", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { pdfLauncher.launch(arrayOf("application/pdf")) }) {
                        Icon(Icons.Outlined.PictureAsPdf, contentDescription = "Import PDF pages")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "Capture both pages of an open passport, or use one photo of the whole spread.",
                    fontSize = 13.sp,
                    color = Muted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PassportSlot(
                        title = "Left page",
                        hint = "Photo / data page",
                        bitmap = left,
                        onCapture = { launchCapture(PassportSide.LEFT) },
                        onGallery = {
                            gallerySide = PassportSide.LEFT
                            galleryLauncher.launch("image/*")
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PassportSlot(
                        title = "Right page",
                        hint = "Facing page",
                        bitmap = right,
                        onCapture = { launchCapture(PassportSide.RIGHT) },
                        onGallery = {
                            gallerySide = PassportSide.RIGHT
                            galleryLauncher.launch("image/*")
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedButton(
                    onClick = { spreadLauncher.launch("image/*") },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Outlined.Book, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Use one photo of the open spread")
                }
                Text(
                    "Filter both pages",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(DocumentFilter.entries, key = { it.name }) { filter ->
                        PassportFilterTile(
                            filter = filter,
                            selected = selectedFilter == filter,
                            onClick = { selectedFilter = filter }
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = {
                        val l = left
                        val r = right
                        if (l != null && r != null) {
                            busy = true
                            scope.launch {
                                val combined = runCatching {
                                    withContext(Dispatchers.Default) {
                                        val filteredLeft = ImageProcessor.cleanCardImage(
                                            NativeFilters.apply(l, selectedFilter)
                                        )
                                        val filteredRight = ImageProcessor.cleanCardImage(
                                            NativeFilters.apply(r, selectedFilter)
                                        )
                                        combinePassport(filteredLeft, filteredRight)
                                    }
                                }.getOrNull()
                                busy = false
                                if (combined != null) {
                                    onCreate(combined)
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Could not create passport page",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    },
                    enabled = left != null && right != null && !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Brand)
                ) {
                    Text("Create passport page", fontSize = 15.sp)
                }
                Text(
                    "Both pages are placed side by side on one white A4 landscape page.",
                    fontSize = 11.sp,
                    color = Muted
                )
            }
            if (busy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Brand)
                }
            }
        }
    }
}

@Composable
private fun PassportFilterTile(
    filter: DocumentFilter,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Brand.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Image(
            painter = androidx.compose.ui.res.painterResource(filter.iconRes),
            contentDescription = filter.displayName,
            modifier = Modifier.size(44.dp),
            contentScale = ContentScale.Crop
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = filter.displayName,
            fontSize = 8.sp,
            color = if (selected) Brand else Muted,
            maxLines = 1
        )
    }
}

@Composable
private fun PassportSlot(
    title: String,
    hint: String,
    bitmap: Bitmap?,
    onCapture: () -> Unit,
    onGallery: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                if (bitmap == null) "Empty" else "Ready",
                fontSize = 11.sp,
                color = if (bitmap == null) Muted else Brand
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.7f)
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Outlined.Book,
                        contentDescription = null,
                        tint = Muted,
                        modifier = Modifier.size(34.dp)
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(hint, fontSize = 11.sp, color = Muted)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onCapture, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text("Capture")
            }
            OutlinedButton(onClick = onGallery, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.size(6.dp))
                Text("Image")
            }
        }
    }
}

private suspend fun prepareBitmap(context: Context, bitmap: Bitmap): Bitmap =
    withContext(Dispatchers.IO) {
        val scaled = ImageProcessor.scaled(bitmap, 2400)
        runCatching {
            val detection = AutoCrop.detect(context, scaled)
            val cropped = if (detection != null) AutoCrop.crop(scaled, detection.corners) else scaled
            ImageProcessor.cleanCardImage(cropped)
        }.getOrDefault(scaled)
    }

/** One half of an open-spread photo: detect that half's page, crop it, clean it. */
private suspend fun prepareSpreadHalf(context: Context, bitmap: Bitmap, left: Boolean): Bitmap =
    withContext(Dispatchers.IO) {
        runCatching {
            val detection = AutoCrop.detectHalf(context, bitmap, left)
            val half = if (detection != null) {
                AutoCrop.crop(bitmap, detection.corners)
            } else {
                val halfWidth = bitmap.width / 2
                val x = if (left) 0 else halfWidth
                Bitmap.createBitmap(bitmap, x, 0, halfWidth, bitmap.height)
            }
            ImageProcessor.cleanCardImage(half)
        }.getOrDefault(
            run {
                val halfWidth = bitmap.width / 2
                val x = if (left) 0 else halfWidth
                Bitmap.createBitmap(bitmap, x, 0, halfWidth, bitmap.height)
            }
        )
    }

/** Two passport pages side by side on one white A4 landscape page (3508×2480). */
private fun combinePassport(left: Bitmap, right: Bitmap): Bitmap {
    val pageWidth = 3508
    val pageHeight = 2480
    val margin = 140
    val gap = 60
    val cellWidth = (pageWidth - margin * 2 - gap) / 2
    val cellHeight = pageHeight - margin * 2
    val leftScaled = fitToCell(left, cellWidth, cellHeight)
    val rightScaled = fitToCell(right, cellWidth, cellHeight)
    val output = Bitmap.createBitmap(pageWidth, pageHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    canvas.drawColor(AndroidColor.WHITE)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val leftLeft = margin + (cellWidth - leftScaled.width) / 2f
    val leftTop = margin + (cellHeight - leftScaled.height) / 2f
    val rightLeft = margin + cellWidth + gap + (cellWidth - rightScaled.width) / 2f
    val rightTop = margin + (cellHeight - rightScaled.height) / 2f
    canvas.drawBitmap(leftScaled, leftLeft, leftTop, paint)
    canvas.drawBitmap(rightScaled, rightLeft, rightTop, paint)
    if (leftScaled !== left) leftScaled.recycle()
    if (rightScaled !== right) rightScaled.recycle()
    return output
}

private fun fitToCell(bitmap: Bitmap, maxWidth: Int, maxHeight: Int): Bitmap {
    val scale = min(
        maxWidth.toFloat() / bitmap.width,
        maxHeight.toFloat() / bitmap.height
    )
    val width = (bitmap.width * scale).toInt().coerceAtLeast(1)
    val height = (bitmap.height * scale).toInt().coerceAtLeast(1)
    if (width == bitmap.width && height == bitmap.height) return bitmap
    return Bitmap.createScaledBitmap(bitmap, width, height, true)
}
