package app.nouri

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal enum class CoachTopic(val question: String, val icon: Int) {
    Day("How’s my day going?", R.drawable.coach_chart_pie),
    Protein("How much protein is left?", R.drawable.coach_sprout),
    Water("How much water is left?", R.drawable.coach_droplet),
    Week("What did I log this week?", R.drawable.today_chart_column),
    Challenge("How’s my weekly challenge going?", R.drawable.coach_flag),
    Workout("Show my last workout", R.drawable.today_dumbbell);

    @Composable
    fun tint() = when (this) {
        Protein -> Metric.Protein.hue()
        Water -> waterBlue
        Week, Challenge -> Metric.Fat.hue()
        else -> accent
    }
}

// Match Home's compact typography at common larger font sizes. Very large type gets a stacked layout.
@Composable
internal fun coachSize(size: Int): Int {
    val scale = LocalDensity.current.fontScale
    return if (scale > 1.15f) (size / minOf(1.28f, scale)).roundToInt().coerceAtLeast(10) else size
}

@Composable
fun Coach() {
    val b = journal
    val messages = remember(b.entries) { b.entries.filter { it.kind == Kind.Chat }.sortedByDescending { it.started } }
    var history by rememberSaveable { mutableStateOf(false) }
    val voice = b.route?.panel == Panel.Conversation
    val focus = LocalFocusManager.current
    val session = b.connection
    var review by remember(session) { mutableStateOf<CoachQuestion?>(null) }
    var stream by rememberSaveable { mutableStateOf(false) }
    val pending = b.pendingReply
    val active = pending ?: messages.firstOrNull { it.id == b.activeCoachReply && it.day == b.date }
    fun home() {
        history = false
        b.activeCoachReply = null
        if (voice) b.done()
    }
    BackHandler(b.route == null && review == null && (history || active != null)) { home() }
    fun send(q: String) {
        val query = q.trim()
        if (query.isEmpty() || b.busy.isNotBlank()) return
        focus.clearFocus()
        history = false
        if (b.reviewLog(query)) {
            b.coachInput = ""
            return
        }
        if (session != null) review = b.question(query, session)
        else {
            b.saveCoachReply(Entry(Kind.Chat, b.date, query, note = b.summary(query)))
            b.coachInput = ""
        }
    }
    review?.let { item ->
        ReviewSend(item, close = { review = null }, offline = {
            review = null
            b.saveCoachReply(Entry(Kind.Chat, item.day, item.question, note = b.summary(item.question)))
            b.coachInput = ""
        }) { prompt, photos ->
            review = null
            val reply = Entry(Kind.Chat, item.day, item.question, source = "model")
            val before = b.coachInput
            val live = stream
            b.task("Asking your model") {
                b.pendingReply = reply.copy(note = "")
                try {
                    val update: (suspend (String) -> Unit)? =
                        if (live) {
                            { chunk: String ->
                                withContext(Dispatchers.Main) {
                                    b.pendingReply = reply.copy(note = chunk)
                                }
                            }
                        } else null
                    val answer = b.ask(prompt, photos, update, item.session)
                    if (answer.isBlank()) throw UserIssue("Your provider returned an empty answer.")
                    b.saveCoachReply(reply.copy(note = answer, source = "model"))
                    if (before == b.coachInput) b.coachInput = ""
                } finally {
                    b.pendingReply = null
                }
            }
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = if (windowDp.width < 375.dp) 18.dp else 19.dp)) {
        CoachHeader(session, stream, { stream = !stream }, messages.isNotEmpty(),
            onHome = ::home, onHistory = { home(); history = true }, ask = ::send)
        if (voice) {
            Conversation()
            return@Column
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val scale = (maxHeight / 610.dp).coerceIn(.78f, 1.08f)
            when {
                history -> CoachHistory(messages, ::home, { id -> history = false; b.activeCoachReply = id })
                active != null -> key(active.id) {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
                        CoachAnswer(active, pending != null, scale, ::home, ::send)
                    }
                }
                else -> CoachWelcome(scale, ::send)
            }
        }
        CoachComposer(::send)
    }
}

@Composable
private fun CoachHeader(session: ModelSession?, stream: Boolean, toggle: () -> Unit, hasHistory: Boolean,
    onHome: () -> Unit, onHistory: () -> Unit, ask: (String) -> Unit) {
    val b = journal
    var provider by remember { mutableStateOf(false) }
    var actions by remember { mutableStateOf(false) }
    fun option(panel: Panel) {
        provider = false
        actions = false
        b.open(panel)
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 63.dp).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(copyText(R.string.n_coach), coachSize(if (LocalDensity.current.fontScale > 1.15f) 34 else 32), ink, bold, Modifier.weight(1f), fit = true)
        Box {
            ProviderChip(session) { provider = true }
            DropdownMenu(provider, { provider = false }, containerColor = tile) {
                DropdownMenuItem(text = { Txt("Coach access") }, onClick = { option(Panel.Assistant) })
                if (session != null) {
                    DropdownMenuItem(text = { Txt("Use offline coach") },
                        enabled = !b.connectionBusy, onClick = {
                            provider = false
                            b.useProvider(ModelUse.Coach, null)
                        })
                    DropdownMenuItem(text = { Txt("Live text  ·  " + if (stream) "On" else "Off") },
                        onClick = { provider = false; toggle() })
                }
                if (hasHistory) {
                    HorizontalDivider()
                    for (question in listOf("My day", "Protein", "My week")) {
                        DropdownMenuItem(text = { Txt(question) }, onClick = { provider = false; onHome(); ask(question) })
                    }
                }
            }
        }
        Box {
            Box(Modifier.size(42.dp).clip(CircleShape).background(ink.copy(alpha = .075f))
                .clickable(role = Role.Button) { actions = true }, contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.coach_ellipsis), "Coach actions", Modifier.size(22.dp), tint = ink)
            }
            DropdownMenu(actions, { actions = false }, containerColor = tile) {
                DropdownMenuItem(text = { Txt("Quick questions") }, onClick = { actions = false; onHome() })
                DropdownMenuItem(text = { Txt("Chat history") }, enabled = hasHistory,
                    onClick = { actions = false; onHistory() })
                for ((name, panel) in listOf("Voice conversation" to Panel.Conversation,
                    "Weekly review" to Panel.Review, "Log a meal" to Panel.EditMeal, "Coach access" to Panel.Assistant)) {
                    DropdownMenuItem(text = { Txt(name) }, onClick = { option(panel) })
                }
            }
        }
    }
}

@Composable
private fun CoachWelcome(scale: Float, send: (String) -> Unit) {
    val b = journal
    val name = b.profile.name.trim().substringBefore(' ')
    val greeting = if (name.isBlank()) "How can I help?" else "How can I help, $name?"
    val stacked = stackedDashboard || windowDp.width < 340.dp
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).testTag("coachWelcome"),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(9.dp * scale))
        CoachEmblem(Modifier.size(150.dp * scale))
        Spacer(Modifier.height(8.dp * scale))
        Txt(greeting, coachSize(24), ink, bold, Modifier.fillMaxWidth(), center = true, fit = name.length < 17 && !stacked)
        Spacer(Modifier.height(7.dp * scale))
        CoachBalance()
        Spacer(Modifier.height(25.dp * scale))
        Txt("Quick questions", coachSize(21), ink, bold, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp * scale))
        val primary = CoachTopic.entries.take(4)
        Column(verticalArrangement = Arrangement.spacedBy(11.dp * scale)) {
            for (topics in primary.chunked(if (stacked) 1 else 2)) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    topics.forEach { topic ->
                        val tint = topic.tint()
                        val surface = if (dark) Color(0xFF19191F) else tile
                        val shape = RoundedCornerShape(21.dp)
                        Column(Modifier.weight(1f).fillMaxHeight().heightIn(min = 110.dp * scale)
                            .clip(shape).background(Brush.linearGradient(listOf(
                                coachMix(surface, tint, if (dark) .105f else .075f), coachMix(surface, tint, .028f), surface)))
                            .border(.8.dp, tint.copy(alpha = .15f), shape)
                            .clickable(role = Role.Button) { send(topic.question) }
                            .padding(horizontal = 15.dp, vertical = 13.dp * scale),
                            verticalArrangement = Arrangement.SpaceBetween) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Icon(painterResource(topic.icon), null, Modifier.size(24.dp), tint = tint)
                                Icon(painterResource(R.drawable.coach_arrow_up_right), null, Modifier.size(17.dp),
                                    tint = ink.copy(alpha = .47f))
                            }
                            Spacer(Modifier.height(6.dp * scale))
                            Txt(topic.question, coachSize(17), ink, semi, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp * scale))
        FlowRow(Modifier.fillMaxWidth(), maxItemsInEachRow = if (stacked) 1 else 2,
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (topic in CoachTopic.entries.drop(4)) {
                val challenge = topic == CoachTopic.Challenge
                Row(Modifier.weight(if (challenge) 1.19f else 1f).clip(CircleShape)
                    .background(if (dark) ink.copy(alpha = .048f) else tile)
                    .border(.8.dp, ink.copy(alpha = .115f), CircleShape)
                    .clickable(role = Role.Button) { send(topic.question) }
                    .heightIn(min = 44.dp).padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                    Icon(painterResource(topic.icon), null, Modifier.size(18.dp), tint = topic.tint())
                    Spacer(Modifier.width(7.dp))
                    Txt(if (challenge) "Weekly challenge" else "Last workout", coachSize(15), ink, FontWeight.Medium,
                        Modifier.weight(1f, false), fit = true)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun CoachBalance() {
    val b = journal
    val p = b.profile
    val meals = b.dayRows.filter { it.kind == Kind.Meal }
    if (b.date != b.today) {
        Txt(b.date.format(shortDate), coachSize(14), muted, semi)
    }
    Row(Modifier.clip(CircleShape).clickable { b.open(Panel.Details) }.heightIn(min = 25.dp)
        .padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        for (metric in listOf(Metric.Energy, Metric.Protein)) {
            val protein = metric == Metric.Protein
            if (protein) Box(Modifier.padding(horizontal = 5.dp).width(1.dp).height(16.dp).background(ink.copy(alpha = .2f)))
            val balance = meals.coachBalance(p, metric, b.date in p.flexDays)
            val detail = if (protein) " protein" else ""
            val unit = p.unit(metric)
            Icon(painterResource(if (protein) R.drawable.coach_sprout else R.drawable.coach_flame),
                null, Modifier.size(17.dp), tint = metric.hue())
            Txt("${balance.amount} $unit$detail ${balance.suffix}", coachSize(14), muted, FontWeight.Medium,
                Modifier.weight(if (protein) 1.24f else 1f, false), fit = true)
        }
    }
}

@Composable
private fun CoachComposer(send: (String) -> Unit) {
    val b = journal
    val tools = LocalTools.current
    val filled = b.coachInput.isNotBlank()
    val foreground = ink
    val size = coachSize(18)
    Row(Modifier.fillMaxWidth().testTag("coachComposer").padding(top = 5.dp, bottom = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clip(CircleShape).background(if (dark) Color(0xFF1E1E26) else tile)
            .border(.9.dp, ink.copy(alpha = .15f), CircleShape).heightIn(min = 54.dp).padding(start = 18.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(b.coachInput, { b.coachInput = it.take(2000) },
                Modifier.weight(1f).testTag("coachInput").padding(vertical = 10.dp), maxLines = 3,
                textStyle = TextStyle(color = foreground, fontSize = size.sp, fontFamily = inter),
                cursorBrush = SolidColor(accent), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { send(b.coachInput) }),
                decorationBox = { input ->
                    if (b.coachInput.isEmpty()) Txt("Ask Nouri", size, muted)
                    input()
                })
            Box(Modifier.width(1.dp).height(22.dp).background(ink.copy(alpha = .12f)))
            IconButton(onClick = { tools.voice(true) }) {
                Icon(painterResource(R.drawable.today_mic), "Dictate", Modifier.size(22.dp), tint = ink)
            }
        }
        Box(Modifier.size(57.dp).clip(CircleShape).background(Brush.linearGradient(
            listOf(if (dark) coachMix(accent, Color.White, .22f) else accent, accent)))
            .clickable(role = Role.Button, enabled = b.busy.isEmpty()) {
                if (filled) send(b.coachInput) else b.open(Panel.Conversation)
            }, contentAlignment = Alignment.Center) {
            val color = if (dark) Color(0xFF0B1011) else Color.White
            if (filled) Icon(Icons.Rounded.ArrowUpward, "Send", Modifier.size(27.dp), tint = color)
            else Icon(painterResource(R.drawable.coach_audio_lines), "Voice conversation", Modifier.size(27.dp), tint = color)
        }
    }
}

@Composable
internal fun AllQuestions(back: () -> Unit) {
    Row(Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = back).heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Icon(painterResource(R.drawable.coach_arrow_left), null, Modifier.size(18.dp), tint = accent)
        Txt("All questions", coachSize(15), accent, semi)
    }
}

@Composable
private fun CoachHistory(messages: List<Entry>, back: () -> Unit, select: (String) -> Unit) {
    val b = journal
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { AllQuestions(back); Txt("Chat history", coachSize(23), ink, bold) }
        items(messages, key = { it.id }) { chat ->
            Glass(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Txt(chat.day.format(shortDate) + "  ·  " + chat.time(), coachSize(14), muted, modifier = Modifier.weight(1f))
                    IconButton({ b.open(Panel.Confirm, chat) }) {
                        Icon(Icons.Rounded.DeleteOutline, "Remove question", tint = muted)
                    }
                }
                Txt(chat.label, coachSize(17), ink, semi)
                Txt(if (chat.source == "model") "Connected model" else "From your diary", coachSize(14), accent, semi)
                if (chat.source == "model") CoachReplyText(chat.note, history = true)
                else SelectionContainer { Txt(chat.note, coachSize(16), ink) }
                if (chat.source == "model") ReportLink()
                if (chat.day == b.date) Link("View answer") { select(chat.id) }
            }
        }
    }
}
