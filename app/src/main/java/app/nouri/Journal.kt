package app.nouri

import androidx.core.content.edit

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.*

enum class Panel {
    Ingredients,
    ProductFields,
    Storage,
    Patterns,
    Breaks,
    DayCard,
    Water,
    Add,
    Food,
    EditMeal,
    Details,
    Number,
    Fasting,
    Confirm,
    Goals,
    Preferences,
    History,
    Photos,
    Library,
    Movement,
    SetList,
    Workout,
    Routines,
    Data,
    Assistant,
    Themes,
    Health,
    Privacy,
    Alerts,
    Widgets,
    Updates,
    Tabs,
    Restore,
    Share,
    Collage,
    Stickers,
    Scan,
    MealScan,
    Barcode,
    Month,
    Combine,
    HealthReview,
    Layout,
    ProfileGuide,
    Review,
    Recipe,
    Links,
    Export,
    Plan,
    Conversation,
    Outdoor,
    Split,
    Personalize,
    Onboarding,
}

data class Route(val panel: Panel, val entry: Entry? = null, val text: String = "")

class Notice(
    val text: String,
    val undo: (() -> Unit)? = null,
    val waterDay: LocalDate? = null,
    val drinkId: String? = null,
    val mealGroup: String? = null,
    val scanDay: LocalDate? = null,
)

val LocalJournal = staticCompositionLocalOf<Journal> { error("No open diary") }
val journal: Journal
    @Composable get() = LocalJournal.current

class Journal(app: Application) : AndroidViewModel(app) {
    val archive = Archive(app)
    internal val scanCache = ScanCache(app.cacheDir)
    private var cacheWrite: Job? = null
    internal fun updateScanCache(change: ScanCache.() -> Unit) {
        val previous = cacheWrite
        cacheWrite = viewModelScope.launch {
            previous?.join()
            withContext(Dispatchers.IO) {
                try { scanCache.change() } catch (_: Exception) {
                    // Low storage must not prevent a user from logging a meal.
                }
            }
        }
    }
    internal suspend fun awaitScanCache() { cacheWrite?.join() }
    val drafts = MealDrafts(app)
    var profile by mutableStateOf(Profile())
        private set

    var entries by mutableStateOf(emptyList<Entry>())
        private set

    init {
        val snapshot = archive.read()
        profile = snapshot.profile
        entries = snapshot.entries
        // Cleanup only once per launch, after any undo opportunity has expired.
        val candidates = archive.images.listFiles().orEmpty()
        drafts.items
            .filter { draft ->
                snapshot.entries.any { it.id == draft.source.id && it.kind != Kind.Photo }
            }
            .forEach { drafts.remove(it.source.id) }
        val referenced =
            snapshot.entries.map { it.photo }.toSet() + drafts.items.map { it.source.photo }
        viewModelScope.launch(Dispatchers.IO) {
            candidates
                .filter { it.name !in referenced && it.extension == "jpg" }
                .forEach { it.delete() }
        }
    }

    var tab by mutableIntStateOf(0)
    var date by mutableStateOf(LocalDate.now())
    var today by mutableStateOf(LocalDate.now())
    var route by mutableStateOf<Route?>(
        if (entries.isEmpty() && !archive.hasProfile && drafts.items.isEmpty())
            Route(Panel.Onboarding, text = "welcome") else null
    )
    internal var scanner: MealScanDraft? = null
    var notice by mutableStateOf<Notice?>(null)
    var busy by mutableStateOf("")
    var mealVoiceGroup: String? = null
    // A session is never serialized into Profile, chat history, saved state or a diary export.
    internal var connections by mutableStateOf(Connections())
        private set
    internal val connection get() = connections[ModelUse.Coach]
    internal val scanConnection get() = connections[ModelUse.Scan]
    internal var modelTransport: ModelTransport = HttpsModelTransport
    private val vault = ConnectionVault(app)
    private var remembered by mutableStateOf(Connections())
    internal val savedConnection get() = remembered.sessions.isNotEmpty()
    internal fun isSaved(provider: Provider) = provider in remembered.sessions
    internal var vaultLocked by mutableStateOf(false)
        private set
    internal var connectionBusy by mutableStateOf(true)
        private set
    internal var connectionProblem by mutableStateOf("")
        private set

    init {
        viewModelScope.launch {
            try {
                remembered = withContext(Dispatchers.IO) { vault.load() } ?: Connections()
                connections = remembered
                if (savedConnection && route?.panel == Panel.Onboarding && route?.text == "welcome") route = null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Never use endpoint or model metadata from a profile to rebuild a failed record.
                vaultLocked = true
                connectionProblem = "Couldn’t unlock saved keys. Restart Nouri to retry or reset saved keys."
                message("AI connections are offline. Check Coach access.")
            } finally {
                connectionBusy = false
            }
        }
    }

    // Session-only overrides expire on restart. An unrelated edit must never make one persistent.
    internal fun setProvider(value: ModelSession, keep: Boolean, forCoach: Boolean, forScan: Boolean, done: () -> Unit = {}) {
        val active = connections.with(value, forCoach, forScan)
        val saved = if (keep) remembered.with(value, forCoach, forScan) else remembered.without(value.provider)
        updateConnections(active, saved, done)
    }

    internal fun useProvider(use: ModelUse, provider: Provider?, done: () -> Unit = {}) {
        val saved = if (provider == null || isSaved(provider)) remembered.assign(use, provider) else remembered
        updateConnections(connections.assign(use, provider), saved, done)
    }

    internal fun forgetProvider(provider: Provider, done: () -> Unit = {}) {
        updateConnections(connections.without(provider), remembered.without(provider), done)
    }

    internal fun resetLockedVault() {
        if (vaultLocked) updateConnections(Connections(), Connections(), {}, reset = true)
    }

    private fun updateConnections(active: Connections, saved: Connections, done: () -> Unit, reset: Boolean = false) {
        if (connectionBusy || (vaultLocked && !reset)) return
        val currentRoute = route
        fun applyChange() {
            if (active[ModelUse.Scan] !== scanConnection && autoGemini) allowAutomaticGemini(false)
            connections = active
            remembered = saved
            vaultLocked = false
            connectionProblem = ""
            val hint = connection?.takeUnless { isSaved(it.provider) }
            val profileWithHint = profile.copy(endpoint = hint?.endpoint.orEmpty(), model = hint?.model.orEmpty())
            if (profileWithHint != profile) configure(profileWithHint)
            if (route === currentRoute) done()
        }
        if (saved == remembered && !reset) {
            applyChange()
            return
        }
        connectionBusy = true
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (saved.sessions.isEmpty()) vault.forget() else vault.save(saved)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                connectionProblem = "Couldn’t update saved keys securely. Please try again."
                if (route == null) message(connectionProblem)
                return@launch
            } finally {
                connectionBusy = false
            }
            applyChange()
        }
    }
    var restore: Snapshot? = null
    private val deviceSettings =
        getApplication<Application>()
            .getSharedPreferences("tracking.device", android.content.Context.MODE_PRIVATE)
    // An opt-in belongs to this installation and saved scan provider, never to a diary backup.
    private var autoGemini by mutableStateOf(deviceSettings.getBoolean("scan.geminiIfUnsure", false))
    internal val geminiScanner: ModelSession?
        get() = scanConnection?.takeIf {
            it.provider == Provider.Gemini && it.supportsScans && it === remembered[ModelUse.Scan]
        }
    internal val automaticScanner: ModelSession?
        get() = if (autoGemini && !connectionBusy) geminiScanner else null

    internal fun allowAutomaticGemini(enabled: Boolean) {
        if (enabled && (connectionBusy || geminiScanner == null)) return
        autoGemini = enabled
        deviceSettings.edit { putBoolean("scan.geminiIfUnsure", enabled) }
    }

    var automaticSteps by mutableStateOf(deviceSettings.getBoolean("steps", false))
        private set

    private var refreshing = false

    fun followSteps(enabled: Boolean) {
        automaticSteps = enabled
        deviceSettings.edit { putBoolean("steps", enabled) }
        if (enabled) refreshSteps()
    }

    fun refreshSteps() {
        if (!automaticSteps || refreshing) return
        val target = today
        refreshing = true
        viewModelScope.launch {
            try {
                val client =
                    androidx.health.connect.client.HealthConnectClient.getOrCreate(
                        getApplication<Application>()
                    )
                if (
                    permissionFor(Kind.Steps) !in
                        client.permissionController.getGrantedPermissions()
                ) {
                    followSteps(false)
                    message("Step refresh paused. Reconnect Health Connect in Settings.")
                } else {
                    val data = healthDay(client, Kind.Steps, target)
                    if (
                        automaticSteps &&
                            data.isNotEmpty() &&
                            data.first().amount !=
                                entries.firstOrNull { it.id == data.first().id }?.amount
                    )
                        commit(data)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message("Couldn’t refresh steps.")
            } finally {
                refreshing = false
            }
        }
    }

    var healthBatch by mutableStateOf(emptyList<Entry>())
    var sharedMeals by mutableStateOf(emptyList<Entry>())
    var restUntil by mutableLongStateOf(0L)
    var coachInput by mutableStateOf("")
    // A live answer may track diary updates. History keeps the original text on each saved turn.
    internal var activeCoachReply by mutableStateOf<String?>(null)

    internal fun saveCoachReply(turn: Entry) {
        commit(listOf(turn))
        activeCoachReply = turn.id
    }

    var pendingReply by mutableStateOf<Entry?>(null)
    val streak by derivedStateOf { entries.runDays(today, profile.flexDays) }
    internal var showRemainingMacros by mutableStateOf(false)
    internal val canCompareMacros: Boolean
        get() = date !in profile.flexDays && profile.tiles.any { profile.goal(it) > 0 }

    val dayRows by derivedStateOf { entries.filter { it.day == date } }
    val active
        get() = entries.firstOrNull { it.kind == Kind.Training }

    val fast
        get() = entries.firstOrNull { it.kind == Kind.Fast && it.amount == 0.0 }

    fun open(panel: Panel, row: Entry? = null, text: String = "") {
        scanner?.cancel()
        scanner = if (panel == Panel.MealScan) MealScanDraft(this, row ?: newMeal()) else null
        route = Route(panel, if (panel == Panel.EditMeal && row == null) newMeal() else row, text)
    }

    fun done() {
        scanner?.cancel()
        scanner = null
        route = null
    }

    fun select(target: Int) {
        done()
        tab = target
    }

    fun message(text: String, undo: (() -> Unit)? = null) {
        notice = Notice(text, undo)
    }

    fun navigate(n: Long) {
        date = date.plusDays(n).coerceAtMost(today)
    }

    private var widgetRevision = waterRevision

    fun refresh() {
        if (widgetRevision != waterRevision) {
            entries = archive.read().entries
            widgetRevision = waterRevision
        }
        val now = LocalDate.now()
        if (now != today) refreshWidget(getApplication())
        if (date == today) date = now
        today = now
    }

    fun configure(value: Profile) {
        profile = value
        archive.write(profile = value)
        refreshWidget(getApplication())
    }

    // Store both parts together. A canceled setup never changes the diary.
    internal fun applyPlan(value: Profile, startingKg: Double?) {
        val latest = entries.firstOrNull { it.kind == Kind.Weight }
        val rows = if (startingKg != null && startingKg != latest?.amount)
            listOf(Entry(Kind.Weight, today, amount = startingKg)) else emptyList()
        archive.write(change = rows, profile = value)
        profile = value
        if (rows.isNotEmpty()) entries = (rows + entries).sortedWith(diaryOrder)
        refreshWidget(getApplication())
        done()
        message("Your plan is ready")
    }

    fun commit(rows: List<Entry>, remove: List<Entry> = emptyList()) {
        // One edit backs each Undo. A subsequent user write supersedes that snapshot.
        if (notice?.undo != null && (rows + remove).any { it.kind != Kind.Steps || !automaticSteps })
            notice = null
        val ids = (rows + remove).map { it.id }.toHashSet()
        archive.write(rows, remove.map { it.id })
        entries = (rows + entries.filter { it.id !in ids }).sortedWith(diaryOrder)
        (rows + remove).forEach { drafts.remove(it.id) }
        if ((rows + remove).any { it.kind == Kind.Fast }) updateFastAlarm(getApplication(), fast)
        if ((rows + remove).any { it.kind in listOf(Kind.Meal, Kind.Water, Kind.Photo, Kind.Workout, Kind.Weight, Kind.Fast) })
            refreshWidget(getApplication())
    }

    // The tracker stays open across edits. Commit through the same diary and widget path as other entries.
    fun changeWater(ml: Double, existing: Entry? = null) {
        if (existing != null && (existing.kind != Kind.Water || existing.day != date || existing !in entries)) return
        if (!ml.isFinite() || ml < 0 || (ml == 0.0 && existing == null)) return
        val previous = listOfNotNull(existing)
        val updated = if (ml == 0.0) emptyList()
            else listOf((existing ?: Entry(Kind.Water, date)).copy(amount = ml))
        commit(updated, previous)
        val text = when {
            updated.isEmpty() -> "Drink removed"
            existing != null -> "Drink updated"
            else -> "${profile.waterServing(ml)} added"
        }
        notice = Notice(text, { commit(previous, updated) }, date, if (existing == null) updated.single().id else null)
    }

    fun save(row: Entry, text: String = "Saved") {
        val previous = entries.find { it.id == row.id }
        commit(listOf(row))
        done()
        message(text) { commit(listOfNotNull(previous), listOf(row)) }
    }

    fun delete(row: Entry) {
        commit(emptyList(), listOf(row))
        done()
        message("Removed") { commit(listOf(row)) }
    }

    fun repeat(rows: List<Entry>) {
        val items = rows.map { it.fresh(date, Kind.Meal) }
        commit(items)
        done()
        message(if (items.size == 1) "Meal added" else "Meals added") { commit(emptyList(), items) }
    }

    fun favorite(row: Entry) {
        val old =
            entries.firstOrNull { it.kind == Kind.Favorite && it.label.equals(row.label, true) }
        if (old != null) {
            commit(emptyList(), listOf(old))
            message("Removed from favorites") { commit(listOf(old)) }
        } else {
            val copy = row.fresh(date, Kind.Favorite)
            commit(listOf(copy))
            message("Added to favorites") { commit(emptyList(), listOf(copy)) }
        }
    }

    fun newMeal() =
        Entry(
            Kind.Meal,
            date,
            label = "",
            group = mealPeriod(LocalTime.now().hour),
        )

    fun edit(row: Entry) {
        when (row.kind) {
            Kind.Meal,
            Kind.Photo,
            Kind.Favorite -> open(Panel.EditMeal, row)
            Kind.Workout -> open(if (row.lifts.isEmpty()) Panel.Workout else Panel.SetList, row)
            Kind.Routine,
            Kind.Training -> open(Panel.SetList, row)
            Kind.Fast -> open(Panel.Fasting, row)
            else -> open(Panel.Number, row)
        }
    }

    fun task(label: String, work: suspend () -> Unit) {
        if (busy.isNotBlank()) return
        busy = label
        viewModelScope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message(
                    (e as? UserIssue)?.message
                        ?: "Couldn’t complete that. Check the file or connection."
                )
            } finally {
                busy = ""
            }
        }
    }

    fun export(uri: Uri, csv: Boolean) {
        val data = Snapshot(profile, entries)
        task("Saving diary") {
            withContext(Dispatchers.IO) {
                if (csv) archive.csv(uri, data.entries) else archive.backup(uri, data)
            }
            done()
            message("Diary saved")
        }
    }

    fun readBackup(uri: Uri) {
        task("Reading backup") {
            restore = withContext(Dispatchers.IO) { readImport(getApplication(), uri) }
            open(Panel.Restore)
        }
    }

    fun previewMeal(text: String) {
        runCatching { readLink(text, date) }
            .onSuccess {
                sharedMeals = it
                open(Panel.Links)
            }
            .onFailure { message("Couldn’t read this meal link. Check that it’s complete.") }
    }

    fun merge() {
        val data = restore ?: return
        val existing = entries.map { it.id }.toSet()
        val add =
            data.entries.filter {
                it.id !in existing &&
                    it.kind != Kind.Training &&
                    !(it.kind == Kind.Fast && it.amount == 0.0 && fast != null)
            }
        commit(add)
        if (data.source == "Nouri ZIP")
            configure(
                data.profile.copy(
                    endpoint = profile.endpoint,
                    model = profile.model,
                    reminder = profile.reminder,
                    alerts = profile.alerts,
                    alertDays = profile.alertDays,
                    reminderTypes = profile.reminderTypes,
                    quietStart = profile.quietStart,
                    quietEnd = profile.quietEnd,
                )
            )
        restore = null
        done()
        message("Imported ${add.size} records")
    }

    fun image(row: Entry) = File(archive.images, row.photo)
}

class UserIssue(reason: String) : Exception(reason)
