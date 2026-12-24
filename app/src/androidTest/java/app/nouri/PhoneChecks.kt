package app.nouri

import android.app.NotificationManager
import android.util.Log
import android.view.WindowManager
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

// Only use the disposable QA application. Never change a real diary for a device test.
class PhoneChecks {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val book get() = ViewModelProvider(ui.activity)[Journal::class.java]
    private val args get() = InstrumentationRegistry.getArguments()

    @Before fun isolated() {
        check(ui.activity.packageName == "app.nouri.checks.preview")
        ui.runOnIdle {
            ui.activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            book.commit(emptyList(), book.entries)
            book.configure(Profile(configured = true))
            book.select(0)
            book.done()
        }
    }

    @Test fun scheduledReminder() {
        assumeTrue(args.getString("liveReminder") == "true")
        val ctx = ui.activity
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 33 && !nm.areNotificationsEnabled()) {
            ui.runOnIdle { ctx.requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 872) }
            ui.waitUntil(120000) { nm.areNotificationsEnabled() }
        }
        assertTrue(nm.areNotificationsEnabled())
        val precise = ctx.preciseReminders()
        args.getString("expectPrecise")?.let { assertEquals(it.toBooleanStrict(), precise) }
        val slot = ZonedDateTime.now().plusSeconds(8).plusMinutes(1).withSecond(0).withNano(0)
        val minute = slot.hour * 60 + slot.minute
        val p = Profile(configured = true, alerts = listOf(minute), reminderTypes = mapOf(minute to ReminderType.Water))
        try {
            ui.runOnIdle {
                ctx.getSharedPreferences("nudge.history", 0).edit().clear().apply()
                book.configure(p)
                scheduleCheckIn(ctx, p, reset = true)
            }
            val background = args.getString("background") == "true"
            if (background) ui.runOnIdle { assertTrue(ctx.moveTaskToBack(true)) }
            Log.i("NouriQA", "Reminder due $slot precise=$precise background=$background")
            assertEquals(precise, ctx.getSharedPreferences("nudge.schedule", 0)
                .getBoolean("app.nouri.REMIND.precise", !precise))
            ui.waitUntil(180000) { nm.activeNotifications.any { it.id == 19 } }
            val alert = nm.activeNotifications.first { it.id == 19 }
            val lag = alert.postTime - slot.toInstant().toEpochMilli()
            Log.i("NouriQA", "Reminder delivery delay ${lag} ms")
            assertTrue(lag >= 0)
            if (precise) assertTrue("Precise notification was ${lag}ms late", lag < 5000)
            assertEquals("Your first glass", alert.notification.extras.getString(android.app.Notification.EXTRA_TITLE))
            alert.notification.actions?.singleOrNull()?.let {
                it.actionIntent.send()
                ui.waitUntil(6000) { nm.activeNotifications.none { item -> item.id == 19 } }
                val schedule = ctx.getSharedPreferences("nudge.schedule", 0)
                ui.waitUntil(6000) { schedule.contains("app.nouri.LATER") }
                assertEquals(precise, schedule.getBoolean("app.nouri.LATER.precise", !precise))
                val delta = schedule.getLong("app.nouri.LATER", 0) - System.currentTimeMillis()
                assertTrue(delta in 890000L..900000L)
                // Simulate a delayed duplicate from the system after the live
                // callback has already posted the alert and the user snoozed.
                ui.runOnIdle {
                    val later = schedule.getLong("app.nouri.LATER", 0)
                    CheckIn().onReceive(ctx, android.content.Intent("app.nouri.REMIND")
                        .putExtra("minute", minute).putExtra("due", slot.toInstant().toEpochMilli()))
                    assertEquals(later, schedule.getLong("app.nouri.LATER", 0))
                    assertTrue(nm.activeNotifications.none { it.id == 19 })
                }
            }
        } finally {
            ui.runOnIdle {
                book.configure(Profile())
                scheduleCheckIn(ctx, book.profile, reset = true)
                assertFalse(ctx.getSharedPreferences("nudge.schedule", 0).contains("app.nouri.LATER"))
            }
        }
    }

    @Test fun wrapper() {
        assumeTrue(args.getString("livePacket") == "true")
        val ctx = ui.activity
        ui.runOnIdle { book.open(Panel.Barcode, book.newMeal()) }
        ui.waitUntil(120000) {
            ctx.checkSelfPermission(android.Manifest.permission.CAMERA) == android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        ui.waitUntil(110000) {
            ui.onAllNodes(hasText("Review product") or hasText("Barcode recognized")).fetchSemanticsNodes().isNotEmpty()
        }
        ui.runOnIdle { assertTrue(book.entries.isEmpty()) }
        if (ui.onAllNodesWithText("Barcode recognized").fetchSemanticsNodes().isNotEmpty()) {
            ui.onNodeWithText("Scan nutrition label").assertExists()
            ui.onNodeWithText("Enter food manually").assertExists()
            Log.i("NouriQA", "Scan succeeded, catalogue lookup unavailable")
        } else Log.i("NouriQA", "Automatic product review visible, no diary write")
        Thread.sleep(6000)
    }

    @Test fun missingProductRoundTrip() {
        val code = args.getString("missingCode")
        assumeTrue(code != null)
        requireNotNull(code)
        check(retailCode(code) == code)
        fun openCode() {
            ui.runOnIdle { book.open(Panel.Barcode, book.newMeal().copy(code = code, group = "Snack")) }
        }
        openCode()
        ui.waitUntil(25000) { ui.onAllNodesWithText("Barcode recognized").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText(code).assertExists()
        ui.onNodeWithText("Open Food Facts doesn’t have this product yet.").assertExists()
        ui.onNodeWithText("Scan nutrition label").assertExists()
        ui.onNodeWithText("Enter food manually").performScrollTo().performClick()
        ui.onNodeWithText("Food name").performScrollTo().performTextReplacement("QA portion")
        ui.onNodeWithText("Calories (kcal)").performScrollTo().performTextReplacement("100")
        ui.onNodeWithTag("saveMeal").performScrollTo().performClick()
        val first = ui.runOnIdle {
            book.notice = null
            book.entries.single().also { assertEquals(code, it.code) }
        }
        openCode()
        ui.waitUntil(3000) { ui.onAllNodesWithText("From your diary").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("QA portion").assertExists()
        ui.onNodeWithText("Review portion").performScrollTo().performClick()
        ui.runOnIdle {
            val draft = requireNotNull(book.route?.entry)
            assertNotEquals(first.id, draft.id)
            assertEquals("Snack", draft.group)
            assertEquals(100.0, draft.nutrient(Metric.Energy), .001)
            assertEquals(code, draft.code)
            assertEquals(1, book.entries.size)
            book.done()
            book.commit(emptyList(), listOf(first))
        }
    }

    @Test fun repeatedWidgetWrites() {
        assumeTrue(args.getString("timings") == "true")
        val ctx = ui.activity
        val rows = List(1200) { i -> Entry(Kind.Water, book.today.minusDays(1L + i / 6), amount = 200.0) }
        ui.runOnIdle { book.commit(rows) }
        fun timed(name: String, count: Int, action: () -> Unit) {
            val ns = LongArray(count + 2)
            for (i in ns.indices) ui.runOnIdle {
                val start = System.nanoTime()
                action()
                ns[i] = System.nanoTime() - start
            }
            val times = ns.drop(2).sorted()
            Log.i("NouriQA", "$name medianUs=${times[count / 2] / 1000} maxUs=${times.last() / 1000} n=$count")
        }
        try {
            timed("configure", 13) { book.configure(book.profile) }
            timed("widgetWater", 9) { WaterQuickAdd().onReceive(ctx, android.content.Intent()) }
            ui.runOnIdle {
                book.refresh()
                assertEquals(1211, book.entries.size)
            }
        } finally { ui.runOnIdle { book.commit(emptyList(), book.archive.read().entries) } }
    }
}
