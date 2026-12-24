package app.nouri
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.MenuBook

import androidx.core.net.toUri

import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.selection.toggleable
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.net.URI

@Composable
internal fun ProviderMark(provider: Provider?, size: Int) {
    val mod = Modifier.size(size.dp)
    when (provider) {
        null -> Icon(Icons.Outlined.Smartphone, null, mod, tint = readable(mint))
        Provider.Custom -> Icon(Icons.Rounded.Link, null, mod, tint = accent)
        Provider.Gemini -> Image(painterResource(R.drawable.n_gemini), null, mod)
        else -> Icon(painterResource(requireNotNull(provider.mark)), null, mod, tint = ink)
    }
}

@Composable
internal fun CoachButton(label: String, tag: String, enabled: Boolean = true, arrow: Boolean = false, click: () -> Unit) {
    val colors = if (journal.profile.accent == 19) listOf(Color(0xFF9261FC), Color(0xFFD2AAFF))
        else listOf(swatches[journal.profile.accent], lerp(swatches[journal.profile.accent], Color.White, .32f))
    Row(Modifier.fillMaxWidth().testTag(tag).clip(RoundedCornerShape(27.dp))
        .background(Brush.horizontalGradient(colors.map { it.copy(alpha = if (enabled) 1f else .48f) }))
        .clickable(enabled = enabled, role = Role.Button, onClick = click)
        .heightIn(min = 56.dp).padding(vertical = 12.dp, horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Txt(label, 18, Color(0xFF0E0615), bold, Modifier.weight(1f, false), center = true)
        if (arrow) Icon(Icons.Rounded.ArrowUpward, null, Modifier.padding(start = 8.dp), tint = Color.Black)
    }
}

@Composable
internal fun CoachAccess(scan: MealScanDraft? = null) {
    val b = journal
    var selected by remember { mutableStateOf<Provider?>(null) }
    var help by remember { mutableStateOf(false) }
    var requested by remember { mutableStateOf<ModelUse?>(if (scan == null) null else ModelUse.Scan) }
    var forget by remember { mutableStateOf(false) }
    fun leave() { if (scan != null) scan.stop() else b.done() }
    fun back() { if (selected == null) leave() else selected = null }
    if (forget) ForgetConnectionDialog(selected, { forget = false }) {
        forget = false
        val provider = selected
        if (provider != null) b.forgetProvider(provider, ::leave) else b.resetLockedVault()
    }
    BackHandler { if (!b.connectionBusy) back() }
    if (b.connectionBusy) {
        androidx.compose.ui.window.Dialog(onDismissRequest = {}) {
            CircularProgressIndicator(color = accent)
        }
    }
    if (scan != null && selected == null && !b.vaultLocked) {
        ScanModelPicker(scan) { selected = it }
        return
    }
    val wash = lerp(base, swatches[b.profile.accent], .11f)
    Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(wash, base, base, base)))
        .safeDrawingPadding().verticalScroll(key(selected) { rememberScrollState() }).padding(horizontal = 20.dp, vertical = 10.dp)) {
        Row(Modifier.testTag("accessBack").clickable { back() }.heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ChevronLeft, null, Modifier.size(23.dp), tint = accent)
            Txt(if (selected != null) "Coach access" else if (b.tab == 2) "Coach" else "Settings", 17, accent, semi)
        }
        val option = selected
        if (option != null) {
            key(option, b.connections.sessions[option]) {
                ConnectProvider(option, requested, { forget = true }, ::leave, scan != null)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt("Coach access", 33, ink, bold, Modifier.weight(1f), fit = true)
                Image(painterResource(R.drawable.n_access_key), null, Modifier.size(67.dp))
            }
            Spacer(Modifier.height(18.dp))
            if (b.connectionProblem.isNotBlank()) {
                Txt(b.connectionProblem, 15, readable(rose))
                Spacer(Modifier.height(14.dp))
            }
            if (b.vaultLocked) {
                Link("Reset saved keys") { forget = true }
                return@Column
            }
            ModelDefaults { use, provider -> requested = use; selected = provider }
            Spacer(Modifier.height(26.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Txt("Bring your own key", 22, ink, bold, Modifier.weight(1f, false))
                Txt("BYOK", 15, accent, bold)
            }
            Spacer(Modifier.height(4.dp))
            Txt("Save one key per provider on this device.", 15, muted)
            Spacer(Modifier.height(20.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(tile)) {
                Provider.entries.forEachIndexed { i, provider ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 68.dp), color = ink.copy(alpha = .13f))
                    Row(Modifier.fillMaxWidth().testTag("provider${provider.name}").clickable { requested = null; selected = provider }
                        .heightIn(min = 68.dp).padding(horizontal = 19.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(17.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        ProviderMark(provider, 31)
                        Column(Modifier.weight(1f)) {
                            Txt(provider.label, 18, ink, semi)
                            if (b.isSaved(provider)) Txt("Saved on this device", 13, muted)
                            else if (provider in b.connections.sessions) Txt("Session only", 13, muted)
                        }
                        if (b.isSaved(provider)) Icon(Icons.Outlined.Lock, "Saved", Modifier.size(18.dp), tint = accent)
                        Icon(Icons.Rounded.ChevronRight, null, tint = muted)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Outlined.Info, null, Modifier.size(20.dp), tint = muted)
                Txt("Your provider may charge for requests.", 16, muted)
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.clickable { help = true }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.AutoMirrored.Outlined.MenuBook, null, tint = accent)
                Txt("How API keys work", 17, accent, semi, Modifier.weight(1f, false))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = accent)
            }
            if (help) AlertDialog(onDismissRequest = { help = false }, containerColor = tile,
                title = { Txt("How API keys work", 22, ink, bold) },
                text = { Txt("Choose your provider and create a key in your account. Paste it here, choose a model and test the connection. The test sends a short request and may cost money.\n\nKeys are session-only by default. Remember on this device saves an encrypted key for that provider. Saved keys and defaults return when Nouri opens. Temporary choices expire when the app closes. Anyone using the unlocked app can use saved connections. Keys stay out of backups. Choosing Offline coach leaves your keys and scanner intact. Open a provider to forget its key. Only use a custom endpoint you trust with your key and data.") },
                confirmButton = { TextButton({ help = false }) { Txt("Done", color = accent) } })
        }
    }
}

@Composable
private fun ForgetConnectionDialog(provider: Provider?, cancel: () -> Unit, forget: () -> Unit) {
    AlertDialog(
        onDismissRequest = cancel, containerColor = panelFill,
        title = { Txt(if (provider == null) "Reset all saved keys?" else "Forget saved key?", 22, ink, bold) },
        text = { Txt(if (provider == null) "This removes all unreadable connections from this device. Your diary stays intact."
            else "This removes the " + provider.label + " connection from this device and turns off its defaults. Your other keys and diary stay intact.", 16, muted) },
        confirmButton = {
            TextButton(onClick = forget, modifier = Modifier.testTag("confirmForgetKey")) {
                Txt(if (provider == null) "Reset keys" else "Forget key", 16, readable(rose), semi)
            }
        },
        dismissButton = { TextButton(onClick = cancel) { Txt("Cancel", color = accent) } },
    )
}

@Composable
private fun RememberConnection(enabled: Boolean, selected: Boolean, saved: Boolean, change: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(21.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(if (selected) softAccent else tile)
        .border(1.dp, if(selected) accent.copy(.24f) else ink.copy(.06f), shape)
        .testTag("rememberKey").toggleable(value = selected, role = Role.Switch, enabled = enabled, onValueChange = change)
        .padding(horizontal = 16.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(21.dp), tint = accent)
            Txt("Remember on this device", 16, ink, semi, Modifier.weight(1f))
            Switch(checked = selected, onCheckedChange = null, enabled = enabled)
        }
        val detail = when {
            selected -> "Encrypted on this phone. Reconnects on launch and stays out of backups."
            saved -> "Using this session only removes the saved key for this provider."
            else -> "Off by default. Your key clears when the app session ends."
        }
        Txt(detail, 14, muted)
    }
}

@Composable
private fun KeyVisibilityGuard(hide: () -> Unit) {
    val window = LocalActivity.current?.window
    DisposableEffect(window) {
        val flag = WindowManager.LayoutParams.FLAG_SECURE
        val added = window != null && window.attributes.flags and flag == 0
        if (added) window.addFlags(flag)
        onDispose { if (added) window.clearFlags(flag) }
    }
    LifecycleResumeEffect(Unit) { onPauseOrDispose { hide() } }
}

@Composable
private fun ConnectProvider(provider: Provider, requested: ModelUse?, forget: () -> Unit, leave: () -> Unit, forScan: Boolean) {
    val b = journal
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val custom = provider == Provider.Custom
    val connected = b.connections.sessions[provider]
    val saved = b.isSaved(provider)
    var coach by remember { mutableStateOf(b.connections.coach == provider || requested == ModelUse.Coach ||
        (requested == null && connected == null && (b.connection == null || provider == Provider.Groq))) }
    var scanner by remember { mutableStateOf(b.connections.scan == provider || requested == ModelUse.Scan ||
        (requested == null && connected == null && b.scanConnection == null && provider != Provider.Groq)) }
    val prior = b.profile.endpoint.takeIf { custom && Provider.entries.none { p -> it == p.endpoint } }
    var endpoint by remember { mutableStateOf(connected?.endpoint ?: prior ?: provider.endpoint) }
    val preferred = connected?.model ?: b.profile.model.takeIf {
        it.isNotBlank() && b.profile.endpoint == endpoint
    } ?: provider.models.firstOrNull().orEmpty()
    var model by remember {
        mutableStateOf(if (requested == ModelUse.Scan && provider.textOnly(preferred))
            provider.models.firstOrNull { !provider.textOnly(it) } ?: preferred else preferred)
    }
    var keep by remember { mutableStateOf(saved) }
    var reuse by remember { mutableStateOf(connected != null) }
    // Never bind an existing credential to an editable or revealable text field.
    var token by remember { mutableStateOf("") }
    var reveal by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var other by remember { mutableStateOf(model !in provider.models) }
    var testing by remember { mutableStateOf(false) }
    var verified by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf("") }
    fun reset() { verified = false; issue = "" }
    val reuseKey = reuse && connected != null && connected.endpoint == endpoint.trim()
    val valid = validEndpoint(endpoint.trim()) && model.isNotBlank() && (custom || reuseKey || token.isNotBlank()) &&
        token.trim().all { it.code in 33..126 }
    fun candidate() = ModelSession(provider, endpoint.trim(), model.trim(),
        if (reuseKey) requireNotNull(connected).token else token.trim())
    if (reveal) KeyVisibilityGuard { reveal = false }
    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(if (reuseKey) provider.label else if (custom) "Custom endpoint" else "Connect ${provider.label}", 32, ink, bold, Modifier.weight(1f), fit = true)
        Box(Modifier.size(55.dp).background(ink.copy(alpha = .09f), RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center) { ProviderMark(provider, 34) }
    }
    Txt(when {
        reuseKey && saved -> "Saved on this device"
        reuseKey -> "Connected for this session"
        else -> "Use your own API key."
    }, 16, muted)
    Spacer(Modifier.height(24.dp))
    if (custom) {
        Field("Full HTTPS endpoint", endpoint) { value ->
            if (!testing && value != endpoint) {
                endpoint = value; token = ""; reuse = false; keep = false; reveal = false; reset()
            }
        }
        if (endpoint.isNotBlank() && !validEndpoint(endpoint.trim())) Hint("Use HTTPS without credentials, query or fragment.")
        Spacer(Modifier.height(12.dp))
    }
    Row(Modifier.heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(if (custom) "API key (optional)" else "API key", 19, ink, bold, Modifier.weight(1f))
        if (!reuseKey) provider.keys?.let { url ->
            Row(Modifier.clickable {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) }
                    .onFailure { issue = "Open $url in your browser." }
            }.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
                Txt("Get a key", 16, accent, semi)
                Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.padding(start = 6.dp).size(18.dp), tint = accent)
            }
        }
    }
    if (reuseKey) {
        Row(Modifier.fillMaxWidth().background(tile, RoundedCornerShape(19.dp)).padding(horizontal = 16.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(21.dp), tint = accent)
            Txt(when {
                connected.token.isEmpty() -> "No key required"
                saved -> "Encrypted key"
                else -> "Current key"
            }, 16, ink, semi,
                Modifier.weight(1f).testTag("savedKey"))
            TextButton(enabled = !testing, onClick = { reuse = false; keep = false; reset() }) {
                Txt("Replace", 15, accent, semi)
            }
        }
    } else TextField(token, { token = it.trim().take(4096); reset() }, Modifier.fillMaxWidth().testTag("apiKey")
        .semantics { password() }, enabled = !testing, singleLine = true, shape = RoundedCornerShape(19.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
        leadingIcon = { Icon(Icons.Outlined.Key, null, tint = accent) },
        placeholder = { Txt("Paste API key", 16, muted) },
        trailingIcon = { IconButton({ reveal = !reveal }) {
            Icon(if (reveal) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                if (reveal) "Hide key" else "Show key", tint = muted)
        } }, colors = TextFieldDefaults.colors(focusedContainerColor = tile, unfocusedContainerColor = tile,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent))
    Spacer(Modifier.height(23.dp))
    if (!custom) Box {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(19.dp)).background(tile).testTag("models")
            .clickable(enabled = !testing) { focus.clearFocus(); menu = true }.heightIn(min = 59.dp).padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Txt("Model", 17, ink, semi)
            Row(Modifier.weight(1f).padding(start = 8.dp), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                Txt(if (other) "Other model" else model, 16, ink, modifier = Modifier.weight(1f, false), fit = true)
                Icon(Icons.Rounded.UnfoldMore, null, tint = muted)
            }
        }
        DropdownMenu(menu, { menu = false }, containerColor = tile) {
            (provider.models + "Other model").forEach { choice ->
                DropdownMenuItem(text = { Txt(choice) }, onClick = {
                    menu = false; other = choice == "Other model"; model = if (other) "" else choice; reset()
                })
            }
        }
    }
    if (other) Field("Model name", model) { if (!testing) { model = it; reset() } }
    if (provider == Provider.Gemini) {
        val limits = "https://aistudio.google.com/rate-limit"
        Spacer(Modifier.height(10.dp))
        Txt(when {
            other -> "Custom models may require billing. Check the model ID and pricing before sending a request."
            model == GeminiModels.LITE -> "Flash-Lite is the default for everyday use. Free limits depend on your Google project."
            else -> "Each model has its own request limits. Your Google project determines pricing."
        }, 14, muted)
        Row(Modifier.clip(RoundedCornerShape(12.dp)).testTag("geminiLimits")
            .clickable {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, limits.toUri())) }
                    .onFailure { issue = "Open $limits in your browser." }
            }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("View limits in AI Studio", 15, accent, semi)
            Icon(Icons.AutoMirrored.Rounded.OpenInNew, null, Modifier.padding(start = 6.dp).size(17.dp), tint = accent)
        }
    }
    if (provider.textOnly(model)) Hint("Text only. Choose an image model to share meal photos.")
    if (provider == Provider.OpenRouter && model == "openrouter/auto")
        Hint("OpenRouter chooses a model and downstream provider. Prices and data policies vary.")
    if (!custom) Row(Modifier.heightIn(min = 66.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt("Endpoint", 16, muted, semi)
        Row(Modifier.weight(1f).padding(start = 8.dp), horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(18.dp), tint = muted)
            Txt(" " + URI(endpoint).host, 15, muted, modifier = Modifier.weight(1f, false), fit = true)
        }
    }
    Row(Modifier.fillMaxWidth().testTag("testConnection").clickable(enabled = valid && !testing) {
        focus.clearFocus()
        reveal = false
        val target = candidate()
        reset()
        testing = true
        scope.launch {
            try {
                b.testConnection(target)
                verified = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                issue = (e as? UserIssue)?.message ?: "Connection failed. Check your provider and network."
            } finally { testing = false }
        }
    }.heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
        Txt(if (testing) "Testing…" else "Test connection", 17, if (valid) accent else muted, semi, Modifier.weight(1f))
        if (testing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        if (verified) {
            Icon(Icons.Outlined.CheckCircle, null, tint = readable(mint))
            Txt("Verified", 16, readable(mint), semi, Modifier.padding(start = 6.dp))
        }
    }
    if (issue.isNotBlank()) Txt(issue, 14, readable(rose))
    if (b.connectionProblem.isNotBlank()) Txt(b.connectionProblem, 14, readable(rose))
    if (token.isNotBlank() && !token.trim().all { it.code in 33..126 }) Hint("Check the key for spaces or line breaks.")
    Spacer(Modifier.height(10.dp))
    val acceptsPhotos = !provider.textOnly(model)
    Txt("Use for", 17, ink, semi)
    Spacer(Modifier.height(10.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        UseChoice(ModelUse.Coach, coach, !testing, Modifier.weight(1f)) { coach = it }
        UseChoice(ModelUse.Scan, scanner && acceptsPhotos, !testing && acceptsPhotos && !forScan, Modifier.weight(1.2f)) { scanner = it }
    }
    if (!acceptsPhotos && b.connections.scan == provider)
        Hint("Saving this text-only model turns off food scanning for this provider.")
    if (coach && scanner && acceptsPhotos && connected != null && model != connected.model)
        Hint("This changes the model for both features.")
    Spacer(Modifier.height(16.dp))
    RememberConnection(!testing && !b.connectionBusy, keep, saved) { keep = it; reveal = false; focus.clearFocus() }
    Spacer(Modifier.height(11.dp))
    Txt(if (keep && saved && !reuseKey) "This replaces only this provider’s key. Provider charges may apply."
        else if (provider == Provider.Gemini) "Testing is optional and uses one request. No diary data is sent. Provider charges may apply."
        else "Testing sends no diary data. Provider charges may apply.", 13, muted)
    Spacer(Modifier.height(20.dp))
    val textOnly = forScan && provider.textOnly(model)
    val assigned = coach || (scanner && acceptsPhotos)
    val action = when {
        !keep -> "Use for this session"
        !assigned -> "Save key"
        reuseKey && saved -> "Save changes"
        else -> "Save and connect"
    }
    CoachButton(action, "useSession", valid && !testing && !textOnly && !b.connectionBusy) {
        reveal = false
        focus.clearFocus()
        b.setProvider(candidate(), keep, coach, scanner && acceptsPhotos, leave)
    }
    Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
        when {
            saved -> Link("Forget saved key", click = forget)
            connected != null -> Link("Disconnect provider") { b.forgetProvider(provider, leave) }
            else -> Link(if (b.connections.sessions.isEmpty()) "Stay offline" else "Cancel", click = leave)
        }
    }
}
