package app.nouri

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay

private val privacyActions = setOf(
    "android.intent.action.VIEW_PERMISSION_USAGE",
    "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE"
)

class MainActivity : ComponentActivity() {
    private val diary by viewModels<Journal>()
    private var launchCapture by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // The system owns the launch animation. Never wait for it before drawing the diary.
        setTheme(R.style.Nouri)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null || (diary.route == null && intent?.action in privacyActions))
            handle(intent)
        setContent {
            CompositionLocalProvider(LocalJournal provides diary) {
                Prism {
                    val night = dark || diary.route?.panel == Panel.Barcode
                    val scanStep=if(diary.route?.panel==Panel.MealScan) diary.scanner?.step else null
                    SideEffect {
                        WindowCompat.getInsetsController(window, window.decorView).apply {
                            isAppearanceLightStatusBars = !night && scanStep !in listOf(ScanStep.Camera, ScanStep.Checking, ScanStep.Trouble, ScanStep.Estimating)
                            isAppearanceLightNavigationBars = !night && scanStep !in listOf(ScanStep.Camera, ScanStep.Estimating)
                        }
                    }
                    LifecycleResumeEffect(Unit) {
                        diary.refresh()
                        diary.refreshSteps()
                        reconcileReminderTiming(diary.profile)
                        onPauseOrDispose {}
                    }
                    PlatformActions {
                        ReleaseHost { NouriApp() }
                        val tools = LocalTools.current
                        LaunchedEffect(launchCapture) {
                            val action = launchCapture ?: return@LaunchedEffect
                            launchCapture = null
                            tools.voice(false)
                        }
                    }
                }
            }
        }
    }

    private fun handle(i: android.content.Intent?) {
        when (i?.action) {
            SHOW_UPDATE, SHOW_SAMPLE -> if (supportsUpdates(this) && diary.route?.panel != Panel.Onboarding) {
                diary.select(3)
                diary.open(Panel.Updates, text = i.action.orEmpty())
            }
            in privacyActions -> {
                diary.select(3)
                diary.open(Panel.Privacy)
            }
            android.content.Intent.ACTION_VIEW -> i.dataString?.let { diary.previewMeal(it) }
            SHOW_WATER,
            SHOW_PROTEIN,
            "app.nouri.ADD" -> {
                diary.select(0)
                diary.date = java.time.LocalDate.now()
                when (i.action) {
                    SHOW_WATER ->
                        diary.open(
                            Panel.Number,
                            Entry(Kind.Water, diary.date, amount = diary.profile.quickGlass()),
                        )
                    SHOW_PROTEIN -> diary.open(Panel.Details)
                    else -> diary.open(Panel.Add)
                }
            }
            OPEN_CAMERA, OPEN_BARCODE, OPEN_DICTATION, OPEN_MANUAL,
            OPEN_MEALS, OPEN_TIMER, OPEN_WEIGHT, OPEN_TODAY -> {
                // Only a widget's private alias may invoke the camera or dictation.
                if (i.component?.className != WIDGET_ENTRY || diary.route?.panel == Panel.Onboarding) return
                diary.refresh()
                diary.select(0)
                diary.date = diary.today
                when (i.action) {
                    OPEN_CAMERA -> diary.open(Panel.MealScan, diary.newMeal())
                    OPEN_BARCODE -> diary.open(Panel.Barcode, diary.newMeal())
                    OPEN_DICTATION -> {
                        diary.open(Panel.Scan, diary.newMeal())
                        diary.mealVoiceGroup = null
                        launchCapture = i.action
                    }
                    OPEN_MEALS -> diary.open(Panel.Food, text = "quick")
                    OPEN_MANUAL -> diary.open(Panel.EditMeal, diary.newMeal(), "simple")
                    OPEN_TIMER -> diary.open(Panel.Fasting)
                    OPEN_WEIGHT -> diary.open(Panel.Number, Entry(Kind.Weight, diary.today))
                }
            }
            VIEW_PROGRESS -> diary.select(1)
            SHOW_VOICE -> {
                diary.select(2)
                diary.open(Panel.Conversation)
            }
            OPEN_FAST -> {
                diary.select(0)
                if (diary.fast != null) diary.open(Panel.Fasting)
            }
            "app.nouri.TRAIN" -> diary.select(4)
            "app.nouri.FILES" -> {
                diary.select(3)
                diary.open(Panel.Data)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }
}

val tabNames: List<String>
    @Composable
    get() =
        listOf(
                R.string.n_home,
                R.string.n_progress,
                R.string.n_coach,
                R.string.n_settings,
                R.string.n_workouts,
            )
            .map { copyText(it) }

@Composable
fun copyText(@androidx.annotation.StringRes res: Int) = androidx.compose.ui.res.stringResource(res)

internal val dockIcons = listOf(R.drawable.today_house, R.drawable.today_chart_column,
    R.drawable.today_message_circle_more, R.drawable.today_settings, R.drawable.today_dumbbell)

@Composable
internal fun NouriApp() {
    val book = journal
    val keys = book.profile.tabs
    BackHandler(book.tab != 0 && book.route == null) { book.select(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30000)
            book.refresh()
        }
    }
    LaunchedEffect(book.notice) {
        val notice = book.notice ?: return@LaunchedEffect
        if (notice.undo == null || notice.waterDay != null || notice.scanDay != null) {
            delay(if (notice.scanDay != null) 8500L else if (notice.waterDay == null) 5200L else 6500L)
            if (book.notice === notice) book.notice = null
        }
    }
    val route = book.route
    val fullScreen = route != null && when (route.panel) {
        Panel.Onboarding, Panel.Barcode, Panel.MealScan, Panel.Personalize, Panel.Food, Panel.Assistant, Panel.Collage, Panel.Stickers, Panel.Water -> true
        Panel.Share -> route.text != "text"
        Panel.Details -> foodMetrics.any { it.name == route.text }
        Panel.EditMeal -> route.text == "simple" || route.text != "form" && route.entry?.let { row ->
            row.kind == Kind.Meal && (row.photo.isNotBlank() || row.parts.isNotEmpty()) &&
                book.entries.any { it.id == row.id && it.kind == Kind.Meal }
        } == true
        else -> false
    }
    val background = if (book.tab == 2) {
        val hue = swatches[book.profile.accent]
        listOf(coachMix(base, hue, if (dark) .077f else .11f),
            coachMix(base, hue, if (dark) .027f else .04f), base, base)
    } else if (book.tab in 0..1 || route?.panel == Panel.Personalize) {
        val tint = swatches[book.profile.accent]
        listOf(lerp(base, tint, .125f), lerp(base, tint, .035f), base, base, base)
    } else listOf(base, base)
    val safeArea = if (fullScreen) WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
        else WindowInsets.safeDrawing
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(background)).windowInsetsPadding(safeArea).imePadding(),
        contentAlignment = Alignment.TopCenter) {
        if (fullScreen) {
            Box(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                key(route) {
                    when {
                        route.panel == Panel.Water -> WaterTracker()
                        route.panel == Panel.Barcode -> PackScanner(requireNotNull(route.entry))
                        route.panel == Panel.MealScan -> book.scanner?.let { MealScanner(it) }
                        route.panel == Panel.Assistant -> CoachAccess()
                        route.panel == Panel.Collage -> CollageEditor(route.entry)
                        route.panel == Panel.Stickers -> StickerEditor(route.entry)
                        route.panel == Panel.Share -> StoryEditor(route)
                        route.panel == Panel.Personalize -> Personalize()
                        route.panel == Panel.Onboarding -> Onboarding()
                        route.panel == Panel.EditMeal && route.text == "simple" -> MealEditor(requireNotNull(route.entry))
                        route.panel == Panel.Food && route.text in listOf("quick", "repeat") -> QuickFood(route.text == "repeat")
                        else -> DiaryScreen(route)
                    }
                }
            }
        } else Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (book.tab) {
                    0 -> Home()
                    1 -> Progress()
                    2 -> Coach()
                    3 -> Settings()
                    else -> Workouts()
                }
            }
            val inlineUndo = book.showWaterNotice && (book.tab == 0 || book.tab == 2 &&
                book.dayRows.any { it.id == book.activeCoachReply && it.label == CoachTopic.Water.question && it.source != "model" })
            if ((route == null && !inlineUndo && !(book.tab == 0 && book.notice?.scanDay == book.date && book.busy.isBlank())) || (route?.panel == Panel.Conversation && book.notice != null)) NoticePill()
            Dock(keys)
        }
    }
    if (book.route != null && !fullScreen && route?.panel != Panel.Conversation) Sheet()
}

@Composable
fun NoticePill(modifier: Modifier = Modifier) {
    val b = journal
    val status = b.busy
    val notice = b.notice
    if (status.isBlank() && notice == null) return
    Row(modifier.fillMaxWidth().background(tile).padding(start = 18.dp, end = 6.dp)
        .heightIn(min = 48.dp).semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically) {
        Txt(status.ifBlank { notice?.text.orEmpty() }, 15, ink, semi, Modifier.weight(1f))
        if (status.isBlank()) {
            if (notice?.undo != null) Link("Undo") {
                b.notice = null
                notice.undo.invoke()
            }
            IconButton({ b.notice = null }) { Icon(Icons.Rounded.Close, "Dismiss", tint = muted) }
        }
    }
}

@Composable
private fun Dock(order: List<Int>) {
    val b = journal
    val inactive = if (dark) Color(0xFFC5C4D2) else ink
    val names = tabNames
    val scale = LocalDensity.current.fontScale
    val compact = stackedDashboard || windowDp.width < 340.dp || names.any { it.length > 10 }
    val short = windowDp.height < 795.dp
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = if (short) 4.dp else 7.dp)
            .clip(RoundedCornerShape(28.dp)).background(tile).padding(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        order.forEach { i ->
            val chosen = b.tab == i
            val tone = if (chosen) accent else inactive
            val title = names[i]
            Column(
                Modifier.weight(if (compact && chosen) 2.15f else 1f)
                    .testTag("tab$i").clip(CircleShape)
                    .background(if (chosen) accent.copy(alpha=if(dark) .13f else .09f) else Color.Transparent)
                    .semantics { selected = chosen; role = Role.Tab }
                    .clickable {
                        if (chosen && i == 0) b.date = b.today
                        b.select(i)
                    }.heightIn(min = if (short) 50.dp else 56.dp).padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(painterResource(dockIcons[i]), if (compact && !chosen) title else null,
                    Modifier.size(22.dp), tint = tone)
                if (!compact || chosen) {
                    Spacer(Modifier.height(2.dp))
                    Txt(title, if (scale > 1.15f && !compact) 10 else 12, tone, if (chosen) semi else androidx.compose.ui.text.font.FontWeight.Medium,
                        center = true, fit = true)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Sheet() {
    val book = journal
    val route = book.route ?: return
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { book.done() },
        sheetState = state,
        containerColor = tile,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = null,
        scrimColor = Color.Black.copy(alpha = .57f),
    ) {
        Box(Modifier.fillMaxWidth().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 620.dp).fillMaxWidth()) {
                Box(
                    Modifier.padding(top = 10.dp)
                        .align(Alignment.CenterHorizontally)
                        .width(40.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(muted.copy(alpha = .55f))
                )
                key(route) {
                    Column(
                        Modifier.fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 19.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val row = route.entry
                        when (route.panel) {
                            Panel.Add -> AddMenu()
                            Panel.Ingredients -> IngredientReport()
                            Panel.ProductFields -> ProductPreferences()
                            Panel.Storage -> PhotoStorage()
                            Panel.Patterns -> Patterns()
                            Panel.Breaks -> FlexOptions()
                            Panel.DayCard -> DayCard()
                            Panel.Month -> MonthSheet()
                            Panel.Combine -> CombineMeals()
                            Panel.HealthReview -> HealthReview()
                            Panel.Export -> ExportRange()
                            Panel.Links -> SharedFood()
                            Panel.Recipe -> Recipe(row)
                            Panel.ProfileGuide -> ProfileGuide()
                            Panel.Review -> WeeklyReview()
                            Panel.Layout -> LayoutSettings()
                            Panel.Plan -> PlanEditor(row)
                            Panel.Outdoor -> ActivityTimer()
                            Panel.Split -> SplitBuilder()
                            Panel.Food -> Pantry()
                            Panel.EditMeal -> MealEditor(row ?: book.newMeal())
                            Panel.Number -> MetricEditor(requireNotNull(row))
                            Panel.Details -> NutritionDetails()
                            Panel.Photos -> Photos()
                            Panel.Fasting -> FastPanel(row)
                            Panel.Confirm -> {
                                SheetTop("Remove entry?")
                                Txt(row?.label.orEmpty(), 17)
                                Hint("This removes this entry from your diary.")
                                Action("Remove", Icons.Rounded.Delete, Modifier.fillMaxWidth()) {
                                    row?.let(book::delete)
                                }
                                Action(
                                    "Cancel",
                                    modifier = Modifier.fillMaxWidth(),
                                    primary = false,
                                ) {
                                    book.done()
                                }
                            }
                            Panel.Library,
                            Panel.Movement,
                            Panel.Workout,
                            Panel.Routines,
                            Panel.SetList -> WorkoutPanel(route)
                            Panel.History -> History(route.text)
                            Panel.Scan -> ScanMeal(route)
                            Panel.Share -> ShareMeal(route)
                            else -> Options(route)
                        }
                        Spacer(Modifier.height(14.dp))
                    }
                }
            }
            if (book.notice?.undo == null || book.busy.isNotBlank()) NoticePill(Modifier.padding(top = 8.dp))
        }
    }
}

@Composable
fun SheetTop(title: String) {
    val b = journal
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Txt(title, 24, ink, bold, Modifier.weight(1f))
        Orb(Icons.Rounded.Close, "Close", 38, tint = muted) { b.done() }
    }
}
