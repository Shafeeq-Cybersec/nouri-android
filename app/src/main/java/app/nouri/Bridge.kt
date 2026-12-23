package app.nouri

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.core.content.FileProvider
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class DeviceTools(
    val camera: (Boolean) -> Unit,
    val gallery: () -> Unit,
    val reference: (Entry) -> Unit,
    val voice: (Boolean) -> Unit,
    val backup: (Boolean) -> Unit,
    val restore: () -> Unit,
    val notifyAt: (List<Int>, List<Int>) -> Unit,
)

val LocalTools = staticCompositionLocalOf<DeviceTools> { error("Missing device actions") }

@Composable
fun PlatformActions(content: @Composable () -> Unit) {
    val b = journal
    val ctx = LocalContext.current
    var barcode by rememberSaveable { mutableStateOf(false) }
    var coach by rememberSaveable { mutableStateOf(false) }
    var times by rememberSaveable { mutableStateOf(intArrayOf()) }
    var days by rememberSaveable { mutableStateOf(intArrayOf()) }
    val temp = remember { File(File(ctx.cacheDir, "camera").apply { mkdirs() }, "latest.jpg") }
    val uri = remember { FileProvider.getUriForFile(ctx, ctx.packageName + ".capture", temp) }
    val photo =
        rememberLauncherForActivityResult(TakePicture()) { success ->
            if (success) b.acceptImage(uri, barcode, temp) else temp.delete()
        }
    // The system capture intent also requires the grant once CAMERA is declared.
    fun openSystemCamera() {
        try { photo.launch(uri) } catch (_: Exception) {
            if (barcode) b.open(Panel.Scan, b.newMeal(), "#barcode")
            else b.message("No camera available. Choose a photo instead.")
        }
    }
    val cameraGrant=rememberLauncherForActivityResult(RequestPermission()) { granted ->
        if(granted) openSystemCamera()
        else if (barcode) b.open(Panel.Scan,b.newMeal(),"#barcode")
        else b.message("Camera access is off. You can still choose a photo.")
    }
    val gallery =
        rememberLauncherForActivityResult(GetMultipleContents()) { picked ->
            if (picked.size == 1) b.acceptImage(picked.first(), false)
            else if (picked.size > 1) b.importPhotos(picked.distinct())
        }
    var movementId by rememberSaveable { mutableStateOf("") }
    val reference =
        rememberLauncherForActivityResult(GetContent()) { uri ->
            val exercise = b.entries.firstOrNull { it.id == movementId && it.kind == Kind.Exercise }
            if (uri != null && exercise != null)
                b.task("Saving reference") {
                    val filename = b.storeImage(uri)
                    val latest =
                        b.entries.firstOrNull { it.id == exercise.id && it.kind == Kind.Exercise }
                    if (latest != null) b.save(latest.copy(photo = filename), "Reference saved")
                }
            movementId = ""
        }
    val speak =
        rememberLauncherForActivityResult(StartActivityForResult()) { result ->
            val s =
                result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            val group = b.mealVoiceGroup
            b.mealVoiceGroup = null
            if (!s.isNullOrBlank()) {
                if (coach) b.coachInput = s
                else if (!b.reviewLog(s)) b.open(Panel.Scan, b.newMeal().let { it.copy(group = group ?: it.group) }, s)
            }
        }
    val zip =
        rememberLauncherForActivityResult(CreateDocument("application/zip")) {
            it?.let { dest -> b.export(dest, false) }
        }
    val csv =
        rememberLauncherForActivityResult(CreateDocument("text/csv")) {
            it?.let { dest -> b.export(dest, true) }
        }
    val load = rememberLauncherForActivityResult(OpenDocument()) { it?.let(b::readBackup) }
    fun schedule() {
        b.configure(
            b.profile.copy(reminder = -1, alerts = times.toList(), alertDays = days.toList())
        )
        scheduleCheckIn(ctx, b.profile)
        b.done()
        b.message(if (times.isEmpty()) "Reminders off" else "Reminders saved")
    }
    val permission =
        rememberLauncherForActivityResult(RequestPermission()) { allowed ->
            if (allowed) schedule() else b.message("Notifications are off")
        }
    val tools =
        DeviceTools(
            camera = { scan ->
                barcode = scan
                if (ctx.checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                    openSystemCamera()
                else cameraGrant.launch(android.Manifest.permission.CAMERA)
            },
            gallery = { gallery.launch("image/*") },
            reference = { entry ->
                movementId = entry.id
                reference.launch("image/*")
            },
            voice = { toCoach ->
                coach = toCoach
                val request =
                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                        )
                        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                try {
                    speak.launch(request)
                } catch (_: Exception) {
                    b.mealVoiceGroup = null
                    if (!toCoach) b.open(Panel.Scan, b.newMeal())
                    b.message("Speech unavailable. Type instead.")
                }
            },
            backup = { isCsv ->
                if (isCsv) csv.launch("Nouri-${b.today}.csv")
                else zip.launch("Nouri-${b.today}.zip")
            },
            restore = {
                load.launch(
                    arrayOf(
                        "application/zip",
                        "application/x-zip-compressed",
                        "application/octet-stream",
                        "application/json",
                        "text/plain",
                    )
                )
            },
            notifyAt = { selected, weekdays ->
                times = selected.toIntArray()
                days = weekdays.toIntArray()
                if (selected.isNotEmpty() && android.os.Build.VERSION.SDK_INT >= 33)
                    permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                else schedule()
            },
        )
    CompositionLocalProvider(LocalTools provides tools, content = content)
}

private fun Journal.acceptImage(uri: Uri, barcode: Boolean, capture: File? = null) {
    val ctx = getApplication<android.app.Application>()
    val row = newMeal().let { it.copy(group = route?.entry?.group?.takeIf { name -> name in categories } ?: it.group) }
    if (barcode) {
        val scan = BarcodeScanning.getClient()
        try {
            scan
                .process(InputImage.fromFilePath(ctx, uri))
                .addOnSuccessListener { codes ->
                    val digits =
                        codes
                            .mapNotNull { it.rawValue }
                            .firstOrNull { it.matches(Regex("\\d{8,14}")) }
                    open(Panel.Scan, row.copy(code = digits.orEmpty()), "#barcode")
                    if (digits == null) message("No barcode detected. Enter the digits.")
                }
                .addOnFailureListener { open(Panel.Scan, row, "#barcode") }
                .addOnCompleteListener {
                    scan.close()
                    capture?.delete()
                }
        } catch (_: Exception) {
            scan.close()
            capture?.delete()
            open(Panel.Scan, row, "#barcode")
        }
        return
    }
    task("Saving photo") {
        val name =
            try {
                storeImage(uri)
            } finally {
                capture?.delete()
            }
        val result = row.copy(kind = Kind.Photo, label = "Meal photo", photo = name)
        commit(listOf(result))
        open(Panel.EditMeal, result)
        message("Saved to photo diary")
    }
}

// Decode one photo at a time to bound peak memory on lower-end devices.
internal suspend fun Journal.storeImage(uri: Uri): String =
    withContext(Dispatchers.IO) {
        val file = File(archive.images, "${UUID.randomUUID()}.jpg")
        val source =
            ImageDecoder.createSource(
                getApplication<android.app.Application>().contentResolver,
                uri,
            )
        val bitmap =
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val side = maxOf(info.size.width, info.size.height)
                if (side > 1440)
                    decoder.setTargetSize(
                        (info.size.width * 1440L / side).toInt().coerceAtLeast(1),
                        (info.size.height * 1440L / side).toInt().coerceAtLeast(1),
                    )
            }
        try {
            file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 87, it)) }
            file.name
        } catch (e: Exception) {
            file.delete()
            throw e
        } finally {
            bitmap.recycle()
        }
    }

internal fun Journal.importPhotos(picked: List<Uri>) {
    if (picked.size > 20) {
        message("Choose up to 20 photos at a time.")
        return
    }
    val row = newMeal()
    task("Saving photos") {
        val rows =
            picked.mapNotNull { uri ->
                try {
                    row.fresh(row.day, Kind.Photo)
                        .copy(label = "Meal photo", photo = storeImage(uri))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        if (rows.isEmpty()) throw UserIssue("No readable photos. Try another selection.")
        commit(rows)
        done()
        val skipped = picked.size - rows.size
        message(
            "${rows.size} saved" + if (skipped == 0) " to photo diary" else ", $skipped skipped"
        ) {
            commit(emptyList(), rows)
        }
    }
}

@Composable
fun Thumbnail(row: Entry, size: Int, squareCorners: Boolean = false) {
    val file = journal.image(row)
    val picture by
        produceState<ImageBitmap?>(null, file, size) {
            value =
                withContext(Dispatchers.IO) {
                    runCatching { readPhoto(file, (size * 6).coerceAtMost(1440))?.asImageBitmap() }
                        .getOrNull()
                }
        }
    // Keep nearby actions stationary while the bitmap decodes, including in the edit sheet.
    val frame = if (size > 90) Modifier.fillMaxWidth().height(size.dp) else Modifier.size(size.dp)
    Box(frame.clip(RoundedCornerShape(if (squareCorners) 0.dp else 17.dp))
        .background(ink.copy(alpha = .045f))) {
        picture?.let {
            Image(
                it,
                if (row.kind == Kind.Exercise) "Exercise photo" else "Meal photo",
                Modifier.matchParentSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
fun Photos() {
    val b = journal
    val tools = LocalTools.current
    SheetTop("Photo diary")
    Hint(
        "A photo stays on this device until you choose to share or analyze it. Add nutrition now or come back later."
    )
    Action("Take a photo", Icons.Rounded.PhotoCamera, Modifier.fillMaxWidth()) {
        tools.camera(false)
    }
    Action("Choose photos", Icons.Rounded.Image, Modifier.fillMaxWidth(), false) { tools.gallery() }
    Hint("Select up to 20 photos. You can add meal details later in the To log tab.")
    val photos =
        b.entries.filter { it.photo.isNotEmpty() && it.kind in listOf(Kind.Meal, Kind.Photo) }
    var filter by rememberSaveable { mutableStateOf("All") }
    val waiting = photos.count { it.kind == Kind.Photo }
    if (photos.isNotEmpty()) {
        Heading("Recent photos")
        Choices(listOf("All", "To log", "Logged"), filter) { filter = it }
        Hint(
            if (waiting == 0) "All photos have meal entries."
            else "$waiting waiting for meal details"
        )
    }
    val visible =
        photos.filter {
            when (filter) {
                "To log" -> it.kind == Kind.Photo
                "Logged" -> it.kind == Kind.Meal
                else -> true
            }
        }
    if (photos.isNotEmpty() && visible.isEmpty()) Hint("No photos in this view.")
    var limit by remember { mutableIntStateOf(25) }
    visible.take(limit).forEach { DiaryLine(it) }
    if (visible.size > limit) Link("More photos") { limit += 25 }
}

@Composable
fun ShareMeal(route: Route) {
    val ctx = LocalContext.current
    val b = journal
    val row = route.entry ?: return
    SheetTop("Share meal")
    val message =
        row.label +
            "\n" +
            foodMetrics.take(4).joinToString("\n") {
                "${it.title}  ${b.profile.show(it,row.nutrient(it))} ${b.profile.unit(it)}"
            }
    Txt(message, 17)
    val link = remember(row) { shareLink(row) }
    if (link.length < 64000) {
        Hint(
            "A Nouri link includes the meal, nutrition and ingredient list. Photos and notes stay private."
        )
        Action("Share meal link", Icons.Rounded.Link, Modifier.fillMaxWidth(), false) {
            ctx.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, row.label + "\n" + link),
                    "Share Nouri link",
                )
            )
        }
    }
    Action("Share", Icons.Rounded.Share, Modifier.fillMaxWidth()) {
        ctx.startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, message),
                "Share meal",
            )
        )
    }
}
