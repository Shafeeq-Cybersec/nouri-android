package app.nouri

import androidx.core.graphics.createBitmap

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// Draw the preview and export from the same fixed-size canvas. Only totals leave the diary.
fun renderDay(context: Context, rows: List<Entry>, day: LocalDate, p: Profile, night: Boolean): Bitmap {
    val image = createBitmap(1080, 1440)
    val canvas = Canvas(image)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val bg = if (night) 0xFF080810.toInt() else 0xFFF3F3FC.toInt()
    val surface = if (night) 0xFF191924.toInt() else 0xFFFFFFFF.toInt()
    val fg = if (night) 0xFFFDFBFF.toInt() else 0xFF141421.toInt()
    val dim = if (night) 0xFFBDBDCF.toInt() else 0xFF52526A.toInt()
    val accent = if (night) 0xFFC7A6FF.toInt() else 0xFF6235AC.toInt()
    val colors =
        if (night) listOf(0xFF66EFCA, 0xFF76CBFF, 0xFFFFBC6D)
        else listOf(0xFF00725A, 0xFF0A608B, 0xFF984612)
    fun text(
        s: String,
        x: Float,
        y: Float,
        sp: Float,
        c: Int,
        w: Float = 900f,
        strong: Boolean = false,
        center: Boolean = false,
    ) {
        paint.reset()
        paint.isAntiAlias = true
        paint.color = c
        paint.typeface =
            Typeface.create("sans-serif", if (strong) Typeface.BOLD else Typeface.NORMAL)
        paint.textSize = sp
        paint.textAlign = if (center) Paint.Align.CENTER else Paint.Align.LEFT
        if (paint.measureText(s) > w) paint.textSize = sp * w / paint.measureText(s)
        canvas.drawText(s, x, y, paint)
    }
    fun block(l: Float, t: Float, r: Float, b: Float, radius: Float, c: Int) {
        paint.reset()
        paint.isAntiAlias = true
        paint.color = c
        canvas.drawRoundRect(l, t, r, b, radius, radius, paint)
    }
    canvas.drawColor(bg)
    paint.shader =
        RadialGradient(
            160f,
            50f,
            850f,
            if (night) 0x664E319B else 0x448665FF,
            0,
            Shader.TileMode.CLAMP,
        )
    canvas.drawPaint(paint)
    NouriLogo(context).draw(canvas, 68f, 124f, 75f, fg, solid = true)
    text(
        day.format(DateTimeFormatter.ofPattern("EEE, MMM d, uuuu", Locale.ENGLISH)),
        420f,
        120f,
        48f,
        dim,
        580f,
    )
    block(60f, 195f, 1020f, 820f, 82f, surface)
    val energy = rows.value(Metric.Energy)
    val ring = RectF(310f, 260f, 770f, 720f)
    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 32f
    paint.strokeCap = Paint.Cap.ROUND
    paint.color = if (night) 0xFF363448.toInt() else 0xFFEDE8FC.toInt()
    canvas.drawOval(ring, paint)
    val flex = day in p.flexDays
    if (!flex && energy > 0) {
        paint.shader =
            LinearGradient(
                290f,
                260f,
                750f,
                700f,
                0xFF836BFF.toInt(),
                0xFFED98FF.toInt(),
                Shader.TileMode.CLAMP,
            )
        canvas.drawArc(ring, -90f, 360f * goalFraction(energy, p.goal(Metric.Energy)), false, paint)
    }
    text(if (flex) "Flex day" else "Energy", 540f, 395f, 43f, accent, 310f, true, true)
    text(p.show(Metric.Energy, energy), 540f, 530f, 117f, fg, 385f, true, true)
    text(p.unit(Metric.Energy) + " logged", 540f, 608f, 41f, dim, 360f, center = true)
    text("Daily nutrition", 70f, 923f, 55f, fg, strong = true)
    macros.forEachIndexed { i, m ->
        val x = 60f + i * 326f
        block(x, 965f, x + 307f, 1180f, 52f, surface)
        text(m.title, x + 29f, 1042f, 41f, colors[i].toInt(), 245f, true)
        text(rows.value(m).pretty() + " g", x + 29f, 1128f, 60f, fg, 245f, true)
    }
    block(60f, 1220f, 1020f, 1372f, 52f, surface)
    text("Water", 101f, 1312f, 43f, colors[1].toInt(), 233f, true)
    text(
        p.show(Metric.Water, rows.value(Metric.Water)) + " " + p.unit(Metric.Water),
        398f,
        1312f,
        53f,
        fg,
        570f,
        true,
    )
    return image
}

private fun Bitmap.writeCard(output: OutputStream) {
    output.use { check(compress(Bitmap.CompressFormat.PNG, 100, it)) }
}

@Composable
fun DayCard() {
    val b = journal
    val ctx = LocalContext.current
    val theme = dark
    var night by rememberSaveable { mutableStateOf(theme) }
    val day = b.date
    val profile = b.profile
    val rows = b.dayRows
    val picture by
        produceState<Bitmap?>(null, day, night, profile, rows) {
            value = null
            value = withContext(Dispatchers.Default) { renderDay(ctx, rows, day, profile, night) }
        }
    val save =
        rememberLauncherForActivityResult(CreateDocument("image/png")) { uri ->
            val current = picture
            if (uri != null && current != null)
                b.task("Saving card") {
                    withContext(Dispatchers.IO) {
                        current.writeCard(requireNotNull(ctx.contentResolver.openOutputStream(uri)))
                    }
                    b.message("Card saved")
                }
        }
    SheetTop("Share my day")
    Action("Story templates", Icons.Rounded.AutoAwesome, Modifier.fillMaxWidth()) { b.open(Panel.Share) }
    Choices(listOf("Dark", "Light"), if (night) "Dark" else "Light") { night = it == "Dark" }
    val current = picture
    if (current != null) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(
                current.asImageBitmap(),
                "Daily card for $day",
                Modifier.widthIn(max = 307.dp)
                    .fillMaxWidth()
                    .aspectRatio(.75f)
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, ink.copy(alpha = .12f), RoundedCornerShape(24.dp)),
            )
        }
        Hint(
            "Only the date and totals shown here are included. Your name, photos, meal labels and notes stay private."
        )
        Action("Save image", Icons.Rounded.Download, Modifier.fillMaxWidth()) {
            save.launch("Nouri-$day.png")
        }
        Action("Share image", Icons.Rounded.IosShare, Modifier.fillMaxWidth(), false) {
            b.task("Preparing card") {
                val file = File(ctx.cacheDir, "camera/Nouri-$day.png")
                withContext(Dispatchers.IO) { current.writeCard(file.outputStream()) }
                val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".capture", file)
                val send =
                    Intent(Intent.ACTION_SEND)
                        .setType("image/png")
                        .putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ctx.startActivity(Intent.createChooser(send, "Share my day"))
            }
        }
    }
}
