package app.nouri

import androidx.core.net.toUri

import androidx.core.content.edit
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import androidx.work.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ExportRange() {
    val b = journal
    val context = LocalContext.current
    var first by rememberSaveable { mutableStateOf(b.today.minusDays(6).toString()) }
    var last by rememberSaveable { mutableStateOf(b.today.toString()) }
    val start = runCatching { LocalDate.parse(first) }.getOrNull()
    val end = runCatching { LocalDate.parse(last) }.getOrNull()
    val records =
        remember(b.entries, start, end) {
            if (start == null || end == null) emptyList()
            else
                b.entries.filter {
                    it.day in start..end && it.kind in listOf(Kind.Meal, Kind.Water)
                }
        }
    fun write(dest: Uri?, type: String) {
        if (dest == null || start == null || end == null) return
        b.task("Saving diary") {
            withContext(Dispatchers.IO) {
                if (type == "csv") b.archive.csv(dest, records)
                else
                    requireNotNull(context.contentResolver.openOutputStream(dest, "wt"))
                        .bufferedWriter()
                        .use { out ->
                            if (type == "json")
                                out.write(diaryDocument(records, start, end).toString())
                            else
                                for ((date, dayRows) in records.groupBy { it.day }.toSortedMap()) {
                                    out.appendLine("## $date")
                                    for (row in dayRows.sortedBy { it.started }) {
                                        val item =
                                            if (row.kind == Kind.Water)
                                                "Water · ${row.amount.pretty()} ml"
                                            else
                                                "${row.group} · ${row.label} · ${row.nutrient(Metric.Energy).pretty()} kcal"
                                        out.appendLine("- ${row.time()}  $item")
                                        if (row.note.isNotBlank()) out.appendLine("  ${row.note}")
                                        row.parts.forEach {
                                            out.appendLine(
                                                "  - ${it.name} · ${it.grams.pretty()} g"
                                            )
                                        }
                                    }
                                    out.appendLine()
                                    out.appendLine(
                                        (listOf(Metric.Energy) + macros + Metric.Water)
                                            .joinToString(" · ") {
                                                "${it.title} ${dayRows.value(it).pretty()} ${it.unit}"
                                            }
                                    )
                                    out.appendLine()
                                }
                        }
            }
            b.done()
            b.message("Diary saved")
        }
    }
    val json =
        rememberLauncherForActivityResult(CreateDocument("application/json")) { write(it, "json") }
    val csv = rememberLauncherForActivityResult(CreateDocument("text/csv")) { write(it, "csv") }
    val md = rememberLauncherForActivityResult(CreateDocument("text/markdown")) { write(it, "md") }
    SheetTop("Export diary")
    Hint(
        "Meals, notes and water only. Choose a trusted location. Use a ZIP backup to include photos and workouts."
    )
    val presets = listOf("Today", "7 days", "30 days", "All time")
    var period by rememberSaveable { mutableStateOf("7 days") }
    Choices(presets, period) {
        period = it
        last = b.today.toString()
        first =
            when (it) {
                "All time" -> b.entries.minOfOrNull { row -> row.day } ?: b.today
                "30 days" -> b.today.minusDays(29)
                "7 days" -> b.today.minusDays(6)
                else -> b.today
            }.toString()
    }
    Field("From (YYYY-MM-DD)", first) {
        first = it
        period = ""
    }
    Field("Through (YYYY-MM-DD)", last) {
        last = it
        period = ""
    }
    if (start == null || end == null || end < start) Hint("Check both dates and their order.")
    else Hint("${records.size} records")
    val file = "Nouri-$first-$last"
    Action(
        "Diary JSON",
        Icons.Rounded.FileDownload,
        Modifier.fillMaxWidth(),
        enabled = records.isNotEmpty(),
    ) {
        json.launch("$file.json")
    }
    Action(
        "Spreadsheet CSV",
        Icons.Rounded.TableChart,
        Modifier.fillMaxWidth(),
        false,
        records.isNotEmpty(),
    ) {
        csv.launch("$file.csv")
    }
    Action(
        "Markdown report",
        Icons.Rounded.Description,
        Modifier.fillMaxWidth(),
        false,
        records.isNotEmpty(),
    ) {
        md.launch("$file.md")
    }
}

private const val automatic = "nouri.auto.archive"

private fun schedule(context: Context, folder: Uri, days: Int) {
    val request =
        PeriodicWorkRequestBuilder<BackupWorker>(days.toLong(), TimeUnit.DAYS)
            .setConstraints(
                androidx.work.Constraints.Builder().setRequiresBatteryNotLow(true).build()
            )
            .setInputData(workDataOf("tree" to folder.toString()))
            .build()
    WorkManager.getInstance(context)
        .enqueueUniquePeriodicWork(automatic, ExistingPeriodicWorkPolicy.UPDATE, request)
}

class BackupWorker(ctx: Context, parameters: WorkerParameters) : CoroutineWorker(ctx, parameters) {
    override suspend fun doWork(): Result =
        withContext(Dispatchers.IO) {
            val ctx = applicationContext
            val prefs = ctx.getSharedPreferences(automatic, Context.MODE_PRIVATE)
            val tree = inputData.getString("tree") ?: return@withContext Result.failure()
            if (prefs.getString("folder", null) != tree) return@withContext Result.success()
            try {
                val uri = tree.toUri()
                val folder =
                    DocumentsContract.buildDocumentUriUsingTree(
                        uri,
                        DocumentsContract.getTreeDocumentId(uri),
                    )
                val archive = Archive(ctx)
                val snap = archive.read()
                var created: Uri? = null
                try {
                    archive.backup(snap) {
                        requireNotNull(DocumentsContract.createDocument(
                            ctx.contentResolver, folder, "application/zip",
                            "Nouri-${LocalDate.now()}-${System.currentTimeMillis()}.zip",
                        )).also { created = it }
                    }
                } catch (e: Exception) {
                    created?.let { runCatching { DocumentsContract.deleteDocument(ctx.contentResolver, it) } }
                    throw e
                }
                prefs.edit {
                    putLong("last", System.currentTimeMillis())
                    remove("failed")
                    remove("failureReason")
                }
                Result.success()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                prefs.edit {
                    putBoolean("failed", true)
                    putString("failureReason", (e as? UserIssue)?.message)
                }
                if (e is UserIssue) return@withContext Result.failure()
                if (runAttemptCount < 2) Result.retry() else Result.failure()
            }
        }
}

@Composable
fun ScheduledCopies() {
    val b = journal
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences(automatic, Context.MODE_PRIVATE) }
    var folder by remember { mutableStateOf(prefs.getString("folder", null)) }
    var days by rememberSaveable { mutableIntStateOf(prefs.getInt("days", 7)) }
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    fun stop() {
        WorkManager.getInstance(ctx).cancelUniqueWork(automatic)
        folder?.let {
            runCatching {
                ctx.contentResolver.releasePersistableUriPermission(it.toUri(), flags)
            }
        }
        prefs.edit { clear() }
        folder = null
    }
    val pick =
        rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            if (uri != null)
                runCatching {
                        ctx.contentResolver.takePersistableUriPermission(uri, flags)
                        prefs.edit {
                            putString("folder", uri.toString())
                            putInt("days", days)
                        }
                        schedule(ctx, uri, days)
                        folder = uri.toString()
                    }
                    .onFailure { b.message("Choose a folder that allows ongoing access.") }
        }
    Heading("Automatic backups")
    Hint(
        "Each backup adds an unencrypted ZIP with your diary and photos. Pick a private local or cloud folder. Old copies stay until you remove them."
    )
    if (folder == null) {
        Choices(listOf("Daily", "Weekly"), if (days == 1) "Daily" else "Weekly") {
            days = if (it == "Daily") 1 else 7
        }
        Action("Choose backup folder", Icons.Rounded.Folder, Modifier.fillMaxWidth(), false) {
            pick.launch(null)
        }
    } else {
        Glass(Modifier.fillMaxWidth(), tint = mint) {
            val last = prefs.getLong("last", 0L)
            Txt(if (days == 1) "Daily backup" else "Weekly backup", 17, ink, bold)
            Hint(folder.orEmpty().toUri().lastPathSegment.orEmpty())
            Hint(
                when {
                    prefs.getBoolean("failed", false) ->
                        prefs.getString("failureReason", null) ?: "Backup failed. Check storage and folder access."
                    last == 0L -> "Waiting for Android to schedule the first copy."
                    else ->
                        "Last saved ${Instant.ofEpochMilli(last).atZone(ZoneId.systemDefault()).toLocalDate()}"
                }
            )
            Link("Stop automatic backups", readable(rose)) { stop() }
        }
    }
}
