package app.nouri

import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.KeyStore
import java.util.zip.ZipFile
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

// Convenience for tests that set up a single session without using the provider editor.
internal fun Journal.connect(session: ModelSession?, remember: Boolean = false) {
    if (session == null) {
        connections.sessions.keys.singleOrNull()?.let { forgetProvider(it) }
    } else setProvider(session, remember, true, session.supportsScans)
}

class SavedConnectionTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val book
        get() = ViewModelProvider(ui.activity)[Journal::class.java]

    private val vault
        get() = ConnectionVault(ui.activity)

    private val record
        get() = File(ui.activity.noBackupFilesDir, "coach-connection.v1")

    private val fixture = "local-test-only-dummy-credential"

    private fun tag(id: String) = ui.onNodeWithTag(id)

    private fun text(s: String) = ui.onNodeWithText(s)

    private fun click(id: String) = tag(id).performScrollTo().performClick()

    private fun enterKey(value: String) {
        tag("apiKey").performClick().performTextReplacement(value)
        tag("apiKey").performImeAction()
        ui.waitForIdle()
    }

    private fun ready() {
        ui.waitUntil(15000) { !book.connectionBusy }
        ui.waitForIdle()
    }

    @Before
    fun isolated() {
        // Never run storage tests against a personal diary or the normal Preview.
        assumeTrue(ui.activity.packageName == "app.nouri.checks.preview")
        ready()
        ui.runOnIdle {
            book.modelTransport = ModelTransport { _, _, _ -> error("No network request expected") }
        }
    }

    private fun picture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("design") != "true") return
        ui.waitForIdle()
        Thread.sleep(650)
        val image =
            requireNotNull(
                InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            )
        File(ui.activity.cacheDir, "$name.png").outputStream().use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        image.recycle()
    }

    private fun showProvider(provider: Provider) {
        ui.runOnIdle { book.open(Panel.Assistant) }
        click("provider" + provider.name)
    }

    private fun checkBackup() {
        val archive = Archive(ui.activity)
        val file = File(ui.activity.cacheDir, "byok-test.zip")
        archive.backup(Uri.fromFile(file), archive.read())
        try {
            ZipFile(file).use { zip ->
                zip.entries().asSequence().forEach {
                    assertFalse(it.name.contains("coach-connection"))
                    assertFalse(
                        zip.getInputStream(it).bufferedReader().use { reader ->
                            fixture in reader.readText()
                        }
                    )
                }
            }
            val prefs = ui.activity.getSharedPreferences("nouri-1", 0)
            assertFalse(fixture in prefs.all.toString())
        } finally {
            file.delete()
        }
    }

    private fun checkRemembered() {
        val current = requireNotNull(book.connection)
        assertTrue(book.savedConnection)
        assertEquals(Provider.Gemini, current.provider)
        assertEquals(Provider.Gemini.endpoint, current.endpoint)
        assertEquals(Provider.Gemini.models.first(), current.model)
        assertTrue(current.token == fixture)
        assertFalse(String(record.readBytes()).contains(fixture))
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertNull(requireNotNull(keys.getKey("nouri.coach.v1", null)).encoded)
    }

    // Run with -e phase save, then -e phase reopen in a new process to verify a cold start.
    @Test
    fun rememberAndForget() {
        val phase = InstrumentationRegistry.getArguments().getString("phase")
        if (phase != "reopen") {
            assertNull(book.connection)
            ui.runOnIdle {
                book.configure(book.profile.copy(style = "Dark", accent = 12))
                book.select(2)
            }
            showProvider(Provider.Gemini)
            tag("rememberKey").assertIsOff()
            enterKey(fixture)
            click("rememberKey")
            tag("rememberKey").assertIsOn()
            tag("useSession").performScrollTo()
            picture("RememberKey")
            click("useSession")
            ready()
            checkRemembered()
            checkBackup()
            if (phase == "save") return
        }
        checkRemembered()
        showProvider(Provider.Gemini)
        tag("savedKey").assertExists()
        tag("apiKey").assertDoesNotExist()
        tag("rememberKey").assertIsOn()
        ui.onNodeWithContentDescription("Show key").assertDoesNotExist()
        picture("SavedKey")
        text("Forget saved key").performScrollTo().performClick()
        text("Cancel").performClick()
        checkRemembered()
        text("Forget saved key").performScrollTo().performClick()
        tag("confirmForgetKey").performClick()
        ready()
        assertFalse(book.savedConnection)
        assertNull(book.connection)
        assertNull(vault.load())
        assertFalse(record.exists())
        assertFalse(
            KeyStore.getInstance("AndroidKeyStore")
                .apply { load(null) }
                .containsAlias("nouri.coach.v1")
        )
    }

    @Test
    fun sessionOnlyDoesNotPersist() {
        assertNull(book.connection)
        assertNull(vault.load())
        showProvider(Provider.OpenAI)
        enterKey(fixture)
        click("useSession")
        ready()
        assertTrue(book.connection?.token == fixture)
        assertFalse(book.savedConnection)
        assertNull(vault.load())
        checkBackup()
        ui.runOnIdle { book.connect(null) }
    }

    @Test
    fun savedCustomKeyNeverFollowsNewHost() {
        val original = ModelSession(Provider.Custom, "https://example.org/one", "vision", fixture)
        ui.runOnIdle { book.connect(original, true) }
        ready()
        assertTrue(vault.load()?.get(ModelUse.Coach)?.token == fixture)
        showProvider(Provider.Custom)
        tag("savedKey").assertExists()
        text("Full HTTPS endpoint")
            .performScrollTo()
            .performTextReplacement("https://example.net/two")
        tag("savedKey").assertDoesNotExist()
        tag("rememberKey").assertIsOff()
        text("Paste API key").assertExists()
        click("useSession")
        ready()
        assertEquals("https://example.net/two", book.connection?.endpoint)
        assertTrue(book.connection?.token.isNullOrEmpty())
        assertNull(vault.load())
        ui.runOnIdle { book.connect(null) }
    }

    @Test
    fun refreshAndCorruptRecord() {
        val item =
            ModelSession(
                Provider.Groq,
                Provider.Groq.endpoint,
                Provider.Groq.models.last(),
                fixture,
            )
        try {
            vault.save(Connections().with(item, true, true))
            val previous = record.readBytes()
            vault.save(Connections().with(item, true, true))
            assertFalse(previous.contentEquals(record.readBytes()))
            assertEquals(item.model, vault.load()?.get(ModelUse.Coach)?.model)
            val replacement =
                ModelSession(
                    Provider.OpenRouter,
                    Provider.OpenRouter.endpoint,
                    "openrouter/auto",
                    "other-dummy",
                )
            vault.save(Connections().with(replacement, true, true))
            assertTrue(vault.load()?.get(ModelUse.Coach)?.token == replacement.token)
            val corrupt = record.readBytes()
            corrupt[corrupt.lastIndex] = (corrupt.last().toInt() xor 1).toByte()
            record.writeBytes(corrupt)
            assertTrue(runCatching { vault.load() }.isFailure)
            val restarted = ui.runOnIdle { Journal(ui.activity.application) }
            ui.waitUntil(10000) { !restarted.connectionBusy }
            assertNull(restarted.connection)
            assertTrue(restarted.connectionProblem.isNotBlank())
            ui.runOnIdle { restarted.resetLockedVault() }
            ui.waitUntil(10000) { !restarted.connectionBusy }
            assertNull(vault.load())
        } finally {
            vault.forget()
        }
    }

    private fun checkPair() {
        assertEquals(Provider.Groq, book.connection?.provider)
        assertEquals(Provider.Gemini, book.scanConnection?.provider)
        assertTrue(book.connection?.token == fixture + "-groq")
        assertTrue(book.scanConnection?.token == fixture)
        assertTrue(book.isSaved(Provider.Gemini))
        assertTrue(book.isSaved(Provider.Groq))
        assertFalse(String(record.readBytes()).contains(fixture))
    }

    @Test
    fun separateDefaults() {
        val phase = InstrumentationRegistry.getArguments().getString("phase")
        if (phase != "reopenMulti") {
            assertTrue(book.connections.sessions.isEmpty())
            ui.runOnIdle {
                book.configure(book.profile.copy(style = "Dark", accent = 12))
                book.select(2)
            }
            showProvider(Provider.Gemini)
            enterKey(fixture)
            click("rememberKey")
            click("useSession")
            ready()
            checkRemembered()
            assertSame(book.connection, book.scanConnection)
            showProvider(Provider.Groq)
            enterKey(fixture + "-groq")
            tag("useForCoach").assertIsOn()
            tag("useForScan").assertIsOff().assertIsNotEnabled()
            click("rememberKey")
            click("useSession")
            ready()
            checkPair()
            checkBackup()
            if (phase == "saveMulti") return
        }
        checkPair()
        val coach = requireNotNull(book.connection)
        val scan = requireNotNull(book.scanConnection)
        val sent = mutableListOf<Provider>()
        ui.runOnIdle {
            book.modelTransport = ModelTransport { session, _, _ ->
                sent.add(session.provider)
                "OK"
            }
        }
        kotlinx.coroutines.runBlocking {
            book.ask("question", session = coach)
            book.ask("estimate", session = scan, use = ModelUse.Scan)
            assertTrue(
                runCatching { book.ask("wrong", session = scan) }.exceptionOrNull() is UserIssue
            )
            assertTrue(
                runCatching { book.ask("wrong", session = coach, use = ModelUse.Scan) }
                    .exceptionOrNull() is UserIssue
            )
        }
        assertEquals(listOf(Provider.Groq, Provider.Gemini), sent)
        ui.runOnIdle { book.open(Panel.Assistant) }
        tag("defaultCoach").assertExists()
        picture("MultiKeys")
        click("defaultCoach")
        picture("MultiChoice")
        tag("chooseGemini").performClick()
        ready()
        assertSame(scan, book.connection)
        assertSame(scan, book.scanConnection)
        click("defaultCoach")
        tag("chooseGroq").performClick()
        ready()
        checkPair()
        click("defaultScan")
        tag("chooseNone").performClick()
        ready()
        assertNull(book.scanConnection)
        assertNull(vault.load()?.scan)
        assertSame(coach, book.connection)
        click("defaultScan")
        tag("chooseGemini").performClick()
        ready()
        checkPair()
        click("providerGroq")
        text("Forget saved key").performScrollTo().performClick()
        tag("confirmForgetKey").performClick()
        ready()
        assertNull(book.connection)
        assertSame(scan, book.scanConnection)
        val saved = requireNotNull(vault.load())
        assertEquals(setOf(Provider.Gemini), saved.sessions.keys)
        assertEquals(Provider.Gemini, saved.scan)
        assertNull(saved.coach)
        ui.runOnIdle { book.forgetProvider(Provider.Gemini) }
        ready()
        assertNull(vault.load())
    }

    @Test
    fun legacyRecordAndTemporaryOverrides() {
        // Write the original 0.18 single-provider payload under the test package's Keystore alias.
        val gemini =
            ModelSession(
                Provider.Gemini,
                Provider.Gemini.endpoint,
                Provider.Gemini.models.first(),
                fixture,
            )
        val groq =
            ModelSession(
                Provider.Groq,
                Provider.Groq.endpoint,
                Provider.Groq.models.first(),
                fixture + "-temporary",
            )
        try {
            vault.save(Connections().with(gemini, true, true))
            val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, keys.getKey("nouri.coach.v1", null))
            cipher.updateAAD((ui.activity.packageName + ":nouri.coach.v1").toByteArray())
            val legacy =
                org.json
                    .JSONObject()
                    .put("provider", "Gemini")
                    .put("endpoint", gemini.endpoint)
                    .put("model", gemini.model)
                    .put("token", fixture)
                    .toString()
                    .toByteArray()
            record.writeBytes(cipher.iv + cipher.doFinal(legacy))
            val other = ui.runOnIdle { Journal(ui.activity.application) }
            ui.waitUntil(15000) { !other.connectionBusy }
            assertTrue(other.connection?.token == fixture)
            assertSame(other.connection, other.scanConnection)
            ui.runOnIdle { other.setProvider(groq, false, true, false) }
            assertSame(groq, other.connection)
            assertEquals(Provider.Gemini, other.scanConnection?.provider)
            assertEquals(setOf(Provider.Gemini), vault.load()?.sessions?.keys)
            ui.runOnIdle { other.useProvider(ModelUse.Scan, null) }
            ui.waitUntil(15000) { !other.connectionBusy }
            val saved = requireNotNull(vault.load())
            assertEquals(setOf(Provider.Gemini), saved.sessions.keys)
            assertNull(saved.scan)
            assertEquals(Provider.Gemini, saved.coach)
            assertTrue(saved[ModelUse.Coach]?.token == fixture)
            ui.runOnIdle { other.setProvider(groq, true, true, false) }
            ui.waitUntil(15000) { !other.connectionBusy }
            assertEquals(2, vault.load()?.sessions?.size)
            ui.runOnIdle { other.forgetProvider(Provider.Gemini) }
            ui.waitUntil(15000) { !other.connectionBusy }
            assertSame(groq, other.connection)
            assertNull(other.scanConnection)
            assertEquals(setOf(Provider.Groq), vault.load()?.sessions?.keys)
        } finally {
            vault.forget()
        }
    }
}
