package app.nouri

import android.Manifest
import android.content.pm.PackageManager
import android.util.Size as AndroidSize
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlin.math.abs

// CameraX keeps only the most recent frame. Return each frame to CameraX
// only after ML Kit has finished using its backing image.
internal class PacketReader(
    labelMode: Boolean,
    private val barcodeFound: (String) -> Unit,
    private val labelFound: (String) -> Unit,
    private val problem: () -> Unit,
) : ImageAnalysis.Analyzer, AutoCloseable {
    private val lock = BarcodeLock()
    private var active = true
    private var previous: LabelRead? = null
    private var failures = 0
    private val barcode = if (labelMode) null else BarcodeScanning.getClient(
        BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_EAN_13,
            Barcode.FORMAT_EAN_8, Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E, Barcode.FORMAT_ITF).build())
    private val ocr = if (labelMode) TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) else null

    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    override fun analyze(frame: ImageProxy) {
        val raw = frame.image
        if (!active || raw == null) return frame.close()
        val input = try { InputImage.fromMediaImage(raw, frame.imageInfo.rotationDegrees) }
        catch (_: Exception) { frame.close(); failed(); return }
        process(input) { frame.close() }
    }

    private fun failed() {
        if (active && ++failures >= 4) { active = false; problem() }
    }

    internal fun process(input: InputImage, finished: () -> Unit) {
        if (!active) return finished()
        try {
            if (barcode != null) {
                barcode.process(input).addOnCompleteListener { task ->
                    try {
                        if (!active) return@addOnCompleteListener
                        if (!task.isSuccessful) { failed(); return@addOnCompleteListener }
                        failures = 0
                        val rotated = input.rotationDegrees % 180 != 0
                        val w = if (rotated) input.height else input.width
                        val h = if (rotated) input.width else input.height
                        val codes = task.result.mapNotNull { item ->
                            val rect = item.boundingBox ?: return@mapNotNull null
                            val dx = abs(rect.exactCenterX() / w - .5f)
                            val dy = abs(rect.exactCenterY() / h - .5f)
                            if (dx > .38f || dy > .23f) return@mapNotNull null
                            val raw = item.rawValue ?: return@mapNotNull null
                            val code = when (item.format) {
                                Barcode.FORMAT_UPC_E -> expandUpce(raw)
                                Barcode.FORMAT_ITF -> retailCode(raw)?.takeIf { it.length == 14 }
                                else -> retailCode(raw)
                            } ?: return@mapNotNull null
                            code to (dx * dx + dy * dy)
                        }
                        val match = lock.observe(codes.minByOrNull { it.second }?.first)
                        if (match != null) { active = false; barcodeFound(match) }
                    } finally { finished() }
                }
            } else requireNotNull(ocr).process(input).addOnCompleteListener { task ->
                try {
                    if (!active) return@addOnCompleteListener
                    if (!task.isSuccessful) { failed(); return@addOnCompleteListener }
                    failures = 0
                    val lines = task.result.textBlocks.asSequence().flatMap { it.lines.asSequence() }
                        .take(150).mapNotNull { line ->
                            line.boundingBox?.let { LabelLine(line.text, it.left, it.centerY(), it.height()) }
                        }.toList()
                    var raw = labelRows(lines).take(5000)
                    var result = readNutritionLabel(raw)
                    if (result == null) {
                        raw = task.result.text.take(5000)
                        result = readNutritionLabel(raw)
                    }
                    if (result != null && previous == result) {
                        active = false
                        labelFound(raw)
                    }
                    previous = result
                } finally { finished() }
            }
        } catch (_: Exception) { finished(); failed() }
    }

    override fun close() {
        active = false
        barcode?.close()
        ocr?.close()
    }
}

private val cameraBlue = Color(0xFFA9E4FF)

@Composable
internal fun PacketCamera(labelMode: Boolean, code: (String) -> Unit, label: (String) -> Unit,
    switch: () -> Unit, enter: () -> Unit, exit: () -> Unit) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    fun grant() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var permission by remember { mutableStateOf(grant()) }
    var asked by rememberSaveable { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permission = it }
    var foreground by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        foreground = true
        permission = grant()
        onPauseOrDispose { foreground = false }
    }
    LaunchedEffect(Unit) {
        if (!permission && !asked) {
            asked = true
            ask.launch(Manifest.permission.CAMERA)
        }
    }
    var failed by remember(labelMode, permission) { mutableStateOf(false) }
    var flash by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }
    val preview = remember(ctx) {
        PreviewView(ctx).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val executor = remember(ctx) { ContextCompat.getMainExecutor(ctx) }
    if (foreground && permission && !failed) DisposableEffect(owner, labelMode) {
        var alive = true
        val reader = PacketReader(labelMode, { if (alive) code(it) }, { if (alive) label(it) }, { if (alive) failed = true })
        val controller = runCatching {
            LifecycleCameraController(ctx).apply {
                setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
                imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
                imageAnalysisResolutionSelector = ResolutionSelector.Builder().setResolutionStrategy(
                    ResolutionStrategy(AndroidSize(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                ).build()
                setImageAnalysisAnalyzer(executor, reader)
            }
        }.getOrNull()
        if (controller == null) failed = true
        else controller.initializationFuture.addListener({
            if (alive) try {
                controller.initializationFuture.get()
                if (!controller.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA))
                    controller.cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                preview.controller = controller
                controller.bindToLifecycle(owner)
                flash = controller.cameraInfo?.hasFlashUnit() == true
            } catch (_: Exception) { failed = true }
        }, executor)
        onDispose {
            alive = false
            flash = false
            torch = false
            controller?.clearImageAnalysisAnalyzer()
            preview.controller = null
            controller?.unbind()
            reader.close()
        }
    }
    Box(Modifier.fillMaxSize().background(Color(0xFF07111E)).testTag("packetCamera")) {
        val ready = foreground && permission && !failed
        var help by remember(ready, labelMode) { mutableStateOf(false) }
        LaunchedEffect(ready, labelMode) {
            if (ready) {
                kotlinx.coroutines.delay(8000)
                help = true
            }
        }
        if (ready) {
            AndroidView({ preview }, Modifier.fillMaxSize())
            ScanWindow(labelMode)
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(exit, Modifier.background(Color.Black.copy(.32f), CircleShape)) {
                    Icon(Icons.Rounded.Close, "Close scanner", tint = Color.White)
                }
                Txt(if (labelMode) "Nutrition label" else "Barcode", 21, Color.White, bold, Modifier.weight(1f), true)
                IconButton({
                    torch = !torch
                    preview.controller?.enableTorch(torch)
                }, Modifier.background(Color.Black.copy(.32f), CircleShape), enabled = flash) {
                    Icon(if (torch) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                        "Flashlight", tint = if (flash) cameraBlue else Color.White.copy(.35f))
                }
            }
            Spacer(Modifier.weight(1f))
            if (!ready) {
                Icon(Icons.Rounded.PhotoCamera, null, Modifier.size(44.dp), tint = cameraBlue)
                Spacer(Modifier.height(16.dp))
                Txt(if (failed) "Camera unavailable" else "Allow camera access to scan", 22, Color.White, bold,
                    Modifier.fillMaxWidth(), true)
                TextButton({
                    if (failed) failed = false
                    else if ((ctx as? android.app.Activity)?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true)
                        ask.launch(Manifest.permission.CAMERA)
                    else runCatching { ctx.startActivity(android.content.Intent(
                        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.fromParts("package", ctx.packageName, null))) }
                }) { Txt(if (failed) "Try again" else "Camera settings", 16, cameraBlue, semi) }
                Spacer(Modifier.weight(1f))
            }
            Column(Modifier.widthIn(max = 470.dp).fillMaxWidth().padding(bottom = 16.dp)
                .background(Color(0xF0102032), RoundedCornerShape(28.dp)).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Txt(if (labelMode) "Fill the frame with the table" else "Point at the barcode",
                    20, Color.White, bold, Modifier.fillMaxWidth(), true)
                Spacer(Modifier.height(6.dp))
                Txt(when {
                    labelMode && help -> "Reduce glare and show one column of values. You can also enter them manually."
                    labelMode -> "Hold steady. Keep the English nutrient names and values together."
                    help -> "Flatten the wrapper and move back until both ends of the barcode fit inside the frame."
                    else -> "Reads automatically. Only the number goes to Open Food Facts."
                }, 14,
                    Color(0xFFD0DDEA), Modifier.fillMaxWidth(), true)
                Spacer(Modifier.height(15.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(if (labelMode) "Barcode" else "Scan label", if (labelMode) "Manual entry" else "Type code")
                        .forEachIndexed { i, title ->
                            Box(Modifier.weight(1f).clip(CircleShape).background(if (i == 0) cameraBlue else Color.White.copy(.1f))
                                .clickable(onClick = if (i == 0) switch else enter).heightIn(min = 49.dp).padding(horizontal = 5.dp),
                                contentAlignment = Alignment.Center) {
                                Txt(title, 15, if (i == 0) Color(0xFF071B2F) else Color.White, semi, center = true)
                            }
                        }
                }
            }
        }
    }
}

@Composable
private fun ScanWindow(tall: Boolean) {
    val reduced = journal.profile.reducedMotion
    val line = if (reduced) null else rememberInfiniteTransition(label = "Scan light")
        .animateFloat(.09f, .91f, infiniteRepeatable(tween(1550, easing = FastOutSlowInEasing),
            RepeatMode.Reverse), label = "Sweep")
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width * .855f
        val h = minOf(w * (if (tall) 1.07f else .58f), size.height * .42f)
        val x = (size.width - w) / 2
        val y = size.height * .436f - h / 2
        val r = 25.dp.toPx()
        val rect = Rect(x, y, x+w, y+h)
        val shade = Path().apply {
            fillType = PathFillType.EvenOdd
            addRect(Rect(Offset.Zero, size))
            addRoundRect(RoundRect(rect, CornerRadius(r)))
        }
        drawPath(shade, Color(0x9903101E))
        drawRoundRect(Color.White.copy(.42f), rect.topLeft, rect.size, CornerRadius(r), style = Stroke(1.dp.toPx()))
        listOf(Offset(x, y), Offset(x+w-2*r, y), Offset(x+w-2*r, y+h-2*r), Offset(x, y+h-2*r))
            .forEachIndexed { i, point ->
                drawArc(cameraBlue, 180f + i*90f, 90f, false, point, Size(2*r, 2*r),
                    style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
            }
        if (line != null) {
            val at = y + line.value * h
            drawLine(Brush.horizontalGradient(listOf(Color.Transparent, cameraBlue, Color.Transparent), x, x+w),
                Offset(x+6, at), Offset(x+w-6, at), 2.dp.toPx())
        }
    }
}
