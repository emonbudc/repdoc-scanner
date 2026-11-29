package com.repdoc.scanner.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.repdoc.scanner.ui.theme.Brand

/**
 * Draw-your-signature pad. The signature is rendered to a transparent
 * PNG bitmap (800 x 400) and handed to [onSaved].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignatureScreen(
    onBack: () -> Unit,
    onSaved: (Bitmap) -> Unit
) {
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }

    fun renderBitmap(): Bitmap {
        val width = 800
        val height = 400
        val image = ImageBitmap(width, height)
        val canvas = ComposeCanvas(image)
        val scaleX = if (padSize.width > 0) width / padSize.width.toFloat() else 1f
        val scaleY = if (padSize.height > 0) height / padSize.height.toFloat() else 1f
        val paint = Paint().apply {
            color = Color.Black
            style = PaintingStyle.Stroke
            strokeWidth = 8f
            strokeCap = StrokeCap.Round
            strokeJoin = StrokeJoin.Round
        }
        for (stroke in strokes) {
            if (stroke.size < 2) continue
            val path = Path().apply {
                moveTo(stroke[0].x * scaleX, stroke[0].y * scaleY)
                for (point in stroke.drop(1)) {
                    lineTo(point.x * scaleX, point.y * scaleY)
                }
            }
            canvas.drawPath(path, paint)
        }
        return image.asAndroidBitmap()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Sign document", fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Outlined.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                    navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { strokes = emptyList() },
                    enabled = strokes.isNotEmpty(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Clear")
                }
                Button(
                    onClick = { onSaved(renderBitmap()) },
                    enabled = strokes.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Brand)
                ) {
                    Text("Save signature")
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Draw your signature below",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .onSizeChanged { padSize = it }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            var current = listOf(down.position)
                            strokes = strokes + listOf(current)
                            drag(down.id) { change ->
                                if (change.positionChange() != Offset.Zero) {
                                    change.consume()
                                    current = current + change.position
                                    strokes = strokes.dropLast(1) + listOf(current)
                                }
                            }
                        }
                    }
            ) {
                for (stroke in strokes) {
                    if (stroke.size < 2) continue
                    val path = Path().apply {
                        moveTo(stroke[0].x, stroke[0].y)
                        for (point in stroke.drop(1)) {
                            lineTo(point.x, point.y)
                        }
                    }
                    drawPath(
                        path,
                        Color.Black,
                        style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                }
                // Signature line.
                drawLine(
                    color = Color(0xFFBDBDBD),
                    start = Offset(24f, size.height - 32f),
                    end = Offset(size.width - 24f, size.height - 32f),
                    strokeWidth = 2f
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Your signature is stored on this device only.",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
