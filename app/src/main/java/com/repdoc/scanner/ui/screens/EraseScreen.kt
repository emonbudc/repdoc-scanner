package com.repdoc.scanner.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.repdoc.scanner.ui.theme.Brand
import com.repdoc.scanner.util.SmartErase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Smart Erase editor: brush over anything unwanted (a finger, a
 * shadow, a stray object) and it is painted out. Strokes are kept in
 * normalised coordinates; [onDone] receives the erased bitmap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EraseScreen(
    bitmap: Bitmap,
    onBack: () -> Unit,
    onDone: (Bitmap) -> Unit
) {
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var brushFraction by remember { mutableFloatStateOf(0.06f) }
    var busy by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var currentStroke by remember { mutableStateOf<List<Offset>?>(null) }
    val latestStrokes by rememberUpdatedState(strokes)
    val scope = rememberCoroutineScope()

    fun normalise(point: Offset): Offset {
        val w = size.width.takeIf { it > 0 } ?: return point
        val h = size.height.takeIf { it > 0 } ?: return point
        return Offset(point.x / w, point.y / h)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Erase", fontWeight = FontWeight.SemiBold) },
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
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Brush", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.width(12.dp))
                    Slider(
                        value = brushFraction,
                        onValueChange = { brushFraction = it },
                        valueRange = 0.02f..0.15f,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { strokes = emptyList() },
                        enabled = strokes.isNotEmpty() && !busy,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Clear")
                    }
                    Button(
                        onClick = {
                            busy = true
                            scope.launch {
                                val result = withContext(Dispatchers.Default) {
                                    SmartErase.erase(bitmap, strokes, brushFraction)
                                }
                                busy = false
                                onDone(result)
                            }
                        },
                        enabled = strokes.isNotEmpty() && !busy,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Brand)
                    ) {
                        Text("Erase")
                    }
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp),
            contentAlignment = Alignment.Center
        ) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { size = it }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            currentStroke = listOf(normalise(down.position))
                            drag(down.id) { change ->
                                if (change.positionChange() != Offset.Zero) {
                                    change.consume()
                                    currentStroke = (currentStroke ?: emptyList()) +
                                        normalise(change.position)
                                }
                            }
                            val finished = currentStroke
                            currentStroke = null
                            if (finished != null && finished.size >= 2) {
                                strokes = latestStrokes + listOf(finished)
                            }
                        }
                    }
            ) {
                val allStrokes = strokes + listOfNotNull(currentStroke)
                for (stroke in allStrokes) {
                    if (stroke.size < 2) continue
                    val path = Path().apply {
                        moveTo(stroke[0].x * size.width, stroke[0].y * size.height)
                        for (point in stroke.drop(1)) {
                            lineTo(point.x * size.width, point.y * size.height)
                        }
                    }
                    drawPath(
                        path,
                        Color.Red.copy(alpha = 0.55f),
                        style = Stroke(
                            width = brushFraction * size.width,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }
            if (busy) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Brand)
                }
            }
        }
    }
}
