package app.nouri
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.automirrored.rounded.Subject

import android.content.Intent
import android.graphics.BitmapFactory
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.activity.compose.BackHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.cos
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun packageFacts(text: String, present: MutableSet<Int>? = null): List<Double> {
    val lines = text.replace(',', '.').lines()
    val terms =
        mapOf(
            Metric.Energy to "calories|energy|kcal",
            Metric.Protein to "protein",
            Metric.Carbs to "(?:total )?carbohydrates?|carbs",
            Metric.Fat to "(?:total )?fat",
            Metric.Sugar to "(?:total )?sugars?",
            Metric.Fiber to "(?:dietary )?fi(?:ber|bre)",
            Metric.Sodium to "sodium",
            Metric.SaturatedFat to "saturated fat",
            Metric.Cholesterol to "cholesterol",
            Metric.Calcium to "calcium",
            Metric.Potassium to "potassium",
            Metric.Iron to "iron",
        )
    return nutrientVector { m ->
        val term = terms[m]
        if (term == null) 0.0
        else {
            val match =
                Regex(
                    """^\s*(?:$term)\s*[:\-]?\s*(\d+(?:\.\d+)?)\s*(mg|g|kcal|kj|%)?""",
                    RegexOption.IGNORE_CASE,
                )
            lines.firstNotNullOfOrNull { line ->
                val found = match.find(line) ?: return@firstNotNullOfOrNull null
                val unit = found.groupValues[2].lowercase()
                val n = found.groupValues[1].validAmount() ?: return@firstNotNullOfOrNull null
                when {
                    unit == "%" -> null
                    unit == "kj" && m == Metric.Energy -> n / 4.184
                    unit == "g" && m.unit == "mg" -> n * 1000
                    unit == "mg" && m.unit == "g" -> n / 1000
                    else -> n
                }?.takeIf { it in 0.0..999999.0 }
            }?.also { present?.add(m.ordinal) } ?: 0.0
        }
    }
}

@Composable
fun LocalScan(row: Entry, choose: (String) -> Unit) {
    val b = journal
    var tags by remember { mutableStateOf(emptyList<String>()) }
    var label by remember { mutableStateOf("") }
    var working by remember { mutableStateOf(false) }
    var mode by remember { mutableIntStateOf(0) }
    val file = b.image(row)
    fun fail() {
        working = false
        b.message("Couldn’t read this image. Try a closer photo.")
    }
    LaunchedEffect(mode) {
        if (mode == 0) return@LaunchedEffect
        working = true
        val bitmap =
            withContext(Dispatchers.IO) {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, opts)
                opts.inJustDecodeBounds = false
                opts.inSampleSize = (maxOf(opts.outWidth, opts.outHeight) / 1200).coerceAtLeast(1)
                BitmapFactory.decodeFile(file.path, opts)
            }
        if (bitmap == null) {
            fail()
            mode = 0
            return@LaunchedEffect
        }
        val image = InputImage.fromBitmap(bitmap, 0)
        if (mode == 1) {
            val model =
                ImageLabeling.getClient(
                    ImageLabelerOptions.Builder().setConfidenceThreshold(.44f).build()
                )
            model
                .process(image)
                .addOnSuccessListener { result ->
                    tags = result.map { it.text }.distinct().take(6)
                    if (tags.isEmpty()) fail()
                }
                .addOnFailureListener { fail() }
                .addOnCompleteListener {
                    model.close()
                    working = false
                    mode = 0
                }
        } else {
            val model = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            model
                .process(image)
                .addOnSuccessListener { result ->
                    label = result.text
                    if (label.isBlank()) fail()
                }
                .addOnFailureListener { fail() }
                .addOnCompleteListener {
                    model.close()
                    working = false
                    mode = 0
                }
        }
    }
    Glass(Modifier.fillMaxWidth(), tint = readable(mint), padding = 14) {
        Txt("On this device", 17, readable(mint), bold)
        Hint(
            if (working) "Reading photo…"
            else
                "Get image suggestions or scan an English nutrition label. Check names, units and serving size."
        )
        if (!working) {
            Cell(Icons.Rounded.Restaurant, "Identify photo") { mode = 1 }
            Cell(Icons.AutoMirrored.Rounded.Subject, "Read nutrition label") { mode = 2 }
        }
        if (tags.isNotEmpty()) {
            Hint("Tap a suggestion to use it as a description.")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                tags.forEach { tag -> Link(tag) { choose(tag) } }
            }
        }
        if (label.isNotBlank()) {
            val fields = remember(label) { mutableSetOf<Int>() }
            val values = remember(label) { packageFacts(label, fields) }
            Hint(label.take(520))
            if (fields.isNotEmpty()) {
                Action("Review label values", Icons.AutoMirrored.Rounded.FactCheck, Modifier.fillMaxWidth()) {
                    b.open(
                        Panel.EditMeal,
                        row.copy(
                            nutrients = values,
                            known = fields,
                            source = "Scanned label",
                            note = "Scanned label. Verify each value, including zeros.",
                        ),
                    )
                }
            } else Hint("No reliable nutrition values found. You can enter them below.")
        }
    }
}

@Composable
internal fun ColumnScope.Conversation() {
    val b = journal
    val ctx = LocalContext.current
    var engine by remember { mutableStateOf<TextToSpeech?>(null) }
    var ready by remember { mutableStateOf(false) }
    var connected by remember(b.connection) { mutableStateOf(false) }
    var review by remember(b.connection) { mutableStateOf<CoachQuestion?>(null) }
    var heard by rememberSaveable { mutableStateOf("") }
    var answer by rememberSaveable { mutableStateOf("") }
    var typing by rememberSaveable { mutableStateOf(false) }
    var listen by remember { mutableStateOf(false) }
    DisposableEffect(ctx) {
        val tts =
            TextToSpeech(ctx.applicationContext) { status ->
                ready = status == TextToSpeech.SUCCESS
            }
        engine = tts
        onDispose {
            tts.stop()
            tts.shutdown()
            engine = null
        }
    }
    fun speak(value: String) {
        if (
            ready &&
                engine?.speak(value.take(3500), TextToSpeech.QUEUE_FLUSH, null, "answer") ==
                    TextToSpeech.ERROR
        )
            b.message("Voice playback unavailable.")
    }
    fun complete(q: String, text: String, source: String = "", day: java.time.LocalDate = b.date) {
        b.saveCoachReply(Entry(Kind.Chat, day, q, note = text, source = source))
        typing = false
        answer = if (source == "model") formatCoachReply(text).plain else text
        if (b.route?.panel == Panel.Conversation) speak(answer)
    }
    fun send(question: String) {
        val q = question.trim()
        if (q.isBlank() || b.busy.isNotEmpty()) return
        if (b.reviewLog(q)) return
        heard = q
        val session = b.connection
        if (connected && session != null) review = b.question(q, session)
        else complete(q, b.summary(q))
    }
    review?.let { item ->
        ReviewSend(item, close = { review = null }, offline = {
            review = null
            complete(item.question, b.summary(item.question))
        }) { prompt, photos ->
            review = null
            b.task("Asking your model") {
                val text = b.ask("Answer briefly in plain speech.\n$prompt", photos, session = item.session)
                complete(item.question, text, "model", item.day)
            }
        }
    }
    var transcript by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var level by remember { mutableFloatStateOf(0f) }
    val start = rememberCoachSpeech({ listen = it }, { transcript = it }, { level = it }, { value ->
        heard = value
        if (!connected) send(value)
    }, { error = it; typing = true })
    fun speakNow() {
        engine?.stop()
        typing = false
        transcript = ""
        error = ""
        level = 0f
        start()
    }
    BackHandler(review == null) { b.done() }
    val factor = if (windowDp.height < 815.dp) .84f else 1f
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val expanded = !typing && answer.isEmpty()
        Spacer(Modifier.height((if (expanded) 54.dp else 15.dp) * factor))
        Box(Modifier.size((if (expanded) 186.dp else 132.dp) * factor)
            .clickable(enabled = b.busy.isBlank(), onClickLabel = "Speak to Coach") { speakNow() }) {
            CoachEmblem(Modifier.fillMaxSize())
        }
        Spacer(Modifier.height((if (expanded) 39.dp else 18.dp) * factor))
        val state = when {
            listen -> "Listening…"
            b.busy.isNotBlank() -> "Thinking…"
            else -> "Tap to talk"
        }
        Txt(state, coachSize(29), ink, bold, Modifier.clickable(enabled = b.busy.isBlank()) { speakNow() })
        Spacer(Modifier.height(12.dp))
        if (listen) {
            Txt(transcript.ifBlank { "Speak now" }, coachSize(19), muted, center = true)
        } else {
            Txt(if (heard.isEmpty()) "Try “How much protein is left?”" else "“$heard”",
                coachSize(17), muted, center = true)
        }
        if (error.isNotBlank()) Hint(error)
        Spacer(Modifier.height(23.dp * factor))
        val tone = accent
        val amplitude = if (listen && !b.profile.reducedMotion) level else .42f
        Canvas(Modifier.width(291.dp).height(57.dp)) {
            val gap = size.width / 49
            for (i in -24..24) {
                val k = cos(i / 5f + .3f)
                val j = cos(i * 2.5f)
                val h = size.height * (.05f + (.18f + .28f * amplitude) * k*k * (.4f + .6f*j*j) * (1 - abs(i)/25f))
                val x = center.x + i * gap
                drawLine(tone, Offset(x, center.y-h), Offset(x, center.y+h), gap*.5f, StrokeCap.Round)
            }
        }
        Spacer(Modifier.height(17.dp))
        if (!listen && answer.isNotEmpty()) {
            Txt(answer, coachSize(17))
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                Link("Read again") { speak(answer) }
                Link("Stop audio") { engine?.stop() }
            }
            Link("Show answer") { b.done() }
        }
        if (!listen) {
            if (b.connection != null) {
                SwitchLine("Use connected model", connected) { connected = it }
                if (connected) Hint("Review which diary details to include before sending.")
            }
            if (typing || connected && heard.isNotBlank()) {
                Field("Your question", heard, lines = 2) { heard = it }
                if (heard.isNotBlank()) Action(if (connected) "Review question" else "Ask offline",
                    Icons.AutoMirrored.Rounded.Send, Modifier.fillMaxWidth(), enabled = b.busy.isEmpty()) { send(heard) }
            } else {
                val shape = androidx.compose.foundation.shape.CircleShape
                Row(Modifier.clip(shape).background(ink.copy(alpha = .045f))
                    .border(.8.dp, ink.copy(alpha = .15f), shape).clickable { typing = true }
                    .heightIn(min = 43.dp).padding(horizontal = 17.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Txt(if (heard.isEmpty()) "Type a question" else "Edit question", coachSize(15), ink, semi)
                    Icon(painterResource(R.drawable.coach_arrow_up_right), null, Modifier.size(16.dp), tint = muted)
                }
            }
            Spacer(Modifier.height(10.dp))
            Txt("Android speech services use your installed voice packs when available. Answers are saved in Chat history.",
                coachSize(13), muted, center = true)
            if (!ready && answer.isNotEmpty()) Txt("Speech output unavailable or starting.", coachSize(13), muted, center = true)
        }
        Spacer(Modifier.height(10.dp))
    }
    IconButton(onClick = { b.done() }, modifier = Modifier.align(Alignment.CenterHorizontally)
        .padding(vertical = 5.dp).size(54.dp).background(ink.copy(alpha = .09f),
            androidx.compose.foundation.shape.CircleShape)) {
        Icon(painterResource(R.drawable.coach_x), "Close voice", tint = ink)
    }
}
