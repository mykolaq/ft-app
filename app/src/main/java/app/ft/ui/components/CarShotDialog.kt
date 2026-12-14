package app.ft.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import app.ft.R
import app.ft.core.Sizing
import app.ft.projection.CarSnapshots
import app.ft.projection.FrameGate
import app.ft.ui.car.CarPreview
import app.ft.ui.car.CarStyles
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private suspend fun saveShot(context: Context, image: suspend () -> Bitmap): Boolean {
    val saved = try {
        val bitmap = image()
        try { CarSnapshots.save(context, bitmap) } finally { bitmap.recycle() }
        true
    } catch (cancel: CancellationException) {
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        false
    } catch (_: Throwable) {
        false
    }
    Toast.makeText(context, if (saved) R.string.shot_saved else R.string.shot_failed, Toast.LENGTH_LONG).show()
    return saved
}

@Composable
fun CarShotDialog(gate: FrameGate, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var remaining by remember { mutableIntStateOf(-1) }
    AlertDialog(
        onDismissRequest = { if (remaining != 0) close() },
        title = { Text(stringResource(R.string.shot_live)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                when {
                    remaining > 0 -> Text(stringResource(R.string.shot_seconds, remaining))
                    remaining == 0 -> CircularProgressIndicator()
                    else -> for (seconds in listOf(0, 5, 10)) {
                        TextButton(onClick = {
                            if (remaining < 0) {
                                remaining = seconds
                                scope.launch {
                                    while (remaining > 0) {
                                        delay(1000)
                                        remaining--
                                    }
                                    if (saveShot(context) { CarSnapshots.capture(gate) }) close()
                                    else remaining = -1
                                }
                            }
                        }) {
                            Text(if (seconds == 0) stringResource(R.string.shot_now)
                                else stringResource(R.string.shot_seconds, seconds))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = close, enabled = remaining != 0) { Text(stringResource(android.R.string.cancel)) }
        }
    )
}

private val sizes = listOf(1920 to 720, 1920 to 1080, 1280 to 720, 2560 to 1080)

@Composable
fun LauncherShotDialog(close: () -> Unit) {
    var size by remember { mutableStateOf(sizes.first()) }
    var busy by remember { mutableStateOf(false) }
    val style by CarStyles.current.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (width, height) = size
    val density = Density(Sizing.carDpi(height) / 160f)
    val layer = key(size) { rememberGraphicsLayer() }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(stringResource(R.string.shot_preview)) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                BoxWithConstraints(
                    Modifier.fillMaxWidth().aspectRatio(width.toFloat() / height).clipToBounds(),
                    contentAlignment = Alignment.Center
                ) {
                    val scale = constraints.maxWidth.toFloat() / width
                    CompositionLocalProvider(LocalDensity provides density) {
                        // Record the full launcher before scaling it down for the phone.
                        Box(Modifier.requiredSize(with(density) { width.toDp() }, with(density) { height.toDp() })
                            .graphicsLayer { scaleX = scale; scaleY = scale }
                            .drawWithContent {
                                layer.record { this@drawWithContent.drawContent() }
                                drawLayer(layer)
                            }) {
                            CarPreview(style, Modifier.fillMaxSize(), rounded = false)
                        }
                    }
                }
                sizes.chunked(2).forEach { pair ->
                    Row {
                        pair.forEach { option ->
                            FilterChip(
                                selected = option == size,
                                onClick = { size = option },
                                enabled = !busy,
                                modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
                                label = { Text("${option.first}×${option.second}") }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    saveShot(context) {
                        check(layer.size.width == width && layer.size.height == height)
                        layer.toImageBitmap().asAndroidBitmap()
                    }
                    busy = false
                }
            }) { Text(stringResource(R.string.shot_save)) }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = close) { Text(stringResource(android.R.string.cancel)) }
        }
    )
}
