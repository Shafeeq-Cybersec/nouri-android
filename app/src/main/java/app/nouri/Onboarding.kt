package app.nouri

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import app.nouri.PlanStep.*

private val planAgeLabel = "${planAgeRange.first}–${planAgeRange.last}"

@Composable
internal fun Onboarding() {
    val b = journal
    val profile = b.profile
    val first = b.route?.text == "welcome"
    val startPage = if (first || !profile.configured) Welcome else Goal
    val exitLabel = if (first) "Skip" else "Cancel"
    val reduced = profile.reducedMotion
    val focus = LocalFocusManager.current
    val latest = b.entries.firstOrNull { it.kind == Kind.Weight }?.amount
    var draft by rememberSaveable { mutableStateOf(SetupDraft.start(profile, latest)) }
    var page by rememberSaveable { mutableStateOf(startPage) }
    var edits by rememberSaveable { mutableStateOf<Map<Metric, String>>(emptyMap()) }
    var forget by rememberSaveable { mutableStateOf(false) }
    val steps = draft.steps()
    val index = steps.indexOf(page)
    val preview = draft.applyTo(profile)
    val problem = when (page) {
        Age -> if (draft.age.isNotBlank() && (draft.age.toIntOrNull() ?: 0) !in planAgeRange)
            "Estimates are for ages $planAgeLabel. You can still use the journal without an estimate." else null
        Weight, Target -> weightIssue(draft.goal ?: PlanGoal.Maintain, draft.cm ?: 170.0,
            draft.kg ?: 70.0, draft.target.takeIf { page == Target })
        Activity, Pace -> if ((page == Pace || draft.goal?.changesWeight != true) &&
            draft.activity != null && draft.estimate() == null)
            "Outside Nouri’s estimate range. Try your own targets with guidance from a healthcare professional." else null
        else -> null
    }
    val valid = problem == null && when (page) {
        Goal -> draft.goal != null
        Age -> draft.age.isNotBlank()
        Sex -> draft.sex != null
        Activity -> draft.activity != null
        Target -> draft.target != null
        Review -> edits.all { (m, raw) -> validPlanEdit(preview, m, raw) }
        else -> true
    }

    fun skipOrCancel() {
        if (first) b.configure(profile.copy(personalized = true))
        b.done()
    }
    fun navigate(next: PlanStep) {
        focus.clearFocus()
        page = next
    }
    fun back() {
        if (page == startPage) {
            if (!first) b.done()
            return
        }
        if (page == Food) draft = draft.copy(manualFrom = null)
        navigate(steps[index - 1])
    }
    fun change(next: SetupDraft) {
        if (next.estimate() != draft.estimate()) edits = emptyMap()
        else if (next.ounces != draft.ounces && Metric.Water in edits) {
            val ml = preview.updatedGoal(Metric.Water, edits.getValue(Metric.Water))
            val converted = ml * preview.copy(ounces = next.ounces).factor(Metric.Water)
            edits = edits + (Metric.Water to converted.pretty())
        }
        draft = next
    }
    fun advance() {
        when (page) {
            Height -> change(draft.copy(cm = draft.cm ?: 170.0))
            Weight -> change(draft.copy(kg = draft.kg ?: 70.0))
            Review -> {
                val values = edits.mapValues { (m, raw) -> preview.updatedGoal(m, raw) }
                b.applyPlan(draft.applyTo(profile, values), draft.kg.takeIf { draft.estimate() != null })
                return
            }
            else -> Unit
        }
        navigate(steps[index + 1])
    }
    // At the root of first launch, leave Back to Android. It must never persist a skip.
    BackHandler(enabled = !first || page != Welcome, onBack = ::back)
    if (forget) AlertDialog(
        onDismissRequest = { forget = false },
        title = { Text("Forget plan answers?") },
        text = { Text("Remove your saved age, sex, height, activity, goal choice and pace. Your daily targets, weight records and previous backups stay as they are.") },
        confirmButton = {
            TextButton({
                b.configure(profile.copy(plan = null))
                b.done()
                b.message("Plan answers removed")
            }) { Text("Forget answers") }
        },
        dismissButton = { TextButton({ forget = false }) { Text("Keep answers") } },
    )
    Box(Modifier.fillMaxSize()) {
        Crossfade(page == Welcome, animationSpec = tween(if (reduced) 0 else 450), label = "Sky") {
            PlanCoast(it, reduced)
        }
        if (page == Welcome) {
            PlanWelcome(exitLabel, ::skipOrCancel) { navigate(Goal) }
            return@Box
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 21.dp)) {
            val fraction by animateFloatAsState(index.toFloat() / steps.lastIndex,
                tween(if (reduced) 0 else 400), label = "Progress")
            Row(Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconButton(::back, Modifier.background(ink.copy(.08f), CircleShape)) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Previous question", tint = ink)
                }
                Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(ink.copy(.13f))
                    .progressSemantics(fraction)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).clip(CircleShape).background(planBlue))
                }
                Link(exitLabel, ink, ::skipOrCancel)
            }
            AnimatedContent(page, Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    if (reduced) EnterTransition.None togetherWith ExitTransition.None
                    else (fadeIn(tween(260, 65)) + slideInHorizontally(tween(355, easing = LinearOutSlowInEasing)) { dir * it / 5 }) togetherWith
                        (fadeOut(tween(135)) + slideOutHorizontally(tween(200)) { -dir * it / 7 })
                }, label = "Plan step") { step ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                    .padding(top = if (windowDp.height < 750.dp) 16.dp else 31.dp, bottom = 14.dp)
                    .testTag("plan${step.name}")) {
                    if (step != Review) {
                        val category = when (step) {
                            Goal -> "Your focus"
                            Activity, Pace -> "Your routine"
                            Food, Habit -> "Your preferences"
                            else -> "About you"
                        }
                        Txt(category, 14, planBlue, semi)
                        Spacer(Modifier.height(10.dp))
                    }
                    when (step) {
                        Welcome -> Unit
                        Goal -> {
                            GoalQuestion(draft, ::change)
                            if (!first && profile.plan != null) Link("Forget saved answers", planBlue) { forget = true }
                        }
                        Age -> {
                            Question("How old are you?", "Your age helps estimate your daily energy needs.")
                            Field("Age in years", draft.age, true, Modifier.testTag("planAgeInput")) { raw ->
                                if (raw.length <= 3 && raw.all { it.isDigit() }) change(draft.copy(age = raw))
                            }
                            if (step == page && problem != null) Txt(problem, 14, readable(rose),
                                Modifier.padding(top = 10.dp).semantics { liveRegion = LiveRegionMode.Polite })
                            Spacer(Modifier.height(22.dp))
                            PlanPanel {
                                Icon(Icons.Rounded.Shield, null, tint = planBlue)
                                Txt("Is an estimate right for me?", 16, ink, semi)
                                Txt("For adults aged $planAgeLabel. If you’re still growing, pregnant, breastfeeding, managing an eating disorder or following a medical diet, skip estimates and ask your care team for guidance.", 14, muted)
                            }
                        }
                        Sex -> {
                            Question("What’s your sex?", "We use this to estimate daily energy needs. If neither option fits, you can set your own targets.")
                            PlanOption("Female", Icons.Rounded.Female, draft.sex == PlanSex.Female) {
                                change(draft.copy(sex = PlanSex.Female))
                            }
                            PlanOption("Male", Icons.Rounded.Male, draft.sex == PlanSex.Male) {
                                change(draft.copy(sex = PlanSex.Male))
                            }
                        }
                        Height -> {
                            Question("How tall are you?", "Confirm your height in centimeters or feet and inches.")
                            PlanRuler(true, draft.inches, draft.cm ?: 170.0,
                                { change(draft.copy(inches = it)) }, { change(draft.copy(cm = it)) })
                        }
                        Weight, Target -> {
                            val current = step == Weight
                            if (current) Question("What’s your current weight?", "We’ll log this as a weigh-in when you save your plan.")
                            else Question("What’s your goal weight?", "A reference for Progress. You can leave this open and decide later.")
                            PlanRuler(false, draft.pounds, (if (current) null else draft.target) ?: draft.kg ?: 70.0,
                                { change(draft.copy(pounds = it)) },
                                { change(if (current) draft.copy(kg = it) else draft.copy(target = it)) })
                        }
                        Activity -> ActivityQuestion(draft, ::change)
                        Pace -> {
                            val action = if (draft.goal == PlanGoal.Lose) "below" else "above"
                            Question("What pace suits you?", "Start with a small change from maintenance. Your actual progress may vary.")
                            PlanPace.entries.forEach { pace ->
                                val delta = (pace.adjustment * profile.factor(Metric.Energy)).grouped()
                                PlanOption(pace.name, if (pace == PlanPace.Gentle) Icons.Rounded.Spa else Icons.AutoMirrored.Rounded.DirectionsWalk,
                                    draft.pace == pace, "About $delta ${profile.unit(Metric.Energy)} $action maintenance per day") {
                                    change(draft.copy(pace = pace))
                                }
                            }
                        }
                        Food -> FoodQuestion(draft, ::change)
                        Habit -> HabitQuestion(draft, ::change)
                        Review -> PlanReview(draft, preview, edits) { m, value ->
                            edits = edits + (m to value)
                        }
                    }
                    if (step == page && step != Age && problem != null) Txt(problem, 14, readable(rose),
                        Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite })
                }
            }
            if (page in Age..Pace) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (page == Target) Link("Skip goal weight", planBlue) {
                        change(draft.copy(target = null))
                        navigate(Activity)
                    } else Link("Continue without estimates", planBlue) {
                        change(draft.copy(manualFrom = page))
                        navigate(Food)
                    }
                }
            }
            val label = when (page) {
                Review -> if (draft.estimates) "Save my plan" else "Save preferences"
                Habit -> if (draft.estimates) "See my plan" else "Review preferences"
                Height -> "Use " + RulerScale(true, draft.inches).label(draft.cm ?: 170.0)
                Weight -> "Use " + RulerScale(false, draft.pounds).label(draft.kg ?: 70.0)
                Age -> "Use adult estimate"
                else -> "Continue"
            }
            Box(Modifier.padding(top = 6.dp, bottom = 16.dp)) {
                PlanButton(label, valid, ::advance)
            }
        }
    }
}

@Composable
private fun GoalQuestion(draft: SetupDraft, change: (SetupDraft) -> Unit) {
    Question("What’s your goal?", "Pick one. You can always change it.")
    val icons = listOf(Icons.AutoMirrored.Rounded.TrendingDown, Icons.AutoMirrored.Rounded.TrendingUp,
        Icons.Rounded.Balance, Icons.Rounded.FitnessCenter, Icons.Rounded.Eco, Icons.Rounded.Restaurant)
    val colors = listOf(sky, mint, gold, ColorLilac, mint, rose)
    PlanGoal.entries.forEach { goal ->
        PlanOption(goal.label, icons[goal.ordinal], draft.goal == goal,
            color = readable(colors[goal.ordinal])) {
            if (goal != draft.goal) change(draft.copy(goal = goal, target = null, pace = PlanPace.Gentle))
        }
    }
}

private val ColorLilac = androidx.compose.ui.graphics.Color(0xFFBBA5FF)

@Composable
private fun ActivityQuestion(draft: SetupDraft, change: (SetupDraft) -> Unit) {
    Question("How active are you?", "Think about a typical day, including work, walking and exercise.")
    fun pick(level: PlanActivity) = change(draft.copy(activity = level))
    PlanOption("Mostly seated", Icons.Rounded.Chair, draft.activity == PlanActivity.Inactive,
        "Everyday tasks and little extra movement") { pick(PlanActivity.Inactive) }
    PlanOption("Lightly active", Icons.AutoMirrored.Rounded.DirectionsWalk, draft.activity == PlanActivity.LowActive,
        "On your feet or walking about an hour") { pick(PlanActivity.LowActive) }
    PlanOption("Active", Icons.AutoMirrored.Rounded.DirectionsRun, draft.activity == PlanActivity.Active,
        "A physical job or daily sustained exercise") { pick(PlanActivity.Active) }
    PlanOption("Very active", Icons.AutoMirrored.Rounded.DirectionsBike, draft.activity == PlanActivity.VeryActive,
        "Demanding work or hours of training") { pick(PlanActivity.VeryActive) }
}

@Composable
private fun FoodQuestion(draft: SetupDraft, change: (SetupDraft) -> Unit) {
    Question("What’s on your plate?", "Choose food suggestions and words to flag.")
    PlanPanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Cuisine", 16, ink, semi, Modifier.weight(1f))
            MenuChip(draft.cuisine, cuisines, "Cuisine") { change(draft.copy(cuisine = it)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Dietary preferences", 15, ink, semi, Modifier.weight(1f))
            MenuChip("Add flags", listOf("Vegetarian", "Vegan", "Pescatarian"), "Diet") { choice ->
                val meat = listOf("beef", "pork", "chicken", "lamb", "turkey")
                val seafood = listOf("fish", "tuna", "salmon", "shrimp")
                val extra = when (choice) {
                    "Vegan" -> meat + seafood + listOf("milk", "egg", "cheese", "butter", "honey")
                    "Vegetarian" -> meat + seafood
                    else -> meat
                }
                val flags = (draft.flags.split(",").map { it.trim() } + extra)
                    .filter { it.isNotBlank() }.distinctBy { it.lowercase() }
                change(draft.copy(flags = flags.joinToString(", ")))
            }
        }
        Field("Foods to flag (optional)", draft.flags, Modifier.testTag("planFlags"), lines = 2) { change(draft.copy(flags = it)) }
        Txt("Add a starter list or type words separated by commas. Only text matches are flagged. Always check labels for allergens.", 13, muted)
    }
    Spacer(Modifier.height(14.dp))
    PlanPanel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Weight units", 15, ink, semi, Modifier.weight(1f))
            Box(Modifier.weight(1.25f)) {
                ChoiceStrip(listOf("kg", "lb"), if (draft.pounds) 1 else 0, true) { change(draft.copy(pounds = it == 1)) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Water units", 15, ink, semi, Modifier.weight(1f))
            Box(Modifier.weight(1.25f)) {
                ChoiceStrip(listOf("ml", "fl oz"), if (draft.ounces) 1 else 0, true) { change(draft.copy(ounces = it == 1)) }
            }
        }
    }
}

@Composable
private fun HabitQuestion(draft: SetupDraft, change: (SetupDraft) -> Unit) {
    Question("What gets in the way?", "Pick a small weekly challenge, or continue with your current one.")
    fun pick(habit: PlanHabit?) = change(draft.copy(habit = habit))
    PlanOption("I forget to log", Icons.Rounded.Restaurant, draft.habit == PlanHabit.Logging,
        "Log a meal on 3 days") { pick(PlanHabit.Logging) }
    PlanOption("I don’t drink enough", Icons.Rounded.WaterDrop, draft.habit == PlanHabit.Water,
        "Reach your water goal on 4 days") { pick(PlanHabit.Water) }
    PlanOption("I miss workouts", Icons.Rounded.FitnessCenter, draft.habit == PlanHabit.Movement,
        "Log a workout on 2 days") { pick(PlanHabit.Movement) }
    PlanOption("I’m short on time", Icons.Rounded.PhotoCamera, draft.habit == PlanHabit.Time,
        "Add a photo on 2 days") { pick(PlanHabit.Time) }
    PlanOption("Keep my weekly challenge", Icons.Rounded.Flag, draft.habit == null) { pick(null) }
}
