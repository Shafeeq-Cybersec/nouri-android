package app.nouri

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Sample imported photos too. A small compressed file can contain a very large raster.
fun readPhoto(file: File, maxSide: Int): Bitmap? {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, opts)
    if (opts.outWidth < 1 || opts.outHeight < 1) return null
    var sample = 1
    while (maxOf(opts.outWidth, opts.outHeight) / sample > maxSide) sample *= 2
    opts.inSampleSize = sample
    opts.inJustDecodeBounds = false
    return BitmapFactory.decodeFile(file.path, opts)
}

@Composable
fun PhotoViewer(row: Entry, close: () -> Unit) {
    Dialog(
        close,
        properties =
            DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        key(row.id, row.photo) { PhotoContent(row, close) }
    }
}

@Composable
private fun PhotoContent(row: Entry, close: () -> Unit) {
    val b = journal
    val ctx = LocalContext.current
    val file = b.image(row)
    // Load in the viewer window so its own composition observes the completed decode.
    var image by remember { mutableStateOf<Bitmap?>(null) }
    var failure by remember { mutableStateOf(false) }
    LaunchedEffect(file) {
        val decoded = withContext(Dispatchers.IO) {
            runCatching { readPhoto(file, 2400) }.getOrNull()
        }
        image = decoded
        failure = decoded == null
    }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var status by remember { mutableStateOf("") }
    val save =
        rememberLauncherForActivityResult(CreateDocument("image/jpeg")) { uri ->
            val photo = image
            if (uri != null && photo != null) {
                b.task("Exporting photo") {
                    status = "Saving photo"
                    try {
                        withContext(Dispatchers.IO) {
                            requireNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use {
                                stream ->
                                check(photo.compress(Bitmap.CompressFormat.JPEG, 94, stream))
                            }
                        }
                        status = "Photo saved"
                    } catch (e: java.io.IOException) {
                        status = "Couldn’t save photo. Try another location."
                    } catch (e: SecurityException) {
                        status = "This location does not allow saving."
                    }
                }
            }
        }
    Column(
        Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Txt(row.day.format(shortDate), 17, Color.White, semi, Modifier.weight(1f))
            IconButton(close) { Icon(Icons.Rounded.Close, "Close photo", tint = Color.White) }
        }
        Box(
            Modifier.weight(1f)
                .fillMaxWidth()
                .clipToBounds()
                .pointerInput(file) {
                    detectTapGestures(
                        onDoubleTap = { tap ->
                            scale = if (scale == 1f) 2f else 1f
                            offset =
                                if (scale == 1f) Offset.Zero
                                else Offset(size.width / 2f, size.height / 2f) - tap
                        }
                    )
                }
                .pointerInput(file) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        val x = (scale - 1f) * size.width / 2f
                        val y = (scale - 1f) * size.height / 2f
                        offset =
                            Offset(
                                (offset.x + pan.x).coerceIn(-x, x),
                                (offset.y + pan.y).coerceIn(-y, y),
                            )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            val photo = image
            when {
                photo != null ->
                    Image(
                        photo.asImageBitmap(),
                        row.label,
                        Modifier.fillMaxSize().graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                        contentScale = ContentScale.Fit,
                    )
                failure -> Txt("Photo unavailable", 16, Color.White)
                else -> CircularProgressIndicator(color = Color.White)
            }
        }
        if (status.isNotBlank()) Txt(status, 14, Color.White)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Action(
                if (scale == 1f) "Zoom" else "Fit",
                Icons.Rounded.ZoomIn,
                Modifier.weight(1f),
                false,
                image != null,
            ) {
                scale = if (scale == 1f) 2f else 1f
                offset = Offset.Zero
            }
            Action(
                "Export",
                Icons.Rounded.Download,
                Modifier.weight(1f),
                enabled = image != null && b.busy.isBlank(),
            ) {
                save.launch("Nouri-${row.day}.jpg")
            }
        }
    }
}
