package app.nouri

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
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
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.*

internal val thisRelease = ReleaseInfo(BuildConfig.VERSION_NAME, listOf(
    "Point at a barcode to see the product and choose your portion.",
    "Gentle reminders that know when you’ve already checked in.",
    "Nine themed widgets. Scan a meal right from Daily Balance."
))
internal val sampleRelease = ReleaseInfo("0.23.0", listOf(
    "See seven days of progress at a glance.",
    "Snooze a check-in when you need a little more time.",
    "Log a glass of water from your home screen."
))
private enum class Mode { Installed, Available, Preview }

internal fun needsWelcome(ctx: Context): Boolean {
    val prefs = ctx.releasePrefs()
    if (prefs.getInt("seen", -1) >= BuildConfig.VERSION_CODE) return false
    val pkg = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
    if (pkg.firstInstallTime != pkg.lastUpdateTime) return true
    prefs.edit { putInt("seen", BuildConfig.VERSION_CODE) }
    return false
}

@Composable
internal fun ReleaseHost(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    if (ctx.packageName != "app.nouri.journal.preview") {
        content()
        return
    }
    val b = journal
    val prefs = remember { ctx.releasePrefs() }
    var welcome by remember { mutableStateOf(needsWelcome(ctx)) }
    var newer by remember { mutableStateOf<ReleaseInfo?>(null) }
    var resumed by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    LaunchedEffect(resumed) {
        if (!resumed) return@LaunchedEffect
        // WorkManager setup and release I/O must not compete with first layout.
        newer = try {
            withContext(Dispatchers.IO) { scheduleReleases(ctx.applicationContext) }
            checkRelease(ctx.applicationContext)
        }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { prefs.cachedRelease() }
    }
    val available = b.route == null && b.tab == 0 && b.busy.isBlank() && b.notice == null
    if (welcome && available) {
        // After an upgrade, render one window. Composing the diary and a second
        // dialog window together stalled the first frames of the entrance.
        ReleaseDialog(thisRelease, Mode.Installed, launch = true) {
            prefs.edit { putInt("seen", BuildConfig.VERSION_CODE) }
            welcome = false
        }
        return
    }
    content()
    if (resumed && available) newer?.let { info ->
        if (prefs.getBoolean("auto", true) && prefs.cachedRelease() == info)
            ReleaseDialog(info, Mode.Available) {
                ctx.deferRelease(info)
                newer = null
            }
    }
}

@Composable
internal fun UpdateSettings(action: String) {
    val b = journal
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val manager = ctx.getSystemService(NotificationManager::class.java)
    val prefs = remember { ctx.releasePrefs() }
    var automatic by remember { mutableStateOf(prefs.getBoolean("auto", true)) }
    var alerts by remember { mutableStateOf(prefs.getBoolean("alerts", false)) }
    var result by remember { mutableStateOf(prefs.cachedRelease(includeDeferred = true)) }
    var mode by remember { mutableStateOf(when (action) {
        SHOW_SAMPLE -> Mode.Preview
        SHOW_UPDATE -> if (result != null) Mode.Available else null
        else -> null
    }) }
    var checking by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var preview by rememberSaveable { mutableStateOf(false) }
    fun permissionResult(allowed: Boolean) {
        if (!allowed || !manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(RELEASE_CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) {
            status = "Allow app update notifications in Android settings to see alerts."
            return
        }
        if (preview) {
            status = if (notifyRelease(ctx, sampleRelease, sample = true))
                "Preview sent. Tap it in your notification shade." else "Notifications are off."
        } else {
            alerts = true
            prefs.edit { putBoolean("alerts", true) }
            status = "You’ll get one notification for each new version."
        }
    }
    val grant = rememberLauncherForActivityResult(RequestPermission()) { permissionResult(it) }
    fun ask(demo: Boolean) {
        preview = demo
        if (Build.VERSION.SDK_INT >= 33) grant.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        else permissionResult(true)
    }
    SheetTop("App updates")
    Cell(Icons.Rounded.AutoAwesome, "Nouri ${BuildConfig.VERSION_NAME}", "What’s new in this version", planBlue) {
        mode = Mode.Installed
    }
    Action(if (checking) "Checking…" else "Check for updates", Icons.Rounded.Refresh,
        Modifier.fillMaxWidth(), enabled = !checking) {
        checking = true
        status = ""
        scope.launch {
            try {
                result = checkRelease(ctx.applicationContext, manual = true)
                if (result == null) status = "You’re up to date."
                else mode = Mode.Available
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = "Couldn’t reach GitHub. Please try again later." }
            finally { checking = false }
        }
    }
    if (status.isNotEmpty()) Txt(status, 14, planBlue)
    result?.let { release ->
        Cell(Icons.Rounded.SystemUpdate, "Nouri ${release.version} is available", "Review update") {
            mode = Mode.Available
        }
    }
    SwitchLine("Automatic checks", automatic) {
        automatic = it
        prefs.edit { putBoolean("auto", it) }
        scheduleReleases(ctx)
        if (it) scope.launch {
            try { result = checkRelease(ctx.applicationContext) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = "Nouri will try again when you’re online." }
        }
    }
    Hint("Checks GitHub about once a day when online. Your diary stays on this device.")
    if (automatic) SwitchLine("Update notifications", alerts) {
        if (it) ask(false) else {
            alerts = false
            prefs.edit { putBoolean("alerts", false) }
            manager.cancel(RELEASE_ID)
            status = ""
        }
    }
    HorizontalDivider(color = ink.copy(.1f))
    Heading("Try it out")
    Hint("See a sample release without downloading an APK or changing your update preferences.")
    Action("Preview update", Icons.Rounded.Visibility, Modifier.fillMaxWidth(), false) { mode = Mode.Preview }
    Link("Send test notification", planBlue) { ask(true) }
    mode?.let { current ->
        val release = when (current) {
            Mode.Preview -> sampleRelease
            Mode.Installed -> thisRelease
            Mode.Available -> result ?: return@let
        }
        ReleaseDialog(release, current) {
            if (current == Mode.Available) ctx.deferRelease(release)
            mode = null
        }
    }
}

@Composable
private fun ReleaseDialog(info: ReleaseInfo, mode: Mode, launch: Boolean = false, close: () -> Unit) {
    val ctx = LocalContext.current
    val b = journal
    val installed = mode == Mode.Installed
    val preview = mode == Mode.Preview
    val reduced = b.profile.reducedMotion
    val appear = remember(reduced) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(appear) {
        if (reduced) return@LaunchedEffect
        if (launch) withFrameNanos { } // Start motion after first layout and window insets.
        appear.animateTo(1f, tween(730, easing = LinearOutSlowInEasing))
    }
    val card: @Composable () -> Unit = {
        val bg = planBase
        Column(Modifier.padding(20.dp).widthIn(max = 418.dp).fillMaxWidth().graphicsLayer {
            alpha = (appear.value * 3).coerceAtMost(1f)
            translationY = 42.dp.toPx() * (1 - appear.value)
            scaleX = .95f + .05f * appear.value
            scaleY = scaleX
        }.clip(RoundedCornerShape(34.dp)).background(bg).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(148.dp).clipToBounds()) {
                Image(painterResource(if (dark) R.drawable.plan_night else R.drawable.plan_day),
                    null, Modifier.fillMaxSize().graphicsLayer {
                        scaleX = 1f + .19f * (1f - appear.value)
                        scaleY = scaleX
                    }, contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to Color.Transparent, .54f to bg.copy(.03f), 1f to bg)))
                Row(Modifier.padding(20.dp).clip(CircleShape).background(bg.copy(.91f))
                    .padding(horizontal = 13.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.nouri_silhouette), null, Modifier.size(17.dp), tint = planBlue)
                    Txt("Nouri  ${info.version}" + if (preview) "   ·   Preview" else "", 13, ink, semi,
                        Modifier.padding(start = 6.dp))
                }
            }
            Column(Modifier.padding(start = 23.dp, end = 23.dp, bottom = 18.dp)) {
                Text(if (installed) "What’s new" else "An update awaits", fontSize = 38.sp,
                    lineHeight = 41.sp, fontFamily = FontFamily(Font(R.font.newsreader_italic)),
                    letterSpacing = (-1).sp, color = ink)
                info.notes.forEachIndexed { i, note ->
                    Row(Modifier.padding(top = 15.dp).graphicsLayer {
                        val t = (appear.value * 2.2f - i * .35f).coerceIn(0f, 1f)
                        alpha = t
                        translationY = 12.dp.toPx() * (1f - t)
                    }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.CheckCircle, null, Modifier.size(20.dp), tint = planBlue)
                        Txt(note, 15, ink)
                    }
                }
                Spacer(Modifier.height(22.dp))
                if (!installed) {
                    Txt(if (preview) "Sample only. No APK will download."
                        else "Opens GitHub in your browser. You choose whether to install.", 13, muted)
                    Spacer(Modifier.height(14.dp))
                }
                PlanButton(if (installed) "Got it" else "Update now", true) {
                    when (mode) {
                        Mode.Preview -> { close(); b.message("Preview complete. Nothing was downloaded.") }
                        Mode.Installed -> close()
                        Mode.Available -> {
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, info.url.toUri())) }
                                .onSuccess { close() }
                                .onFailure { b.message("No browser is available.") }
                        }
                    }
                }
                if (!installed) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Link("Remind me later", planBlue, close)
                }
            }
        }
    }
    if (launch) {
        BackHandler(onBack = close)
        val colors = if (dark) listOf(Color(0xFF143450), Color(0xFF08111F), Color(0xFF050913))
            else listOf(Color(0xFFC6E3F9), Color(0xFFDFEDF7), Color(0xFFB6CDE3))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(colors))
            .windowInsetsPadding(WindowInsets.safeDrawing), contentAlignment = Alignment.Center) {
            card()
        }
    } else Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        card()
    }
}
