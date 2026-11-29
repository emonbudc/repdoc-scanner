package com.repdoc.scanner.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.net.Uri
import android.view.Surface
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FlashAuto
import androidx.compose.material.icons.outlined.FlashOff
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.repdoc.scanner.util.AutoCrop
import com.repdoc.scanner.util.BarcodeScanner
import com.repdoc.scanner.util.ImageProcessor
import com.repdoc.scanner.util.ObjectCounter
import com.repdoc.scanner.util.QrHistory
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Brand = Color(0xFF00B796)

/** Capture mode strip (CamScanner-style). More modes arrive in later phases. */
enum class ScanMode(val label: String) {
    DOCUMENT("Document"),
    BATCH("Batch"),
    QR("QR"),
    RECEIPT("Receipt"),
    COUNT("Count"),
    PASSPORT("Passport"),
    BOOK("Book"),
    SLIDES("Slides")
}

@Composable
fun CameraScreen(
    onClose: () -> Unit,
    onCaptured: (List<String>) -> Unit,
    onImport: () -> Unit,
    initialMode: ScanMode = ScanMode.DOCUMENT
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var flashMode by remember { mutableStateOf(ImageCapture.FLASH_MODE_OFF) }
    var capturing by remember { mutableStateOf(false) }
    var autoCapture by remember { mutableStateOf(false) }
    var markCam by remember { mutableStateOf(false) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val scope = rememberCoroutineScope()
    var mode by remember(initialMode) { mutableStateOf(initialMode) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var maxZoomRatio by remember { mutableFloatStateOf(1f) }
    var borderDetected by remember { mutableStateOf(false) }
    val capturedFiles = remember { mutableStateListOf<File>() }
    val autoCaptureState = rememberUpdatedState(autoCapture)
    val markCamState = rememberUpdatedState(markCam)
    val capturingState = rememberUpdatedState(capturing)
    val modeState = rememberUpdatedState(mode)
    val onCapturedState = rememberUpdatedState(onCaptured)
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val lastAutoCaptureAt = remember { AtomicLong(0L) }
    val lastDetectionAt = remember { AtomicLong(0L) }
    val lastQrAt = remember { AtomicLong(0L) }
    var qrResult by remember { mutableStateOf<BarcodeScanner.Result?>(null) }
    var qrPaused by remember { mutableStateOf(false) }
    val qrPausedState = rememberUpdatedState(qrPaused)
    var liveCount by remember { mutableStateOf<Int?>(null) }
    var countResult by remember { mutableStateOf<Pair<Int, File>?>(null) }
    val lastCountAt = remember { AtomicLong(0L) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasLocationPermission = results.values.any { it }
        if (!hasLocationPermission) {
            Toast.makeText(
                context,
                "Location permission denied — photos will have timestamp only",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /** Last known location as a place name, or "lat, lon" — null when unavailable. */
    fun currentLocationText(): String? {
        if (!hasLocationPermission) return null
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return null
        val location = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER
        ).firstNotNullOfOrNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        } ?: return null
        val place = runCatching {
            @Suppress("DEPRECATION")
            Geocoder(context, Locale.getDefault())
                .getFromLocation(location.latitude, location.longitude, 1)
                ?.firstOrNull()
                ?.let { address ->
                    listOfNotNull(
                        address.locality,
                        address.subAdminArea,
                        address.countryName
                    ).firstOrNull()
                }
        }.getOrNull()
        return place ?: "%.5f, %.5f".format(location.latitude, location.longitude)
    }

    /** Stamps date-time (+ location when available) onto [file] in place. */
    fun applyMarkCam(file: File, onDone: () -> Unit) {
        scope.launch(Dispatchers.Default) {
            val timestamp = SimpleDateFormat(
                "yyyy-MM-dd HH:mm:ss",
                Locale.getDefault()
            ).format(Date())
            val locationText = withContext(Dispatchers.IO) { currentLocationText() }
            val marked = ImageProcessor.decodeFile(file.absolutePath)?.let { source ->
                try {
                    ImageProcessor.addTimestampOverlay(source, timestamp, locationText)
                } finally {
                    source.recycle()
                }
            }
            if (marked != null) {
                try {
                    ImageProcessor.saveJpeg(marked, file, 94)
                } finally {
                    marked.recycle()
                }
            }
            withContext(Dispatchers.Main) { onDone() }
        }
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
        // Resume an unfinished batch: captures survive in cacheDir until Done is pressed.
        val dir = File(context.cacheDir, "captures")
        val leftovers = dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.lastModified() }
            .orEmpty()
        if (leftovers.isNotEmpty()) {
            capturedFiles.addAll(leftovers)
            if (mode == ScanMode.DOCUMENT) mode = ScanMode.BATCH
            Toast.makeText(
                context,
                "Resumed ${leftovers.size} unfinished captures",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    // Detection pill state: stays lit for 2s after the last detected border.
    LaunchedEffect(Unit) {
        while (true) {
            borderDetected = System.currentTimeMillis() - lastDetectionAt.get() < 2000
            delay(400)
        }
    }

    LaunchedEffect(camera) {
        val cam = camera ?: return@LaunchedEffect
        cam.cameraInfo.zoomState.observe(lifecycleOwner) { state ->
            maxZoomRatio = state.maxZoomRatio
            zoomRatio = state.zoomRatio
        }
    }

    /** Shared post-save step: batch accumulates, QR needs no file, Book
     *  splits one photo into two pages, Count shows its result dialog
     *  first, everything else goes straight on. */
    fun afterSaved(file: File) {
        if (modeState.value == ScanMode.BOOK) {
            scope.launch {
                val split = withContext(Dispatchers.IO) {
                    val source = ImageProcessor.decodeFile(file.absolutePath)
                        ?: return@withContext null
                    val pair = ImageProcessor.splitBookPage(source)
                    if (pair == null) {
                        source.recycle()
                        return@withContext null
                    }
                    val dir = file.parentFile ?: return@withContext null
                    val stamp = System.currentTimeMillis()
                    val leftFile = File(dir, "book_left_$stamp.jpg")
                    val rightFile = File(dir, "book_right_$stamp.jpg")
                    val ok = ImageProcessor.saveJpeg(pair.first, leftFile, 94) &&
                        ImageProcessor.saveJpeg(pair.second, rightFile, 94)
                    pair.first.recycle()
                    pair.second.recycle()
                    source.recycle()
                    if (!ok) {
                        leftFile.delete()
                        rightFile.delete()
                        null
                    } else {
                        file.delete()
                        listOf(leftFile.absolutePath, rightFile.absolutePath)
                    }
                }
                if (split != null) {
                    onCapturedState.value(split)
                } else {
                    // Split failed — keep the whole spread as one page.
                    capturedFiles.add(file)
                    onCapturedState.value(listOf(file.absolutePath))
                }
            }
            return
        }
        capturedFiles.add(file)
        when (modeState.value) {
            ScanMode.BATCH, ScanMode.QR -> Unit
            ScanMode.COUNT -> {
                scope.launch {
                    val counted = withContext(Dispatchers.IO) {
                        ImageProcessor.decodeFile(file.absolutePath, 1200)?.let { bmp ->
                            val result = ObjectCounter.count(bmp)
                            bmp.recycle()
                            result.count
                        }
                    }
                    if (counted != null) {
                        countResult = counted to file
                    } else {
                        onCapturedState.value(listOf(file.absolutePath))
                    }
                }
            }
            else -> onCapturedState.value(listOf(file.absolutePath))
        }
    }

    fun capture() {
        val capture = imageCapture ?: return
        if (capturingState.value) return
        capturing = true
        capture.targetRotation = previewView.display?.rotation ?: Surface.ROTATION_0
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(
            options,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    capturing = false
                    if (markCamState.value) {
                        applyMarkCam(file) { afterSaved(file) }
                    } else {
                        afterSaved(file)
                    }
                }

                override fun onError(exception: ImageCaptureException) {
                    capturing = false
                    Toast.makeText(context, "Capture failed", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    DisposableEffect(previewView, hasPermission, lifecycleOwner) {
        if (!hasPermission) return@DisposableEffect onDispose { }
        val future = ProcessCameraProvider.getInstance(context)
        val executor = ContextCompat.getMainExecutor(context)
        var analysis: ImageAnalysis? = null
        future.addListener({
            runCatching {
                val provider = future.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val capture = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                val imageAnalysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                    .also { analyzer ->
                        analyzer.setAnalyzer(analysisExecutor) { imageProxy ->
                            try {
                                // QR mode: decode frames (throttled) — no shutter needed.
                                if (modeState.value == ScanMode.QR) {
                                    val now = System.currentTimeMillis()
                                    if (!qrPausedState.value && now - lastQrAt.get() >= 250) {
                                        lastQrAt.set(now)
                                        val buffer = imageProxy.planes[0].buffer
                                        val bitmap = android.graphics.Bitmap.createBitmap(
                                            imageProxy.width,
                                            imageProxy.height,
                                            android.graphics.Bitmap.Config.ARGB_8888
                                        )
                                        bitmap.copyPixelsFromBuffer(buffer)
                                        val scaled = ImageProcessor.scaled(bitmap, 1000)
                                        val found = BarcodeScanner.decode(scaled)
                                        if (scaled !== bitmap) scaled.recycle()
                                        bitmap.recycle()
                                        if (found != null) {
                                            ContextCompat.getMainExecutor(context).execute {
                                                QrHistory.save(context, found)
                                                qrResult = found
                                                qrPaused = true
                                                haptic.performHapticFeedback(
                                                    HapticFeedbackType.LongPress
                                                )
                                            }
                                        }
                                    }
                                    return@setAnalyzer
                                }
                                // Count mode: live object count (throttled).
                                if (modeState.value == ScanMode.COUNT) {
                                    val now = System.currentTimeMillis()
                                    if (now - lastCountAt.get() >= 500) {
                                        lastCountAt.set(now)
                                        val buffer = imageProxy.planes[0].buffer
                                        val bitmap = android.graphics.Bitmap.createBitmap(
                                            imageProxy.width,
                                            imageProxy.height,
                                            android.graphics.Bitmap.Config.ARGB_8888
                                        )
                                        bitmap.copyPixelsFromBuffer(buffer)
                                        val scaled = ImageProcessor.scaled(bitmap, 800)
                                        val result = ObjectCounter.count(scaled)
                                        if (scaled !== bitmap) scaled.recycle()
                                        bitmap.recycle()
                                        ContextCompat.getMainExecutor(context).execute {
                                            liveCount = result.count
                                        }
                                    }
                                    return@setAnalyzer
                                }
                                if (!autoCaptureState.value) return@setAnalyzer
                                val now = System.currentTimeMillis()
                                if (now - lastAutoCaptureAt.get() < 2200 || capturingState.value) {
                                    return@setAnalyzer
                                }
                                val buffer = imageProxy.planes[0].buffer
                                val bitmap = android.graphics.Bitmap.createBitmap(
                                    imageProxy.width,
                                    imageProxy.height,
                                    android.graphics.Bitmap.Config.ARGB_8888
                                )
                                bitmap.copyPixelsFromBuffer(buffer)
                                val scaled = ImageProcessor.scaled(bitmap, 1100)
                                val detected = AutoCrop.detect(context, scaled)
                                if (scaled !== bitmap) scaled.recycle()
                                bitmap.recycle()
                                if (detected != null) {
                                    lastDetectionAt.set(now)
                                    lastAutoCaptureAt.set(now)
                                    ContextCompat.getMainExecutor(context).execute { capture() }
                                }
                            } catch (_: Throwable) {
                            } finally {
                                imageProxy.close()
                            }
                        }
                    }
                analysis = imageAnalysis
                imageCapture = capture
                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    capture,
                    imageAnalysis
                )
            }.onFailure {
                Toast.makeText(context, "Camera unavailable", Toast.LENGTH_SHORT).show()
            }
        }, executor)
        onDispose {
            runCatching {
                analysis?.clearAnalyzer()
                if (future.isDone) future.get().unbindAll()
            }
            imageCapture = null
            camera = null
        }
    }

    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    LaunchedEffect(flashMode, imageCapture) {
        imageCapture?.flashMode = flashMode
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (hasPermission) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
            Canvas(modifier = Modifier.fillMaxSize()) {
                // Guide frame changes per mode: book shows a centre fold line,
                // passport/slides use a wide landscape frame.
                val wideFrame = mode == ScanMode.PASSPORT || mode == ScanMode.SLIDES
                val inset = size.minDimension * if (wideFrame) 0.05f else 0.08f
                val left = inset
                val top = size.height * if (wideFrame) 0.28f else 0.16f
                val right = size.width - inset
                val bottom = size.height * if (wideFrame) 0.66f else 0.78f
                val length = size.minDimension * 0.08f
                val stroke = 3.dp.toPx()
                fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                    drawLine(Brand, Offset(x, y), Offset(x + dx, y), stroke, StrokeCap.Round)
                    drawLine(Brand, Offset(x, y), Offset(x, y + dy), stroke, StrokeCap.Round)
                }
                corner(left, top, length, length)
                corner(right, top, -length, length)
                corner(left, bottom, length, -length)
                corner(right, bottom, -length, -length)
                if (mode == ScanMode.BOOK) {
                    // Fold line down the middle of the open book.
                    val midX = (left + right) / 2f
                    drawLine(Brand, Offset(midX, top), Offset(midX, bottom), stroke, StrokeCap.Round)
                }
            }
            Text(
                text = when {
                    mode == ScanMode.QR -> "Point at a QR or barcode"
                    mode == ScanMode.RECEIPT -> "Point at a receipt"
                    mode == ScanMode.PASSPORT -> "Align the open passport within the frame"
                    mode == ScanMode.BOOK -> "Align the open book — fold in the middle"
                    mode == ScanMode.SLIDES -> "Align the slide or screen within the frame"
                    mode == ScanMode.COUNT -> liveCount?.let { "$it objects" }
                        ?: "Counting objects…"
                    borderDetected -> "Document detected"
                    autoCapture -> "Auto capture is on"
                    else -> "Align document within frame"
                },
                color = Color.White.copy(alpha = 0.94f),
                fontSize = 13.sp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 88.dp)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (borderDetected) Brand.copy(alpha = 0.85f)
                        else Color.Black.copy(alpha = 0.42f)
                    )
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text("Camera permission is required", color = Color.White, fontSize = 18.sp)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Allow camera access to scan documents.",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    colors = ButtonDefaults.buttonColors(containerColor = Brand)
                ) {
                    Text("Allow camera")
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Outlined.Close, contentDescription = "Close", tint = Color.White)
            }
            Spacer(Modifier.width(4.dp))
            Text(
                "Auto",
                color = if (autoCapture) Brand else Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (autoCapture) Brand.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.12f))
                    .clickable { autoCapture = !autoCapture }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "MarkCam",
                color = if (markCam) Brand else Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (markCam) Brand.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.12f))
                    .clickable {
                        if (!markCam && !hasLocationPermission) {
                            locationPermissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION
                                )
                            )
                        }
                        markCam = !markCam
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            )
            Spacer(Modifier.weight(1f))
            if (mode == ScanMode.BATCH && capturedFiles.isNotEmpty()) {
                TextButton(onClick = { onCaptured(capturedFiles.map { it.absolutePath }) }) {
                    Text("Done (${capturedFiles.size})", color = Color.White)
                }
            }
            IconButton(
                onClick = {
                    flashMode = when (flashMode) {
                        ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                        ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                        else -> ImageCapture.FLASH_MODE_OFF
                    }
                }
            ) {
                Icon(
                    imageVector = when (flashMode) {
                        ImageCapture.FLASH_MODE_ON -> Icons.Outlined.FlashOn
                        ImageCapture.FLASH_MODE_AUTO -> Icons.Outlined.FlashAuto
                        else -> Icons.Outlined.FlashOff
                    },
                    contentDescription = "Flash",
                    tint = Color.White
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Mode strip (CamScanner-style); scrolls on narrow screens.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.Center
            ) {
                ScanMode.entries.forEachIndexed { index, entry ->
                    val selected = mode == entry
                    Text(
                        text = entry.label,
                        color = if (selected) Color.White else Color.White.copy(alpha = 0.75f),
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(
                                if (selected) Brand
                                else Color.White.copy(alpha = 0.12f)
                            )
                            .clickable { mode = entry }
                            .padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                    if (index < ScanMode.entries.lastIndex) {
                        Spacer(Modifier.width(8.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            if (camera != null && maxZoomRatio > 1.01f) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val target = (zoomRatio - 0.5f).coerceAtLeast(1f)
                            camera?.cameraControl?.setZoomRatio(target)
                            zoomRatio = target
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Remove,
                            contentDescription = "Zoom out",
                            tint = Color.White
                        )
                    }
                    Slider(
                        value = zoomRatio,
                        onValueChange = {
                            camera?.cameraControl?.setZoomRatio(it)
                            zoomRatio = it
                        },
                        valueRange = 1f..maxZoomRatio,
                        modifier = Modifier.weight(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Brand,
                            inactiveTrackColor = Color.White.copy(alpha = 0.35f)
                        )
                    )
                    IconButton(
                        onClick = {
                            val target = (zoomRatio + 0.5f).coerceAtMost(maxZoomRatio)
                            camera?.cameraControl?.setZoomRatio(target)
                            zoomRatio = target
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Add,
                            contentDescription = "Zoom in",
                            tint = Color.White
                        )
                    }
                    Text(
                        text = "%.1f×".format(zoomRatio),
                        color = Color.White,
                        fontSize = 12.sp,
                        modifier = Modifier.width(36.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 28.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (capturedFiles.isNotEmpty()) {
                        Box {
                            AsyncImage(
                                model = capturedFiles.last(),
                                contentDescription = "Last capture",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(RoundedCornerShape(6.dp))
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                                    .clip(CircleShape)
                                    .background(Brand)
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    capturedFiles.size.toString(),
                                    color = Color.White,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    } else {
                        IconButton(onClick = onImport) {
                            Icon(
                                Icons.Outlined.PhotoLibrary,
                                contentDescription = "Import",
                                tint = Color.White
                            )
                        }
                    }
                }
                if (mode != ScanMode.QR) {
                    Box(
                        modifier = Modifier
                            .size(78.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f))
                            .clickable(enabled = hasPermission && !capturing) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                capture()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(if (capturing) Brand else Color.White)
                        )
                        if (capturing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(32.dp),
                                color = Brand,
                                strokeWidth = 3.dp
                            )
                        }
                    }
                } else {
                    // QR mode needs no shutter — codes are read live from the frame.
                    Spacer(Modifier.size(78.dp))
                }
                Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = when {
                    mode == ScanMode.QR -> "Scanning for codes…"
                    mode == ScanMode.RECEIPT -> "Receipt: total and date will be read"
                    mode == ScanMode.COUNT -> "Count: point at the objects"
                    mode == ScanMode.PASSPORT -> "Passport: capture the open spread"
                    mode == ScanMode.BOOK -> "Book: each photo becomes two pages"
                    mode == ScanMode.SLIDES -> "Slides: capture the presentation screen"
                    mode == ScanMode.BATCH && capturedFiles.isNotEmpty() ->
                        "Tap Done to process ${capturedFiles.size} pages"
                    mode == ScanMode.BATCH -> "Batch: capture each page"
                    else -> "Scan"
                },
                color = Color.White.copy(alpha = 0.88f),
                fontSize = 12.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color.Black.copy(alpha = 0.38f))
                    .padding(horizontal = 12.dp, vertical = 5.dp)
            )
        }

        // QR scan result — scanning pauses until the dialog is dismissed.
        qrResult?.let { result ->
            AlertDialog(
                onDismissRequest = { qrResult = null; qrPaused = false },
                title = { Text(result.format) },
                text = { Text(result.text) },
                confirmButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (BarcodeScanner.isUrl(result.text)) {
                            TextButton(onClick = {
                                val url = result.text.trim().let {
                                    if (it.startsWith("http", ignoreCase = true)) it
                                    else "https://$it"
                                }
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                    )
                                }
                                qrResult = null
                                qrPaused = false
                            }) {
                                Text("Open")
                            }
                        }
                        if (BarcodeScanner.isPhone(result.text)) {
                            TextButton(onClick = {
                                val number = result.text.trim().removePrefix("tel:")
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
                                    )
                                }
                                qrResult = null
                                qrPaused = false
                            }) {
                                Text("Call")
                            }
                        }
                        TextButton(onClick = {
                            clipboard.setText(
                                androidx.compose.ui.text.AnnotatedString(result.text)
                            )
                            qrResult = null
                            qrPaused = false
                        }) {
                            Text("Copy")
                        }
                    }
                },
                dismissButton = {
                    TextButton(onClick = { qrResult = null; qrPaused = false }) {
                        Text("Close")
                    }
                }
            )
        }

        // Count result — use the photo or retake it.
        countResult?.let { (count, file) ->
            AlertDialog(
                onDismissRequest = { countResult = null },
                title = { Text("Counted $count objects") },
                text = {
                    Text(
                        if (count == 1) "1 separate object was found in this photo."
                        else "$count separate objects were found in this photo."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        countResult = null
                        onCaptured(listOf(file.absolutePath))
                    }) {
                        Text("Use photo")
                    }
                },
                dismissButton = {
                    TextButton(onClick = {
                        countResult = null
                        capturedFiles.remove(file)
                        file.delete()
                    }) {
                        Text("Retake")
                    }
                }
            )
        }
    }
}
