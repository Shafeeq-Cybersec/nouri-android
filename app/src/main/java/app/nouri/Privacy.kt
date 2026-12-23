package app.nouri

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
internal fun PrivacyPolicy() {
    val ctx = LocalContext.current
    val b = journal
    val paragraphs = remember(ctx) {
        ctx.assets.open("privacy.txt").bufferedReader().use { it.readText() }
            .trim().split(Regex("\\r?\\n\\r?\\n"))
    }
    SheetTop("Privacy policy")
    Txt(paragraphs[0], 19, accent, semi)
    Hint(paragraphs[1])
    for (section in paragraphs.drop(2)) {
        Heading(section.substringBefore('\n').trim())
        Txt(section.substringAfter('\n'), 16)
    }
    val email = stringResource(R.string.nouri_contact)
    if (email.isNotBlank()) Link("Contact the developer") {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", email, null))) }
            .onFailure { b.message("Email $email for privacy help.") }
    }
    val online = stringResource(R.string.nouri_policy_url)
    if (online.isNotBlank()) Link("Open public policy") {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, online.toUri())) }
            .onFailure { b.message("Couldn’t open the browser.") }
    }
}

internal val reportReasons = listOf("Unsafe advice", "Offensive content", "Incorrect information", "Other")

internal fun reportBody(estimate: Boolean, reason: String): JSONObject {
    require(reason in reportReasons)
    return JSONObject().put("feature", if (estimate) "estimate" else "coach").put("reason", reason)
}

@Composable
internal fun ReportDialog(estimate: Boolean = false, close: () -> Unit) {
    val ctx = LocalContext.current
    val b = journal
    val url = stringResource(R.string.nouri_report_url)
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!sending) close() },
        containerColor = tile,
        title = { Txt("Report AI content", 22, ink, bold) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (url.isNotBlank()) Txt("Only the feature and reason go to the developer. Your answer, question, diary, photos and key stay out of the report.")
                if (url.isBlank()) {
                    val email = stringResource(R.string.nouri_contact)
                    Hint("Direct reporting is unavailable in this test build. You can report a concern to $email.")
                    if (email.isNotBlank()) Link("Prepare email report") {
                        val message = Uri.fromParts("mailto", email, null)
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_SENDTO, message)
                                .putExtra(Intent.EXTRA_SUBJECT, if (estimate) "Nouri meal estimate" else "Nouri Coach answer"))
                        }.onFailure { b.message("Contact $email for help.") }
                    }
                } else {
                    reportReasons.forEach { reason ->
                        Link(if (selected == reason) "✓ $reason" else reason) { if (!sending) selected = reason }
                    }
                    if (error) Txt("Report could not be confirmed. Please retry.", 14, readable(rose))
                }
            }
        },
        confirmButton = {
            if (url.isNotBlank()) TextButton(enabled = selected.isNotBlank() && !sending, onClick = {
                val body = reportBody(estimate, selected)
                sending = true
                error = false
                scope.launch {
                    try {
                        check(request(url, body).optBoolean("accepted"))
                        b.message("Report received")
                        close()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        error = true
                    } finally { sending = false }
                }
            }) { Text(if (sending) "Sending…" else "Send report") }
        },
        dismissButton = { TextButton(enabled = !sending, onClick = close) { Text("Cancel") } }
    )
}

@Composable
internal fun ReportLink(estimate: Boolean = false) {
    var report by remember { mutableStateOf(false) }
    Link("Report AI content") { report = true }
    if (report) ReportDialog(estimate) { report = false }
}
