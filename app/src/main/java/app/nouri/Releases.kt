package app.nouri

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.work.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.io.IOException
import java.net.URL
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

internal const val SHOW_UPDATE = "app.nouri.RELEASE"
internal const val SHOW_SAMPLE = "app.nouri.RELEASE_DEMO"
internal const val RELEASE_CHANNEL = "releases"
internal const val RELEASE_ID = 731
internal const val DAY_MS = 86_400_000L
private const val PROJECT = "Shafeeq-Cybersec/nouri-app"
private const val CHECK_WORK = "nouri.release.check"
private val versionPattern = Regex("""(0|[1-9][0-9]{0,5})\.(0|[1-9][0-9]{0,5})\.(0|[1-9][0-9]{0,5})""")
private val checkLock = Mutex()

internal fun supportsUpdates(ctx: Context) = ctx.packageName == "app.nouri.journal.preview" ||
    ctx.packageName == "app.nouri.checks.preview"

internal fun Context.releasePrefs() = getSharedPreferences("nouri.releases", Context.MODE_PRIVATE)

internal fun versionRank(value: String): Long? =
    versionPattern.matchEntire(value)?.groupValues?.drop(1)?.fold(0L) { total, n -> total * 1_000_000L + n.toLong() }

internal data class ReleaseInfo(val version: String, val notes: List<String>) {
    init { require(versionRank(version) != null) }
    val url get() = "https://github.com/$PROJECT/releases/download/v$version/Nouri.apk"
}

internal fun readReleases(json: String, installed: String = BuildConfig.VERSION_NAME): ReleaseInfo? {
    val list = JSONArray(json)
    var best = versionRank(installed) ?: return null
    var release: ReleaseInfo? = null
    for (i in 0 until list.length()) {
        val item = list.optJSONObject(i) ?: continue
        if (item.optBoolean("draft", true) || item.isNull("published_at")) continue
        val tag = item.optString("tag_name")
        if (!tag.startsWith('v')) continue
        val version = tag.drop(1)
        val rank = versionRank(version) ?: continue
        if (rank <= best) continue
        val assets = item.optJSONArray("assets") ?: continue
        if ((0 until assets.length()).none { index ->
            val file = assets.optJSONObject(index)
            file?.optString("name") == "Nouri.apk" && file.optString("state") == "uploaded" &&
                file.optLong("size") > 0
        }) continue
        val notes = item.optString("body").lineSequence().map {
            it.trim().trimStart('-', '•', ' ').replace("**", "").replace("`", "").trim()
        }.filter {
            it.length in 5..160 && !it.startsWith("#") && !it.contains("://") &&
                !it.contains("sha256", true) && it.none { c -> c in '\u202a'..'\u202e' }
        }.take(3).toList()
        best = rank
        release = ReleaseInfo(version, notes.ifEmpty { listOf("A new Android build is available from Nouri on GitHub.") })
    }
    return release
}

private fun fetchRelease(): ReleaseInfo? {
    val connection = URL("https://api.github.com/repos/$PROJECT/releases?per_page=20")
        .openConnection() as HttpsURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 6500
        connection.readTimeout = 8000
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        connection.setRequestProperty("User-Agent", "Nouri-Android")
        if (connection.responseCode != 200) throw IOException("Release list unavailable")
        val body = connection.inputStream.bufferedReader().use {
            val buffer = CharArray(8192)
            val out = StringBuilder()
            while (true) {
                val count = it.read(buffer)
                if (count < 0) break
                if (out.length + count > 1_048_576) throw IOException("Release list too large")
                out.append(buffer, 0, count)
            }
            out.toString()
        }
        return readReleases(body)
    } finally {
        connection.disconnect()
    }
}

internal fun SharedPreferences.cachedRelease(now: Long = System.currentTimeMillis(),
    includeDeferred: Boolean = false): ReleaseInfo? {
    val version = getString("available", null) ?: return null
    if ((versionRank(version) ?: return null) <= (versionRank(BuildConfig.VERSION_NAME) ?: return null)) return null
    if (now - getLong("checked", 0) !in 0L..7 * DAY_MS) return null
    if (!includeDeferred && getLong("later.$version", 0) - now in 1L..DAY_MS) return null
    return ReleaseInfo(version, getString("notes", "").orEmpty().lines())
}

internal fun Context.deferRelease(release: ReleaseInfo) {
    releasePrefs().edit { putLong("later.${release.version}", System.currentTimeMillis() + DAY_MS) }
    getSystemService(NotificationManager::class.java).cancel(RELEASE_ID)
}

internal fun notifyRelease(ctx: Context, release: ReleaseInfo, sample: Boolean = false): Boolean {
    val manager = ctx.getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel(RELEASE_CHANNEL, "App updates",
        NotificationManager.IMPORTANCE_DEFAULT))
    if (!manager.areNotificationsEnabled() ||
        manager.getNotificationChannel(RELEASE_CHANNEL).importance == NotificationManager.IMPORTANCE_NONE) return false
    val action = if (sample) SHOW_SAMPLE else SHOW_UPDATE
    val alert = Notification.Builder(ctx, RELEASE_CHANNEL)
        .setSmallIcon(R.drawable.nouri_silhouette)
        .setContentTitle(if (sample) "Nouri update preview" else "Nouri ${release.version} is ready")
        .setContentText(if (sample) "See a sample update. No download or installation." else "Tap to see what’s new.")
        .setContentIntent(quickLog(ctx, action))
        .setAutoCancel(true)
    if (sample) alert.setTimeoutAfter(5 * 60_000L)
    manager.notify(if (sample) RELEASE_ID + 1 else RELEASE_ID, alert.build())
    return true
}

internal fun scheduleReleases(ctx: Context) {
    if (ctx.packageName != "app.nouri.journal.preview") return
    val work = WorkManager.getInstance(ctx)
    if (!ctx.releasePrefs().getBoolean("auto", true)) {
        work.cancelUniqueWork(CHECK_WORK)
        ctx.getSystemService(NotificationManager::class.java).cancel(RELEASE_ID)
        return
    }
    val request = PeriodicWorkRequestBuilder<ReleaseWorker>(24, TimeUnit.HOURS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30L, TimeUnit.MINUTES)
        .setInitialDelay(24, TimeUnit.HOURS).build()
    work.enqueueUniquePeriodicWork(CHECK_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
}

internal suspend fun checkRelease(ctx: Context, manual: Boolean = false,
    fetch: () -> ReleaseInfo? = ::fetchRelease): ReleaseInfo? = withContext(Dispatchers.IO) {
    checkLock.withLock {
        val prefs = ctx.releasePrefs()
        val now = System.currentTimeMillis()
        if (!manual && !prefs.getBoolean("auto", true)) return@withLock null
        if (manual || (now - prefs.getLong("checked", 0) !in 0L until DAY_MS &&
                now - prefs.getLong("attempt", 0) !in 0L until 30 * 60_000L)) {
            prefs.edit { putLong("attempt", now) }
            val result = fetch()
            prefs.edit {
                putLong("checked", now)
                putString("available", result?.version)
                putString("notes", result?.notes?.joinToString("\n"))
            }
            if (result == null) ctx.getSystemService(NotificationManager::class.java).cancel(RELEASE_ID)
        }
        if (!manual && !prefs.getBoolean("auto", true)) return@withLock null
        val release = prefs.cachedRelease(now, includeDeferred = manual)
        if (release != null && !manual && prefs.getBoolean("alerts", false) &&
            prefs.getString("notified", null) != release.version && notifyRelease(ctx, release))
            prefs.edit { putString("notified", release.version) }
        release
    }
}

class ReleaseWorker(ctx: Context, parameters: WorkerParameters) : CoroutineWorker(ctx, parameters) {
    override suspend fun doWork(): Result {
        if (applicationContext.packageName != "app.nouri.journal.preview") return Result.success()
        return try {
            checkRelease(applicationContext)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
