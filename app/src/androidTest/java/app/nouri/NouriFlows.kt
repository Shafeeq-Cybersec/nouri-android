package app.nouri

import android.net.Uri
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.lifecycle.ViewModelProvider
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class NouriFlows {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()
    private val book: Journal
        get() = ViewModelProvider(ui.activity)[Journal::class.java]

    @org.junit.Before
    fun requireTestInstall() {
        check(ui.activity.packageName.endsWith(".preview")) {
            "Use -PisolatedPreview. These tests replace the diary with sample data."
        }
    }
    // Supply the public dosa fixture to cache/dosa-qa.jpg on the disposable QA emulator.
    // The provider response replays the observed 370 kcal scan. No live API is used here.
    @Test
    fun sameDosaThreeImports() {
        org.junit.Assume.assumeTrue(ui.activity.packageName == "app.nouri.checks.preview")
        val file = File(ui.activity.cacheDir, "dosa-qa.jpg")
        org.junit.Assume.assumeTrue(file.isFile)
        fresh()
        ui.waitUntil(10000) { !book.connectionBusy }
        val requests = java.util.concurrent.atomic.AtomicInteger()
        val gemini = ModelSession(Provider.Gemini, Provider.Gemini.endpoint, "gemini-3.5-flash-lite", "test-only")
        val groq = ModelSession(Provider.Groq, Provider.Groq.endpoint, "openai/gpt-oss-20b", "test-only")
        ui.runOnIdle {
            book.setProvider(groq, false, true, false)
            book.setProvider(gemini, true, false, true)
            book.modelTransport = ModelTransport { provider, _, _ ->
                assertSame(gemini, provider)
                requests.incrementAndGet()
                """{"name":"Masala Dosa","items":[
                    {"name":"Plain Dosa","grams":120,"kcal":200,"protein":5,"carbs":38,"fat":3},
                    {"name":"Sambar","grams":100,"kcal":55,"protein":3,"carbs":8,"fat":1},
                    {"name":"Coconut Chutney","grams":40,"kcal":70,"protein":1,"carbs":3,"fat":6},
                    {"name":"Tomato Chutney","grams":30,"kcal":45,"protein":1,"carbs":5,"fat":2}]}"""
            }
        }
        ui.waitUntil(10000) { !book.connectionBusy }
        try {
            ui.runOnIdle { book.allowAutomaticGemini(true) }
            repeat(3) { index ->
                val draft=ui.runOnIdle {
                    book.open(Panel.MealScan)
                    requireNotNull(book.scanner).also { it.importPhoto(Uri.fromFile(file)) }
                }
                ui.waitUntil(45000) { draft.step == ScanStep.Review || draft.automaticFailure.isNotBlank() }
                tag("scanTotal").assertTextEquals("451")
                tag("scanSources").assertTextEquals("Food library nutrition · Estimated portions")
                assertEquals(index>0,draft.cached)
                assertEquals(1,requests.get())
                assertSame(groq,book.connection)
                assertEquals(451.36332, draft.entry().nutrient(Metric.Energy),.001)
                if(index==1) {
                    fun tap(id:String, total:String) {
                        tag(id).performScrollTo().performClick()
                        tag("scanTotal").assertTextEquals(total)
                    }
                    tap("scanSize0","339")
                    tap("scanSize2","564")
                    tap("scanSize1","451")
                    tap("scanCook2","496")
                    tap("scanCook0","408")
                    tap("scanCook1","451")
                }
                if(index==2) {
                    tag("reanalyzeScan").performScrollTo().performClick()
                    waitScreen("scanConsent")
                    assertEquals(1, requests.get())
                    ui.runOnIdle { draft.forgetEstimate() }
                }
                ui.runOnIdle { draft.close() }
            }
            assertTrue(book.dayRows.isEmpty())
        } finally {
            ui.runOnIdle {
                book.scanner?.close()
                book.allowAutomaticGemini(false)
                book.forgetProvider(Provider.Gemini)
            }
            ui.waitUntil(10000) { !book.connectionBusy }
        }
    }


    private fun fresh() {
        ui.runOnIdle {
            val b = book
            b.drafts.items.forEach { b.drafts.remove(it.source.id) }
            b.commit(emptyList(), b.entries)
            b.configure(Profile())
            b.date = b.today
            b.select(0)
            b.notice = null
        }
    }

    private fun tag(s: String) = ui.onNodeWithTag(s)

    private fun text(s: String) = ui.onNodeWithText(s)

    private fun open(s: String) {
        text(s).performScrollTo().performClick()
        ui.waitForIdle()
    }

    private fun input(label: String, value: String) {
        text(label).performScrollTo().performTextReplacement(value)
    }

    private fun sample() {
        fresh()
        ui.runOnIdle {
            val b = book
            b.configure(
                Profile(
                    name = "Alex",
                    configured = true,
                    goals =
                        Profile().goals.toMutableList().apply {
                            set(0, 2250.0)
                            set(1, 140.0)
                            set(3, 75.0)
                        },
                )
            )
            fun meal(name: String, cals: Int, p: Double, c: Double, f: Double, group: String) =
                Entry(
                    Kind.Meal,
                    b.today,
                    name,
                    nutrients = listOf(cals.toDouble(), p, c, f),
                    group = group,
                )
            val bowl = meal("Rice bowl", 660, 38.0, 82.5, 18.0, "Lunch")
            val oats =
                meal("Blueberry oats", 420, 24.0, 51.0, 11.0, "Breakfast")
                    .copy(
                        parts =
                            listOf(
                                Portion("Oats", 65.0, listOf(250.0, 10.0, 31.0, 7.0)),
                                Portion("Greek yogurt", 135.0, listOf(110.0, 13.0, 7.0, 4.0)),
                                Portion("Blueberries", 105.0, listOf(60.0, 1.0, 13.0, 0.0)),
                            )
                    )
            val yogurt = meal("Greek yogurt", 180, 20.0, 18.5, 4.0, "Snack")
            val yesterday = meal("Chickpea salad", 745, 32.0, 136.5, 17.0, "Dinner")
            val past = (1L..5L).map { yesterday.fresh(b.today.minusDays(it)) }
            val training =
                listOf(0L, 2L, 3L, 5L).mapIndexed { i, n ->
                    val names = listOf("Upper body", "Walk", "Legs & glutes", "Cycling")
                    Entry(
                        Kind.Workout,
                        b.today.minusDays(n),
                        names[i],
                        listOf(45.0, 30.0, 50.0, 28.0)[i],
                        lifts =
                            if (i == 0)
                                listOf(
                                    Lift("Hammer curl", 10, 12.0, true),
                                    Lift("Lateral raise", 8, 6.0, true),
                                )
                            else emptyList(),
                    )
                }
            val priorEnergy = listOf(1640.0, 1920.0, 2060.0, 1780.0)
            val week =
                priorEnergy.mapIndexed { i, v ->
                    meal("Meals", v.toInt(), 80.0, 180.0, 70.0, "Lunch")
                        .fresh(b.today.minusDays(i + 2L))
                }
            b.commit(
                past +
                    training +
                    week +
                    listOf(oats, bowl, yogurt, Entry(Kind.Water, b.today, amount = 1250.0))
            )
        }
    }

    private fun snapshot(name: String) {
        val registry = androidx.test.platform.app.InstrumentationRegistry.getArguments()
        if (registry.getString("design") != "true") return
        ui.waitForIdle()
        Thread.sleep(700)
        val device = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
        val image = requireNotNull(device.takeScreenshot())
        File(ui.activity.cacheDir, "$name.png").outputStream().use {
            image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        image.recycle()
    }

    private fun loadWeek() {
        fresh()
        tag("diary").performScrollToNode(hasText("Load sample day"))
        text("Load sample day").performClick()
        ui.waitUntil(10000) { book.entries.any { it.label == "Salmon poke bowl" } }
        ui.onNodeWithContentDescription("Dismiss").performClick()
        ui.runOnIdle {
            book.commit(listOf(Entry(Kind.Water, book.today, amount = 250.0)))
            book.select(0)
        }
        tag("diary").performScrollToIndex(0)
    }

    private fun cardReady() {
        ui.waitUntil(15000) { ui.onAllNodes(hasTestTag("sendCard") and isEnabled()).fetchSemanticsNodes().size == 1 }
    }

    private fun assertGalleryExport(tagName: String, height: Int, transparent: Boolean,
        inspect: (android.graphics.Bitmap) -> Unit = {}) {
        if (android.os.Build.VERSION.SDK_INT < 29) return
        tag(tagName).performClick()
        ui.waitUntil(15000) { ui.onAllNodesWithText("Saved to Pictures / Nouri").fetchSemanticsNodes().isNotEmpty() }
        val resolver = ui.activity.contentResolver
        val photos = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val id = requireNotNull(resolver.query(photos, arrayOf("_id"), "_display_name LIKE ?", arrayOf("Nouri-%.png"), "_id DESC")).use {
            assertTrue(it.moveToFirst())
            it.getLong(0)
        }
        val uri = android.content.ContentUris.withAppendedId(photos, id)
        val image = resolver.openInputStream(uri).use { android.graphics.BitmapFactory.decodeStream(it) }
        assertEquals(1080, image.width)
        assertEquals(height, image.height)
        assertEquals(if (transparent) 0 else 255, android.graphics.Color.alpha(image.getPixel(0, 0)))
        inspect(image)
        image.recycle()
    }

    private fun sharingExamples(editor: String) {
        fresh()
        tag("diary").performScrollToNode(hasText("Load sharing examples"))
        text("Load sharing examples").performClick()
        ui.waitUntil(20000) { book.dayRows.count { it.kind == Kind.Meal } == 3 }
        ui.onNodeWithContentDescription("Dismiss").performClick()
        tag("diary").performScrollToNode(hasText(editor))
        text(editor).performClick()
    }

    private val sampleDetection = """
        {"name":"Salmon poke bowl","items":[
        {"name":"Salmon","x":0.34,"y":0.39,"grams":120,"kcal":250,"protein":25,"carbs":0,"fat":16,"unit":"fillet","unitGrams":120},
        {"name":"White rice","x":0.36,"y":0.61,"grams":160,"kcal":208,"protein":4,"carbs":46,"fat":0.4,"unit":"cup","unitGrams":160},
        {"name":"Avocado","x":0.65,"y":0.39,"grams":60,"kcal":96,"protein":1,"carbs":5,"fat":9},
        {"name":"Edamame","x":0.68,"y":0.58,"grams":70,"kcal":86,"protein":8,"carbs":6,"fat":3.6}]}
    """.trimIndent()

    private fun scanFixture(): Entry {
        val ctx=ui.activity
        val ref=File(ctx.cacheDir,"scan-qa.png")
        val path=File(book.archive.images,java.util.UUID.randomUUID().toString()+".jpg")
        (if(ref.isFile)ref.inputStream() else ctx.assets.open("poke.jpg")).use { input ->
            val photo=android.graphics.BitmapFactory.decodeStream(input)
            path.outputStream().use { check(photo.compress(android.graphics.Bitmap.CompressFormat.JPEG,90,it)) }
            photo.recycle()
        }
        return book.newMeal().copy(group="Lunch",photo=path.name)
    }

    private fun waitScreen(name:String) {
        ui.waitUntil(20000) { ui.onAllNodesWithTag(name).fetchSemanticsNodes().isNotEmpty() }
    }

    @Test
    fun useExistingScannerWithoutSwitchingCoach() {
        fresh()
        ui.waitUntil(10000) { !book.connectionBusy }
        val gemini = ModelSession(Provider.Gemini, Provider.Gemini.endpoint, Provider.Gemini.models.first(), "fake-scanner")
        val groq = ModelSession(Provider.Groq, Provider.Groq.endpoint, Provider.Groq.models.first(), "fake-coach")
        ui.runOnIdle {
            book.modelTransport = ModelTransport { _,_,_ -> error("Switching a default must not send anything") }
            book.setProvider(gemini, false, false, false)
            book.setProvider(groq, false, true, false)
            book.open(Panel.MealScan, scanFixture())
        }
        tag("scanCloud").performScrollTo().performClick()
        tag("scanConsent").performScrollTo().performClick()
        tag("providerGemini").performScrollTo().performClick()
        tag("scanConnect").performScrollTo().performClick()
        waitScreen("scanConsent")
        ui.runOnIdle {
            assertSame(gemini, book.scanConnection)
            assertSame(groq, book.connection)
            book.useProvider(ModelUse.Coach, null)
            assertSame(gemini, book.scanConnection)
            assertNull(book.connection)
        }
    }

    @Test
    fun typedGroqEstimateDoesNotAttachPhoto() {
        fresh()
        ui.waitUntil(10000) { !book.connectionBusy }
        val groq = ModelSession(Provider.Groq, Provider.Groq.endpoint, Provider.Groq.models.first(), "fake-coach")
        ui.runOnIdle {
            book.setProvider(groq, false, true, false)
            book.modelTransport = ModelTransport { session, body, _ ->
                assertSame(groq, session)
                assertFalse("image_url" in body.toString())
                assertTrue("rice" in body.toString())
                """{"name":"Rice","kcal":130,"protein":3,"carbs":28,"fat":0}"""
            }
            book.open(Panel.Scan, scanFixture(), "rice")
        }
        open("Send text to Groq")
        ui.waitUntil(10000) { book.route?.entry?.source == "Model estimate" }
        assertNull(book.scanConnection)
    }

    @Test
    fun scanVisionFlow(){
        loadWeek()
        val response=kotlinx.coroutines.CompletableDeferred<String>()
        val request=kotlinx.coroutines.CompletableDeferred<String>()
        ui.runOnIdle {
            val drop=book.dayRows.filter { it.kind==Kind.Meal && it.group!="Breakfast" }
            book.commit(listOf(Entry(Kind.Steps,book.today,amount=5420.0)),drop)
            book.modelTransport=ModelTransport { session, body, publish ->
                assertEquals(Provider.Gemini,session.provider)
                assertNotNull(publish)
                val config = body.getJSONObject("generationConfig")
                assertEquals("minimal", config.getJSONObject("thinkingConfig").getString("thinkingLevel"))
                assertEquals(3072, config.getInt("maxOutputTokens"))
                assertEquals("application/json", config.getString("responseMimeType"))
                val schema = config.getJSONObject("responseJsonSchema")
                val food = schema.getJSONObject("properties").getJSONObject("items").getJSONObject("items")
                assertFalse(food.getBoolean("additionalProperties"))
                assertEquals(10, food.getJSONArray("required").length())
                val parts=body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
                assertEquals(2,parts.length())
                val jpeg=parts.getJSONObject(0).getJSONObject("inlineData")
                assertEquals("image/jpeg", jpeg.getString("mimeType"))
                assertTrue(jpeg.getString("data").startsWith("/9j/"))
                request.complete(body.toString())
                publish?.invoke(sampleDetection.dropLast(1))
                response.await()
            }
            book.connect(ModelSession(Provider.Gemini,Provider.Gemini.endpoint,Provider.Gemini.models.first(),"fixture-token"))
            book.setProvider(ModelSession(Provider.Groq,Provider.Groq.endpoint,Provider.Groq.models.first(),"dummy-coach"), false, true, false)
            assertEquals(Provider.Groq, book.connection?.provider)
            assertEquals(Provider.Gemini, book.scanConnection?.provider)
        }
        snapshot("ScanHome")
        tag("scanMeal").performClick()
        waitScreen("scanCamera")
        ui.runOnIdle { book.open(Panel.MealScan,scanFixture()) }
        waitScreen("checkScanPhoto")
        assertFalse(request.isCompleted)
        snapshot("ScanConfirm")
        tag("scanCloud").performScrollTo().performClick()
        tag("scanNote").performTextReplacement("Rice, no dressing")
        tag("scanNote").performImeAction()
        tag("scanConsent").performScrollTo().performClick()
        waitScreen("detecting")
        ui.waitUntil(10000) { request.isCompleted && book.scanner?.markers?.size==4 }
        val textBody=kotlinx.coroutines.runBlocking { request.await() }
        assertTrue("Rice, no dressing" in textBody)
        assertFalse("Blueberry oats" in textBody || "fixture-token" in textBody)
        snapshot("ScanDetect")
        response.complete(sampleDetection)
        waitScreen("scanReview")
        // 120 g salmon (model) + 160 g rice, 60 g avocado and 70 g edamame (catalog).
        tag("scanTotal").assertTextEquals("637")
        snapshot("ScanReview")
        tag("scanIngredient1").performScrollTo().performClick()
        tag("scanAmount").performTextReplacement("0")
        tag("saveScanPortion").assertIsNotEnabled()
        tag("scanAmount").performTextReplacement("120")
        tag("scanNewTotal").assertTextEquals("586 kcal")
        tag("saveScanPortion").assertIsDisplayed()
        snapshot("ScanKeyboard")
        tag("scanAmount").performImeAction()
        ui.waitUntil(8000) { tag("scanNewTotal").isDisplayed() }
        snapshot("ScanPortion")
        tag("saveScanPortion").assertIsDisplayed().performClick()
        tag("scanTotal").assertTextEquals("586")
        tag("logScan").performClick()
        ui.runOnIdle {
            val row=Archive(ui.activity).read().entries.single {it.day==book.today&&it.label=="Salmon poke bowl"}
            assertEquals(4,row.parts.size)
            assertEquals(120.0,row.parts[1].grams,.001)
            assertEquals(585.5,row.nutrient(Metric.Energy),.001)
            assertEquals(37.741,row.nutrient(Metric.Protein),.001)
            assertEquals(1005.5,book.dayRows.value(Metric.Energy),.001)
            assertTrue(book.image(row).isFile)
            assertEquals("Food library + model estimate",row.source)
            assertFalse(row.has(Metric.Sodium))
        }
        snapshot("ScanLogged")
        text("Undo").performClick()
        ui.runOnIdle {assertEquals(420.0,book.dayRows.value(Metric.Energy),.001)}
    }

    @Test
    fun scanProtectionAndRecovery() {
        fresh()
        var sent=0
        val delayed=kotlinx.coroutines.CompletableDeferred<String>()
        ui.runOnIdle {
            book.modelTransport=ModelTransport { _,_,_ ->
                when(++sent) {
                    1 -> throw java.net.UnknownHostException()
                    2 -> """{"unclear":true}"""
                    3 -> """{"name":"Food","items":[{"name":"Test","grams":-30}]}"""
                    4 -> delayed.await()
                    else -> sampleDetection
                }
            }
            book.connect(ModelSession(Provider.Groq,Provider.Groq.endpoint,"openai/gpt-oss-20b","fake"))
            book.open(Panel.MealScan,scanFixture())
        }
        tag("scanCloud").performScrollTo().performClick()
        tag("scanConsent").performScrollTo().performClick()
        tag("providerGroq").performScrollTo().performClick()
        tag("scanConnect").performScrollTo().performClick()
        text("qwen/qwen3.8-27b").assertExists()
        assertEquals(0,sent)
        tag("useSession").performScrollTo().performClick()
        waitScreen("scanConsent")
        assertEquals(0,sent)
        tag("scanConsent").performScrollTo().performClick()
        waitScreen("scanRetry")
        text("No connection").assertExists()
        snapshot("ScanOffline")
        tag("scanRetry").performScrollTo().performClick()
        ui.waitUntil(10000) { ui.onAllNodesWithText("Try another angle").fetchSemanticsNodes().isNotEmpty() }
        text("Try another angle").assertExists()
        snapshot("ScanRetake")
        open("Review photo")
        tag("scanConsent").performScrollTo().performClick()
        waitScreen("scanRetry")
        text("Couldn’t finish scan").assertExists()
        tag("scanRetry").performScrollTo().performClick()
        waitScreen("detecting")
        ui.waitUntil(10000){sent==4}
        text("Cancel").performClick()
        delayed.complete(sampleDetection)
        waitScreen("scanConsent")
        ui.runOnIdle {assertTrue(book.dayRows.isEmpty());assertEquals(ScanStep.Checking,book.scanner?.step)}
        tag("scanConsent").performScrollTo().performClick()
        waitScreen("scanReview")
        tag("scanAddFood").performScrollTo().performClick()
        tag("scanSearch").performTextReplacement("banana")
        ui.waitUntil(20000){ui.onAllNodesWithText("Banana").fetchSemanticsNodes().isNotEmpty()}
        text("Banana").performClick()
        tag("scanTotal").assertTextEquals("742")
        tag("scanIngredient4").performScrollTo().performClick()
        tag("scanRemove").performScrollTo().performClick()
        tag("scanTotal").assertTextEquals("637")
        tag("scanIngredient1").performScrollTo().performClick()
        tag("scanReplace").performScrollTo().performClick()
        tag("scanSearch").performTextReplacement("150 g rice")
        ui.waitUntil(20000){ui.onAllNodesWithText("Steamed rice").fetchSemanticsNodes().isNotEmpty()}
        text("Steamed rice").performClick()
        tag("scanTotal").assertTextEquals("624")
        ui.runOnIdle {assertEquals(5,sent);assertTrue(book.dayRows.isEmpty())}
    }

    @Test
    fun scanCameraCapture(){
        fresh()
        val target = ui.activity.packageName
        check(target == "app.nouri.checks.preview" ||
            androidx.core.content.ContextCompat.checkSelfPermission(ui.activity,android.Manifest.permission.CAMERA) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED)
        if(target == "app.nouri.checks.preview") {
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
                .grantRuntimePermission(target,android.Manifest.permission.CAMERA)
        }
        tag("scanMeal").performClick()
        waitScreen("scanCamera")
        ui.waitUntil(20000){ui.onAllNodes(hasTestTag("scanShutter") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
        snapshot("ScanCamera")
        tag("scanShutter").performClick()
        waitScreen("checkScanPhoto")
        ui.waitUntil(15000){ui.onAllNodesWithContentDescription("Selected meal photo").fetchSemanticsNodes().isNotEmpty()}
        val file=ui.runOnIdle { book.image(book.scanner!!.row) }
        assertTrue(file.isFile)
        tag("scanCloud").performScrollTo().performClick()
        tag("scanConsent").performScrollTo().performClick()
        waitScreen("providerGemini")
        snapshot("ScanAccess")
        tag("accessBack").performScrollTo().performClick()
        waitScreen("scanConsent")
        open("Retake")
        waitScreen("scanCamera")
        assertFalse(file.exists())
        tag("scanManual").performClick()
        tag("inputFood name").assertExists()
        ui.runOnIdle {assertTrue(book.dayRows.isEmpty())}
    }

    @Test
    fun scanLightAndUnits() {
        fresh()
        val original = ui.runOnIdle {
            book.configure(book.profile.copy(style = "Light", accent = 4, joules = true, reducedMotion = true))
            book.modelTransport = ModelTransport { _, body, _ ->
                assertFalse("Private diary note" in body.toString())
                sampleDetection
            }
            book.connect(ModelSession(Provider.Gemini,Provider.Gemini.endpoint,Provider.Gemini.models.first(),"fixture-token"))
            val photo = scanFixture().copy(kind = Kind.Photo, label = "Meal photo", note = "Private diary note")
            book.commit(listOf(photo))
            book.open(Panel.MealScan, photo)
            photo
        }
        tag("scanCloud").performScrollTo().performClick()
        tag("scanConsent").performScrollTo().performClick()
        waitScreen("scanReview")
        tag("scanTotal").assertTextEquals(2666.0.grouped())
        snapshot("ScanLight")
        tag("scanIngredient1").performScrollTo().performClick()
        tag("scanUnit").performScrollTo().performClick()
        text("Cups").performClick()
        tag("scanAmount").performTextReplacement("0.75")
        tag("saveScanPortion").performClick()
        tag("scanTotal").assertTextEquals(2450.0.grouped())
        tag("logScan").performClick()
        ui.runOnIdle {
            assertEquals(585.5, book.dayRows.single().nutrient(Metric.Energy), .001)
            assertEquals(original.note, book.dayRows.single().note)
        }
        text("Undo").performClick()
        ui.runOnIdle {
            assertEquals(original,book.dayRows.single())
            assertTrue(book.image(original).isFile)
            book.open(Panel.MealScan,original)
        }
        open("Retake")
        ui.runOnIdle {
            val scan = book.scanner!!
            assertTrue(scan.row.id != original.id)
            scan.close()
            assertEquals(original,Archive(ui.activity).read().entries.single())
            assertTrue(book.image(original).isFile)
        }
    }

    @Test
    fun geminiRetryKeepsContractAndCoach() {
        fresh()
        ui.waitUntil(10000) { !book.connectionBusy }
        val gemini = ModelSession(Provider.Gemini, Provider.Gemini.endpoint, Provider.Gemini.models.first(), "fake-scanner")
        assertEquals("gemini-3.5-flash-lite", gemini.model)
        assertTrue(GeminiMeal.endpoint(gemini, true).endsWith("/gemini-3.5-flash-lite:streamGenerateContent?alt=sse"))
        val groq = ModelSession(Provider.Groq, Provider.Groq.endpoint, Provider.Groq.models.first(), "fake-coach")
        val attempts = mutableListOf<org.json.JSONObject>()
        ui.runOnIdle {
            book.setProvider(gemini, false, false, true)
            book.setProvider(groq, false, true, false)
            book.modelTransport = ModelTransport { session, body, _ ->
                assertSame(gemini, session)
                attempts.add(body)
                if (attempts.size == 1) sampleDetection.dropLast(1) else sampleDetection
            }
            book.open(Panel.MealScan, scanFixture())
        }
        tag("scanCloud").performScrollTo().performClick()
        tag("scanConsent").performScrollTo().performClick()
        waitScreen("scanRetry")
        assertEquals(1, attempts.size)
        assertTrue(book.dayRows.isEmpty())
        tag("scanRetry").performScrollTo().performClick()
        waitScreen("scanReview")
        tag("scanTotal").assertTextEquals("637")
        assertEquals(2, attempts.size)
        for (key in listOf("generationConfig", "contents")) {
            assertEquals(attempts.first().get(key).toString(), attempts.last().get(key).toString())
        }
        assertSame(groq, book.connection)
        assertTrue(book.dayRows.isEmpty())
        fun thinking(body: org.json.JSONObject) =
            body.getJSONObject("generationConfig").getJSONObject("thinkingConfig").getString("thinkingLevel")
        assertEquals("minimal", thinking(attempts.first()))
        assertEquals("minimal", thinking(GeminiMeal.body("gemini-3.6-flash", "test", "dummy")))
        assertEquals("low", thinking(GeminiMeal.body("gemini-3.8-flash", "test", "dummy")))
        val unclear = """{"name":"Unclear","items":[]}"""
        assertTrue(runCatching { MealVision.parse(unclear) }.exceptionOrNull() is UnclearMeal)
    }

    @Test
    fun nativeGeminiCandidateParsing() {
        fun event(text: String, finish: String? = null): org.json.JSONObject {
            val parts = org.json.JSONArray().put(org.json.JSONObject().put("thought",true).put("text","private"))
                .put(org.json.JSONObject().put("text",text))
            val candidate = org.json.JSONObject().put("content",org.json.JSONObject().put("parts",parts))
            if(finish != null) candidate.put("finishReason",finish)
            return org.json.JSONObject().put("candidates",org.json.JSONArray().put(candidate))
        }
        val whole = event(sampleDetection,"STOP")
        assertEquals(sampleDetection.trim(),GeminiMeal.result(whole))
        assertEquals(4,MealVision.parse(GeminiMeal.result(whole)).foods.size)
        assertTrue(runCatching { GeminiMeal.result(event(sampleDetection,"MAX_TOKENS")) }.isFailure)
        val first = "data: " + event(sampleDetection.take(20)) + "\n\n"
        val second = "data: " + event(sampleDetection.drop(20),"STOP") + "\n\n"
        kotlinx.coroutines.runBlocking {
            val complete = GeminiMeal.readStream((first+second).reader().buffered()) {}
            assertEquals(sampleDetection.trim(), complete)
            assertTrue(runCatching {GeminiMeal.readStream(first.reader().buffered()) {}}.isFailure)
        }
        val bad = ModelSession(Provider.Gemini,Provider.Gemini.endpoint,"../other?param","dummy")
        assertTrue(runCatching { GeminiMeal.endpoint(bad,false) }.isFailure)
        val groq = ModelSession(Provider.Groq,Provider.Groq.endpoint,"gemini-helium","dummy")
        assertTrue(runCatching { GeminiMeal.endpoint(groq,false) }.isFailure)
    }

    @Test
    fun automaticGeminiOnlyForNewUncertainScans() {
        org.junit.Assume.assumeTrue(ui.activity.packageName == "app.nouri.checks.preview")
        fresh()
        ui.waitUntil(10000) { !book.connectionBusy }
        val gemini = ModelSession(Provider.Gemini, Provider.Gemini.endpoint, "gemini-3.5-flash-lite", "test-scan")
        val groq = ModelSession(Provider.Groq, Provider.Groq.endpoint, Provider.Groq.models.first(), "test-coach")
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val local = LocalScanResult(listOf(DishOption("Idli", emptyList())), false)
        val unclear = LocalScanResult(emptyList(), true)
        val original = ui.runOnIdle {
            book.modelTransport = ModelTransport { session, body, _ ->
                assertSame(gemini, session)
                val parts = body.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
                assertEquals(2, parts.length())
                assertTrue(parts.getJSONObject(0).has("inlineData"))
                assertFalse(body.toString().contains("old diary note"))
                when (calls.incrementAndGet()) {
                    1 -> sampleDetection
                    2 -> throw java.net.UnknownHostException()
                    else -> kotlinx.coroutines.awaitCancellation()
                }
            }
            book.setProvider(groq, false, true, false)
            book.setProvider(gemini, true, false, true)
            book.image(scanFixture())
        }
        ui.waitUntil(10000) { !book.connectionBusy }
        fun newImport(expected:ScanStep=ScanStep.Checking): MealScanDraft {
            val draft = ui.runOnIdle {
                MealScanDraft(book,book.newMeal().copy(note="old diary note")).also {
                    book.scanner = it
                    it.importPhoto(Uri.fromFile(original))
                }
            }
            ui.waitUntil(10000) { !draft.loading }
            assertEquals(expected, draft.step)
            return draft
        }
        try {
            val unapproved = newImport()
            ui.runOnIdle {
                assertNull(book.automaticScanner)
                book.allowAutomaticGemini(true)
                assertSame(gemini, book.automaticScanner)
                unapproved.finishIdentification(unclear, true)
                assertTrue(unapproved.offline)
                unapproved.close()
                val prior = MealScanDraft(book,scanFixture().copy(kind=Kind.Photo))
                book.scanner = prior
                prior.finishIdentification(unclear, true)
                assertTrue(prior.offline)
                prior.close()
            }
            for (mode in listOf("confident", "manual", "background", "error")) {
                val draft = newImport()
                ui.runOnIdle {
                    assertTrue(draft.maySendAutomatically)
                    if (mode == "manual") draft.keepOnDevice()
                    draft.finishIdentification(when(mode) {
                        "confident" -> local
                        "error" -> null
                        else -> unclear
                    }, mode != "background")
                    assertTrue(draft.offline)
                    assertFalse(draft.maySendAutomatically)
                    draft.close()
                }
            }
            assertEquals(0, calls.get())
            val success = newImport()
            ui.runOnIdle { success.finishIdentification(unclear, true) }
            ui.waitUntil(10000) { success.step == ScanStep.Review }
            ui.runOnIdle {
                assertSame(groq, book.connection)
                assertEquals(4,success.items.size)
                assertTrue(book.dayRows.isEmpty())
                success.close()
            }
            repeat(2) { count ->
                val previous = newImport(ScanStep.Review)
                ui.runOnIdle {
                    assertTrue(previous.cached)
                    assertFalse(previous.maySendAutomatically)
                    assertEquals(1,calls.get())
                    assertEquals(637.1,previous.entry().nutrient(Metric.Energy),.001)
                    previous.resize(ScanSize.Large)
                    previous.cook(ScanCooking.Ghee)
                    assertEquals(841.375, previous.entry().nutrient(Metric.Energy),.001)
                    previous.resize(ScanSize.Medium)
                    previous.cook(ScanCooking.Regular)
                    assertEquals(637.1,previous.entry().nutrient(Metric.Energy),.001)
                    if(count==1) {
                        previous.reanalyze()
                        assertEquals(ScanStep.Checking, previous.step)
                        assertFalse(previous.cached)
                        assertEquals(1,calls.get())
                        previous.forgetEstimate()
                    }
                    previous.close()
                }
            }
            val outage = newImport()
            ui.runOnIdle { outage.finishIdentification(local.copy(uncertain=true), true) }
            ui.waitUntil(10000) { outage.automaticFailure.isNotEmpty() }
            ui.runOnIdle {
                assertTrue(outage.offline)
                assertEquals(ScanStep.Checking, outage.step)
                assertEquals("Idli", outage.localResult?.options?.first()?.label)
                outage.finishIdentification(unclear, true)
                assertTrue(outage.offline)
                assertEquals(2,calls.get())
                outage.close()
            }
            val cancelled = newImport()
            ui.runOnIdle { cancelled.finishIdentification(unclear, true) }
            ui.waitUntil(10000) { calls.get() == 3 }
            ui.runOnIdle {
                cancelled.stop()
                cancelled.finishIdentification(unclear, true)
                assertTrue(cancelled.offline)
                assertEquals(3, calls.get())
                cancelled.close()
                book.useProvider(ModelUse.Scan, null)
            }
            ui.waitUntil(10000) { !book.connectionBusy }
            ui.runOnIdle { book.useProvider(ModelUse.Scan, Provider.Gemini) }
            ui.waitUntil(10000) { !book.connectionBusy }
            assertNull(book.automaticScanner)
            assertSame(groq,book.connection)
        } finally {
            ui.waitUntil(10000) { !book.connectionBusy }
            ui.runOnIdle {
                book.scanner?.close()
                book.allowAutomaticGemini(false)
                book.forgetProvider(Provider.Gemini)
            }
            ui.waitUntil(10000) { !book.connectionBusy }
            original.delete()
        }
    }

    @Test
    fun offlineScannerWorksWithoutCredentialsAndCanSwitch() {
        fresh()
        ui.waitUntil(10000) { !book.connectionBusy }
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val scanner = ui.runOnIdle {
            book.modelTransport = ModelTransport { _,_,_ ->
                calls.incrementAndGet()
                throw AssertionError("Offline photo was sent to a provider")
            }
            assertNull(book.scanConnection)
            book.open(Panel.MealScan, scanFixture())
            requireNotNull(book.scanner)
        }
        tag("scanOffline").assertIsSelected()
        ui.waitUntil(45000) { scanner.localResult != null || scanner.localFailure }
        assertFalse(scanner.localFailure)
        assertTrue(requireNotNull(scanner.localResult).options.isNotEmpty())
        tag("scanCloud").performScrollTo().performClick()
        tag("scanConsent").assertExists()
        tag("scanOffline").performScrollTo().performClick()
        val catalog = kotlinx.coroutines.runBlocking { FoodLibrary.get(book) }
        val foods = catalog.dishMatches("Idli", "", scanner.row.day, scanner.row.group)
        assertEquals("Idli", foods.single().label)
        val biryanis = catalog.dishMatches("Hyderabadi biryani", "", scanner.row.day, scanner.row.group)
        assertEquals(listOf("Chicken biryani","Meat biryani","Vegetable biryani").toSet(), biryanis.map { it.label }.toSet())
        assertTrue(catalog.dishMatches("Palak paneer", "", scanner.row.day, scanner.row.group).isNotEmpty())
        ui.runOnIdle {
            scanner.localResult = LocalScanResult(listOf(DishOption("Idli", foods)),false)
            scanner.localChoice = 0
        }
        tag("localServing0").performScrollTo().performClick()
        waitScreen("scanReview")
        tag("scanTotal").assertTextEquals("64")
        tag("scanIngredient0").performScrollTo().performClick()
        tag("scanAmount").performTextReplacement("100")
        tag("scanAmount").performImeAction()
        tag("saveScanPortion").assertIsDisplayed().performClick()
        tag("scanTotal").assertTextEquals("128")
        ui.runOnIdle {
            assertTrue(book.dayRows.isEmpty())
            assertEquals(0,calls.get())
            assertTrue(scanner.entry().source.startsWith("Offline scan"))
            assertEquals(100.0,scanner.entry().grams,0.001)
            scanner.close()
        }
    }

    @Test
    fun offlineScannerHandlesUncertainAndCloudOutage() {
        fresh()
        ui.waitUntil(10000){ !book.connectionBusy }
        val labels = listOf("__background__","/m/123","Idli","Samosa")
        assertTrue(OfflineFood.rank(labels,floatArrayOf(.9f,.07f,.01f,.02f)).isEmpty())
        assertEquals("Idli", OfflineFood.rank(labels,floatArrayOf(.1f,.1f,.6f,.2f)).first().label)
        var calls = 0
        val scanner = ui.runOnIdle {
            book.connect(ModelSession(Provider.Gemini,Provider.Gemini.endpoint,"gemini-3.5-flash-lite","fixture"))
            book.modelTransport = ModelTransport { _,_,_ -> calls++; throw java.net.UnknownHostException() }
            book.open(Panel.MealScan,scanFixture())
            requireNotNull(book.scanner).also { it.localResult = LocalScanResult(emptyList(),true) }
        }
        text("No clear match").assertExists()
        tag("scanCloud").performScrollTo().performClick()
        assertEquals(0,calls)
        tag("scanConsent").performScrollTo().performClick()
        waitScreen("scanFallback")
        tag("scanFallback").performScrollTo().performClick()
        tag("scanOffline").assertIsSelected()
        open("Search foods")
        tag("scanSearch").performTextReplacement("samosa")
        ui.waitUntil(20000){ ui.onAllNodesWithText("Samosa").fetchSemanticsNodes().isNotEmpty() }
        text("Samosa").performClick()
        waitScreen("scanReview")
        tag("scanTotal").assertTextEquals("310")
        ui.runOnIdle {
            assertEquals(1,calls)
            assertTrue(book.dayRows.isEmpty())
            assertTrue(scanner.localReview)
            scanner.close()
        }
    }

    @Test
    fun scanRejectsMalformedMeals(){
        val fenced="\u0060\u0060\u0060"
        assertEquals(4,MealVision.parse(fenced+"json"+sampleDetection+fenced).foods.size)
        for(bad in listOf("{}",sampleDetection.dropLast(1),sampleDetection+"{}",sampleDetection.replace("250","-1"),
            sampleDetection.replace("160","0"),sampleDetection.replace("250","1e300"),sampleDetection.replace("250","null"),
            sampleDetection.replace("250","9999999"),sampleDetection.replace("250","\"250\""),"""{"items":[]}""")){
            assertTrue(runCatching{MealVision.parse(bad)}.isFailure)
        }
        val malformedPin=sampleDetection.replace("0.34","5.0")
        assertNull(MealVision.parse(malformedPin).foods[0].pin)
    }

    @Test
    fun collageEditorAndTotals() {
        sharingExamples("What I Ate Today")
        cardReady()
        ui.onNodeWithContentDescription("Mosaic, My day, 1,800 kcal").assertExists()
        snapshot("01-Collage")
        text("Meals").performClick()
        ui.onNodeWithContentDescription("Move Blueberry oats up").performClick()
        text("Chickpea salad").performClick()
        open("Done")
        cardReady()
        ui.onNodeWithContentDescription("Mosaic, My day, 1,260 kcal").assertExists()
        text("Stack").performClick()
        tag("formatPortrait").performClick()
        cardReady()
        text("Details").performClick()
        tag("collageTitle").performTextReplacement("Two meals")
        open("Show macros")
        open("Done")
        text("Filmstrip").performClick()
        tag("formatSquare").performClick()
        cardReady()
        ui.onNodeWithContentDescription("Filmstrip, Two meals, 1,260 kcal").assertExists()
        assertGalleryExport("saveCard", 1080, false)
        tag("collagePreview").performClick()
        ui.onNodeWithContentDescription("Close image").performClick()
        ui.onNodeWithContentDescription("More sharing options").performClick()
        text("Nutrition stickers").performClick()
        tag("copySticker").assertExists()
        ui.runOnIdle { assertEquals(1800.0, book.dayRows.value(Metric.Energy), 0.01) }
    }

    @Test
    fun nutritionStickerEditor() {
        sharingExamples("Nutrition stickers")
        fun ready() {
            ui.waitUntil(15000) { ui.onAllNodes(hasTestTag("copySticker") and isEnabled()).fetchSemanticsNodes().size == 1 }
        }
        ready()
        ui.onNodeWithContentDescription("Pop, Blueberry oats, 420 kcal").assertExists()
        snapshot("02-Stickers")
        tag("stickerPreview").performTouchInput { swipeUp() }
        for (style in StickerStyle.entries.drop(1)) {
            text(style.name).performClick()
            ready()
            ui.onNodeWithContentDescription(style.name + ", Blueberry oats, 420 kcal").assertExists()
        }
        text("Customize").performClick()
        open("Salmon poke bowl")
        open("Show Nouri")
        open("Show macros")
        open("Dark ink")
        open("Done")
        ready()
        ui.onNodeWithContentDescription("Ticket, Salmon poke bowl, 840 kcal").assertExists()
        ui.onNodeWithContentDescription("More sharing options").performClick()
        text("Share photo with sticker").assertIsEnabled()
        assertGalleryExport("saveStickerOnly", 580, true)
        ui.onNodeWithContentDescription("More sharing options").performClick()
        text("What I Ate Today").performClick()
        cardReady()
    }

    @Test
    fun photoDownloadKeepsStickerPlacement() {
        loadWeek()
        tag("diary").performScrollToNode(hasText("Nutrition stickers"))
        text("Nutrition stickers").performClick()
        ui.waitUntil(15000) {
            ui.onAllNodes(hasTestTag("saveStickerPhoto") and isEnabled()).fetchSemanticsNodes().size == 1
        }
        val canvas = tag("stickerPreview").fetchSemanticsNode().boundsInRoot
        val before = tag("stickerArt").fetchSemanticsNode().boundsInRoot
        // Shrink and drag into the upper left, like the placement in the reported download.
        tag("stickerPreview").performTouchInput {
            pinch(
                start0 = center - Offset(width * .34f, 0f), end0 = center - Offset(width * .222f, 0f),
                start1 = center + Offset(width * .34f, 0f), end1 = center + Offset(width * .222f, 0f),
            )
        }
        tag("stickerPreview").performTouchInput {
            swipe(Offset(width * .64f, height * .84f), Offset(width * .10f, height * .05f))
        }
        val bounds = tag("stickerArt").fetchSemanticsNode().boundsInRoot
        snapshot("Sticker-Editor")
        assertTrue("Resize $before to $bounds", bounds.width < before.width)
        assertTrue(bounds.top < canvas.top + canvas.height * .1f)
        assertTrue(bounds.left < canvas.left + canvas.width * .1f)
        val height = (1080 * canvas.height / canvas.width).roundToInt()
        assertGalleryExport("saveStickerPhoto", height, false) { saved ->
            // The mint chip should land where it was drawn, even after pinch and pan.
            val x = ((bounds.left - canvas.left + .082f * bounds.width) * 1080 / canvas.width).roundToInt()
            val y = ((bounds.top - canvas.top + .875f * bounds.height) * height / canvas.height).roundToInt()
            assertEquals(0xff98f3d2.toInt(), saved.getPixel(x, y))
            val photo = saved.getPixel(540, height * 3 / 4)
            assertEquals(255, android.graphics.Color.alpha(photo))
            assertNotEquals(photo, saved.getPixel(70, height * 3 / 4))
            if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("design") == "true") {
                saved.writeStory(File(ui.activity.cacheDir, "Sticker-Download.png").outputStream())
            }
        }
    }

    @Test
    fun noPhotoStillSavesTransparentSticker() {
        sample()
        ui.runOnIdle { book.open(Panel.Stickers, book.dayRows.first { it.kind == Kind.Meal }) }
        ui.waitUntil(15000) {
            ui.onAllNodes(hasTestTag("saveSticker") and isEnabled()).fetchSemanticsNodes().size == 1
        }
        tag("saveStickerPhoto").assertDoesNotExist()
        assertGalleryExport("saveSticker", 646, true)
    }

    @Test
    fun launchAndShareBranding() {
        val ctx = ui.activity
        val recording = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("design") == "true"
        fun record(name: String, bitmap: android.graphics.Bitmap) {
            if (recording) bitmap.writeStory(File(ctx.cacheDir, "$name.png").outputStream())
        }
        fun icon(drawable: android.graphics.drawable.Drawable, name: String) {
            val bitmap = android.graphics.Bitmap.createBitmap(1024, 1024, android.graphics.Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, 1024, 1024)
            drawable.draw(android.graphics.Canvas(bitmap))
            var blue = 0
            var white = 0
            for (y in 0 until 1024 step 16) for (x in 0 until 1024 step 16) {
                val pixel = bitmap.getPixel(x, y)
                if (pixel == android.graphics.Color.WHITE) white++
                if (android.graphics.Color.red(pixel) < 20 && android.graphics.Color.blue(pixel) > 190) blue++
            }
            assertTrue("$name needs an ocean blue background", blue > 1500)
            assertTrue("$name needs the white fork", white > 400)
            record(name, bitmap)
            bitmap.recycle()
        }
        val launcher = ctx.packageManager.getApplicationIcon(ctx.packageName)
        assertTrue(launcher is android.graphics.drawable.AdaptiveIconDrawable)
        icon(launcher, "Launcher")
        icon(requireNotNull(ctx.getDrawable(R.drawable.mark)), "Nouri")
        val splash = ctx.getDrawable(R.drawable.nouri_open) as android.graphics.drawable.AnimatedVectorDrawable
        ui.runOnIdle {
            splash.start()
            splash.stop()
        }
        val meal = Entry(Kind.Meal, java.time.LocalDate.now(), "Oats", nutrients = listOf(420.0, 24.0, 58.0, 10.0))
        val p = Profile()
        val data = cardDetails(listOf(meal), meal.day, p, null, "My day", false, true, false)
        val artist = StoryArtist(ctx)
        val sticker = StickerArtist(ctx)
        for (layout in MealLayout.entries) {
            val meals = List(6) { CollageTile("Oats", "420 kcal", null) }
            val branded = artist.collage(CardSize.Square, layout, meals, data, CollageOptions())
            val plain = artist.collage(CardSize.Square, layout, meals, data, CollageOptions(brand = false))
            assertFalse(branded.sameAs(plain))
            record("Logo-${layout.name}", branded)
            branded.recycle()
            plain.recycle()
        }
        for (style in StickerStyle.entries) {
            val branded = sticker.render(style, data, true, false)
            val plain = sticker.render(style, data, false, false)
            assertFalse(branded.sameAs(plain))
            record("Logo-${style.name}", branded)
            branded.recycle()
            plain.recycle()
        }
        for (night in listOf(true, false)) {
            val day = renderDay(ctx, listOf(meal), meal.day, p, night)
            record(if (night) "Daily-Dark" else "Daily-Light", day)
            day.recycle()
        }
    }

    @Test
    fun collageAndStickerPngs() {
        val ctx = ui.activity
        val day = java.time.LocalDate.now()
        val meal = Entry(Kind.Meal, day, "Oats", nutrients = listOf(420.0, 24.0, 58.0, 10.0))
        val totals = cardDetails(listOf(meal, Entry(Kind.Meal, day, "Missing")), day, Profile(), null, "Today", false, true, false)
        assertEquals("420+", totals.energy)
        val card = StoryArtist(ctx)
        for (layout in MealLayout.entries) {
            for (count in 1..6) {
                val frames = mealFrames(layout, count)
                assertEquals(count, frames.size)
                assertEquals(1.0, frames.sumOf { (it.width() * it.height()).toDouble() }, .0001)
                frames.forEachIndexed { i, rect ->
                    assertTrue(frames.take(i).none { android.graphics.RectF.intersects(it, rect) })
                }
            }
            for (size in CardSize.entries) {
                val image = card.collage(size, layout, List(6) { CollageTile("Oats", "420 kcal", null) }, totals, CollageOptions())
                assertEquals(size.height, image.height)
                assertEquals(1080, image.width)
                assertEquals(255, android.graphics.Color.alpha(image.getPixel(525, 10)))
                image.recycle()
            }
        }
        val artist = StickerArtist(ctx)
        for (style in StickerStyle.entries) {
            for (joules in listOf(false, true)) {
                val data = cardDetails(emptyList(), day, Profile(joules = joules), meal, "", false, !joules, false)
                assertEquals(if (joules) "kJ" else "kcal", data.unit)
                val png = artist.render(style, data, !joules, joules)
                val uri = ctx.prepareStory(png)
                val clip = ctx.stickerClip(uri)
                assertTrue(clip.description.hasMimeType("image/png"))
                val decoded = ctx.contentResolver.openInputStream(clip.getItemAt(0).uri!!).use { android.graphics.BitmapFactory.decodeStream(it) }
                assertEquals(1080, decoded.width)
                assertEquals(0, android.graphics.Color.alpha(decoded.getPixel(0, 0)))
                assertTrue(decoded.hasAlpha())
                assertTrue((0 until decoded.height step 12).any { y ->
                    (0 until decoded.width step 12).any { x -> android.graphics.Color.alpha(decoded.getPixel(x, y)) == 255 }
                })
                decoded.recycle()
                png.recycle()
            }
        }
    }

    @Test
    fun storyEditorAndSave() {
        loadWeek()
        text("Salmon poke bowl").performClick()
        ui.onNodeWithContentDescription("Share meal").performClick()
        cardReady()
        ui.waitUntil(15000) { ui.onAllNodesWithTag("sampleReceipt", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        snapshot("01-Share")
        tag("templateReceipt").performClick()
        text("Details").performClick()
        tag("storyTitle").performTextReplacement("Poke lunch")
        text("List ingredients").performScrollTo().performClick()
        open("Done")
        cardReady()
        tag("formatSquare").performClick()
        cardReady()
        tag("templateReceipt").assertIsSelected()
        tag("formatSquare").assertIsSelected()
        snapshot("02-Receipt")
        assertGalleryExport("saveCard", 1080, false)
        val ctx = ui.activity
        if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("design") == "true" &&
            ctx.packageManager.getLaunchIntentForPackage("com.instagram.android") == null) {
            tag("shareInstagram").performClick()
            ui.waitUntil(15000) { ui.onAllNodesWithText("Share to Instagram").fetchSemanticsNodes().isNotEmpty() }
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
                .sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)
            ui.waitUntil(5000) { ui.onAllNodesWithText("Share to Instagram").fetchSemanticsNodes().isEmpty() }
        }
        text("Photo").performClick()
        open("Use illustration")
        tag("templateOrbit").performClick()
        cardReady()
        text("Crop").assertIsNotEnabled()
        ui.onNodeWithContentDescription("More sharing options").performClick()
        text("Share text or meal link").performClick()
        text("Share meal link").assertExists()
        ui.runOnIdle {
            assertTrue(book.entries.any { it.label == "Salmon poke bowl" })
            assertFalse(book.entries.any { it.label == "Poke lunch" })
        }
    }

    @Test
    fun dailyStoryAndMealShortcut() {
        loadWeek()
        text("Salmon poke bowl").performTouchInput { longClick() }
        cardReady()
        text("Crop").performClick()
        tag("cropZoom").performSemanticsAction(SemanticsActions.SetProgress) { it(.4f) }
        text("Done").performClick()
        cardReady()
        ui.onNodeWithContentDescription("Close preview").performClick()
        tag("diary").performScrollToNode(hasText("Share day"))
        text("Share day").performClick()
        cardReady()
        tag("templateEditorial").performClick()
        tag("formatPortrait").performClick()
        cardReady()
        ui.onNodeWithContentDescription("1,260 kcal", substring = true).assertExists()
        ui.waitUntil(10000) { ui.onAllNodesWithTag("sampleOrbit", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        snapshot("03-Day")
        ui.onNodeWithContentDescription("More sharing options").performClick()
        text("Classic daily card").performClick()
        text("Story templates").performScrollTo().performClick()
        cardReady()
    }

    @Test
    fun socialCardExports() {
        loadWeek()
        val ctx = ui.activity
        val meal = ui.runOnIdle { book.dayRows.first { it.label == "Salmon poke bowl" } }
        val photo = requireNotNull(readPhoto(Archive(ctx).images.resolve(meal.photo), 2160))
        val day = meal.day
        val profile = Profile(name = "Private", endpoint = "https://example.org")
        val details = cardDetails(emptyList(), day, profile, meal.copy(note = "Do not share"), meal.label, false, true, true)
        assertEquals("840", details.energy)
        assertFalse(details.toString().contains("Private"))
        assertFalse(details.toString().contains("Do not share"))
        assertFalse(details.toString().contains("example.org"))
        val art = StoryArtist(ctx)
        val recording = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("design") == "true"
        for (format in CardSize.entries) {
            for (style in CardStyle.entries) {
                val source = if (style == CardStyle.Orbit && format == CardSize.Square) null else photo
                val card = art.render(style, CardDesign(details, format, CardCrop(), source))
                assertEquals(1080, card.width)
                assertEquals(format.height, card.height)
                if (recording) card.writeStory(File(ctx.cacheDir, "${style.name}-${format.name}.png").outputStream())
                if (format == CardSize.Story && style == CardStyle.Spotlight) {
                    val uri = ctx.prepareStory(card)
                    assertEquals("content", uri.scheme)
                    val copy = ctx.contentResolver.openInputStream(uri)!!.use { android.graphics.BitmapFactory.decodeStream(it)!! }
                    assertTrue(card.sameAs(copy))
                    copy.recycle()
                    val picked = ctx.readStoryPhoto(uri)
                    assertEquals(card.width, picked.width)
                    assertEquals(card.height, picked.height)
                    picked.recycle()
                    val general = storyShareIntent(uri)
                    assertEquals(android.content.Intent.ACTION_SEND, general.action)
                    assertEquals("image/png", general.type)
                    assertEquals(uri, general.clipData!!.getItemAt(0).uri)
                    assertNull(general.getStringExtra(android.content.Intent.EXTRA_TEXT))
                    assertEquals(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION, general.flags)
                    val ig = storyShareIntent(uri, true)
                    assertEquals("com.instagram.android", ig.`package`)
                    assertEquals(android.content.Intent.ACTION_SEND, ig.action)
                    val direct = storyShareIntent(uri, true, "123456789")
                    assertEquals("com.instagram.share.ADD_TO_STORY", direct.action)
                    assertEquals(uri, direct.data)
                    assertEquals("123456789", direct.getStringExtra("source_application"))
                }
                card.recycle()
            }
        }
        photo.recycle()
        val missing = meal.copy(nutrients = emptyList(), known = emptySet())
        val noStats = cardDetails(emptyList(), day, profile, missing, "Food", false, false, false)
        assertEquals("—", noStats.energy)
        assertTrue(noStats.macros.isEmpty() && noStats.lines.isEmpty())
        val daily = cardDetails(listOf(meal, missing), day, profile.copy(joules = true), null, "Day", false, true, false)
        assertEquals("kJ", daily.unit)
        assertTrue(daily.energy.endsWith("+"))
    }

    @Test
    fun latestSearchWins() {
        fresh()
        tag("logFood").performClick()
        tag("foodSearch").performClick()
        listOf("2 bananas", "rice", "ban", "150 g rice", "2 bananas").forEach {
            tag("foodSearch").performTextReplacement(it)
        }
        ui.waitUntil(15000) { ui.onAllNodesWithText("210").fetchSemanticsNodes().isNotEmpty() }
        tag("bestAdd").performClick()
        ui.runOnIdle {
            val row = book.dayRows.single()
            assertEquals(236.0, row.grams, .0001)
            assertEquals(210.04, row.nutrient(Metric.Energy), .0001)
        }
    }

    @Test
    fun quantitySearchAndDiary() {
        fresh()
        snapshot("Empty")
        tag("logFood").performClick()
        tag("foodSearch").performClick()
        tag("foodSearch").performTextReplacement("2 bananas")
        ui.waitUntil(20000) { ui.onAllNodesWithText("210").fetchSemanticsNodes().isNotEmpty() }
        snapshot("Typing")
        tag("bestAdd").assertIsDisplayed().performClick()
        ui.runOnIdle {
            val row=book.dayRows.single()
            assertEquals(236.0,row.grams,.0001)
            assertEquals(210.04,row.nutrient(Metric.Energy),.0001)
            assertEquals(2.0,row.amount,.001)
        }
        text("Undo").performClick()
        tag("foodSearch").performTextReplacement("150 g rice")
        ui.waitUntil(10000) { ui.onAllNodesWithText("Steamed rice").fetchSemanticsNodes().isNotEmpty() }
        text("194").assertExists()
        tag("foodSearch").performImeAction()
        ui.waitForIdle()
        tag("bestPortion").performClick()
        tag("portionValue0").assertTextEquals("150")
        snapshot("Grams")
        tag("portionUnit0").performClick()
        ui.onNode(hasText("Servings") and hasAnyAncestor(isPopup())).performClick()
        tag("portionValue0").performTextReplacement("2")
        text("316 g total").assertExists()
        tag("portionUnit0").performClick()
        ui.onNode(hasText("Grams") and hasAnyAncestor(isPopup())).performClick()
        tag("portionValue0").assertTextEquals("316")
        tag("portionValue0").performTextReplacement("0")
        tag("addPortion").assertIsNotEnabled()
        tag("portionValue0").performTextReplacement("125")
        tag("addPortion").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        ui.runOnIdle {
            val row=Archive(ui.activity).read().entries.single()
            assertEquals(125.0,row.grams,.0001)
            assertEquals(161.25,row.nutrient(Metric.Energy),.001)
            assertEquals(125.0/158,row.amount,.0001)
            book.done()
        }
        tag("tab1").performClick()
        text("Calories").performClick()
        tag("weekBar6").performClick()
        tag("selectedDay").performScrollTo().assertExists()
        text("Steamed rice").assertIsDisplayed()
        tag("tab0").performClick()
        tag("waterPlus").performClick()
        tag("diary").performScrollToNode(hasTestTag("otherEntries"))
        tag("otherEntries").performClick()
        tag("diary").performScrollToNode(hasTestTag("logWater"))
        tag("logWater").assertIsDisplayed()
    }

    @Test
    fun largeTypeFoodSearch() {
        loadWeek()
        ui.runOnIdle {
            val store=book
            store.configure(store.profile.copy(style="Light",accent=4,reducedMotion=true))
        }
        ui.waitForIdle()
        ui.runOnIdle {
            val store=book
            ui.activity.setContent {
                val pixels=LocalDensity.current.density
                CompositionLocalProvider(LocalJournal provides store,LocalDensity provides Density(pixels,1.3f)) {
                    Prism { PlatformActions { NouriApp() } }
                }
            }
        }
        tag("logFood").performClick()
        tag("foodSearch").performTextReplacement("Chicken biryani")
        ui.waitUntil(20000) { ui.onAllNodesWithTag("bestAdd").fetchSemanticsNodes().isNotEmpty() }
        tag("foodSearch").performImeAction()
        tag("bestAdd").performScrollTo().assertIsDisplayed()
        snapshot("LargeText")
        tag("bestAdd").performClick()
        text("Undo").performClick()
        ui.runOnIdle { assertFalse(book.dayRows.any {it.label=="Chicken biryani"}) }
    }

    @Test
    fun sixScreens() {
        loadWeek()
        ui.runOnIdle {
            val a = book.dayRows.first { it.label == "Blueberry oats" }
            val d = book.today.minusDays(1)
            book.commit(listOf(a.fresh(d).copy(started=a.started-86400000L),
                Entry(Kind.Meal,d,"Masala chai",1.0,listOf(90.0,3.0,13.0,3.0),"Breakfast",
                    started=a.started-86400000L+100)))
        }
        snapshot("Overview")
        tag("tab1").performClick()
        ui.onNodeWithText("WEEKLY INSIGHT",substring=true).assertExists()
        snapshot("Weekly")
        tag("weekBar6").performClick()
        text("Week").assertExists()
        tag("selectedDay").assertIsDisplayed()
        snapshot("DayDetails")
        text("Water").performClick()
        tag("tab0").performClick()
        tag("logFood").performClick()
        tag("mealGroup").performClick()
        ui.onNode(hasText("Breakfast") and hasAnyAncestor(isPopup())).performClick()
        ui.waitUntil(20000) { ui.onAllNodesWithTag("bestAdd").fetchSemanticsNodes().isNotEmpty() }
        ui.onNode(hasTestTag("bestPortion") and hasText("Blueberry oats")).assertExists()
        snapshot("FindFood")
        tag("foodSearch").performTextReplacement("banana")
        ui.waitUntil(15000) { ui.onAllNodesWithText("Banana").fetchSemanticsNodes().isNotEmpty() }
        text("105").assertExists()
        tag("foodSearch").performImeAction()
        ui.waitForIdle()
        ui.activity.runOnUiThread { ui.activity.currentFocus?.let { v ->
            androidx.core.view.WindowCompat.getInsetsController(ui.activity.window, v).hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        } }
        snapshot("Search")
        tag("bestAdd").performClick()
        ui.runOnIdle {
            val banana=book.dayRows.first { it.label=="Banana" }
            assertEquals(118.0,banana.grams,.01)
            assertEquals(105.02,banana.nutrient(Metric.Energy),.001)
            assertEquals("Breakfast",banana.group)
        }
        text("Undo").performClick()
        ui.runOnIdle { assertFalse(book.dayRows.any { it.label=="Banana" }) }
        for ((term,result) in listOf("dosai" to "Masala dosa","biriyani" to "Chicken biryani","pazham pori" to "Pazham pori")) {
            tag("foodSearch").performTextReplacement(term)
            ui.waitUntil(5000) { ui.onAllNodesWithText(result).fetchSemanticsNodes().isNotEmpty() }
        }
        ui.runOnIdle {book.open(Panel.Food,book.newMeal().copy(group="Breakfast"),"repeat")}
        snapshot("Quick")
        tag("repeatNow").performClick()
        ui.runOnIdle {
            assertEquals(1770.0,Archive(ui.activity).read().entries.filter { it.day==book.today }.value(Metric.Energy),.001)
        }
        text("Undo").performClick()
        ui.runOnIdle { assertEquals(1260.0,book.dayRows.value(Metric.Energy),.001) }
        tag("repeatPortions").performClick()
        ui.onNodeWithContentDescription("Less Masala chai").performClick()
        snapshot("Portion")
        text("Add to breakfast · 465 kcal").performClick()
        ui.runOnIdle { assertEquals(1725.0,book.dayRows.value(Metric.Energy),.001) }
        text("Undo").performClick()
        ui.onNodeWithContentDescription("Save meal").performClick()
        ui.runOnIdle {
            val pairs=Archive(ui.activity).read().entries.filter {it.kind==Kind.Favorite && it.bundle.isNotBlank()}
            assertEquals(2,pairs.size)
            assertEquals(pairs.first().bundle,pairs.last().bundle)
            book.notice=null
            book.open(Panel.EditMeal,book.newMeal().copy(label="Masala dosa",group="Breakfast"),"simple")
        }
        tag("inputCalories per serving").performTextReplacement("320")
        tag("saveFavorite").performClick()
        ui.activity.runOnUiThread { ui.activity.currentFocus?.let { v ->
            androidx.core.view.WindowCompat.getInsetsController(ui.activity.window, v).hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        } }
        snapshot("Manual")
        tag("saveMeal").performClick()
        ui.runOnIdle {
            assertTrue(book.entries.any {it.kind==Kind.Favorite && it.label=="Masala dosa"})
            assertTrue(book.dayRows.observation(Metric.Protein).partial)
        }
        text("Undo").performClick()
        ui.runOnIdle {
            assertFalse(book.entries.any {it.label=="Masala dosa"})
            book.open(Panel.Personalize)
        }
        text("Build a protein habit").performClick()
        snapshot("Preferences")
        tag("Cuisine").performClick()
        text("South Indian").performClick()
        text("Save preferences").performScrollTo().performClick()
        ui.runOnIdle {
            val stored=Archive(ui.activity).read().profile
            assertEquals("South Indian",stored.cuisine)
            assertTrue(stored.personalized)
        }
    }

    private fun startPlan(profile: Profile = Profile(), welcome: Boolean = true) {
        fresh()
        ui.runOnIdle {
            book.configure(profile)
            book.open(Panel.Onboarding, text = if (welcome) "welcome" else "")
        }
    }

    private fun planNext() {
        tag("planNext").assertIsEnabled().performClick()
        ui.waitForIdle()
    }

    @Test
    fun planAtNineteen() {
        startPlan(Profile(reducedMotion = true))
        planNext()
        open("Lose weight")
        planNext()
        tag("planAgeInput").performTextReplacement("18")
        tag("planNext").assertIsNotEnabled()
        tag("planAgeInput").performTextReplacement("19")
        planNext()
        open("Female")
        planNext()
        planNext() // 170 cm
        planNext() // 70 kg
        text("Skip goal weight").performClick()
        open("Lightly active")
        planNext()
        open("Gentle")
        planNext()
        planNext()
        planNext()
        text("2,260").assertIsDisplayed()
        planNext()
        val saved = book.archive.read().profile
        assertEquals(19, saved.plan?.age)
        assertEquals(2260.0, saved.goal(Metric.Energy), .001)
        assertEquals(113.0, saved.goal(Metric.Protein), .001)
        assertEquals(283.0, saved.goal(Metric.Carbs), .001)
        assertEquals(75.0, saved.goal(Metric.Fat), .001)
        assertEquals(1750.0, saved.goal(Metric.Water), .001)
        tag("tab3").performClick()
        open("Personalized plan")
        planNext()
        tag("planAgeInput").assertTextContains("19")
    }

    @Test
    fun personalizedPlan() {
        startPlan()
        snapshot("Welcome")
        planNext()
        open("Lose weight")
        snapshot("Goal")
        planNext()
        tag("planAgeInput").performTextReplacement("17")
        tag("planNext").assertIsNotEnabled()
        tag("planAgeInput").performTextReplacement("30")
        planNext()
        open("Female")
        snapshot("Sex")
        planNext()
        text("ft / in").performClick()
        text("cm").performClick()
        snapshot("Height")
        planNext()
        tag("planRuler").performTouchInput { swipeLeft() }
        tag("planValue").performClick()
        tag("planNumber").performTextReplacement("70")
        text("Done").performClick()
        snapshot("Weight")
        planNext()
        tag("planNext").assertIsNotEnabled()
        tag("planValue").performClick()
        tag("planNumber").performTextReplacement("72")
        text("Done").performClick()
        tag("planNext").assertIsNotEnabled()
        tag("planValue").performClick()
        tag("planNumber").performTextReplacement("65")
        text("Done").performClick()
        planNext()
        open("Lightly active")
        snapshot("Activity")
        planNext()
        open("Gentle")
        planNext()
        tag("Cuisine").performClick()
        text("South Indian").performClick()
        tag("planFlags").performTextReplacement("soy, beef")
        planNext()
        open("I don’t drink enough")
        planNext()
        text("Your plan is ready").assertIsDisplayed()
        snapshot("Plan")
        assertFalse(book.profile.personalized)
        assertTrue(book.entries.isEmpty())
        open("Edit targets")
        tag("planEditEnergy").performScrollTo().performTextReplacement("15")
        tag("planNext").assertIsNotEnabled()
        tag("planEditEnergy").performTextReplacement("2125")
        planNext()
        ui.runOnIdle {
            val saved = book.archive.read()
            assertEquals(book.profile, saved.profile)
            assertEquals(2125.0, saved.profile.goal(Metric.Energy), .01)
            assertEquals(1750.0, saved.profile.goal(Metric.Water), .01)
            assertEquals(65.0, saved.profile.targetWeight, .01)
            assertEquals("South Indian", saved.profile.cuisine)
            assertEquals("soy, beef", saved.profile.allergies)
            assertEquals("Water goal", saved.profile.challenge)
            assertEquals(PlanGoal.Lose, saved.profile.plan?.goal)
            assertEquals(Kind.Weight, saved.entries.single().kind)
            assertEquals(70.0, saved.entries.single().amount, .001)
            assertNull(book.route)
        }
        snapshot("PlanToday")
        val storage = book.archive
        val uri = Uri.fromFile(File(ui.activity.cacheDir, "plan-round-trip.zip"))
        val saved = storage.read()
        storage.backup(uri, saved)
        assertEquals(saved, storage.unpack(uri))
        tag("tab3").performClick()
        open("Personalized plan")
        open("Forget saved answers")
        text("Forget answers").performClick()
        assertEquals(saved.copy(profile = saved.profile.copy(plan = null)), storage.read())
    }

    @Test
    fun manualPlanAndCancel() {
        val original = Profile(configured = true, targetWeight = 71.0, name = "Sam",
            style = "Light", reducedMotion = true, pounds = true, ounces = true)
        startPlan(original, false)
        open("Gain weight")
        snapshot("LightGoal")
        planNext()
        text("Continue without estimates").performClick()
        tag("planFood").assertExists()
        ui.onNodeWithContentDescription("Previous question").performClick()
        tag("planAge").assertExists()
        text("Cancel").performClick()
        assertEquals(original, book.archive.read().profile)
        startPlan(original)
        text("Skip").performClick()
        assertEquals(original.copy(personalized = true), book.archive.read().profile)
        startPlan(original, false)
        open("Just track my meals")
        planNext()
        tag("planFood").assertExists()
        planNext()
        planNext()
        planNext()
        assertEquals(original.copy(personalized = true), book.archive.read().profile)
        assertTrue(book.entries.isEmpty())
    }

    @Test
    fun backDoesNotSkipSetup() {
        fun back() {
            ui.runOnIdle { ui.activity.onBackPressedDispatcher.onBackPressed() }
            ui.waitForIdle()
        }
        val original = Profile(reducedMotion = true)
        startPlan(original)
        planNext()
        open("Maintain weight")
        planNext()
        tag("planAgeInput").performTextReplacement("29")
        back()
        tag("planGoal").assertExists()
        planNext()
        tag("planAgeInput").assertTextContains("29")
        back()
        back()
        text("Get started").assertIsDisplayed()
        ui.runOnIdle {
            assertFalse(ui.activity.onBackPressedDispatcher.hasEnabledCallbacks())
            assertEquals(original, book.archive.read().profile)
        }
        text("Skip").performClick()
        val skipped = original.copy(personalized = true)
        assertEquals(skipped, book.archive.read().profile)
        tag("tab3").performClick()
        open("Personalized plan")
        text("Get started").assertIsDisplayed()
        planNext()
        back()
        text("Get started").assertIsDisplayed()
        back()
        text("Personalized plan").assertExists()
        assertEquals(skipped, book.archive.read().profile)
    }

    @Test
    fun imperialPlanAndRevisit() {
        startPlan(Profile(style = "Light", pounds = true, ounces = true, reducedMotion = true), false)
        planNext()
        open("Gain weight")
        planNext()
        tag("planAgeInput").performTextReplacement("32")
        planNext()
        open("Male")
        planNext()
        tag("planValue").performClick()
        tag("planFeet").performTextReplacement("5")
        tag("planNumber").performTextReplacement("12")
        text("Done").assertIsNotEnabled()
        tag("planNumber").performTextReplacement("10")
        text("Done").performClick()
        snapshot("Imperial")
        planNext()
        tag("planValue").performClick()
        tag("planNumber").performTextReplacement("160")
        text("Done").performClick()
        planNext()
        text("Skip goal weight").performClick()
        open("Active")
        planNext()
        open("Steady")
        planNext()
        tag("Diet").performScrollTo().performClick()
        text("Vegetarian").performClick()
        snapshot("Food")
        planNext()
        planNext()
        snapshot("LightPlan")
        planNext()
        val saved = book.archive.read()
        assertEquals(177.8, saved.profile.plan!!.cm, .0001)
        assertEquals(PlanPace.Steady, saved.profile.plan.pace)
        assertTrue("chicken" in saved.profile.allergies)
        assertEquals(0.0, saved.profile.targetWeight, .0001)
        assertEquals(72.5748, saved.entries.single().amount, .001)
        tag("tab3").performClick()
        open("Personalized plan")
        repeat(5) { planNext() }
        text("Skip goal weight").performClick()
        repeat(5) { planNext() }
        assertEquals(saved, book.archive.read())
    }

    @Test
    fun accessibleJournalSetup() {
        startPlan(Profile(reducedMotion = true))
        ui.runOnIdle {
            val store = book
            ui.activity.setContent {
                val pixels = LocalDensity.current.density
                CompositionLocalProvider(LocalJournal provides store, LocalDensity provides Density(pixels, 1.45f)) {
                    Prism { NouriApp() }
                }
            }
        }
        tag("planNext").assertIsDisplayed()
        snapshot("LargeWelcome")
        planNext()
        open("Just track my meals")
        planNext()
        planNext()
        open("I forget to log")
        planNext()
        planNext()
        assertEquals(3, book.profile.targetDays)
        assertNull(book.profile.plan)
    }

    @Test
    fun quickLoggingAndTotals() {
        loadWeek()
        tag("pickDay").performClick()
        tag("week").assertIsDisplayed()
        tag("pickDay").performClick()
        tag("add").assertIsDisplayed()
        tag("repeatMeal").assertIsDisplayed()
        listOf("990", "82", "152", "36", "/ 140 g", "/ 250 g", "/ 77 g").forEach { text(it).assertIsDisplayed() }
        snapshot("01-Today")
        tag("details").performClick()
        text("Eaten").assertIsSelected()
        open("Left")
        text("Left").assertIsSelected()
        ui.onNodeWithContentDescription("Close").performClick()
        listOf("58", "98", "41").forEach { text(it).assertIsDisplayed() }
        ui.onAllNodesWithText("g left").assertCountEquals(3)
        tag("Protein").performTouchInput { longClick() }
        text("82").assertIsDisplayed()
        tag("repeatMeal").performClick()
        tag("mealGroup").performClick()
        text("Dinner").performClick()
        text("Log dinner").assertIsDisplayed()
        snapshot("02-Log-meal")
        tag("repeatNow").performClick()
        ui.runOnIdle {
            assertEquals(1885.0, book.dayRows.value(Metric.Energy), .01)
            assertEquals("Dinner", book.dayRows.first { it.label == "Avocado poke" }.group)
        }
        text("Undo").performClick()
        ui.onNodeWithContentDescription("Close").performClick()
        text("990").assertIsDisplayed()
        tag("logFood").performClick()
        open("Saved")
        text("Saved entries").assertExists()
        ui.runOnIdle { book.done() }
        tag("logFood").performClick()
        tag("foodSearch").performTextReplacement("oranges")
        text("Manual").performScrollTo().performClick()
        text("oranges").assertExists()
    }

    @Test
    fun modelReplyLayout() {
        fresh()
        val answer = """
            Hi! I see you've shared a photo of your **Amul Chocomini** (already logged in your diary). Here is a quick snapshot of where you stand today based on your logged data:

            ### **Totals vs. Goals**
            * **Calories:** 1,304 / 2,250 kcal *(946 kcal remaining)*
            * **Protein:** 82.5 / 140 g *(57.5 g remaining)*
            * **Carbs:** 156.8 / 250 g *(93.2 g remaining)*
            * **Fat:** 38.5 / 77 g *(38.5 g remaining)*
            * **Water:** 0.9 / 3 L *(2.1 L remaining)*
            * **Fiber:** Goal is 25 g *(not listed in your logged meal entries)*

            ### Next steps
            1. **Protein** — consider yogurt or a serving of lentils.
            2. **Hydration** — keep a glass of water nearby.
        """.trimIndent()
        val store = book
        val scale = androidx.compose.runtime.mutableFloatStateOf(1f)
        ui.runOnIdle {
            store.select(2)
            store.configure(store.profile.copy(style = "Dark", accent = 12))
            store.connect(ModelSession(Provider.Gemini, Provider.Gemini.endpoint, Provider.Gemini.models.first(), "fixture"))
            store.modelTransport = ModelTransport { _, _, _ -> error("Reading replies must stay local") }
            store.pendingReply = Entry(Kind.Chat, store.today, "How am I doing today?", note = answer.substringBefore("### Next"), source = "model")
            ui.activity.setContent {
                val screen = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
                CompositionLocalProvider(
                    LocalDensity provides Density(screen.width / 360f, scale.floatValue),
                    LocalJournal provides store,
                ) {
                    Prism {
                        val light = !dark
                        androidx.compose.runtime.SideEffect {
                            val window = ui.activity.window
                            androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
                                isAppearanceLightStatusBars = light
                                isAppearanceLightNavigationBars = light
                            }
                        }
                        PlatformActions { NouriApp() }
                    }
                }
            }
        }
        waitScreen("coachGoals")
        text("Totals vs. Goals").assertExists()
        ui.runOnIdle {
            store.saveCoachReply(store.pendingReply!!.copy(note = answer))
            store.pendingReply = null
        }
        text("946 kcal remaining").assertExists()
        text("156.8 / 250 g").assertExists()
        text("### **Totals vs. Goals**").assertDoesNotExist()
        ui.onNodeWithContentDescription("Answer options").performClick()
        text("Copy answer").assertIsDisplayed()
        text("Report AI content").performClick()
        text("Cancel").performClick()
        val scroll = ui.onNode(hasScrollAction() and hasAnyDescendant(hasTestTag("coachGoals")))
        fun align(node: SemanticsNodeInteraction) {
            val distance = node.fetchSemanticsNode().positionInRoot.y - scroll.fetchSemanticsNode().positionInRoot.y
            scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f,distance) }
            ui.waitForIdle()
        }
        align(text("Connected model"))
        snapshot("CoachReply")
        align(ui.onNodeWithText("Hi! I see", substring = true))
        snapshot("CoachSummary")
        align(text("Totals vs. Goals"))
        val tracks = listOf("Protein","Carbs","Fat","Water").map {
            ui.onNodeWithTag("goalTrack$it", useUnmergedTree = true).fetchSemanticsNode().size.width
        }
        assertTrue(tracks.first() > 0 && tracks.distinct().size == 1)
        snapshot("CoachTotals")
        ui.runOnIdle { store.configure(store.profile.copy(style = "Light", accent = 19)) }
        snapshot("CoachLight")
        ui.runOnIdle { scale.floatValue = 1.65f }
        align(text("Totals vs. Goals"))
        snapshot("CoachLarge")
        text("Next steps").performScrollTo().assertIsDisplayed()
        ui.runOnIdle {
            assertEquals(answer, Archive(ui.activity).read().entries.single { it.kind == Kind.Chat }.note)
            scale.floatValue = 1f
            store.configure(store.profile.copy(style = "Dark", accent = 19))
            store.connect(null)
        }
        ui.onNodeWithContentDescription("Coach actions").performClick()
        text("Chat history").performClick()
        tag("coachGoals").assertExists()
        snapshot("CoachHistory")
        open("View answer")
        tag("coachGoals").assertExists()
    }

    @Test
    fun coachAnswersAndHistory() {
        loadWeek()
        ui.runOnIdle { book.configure(book.profile.copy(accent = 5, name = "Alex")) }
        tag("tab2").performClick()
        text("How can I help, Alex?").assertIsDisplayed()
        text("990 kcal left").assertIsDisplayed()
        text("58 g protein left").assertIsDisplayed()
        text("Last workout").assertIsDisplayed()
        snapshot("Coach-Home")
        fun checkSuggestions() {
            val next = tag("coachFollowUps").fetchSemanticsNode()
            val composer = tag("coachComposer").fetchSemanticsNode()
            assertTrue("Suggestions obscured by input", next.positionInRoot.y + next.size.height <= composer.positionInRoot.y)
        }
        open("How much protein is left?")
        text("82 / 140 g").assertIsDisplayed()
        text("24 g").assertIsDisplayed()
        text("Blueberry oats").assertIsDisplayed()
        text("Salmon poke bowl").assertIsDisplayed()
        ui.runOnIdle { book.configure(book.profile.copy(accent = 11)) }
        checkSuggestions()
        snapshot("Coach-Protein")
        open("Water remaining")
        ui.runOnIdle { book.configure(book.profile.copy(accent = 1)) }
        text("Two glasses to go").assertIsDisplayed()
        text("6 of 8 glasses").assertIsDisplayed()
        checkSuggestions()
        snapshot("Coach-Water")
        tag("logCoachWater").performScrollTo().performClick()
        text("One glass to go").assertExists()
        tag("logCoachWater").performClick()
        text("Goal reached").assertExists()
        tag("undoCoachWater").performClick()
        text("One glass to go").assertExists()
        ui.runOnIdle {
            assertEquals(1750.0, Archive(ui.activity).read().entries.filter { it.day == book.today }.value(Metric.Water), .01)
        }
        open("All questions")
        open("How’s my day going?")
        text("990 kcal left").assertIsDisplayed()
        checkSuggestions()
        snapshot("Coach-Day")
        open("All questions")
        open("What did I log this week?")
        text("Your last 7 days").assertIsDisplayed()
        snapshot("Coach-Week")
        open("All questions")
        open("Weekly challenge")
        text("This week").assertIsDisplayed()
        snapshot("Coach-Challenge")
        open("All questions")
        open("Last workout")
        text("No workouts yet").assertIsDisplayed()
        ui.runOnIdle {
            val lifts = listOf("Bench press", "Shoulder press", "Dumbbell row").flatMap { move ->
                List(3) { Lift(move, reps = 8, done = true) }
            }
            book.commit(listOf(Entry(Kind.Workout, book.today.minusDays(1), "Upper body", amount = 45.0, lifts = lifts)))
        }
        text("Bench press").assertIsDisplayed()
        ui.onAllNodesWithText("3 sets").assertCountEquals(3)
        snapshot("Coach-Workout")
        ui.onNodeWithContentDescription("Coach actions").performClick()
        text("Chat history").performClick()
        text("Chat history").assertIsDisplayed()
        ui.runOnIdle { assertEquals(6, book.entries.count { it.kind == Kind.Chat }) }
        open("All questions")
        ui.onNodeWithContentDescription("Voice conversation").performClick()
        text("Tap to talk").assertIsDisplayed()
        snapshot("Coach-Voice")
        open("Type a question")
        input("Your question", "How much protein is left?")
        open("Ask offline")
        text("Read again").assertExists()
        text("Stop audio").assertExists()
        ui.onNodeWithContentDescription("Close voice").assertIsDisplayed().performClick()
        tag("coachInput").performTextReplacement("My streak")
        ui.onNodeWithContentDescription("Send").performClick()
        text("My streak").assertIsDisplayed()
        text("From your diary").assertIsDisplayed()
        ui.runOnIdle { assertEquals(8, book.entries.count { it.kind == Kind.Chat }) }
    }

    @Test
    fun oceanBlueDefaultAndSavedAccents() {
        val profile = Profile()
        assertEquals(20, swatches.distinct().size)
        assertEquals(androidx.compose.ui.graphics.Color(0xFF7FCCFF), swatches[profile.accent])
        val settings = profile.encode()
        settings.remove("accent")
        assertEquals(profile.accent, decodeProfile(settings).accent)
        for (index in listOf(-1, swatches.size)) {
            assertEquals(profile.accent, decodeProfile(settings.put("accent", index)).accent)
        }
        for (index in swatches.indices) {
            assertEquals(index, decodeProfile(profile.copy(accent = index).encode()).accent)
        }
    }

    @Test
    fun coachAppearance() {
        fresh()
        tag("tab2").performClick()
        assertEquals(20, swatches.size)
        for (style in listOf("Dark", "Light")) {
            for (index in swatches.indices) {
                ui.runOnIdle {
                    book.configure(book.profile.copy(style = style, accent = index, name = "Alex"))
                }
                val node = ui.onNodeWithContentDescription("Voice conversation").assertIsDisplayed().captureToImage()
                val pixels = node.toPixelMap()
                val actual = pixels[node.width / 2, node.height / 5]
                val expected = if (style == "Light") {
                    if (index == 19) androidx.compose.ui.graphics.Color(0xFF6542D6) else swatches[index].deep()
                } else {
                    // At (50%, 20%), 35% along the diagonal, the remaining white mix is 22% * 65%.
                    val accent = swatches[index]
                    fun channel(c: Float) = c + (1f - c) * .22f * .65f
                    androidx.compose.ui.graphics.Color(channel(accent.red), channel(accent.green), channel(accent.blue))
                }
                for ((a, e) in listOf(actual.red to expected.red, actual.green to expected.green, actual.blue to expected.blue))
                    assertEquals("Wrong button color at $style $index", e.toDouble(), a.toDouble(), .035)
                if (style == "Light" && index == 2 || style == "Dark" && index in listOf(0, 6, 19)) {
                    snapshot("Coach-$style-$index")
                }
            }
        }
    }

    @Test
    fun updatedModelsAndGroqConsent() {
        loadWeek()
        val requests = mutableListOf<String>()
        ui.runOnIdle {
            book.setProvider(ModelSession(Provider.Gemini,Provider.Gemini.endpoint,Provider.Gemini.models.first(),"dummy-scan"), false, false, true)
            book.modelTransport = ModelTransport { session, body, _ ->
                assertEquals(Provider.Groq, session.provider)
                assertFalse(body.has("response_format"))
                assertFalse(body.has("reasoning_effort"))
                assertFalse(body.has("max_tokens"))
                assertEquals("https://api.groq.com/openai/v1/chat/completions", session.endpoint)
                assertEquals("openai/gpt-oss-20b", body.getString("model"))
                requests.add(body.toString())
                "OK"
            }
            book.open(Panel.Assistant)
        }
        tag("providerGroq").performScrollTo().performClick()
        text("openai/gpt-oss-20b").assertExists()
        tag("apiKey").performTextReplacement("groq-fake")
        tag("testConnection").performScrollTo().performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithText("Verified").fetchSemanticsNodes().isNotEmpty() }
        tag("useSession").performScrollTo().performClick()
        assertEquals(Provider.Gemini, book.scanConnection?.provider)
        tag("tab2").performClick()
        open("How much water is left?")
        text("This Groq model accepts text only").assertExists()
        tag("sharePhotos").assertIsOff()
        tag("approveSend").performScrollTo().performClick()
        ui.waitUntil(5000) { book.entries.any { it.kind == Kind.Chat && it.source == "model" } }
        assertEquals(2, requests.size)
        assertFalse(requests.any { "image_url" in it || "groq-fake" in it })
        ui.onNodeWithContentDescription("Answer options").performClick()
        text("Report AI content").performClick()
        text("Cancel").performClick()
        val report = reportBody(false, "Unsafe advice")
        assertEquals(setOf("reason", "feature"), report.keys().asSequence().toSet())
        ui.runOnIdle {
            assertFalse(book.profile.encode().toString().contains("groq-fake"))
            book.forgetProvider(Provider.Groq)
            book.forgetProvider(Provider.Gemini)
        }
    }

    @Test
    fun geminiSavedConnections() {
        val endpoint = Provider.Gemini.endpoint
        val previous = org.json.JSONObject().put("provider", "Gemini").put("endpoint", endpoint)
            .put("model", "gemini-helium").put("token", "synthetic-test-key")
        val legacy = Connections.decode(previous.toString().toByteArray())
        assertEquals("gemini-3.5-flash-lite", legacy[ModelUse.Coach]?.model)
        assertSame(legacy[ModelUse.Scan], legacy[ModelUse.Coach])
        val paired = org.json.JSONObject().put("version", 2).put("coach", "").put("scan", "Gemini")
            .put("connections", org.json.JSONArray().put(previous))
        for (model in listOf("gemini-helium", "gemini-4-neon", "gemini-4-carbon", "gemini-flash-latest")) {
            previous.put("model", model)
            val loaded = Connections.decode(paired.toString().toByteArray())
            assertEquals("gemini-3.5-flash-lite", loaded[ModelUse.Scan]?.model)
            assertEquals("synthetic-test-key", loaded[ModelUse.Scan]?.token)
            assertNull(loaded[ModelUse.Coach])
            assertEquals("gemini-3.5-flash-lite", Connections.decode(loaded.encode())[ModelUse.Scan]?.model)
        }
        for (id in listOf("gemini-3.6-flash", "gemini-3.8-flash", "my-custom-model", "gemini-4-neon")) {
            val chosen = ModelSession(Provider.Gemini, endpoint, id, "fixture")
            val saved = Connections().with(chosen, true, false)
            assertEquals(id, Connections.decode(saved.encode())[ModelUse.Coach]?.model)
        }
        previous.put("provider", "Custom").put("model", "gemini-helium")
        assertEquals("gemini-helium", Connections.decode(previous.toString().toByteArray())[ModelUse.Coach]?.model)
    }

    @Test
    fun geminiAndOldModelChoices() {
        fresh()
        fun restored(endpoint: String, old: String) =
            decodeProfile(Profile(model = old, endpoint = endpoint).encode()).model
        assertEquals("gemini-3.5-flash-lite", restored(Provider.Gemini.endpoint, "gemini-2.5-flash"))
        assertEquals("gemini-3.5-flash-lite", restored(Provider.Gemini.endpoint, "gemini-2.5-pro"))
        assertEquals("gemini-3.5-flash-lite", restored(Provider.Gemini.endpoint, "gemini-helium"))
        assertEquals("gpt-6-luna", restored(Provider.OpenAI.endpoint, "gpt-4o-mini"))
        assertEquals("gpt-4.1", restored("https://example.org/v1/chat/completions", "gpt-4.1"))
        assertEquals("custom", restored(Provider.Gemini.endpoint, "custom"))
        val sent = mutableListOf<String>()
        ui.runOnIdle {
            book.modelTransport = ModelTransport { session, body, _ ->
                assertEquals(Provider.Gemini, session.provider)
                assertEquals(session.model, body.getString("model"))
                sent.add(body.getString("model"))
                assertFalse(body.toString().contains("key-test"))
                "OK"
            }
            book.open(Panel.Assistant)
        }
        tag("providerGemini").performScrollTo().performClick()
        text("gemini-3.5-flash-lite").assertExists()
        tag("geminiLimits").assertExists()
        snapshot("GeminiDefault")
        tag("apiKey").performTextReplacement("key-test")
        assertTrue(sent.isEmpty())
        tag("testConnection").performScrollTo().performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithText("Verified").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("gemini-3.5-flash-lite"), sent)
        tag("models").performScrollTo().performClick()
        text("gemini-helium").assertDoesNotExist()
        text("gemini-4-neon").assertDoesNotExist()
        text("gemini-4-carbon").assertDoesNotExist()
        text("gemini-3.6-flash").assertExists()
        text("gemini-3.8-flash").performClick()
        tag("testConnection").performScrollTo().performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithText("Verified").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(listOf("gemini-3.5-flash-lite", "gemini-3.8-flash"), sent)
        open("Stay offline")
    }

    @Test
    fun privacyIntentsAndSettings() {
        fresh()
        tag("tab3").performClick()
        open("Privacy policy")
        text("Nouri privacy policy").assertExists()
        // ActivityScenario tracks lifecycle callbacks by the launch intent. Both real
        // singleTop deliveries update Activity.intent, so restore the fixture for teardown.
        val activity = ui.activity
        val launcher = activity.intent
        try {
            for (action in listOf("android.intent.action.VIEW_PERMISSION_USAGE", "androidx.health.ACTION_SHOW_PERMISSIONS_RATIONALE")) {
                ui.runOnIdle {
                    book.done()
                    activity.startActivity(android.content.Intent(activity, MainActivity::class.java)
                        .setAction(action).addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
                }
                ui.waitUntil(5000) { book.route?.panel == Panel.Privacy }
                text("Nouri privacy policy").assertExists()
                text("Preview import").assertDoesNotExist()
                text("Retention and deletion").performScrollTo().assertIsDisplayed()
            }
        } finally {
            ui.runOnIdle { activity.intent = launcher }
        }
    }

    @Test
    fun backupPreflightPreservesExistingCopy() {
        fresh()
        val archive = Archive(ui.activity)
        val dest = File(ui.activity.cacheDir, "preflight-test.zip")
        val name = "${java.util.UUID.randomUUID()}.jpg"
        val image = File(archive.images, name)
        try {
            val uri = Uri.fromFile(dest)
            archive.backup(uri, Snapshot(Profile(), listOf(Entry(Kind.Water, amount = 250.0))))
            val good = dest.readBytes()
            java.io.RandomAccessFile(image, "rw").use { it.setLength(BackupLimits.ENTRY_BYTES + 1) }
            val invalid = Snapshot(Profile(), listOf(Entry(Kind.Photo, photo = name)))
            assertThrows(UserIssue::class.java) { archive.backup(uri, invalid) }
            assertArrayEquals(good, dest.readBytes())
            assertEquals(250.0, archive.unpack(uri).entries.single().amount, 0.0)
            image.delete()
            assertThrows(UserIssue::class.java) { archive.backup(uri, invalid) }
            assertArrayEquals(good, dest.readBytes())
        } finally {
            dest.delete()
            image.delete()
        }
    }

    @Test
    fun byokAndSelectiveConsent() {
        loadWeek()
        val requests = mutableListOf<String>()
        ui.runOnIdle {
            book.modelTransport = ModelTransport { _, body, _ ->
                requests.add(body.toString())
                "OK"
            }
        }
        tag("tab3").performClick()
        open("Coach access")
        snapshot("03-Coach-access")
        tag("providerOpenAI").performScrollTo().performClick()
        tag("testConnection").assertIsNotEnabled()
        tag("apiKey").performTextReplacement("demo-placeholder")
        tag("testConnection").performScrollTo().performClick()
        ui.waitUntil(5000) { ui.onAllNodesWithText("Verified").fetchSemanticsNodes().isNotEmpty() }
        text("Verified").assertExists()
        assertEquals(1, requests.size)
        assertFalse(requests.single().contains("Blueberry"))
        assertFalse(requests.single().contains("water", true))
        assertFalse(requests.single().contains("demo-placeholder"))
        snapshot("04-Connect")
        tag("useSession").performScrollTo().performClick()
        ui.runOnIdle { assertFalse(book.profile.encode().toString().contains("demo-placeholder")) }
        tag("tab2").performClick()
        open("How much water is left?")
        assertEquals(1, requests.size)
        tag("shareWater").assertIsOn()
        tag("shareMeals").assertIsOff()
        tag("sharePhotos").assertIsOff()
        snapshot("05-Review")
        tag("approveSend").performScrollTo().performClick()
        ui.waitUntil(5000) { book.entries.any { it.kind == Kind.Chat && it.source == "model" } }
        assertEquals(2, requests.size)
        assertTrue(requests.last().contains("1.5 L logged"))
        assertFalse(requests.last().contains("Blueberry"))
        assertFalse(requests.last().contains("image_url"))
        tag("coachInput").performTextReplacement("Meal totals?")
        ui.onNodeWithContentDescription("Send").performClick()
        tag("shareMeals").performScrollTo().performClick()
        tag("sharePhotos").performScrollTo().performClick()
        tag("approveSend").performScrollTo().performClick()
        ui.waitUntil(10000) { book.entries.count { it.kind == Kind.Chat } == 2 }
        assertTrue(requests.last().contains("Blueberry oats"))
        assertTrue(requests.last().contains("image_url"))
        assertFalse(requests.last().contains("1.5 L logged"))
        tag("coachInput").performTextReplacement("Water left?")
        ui.onNodeWithContentDescription("Send").performClick()
        open("Ask offline instead")
        assertEquals(3, requests.size)
        tag("coachProvider").performClick()
        text("Use offline coach").performClick()
        ui.runOnIdle {
            assertNull(book.connection)
            assertTrue(book.profile.endpoint.isBlank())
        }
    }

    @Test
    fun customEndpointAndFailedCheck() {
        fresh()
        ui.runOnIdle {
            book.modelTransport = ModelTransport { _, _, _ -> throw UserIssue("Rejected key") }
            book.open(Panel.Assistant)
        }
        tag("providerCustom").performScrollTo().performClick()
        input("Model name", "test")
        input("Full HTTPS endpoint", "http://example.org/v1/chat/completions")
        tag("useSession").assertIsNotEnabled()
        input("Full HTTPS endpoint", "https://example.org/v1/chat/completions")
        tag("apiKey").performTextReplacement("test-only")
        tag("testConnection").performScrollTo().performClick()
        text("Rejected key").assertExists()
        text("Verified").assertDoesNotExist()
        input("Full HTTPS endpoint", "https://other.example.org/v1/chat/completions")
        text("Paste API key").assertExists()
        open("Stay offline")
        ui.runOnIdle { assertNull(book.connection) }
    }

    @Test
    fun mockupDayAndPortionEdit() {
        fresh()
        if (ui.onAllNodesWithText("Load sample day").fetchSemanticsNodes().isEmpty()) {
            tag("diary").performScrollToNode(hasText("Load sample day"))
        }
        text("Load sample day").performClick()
        ui.waitUntil(10000) { book.entries.any { it.label == "Salmon poke bowl" } }
        ui.onNodeWithContentDescription("Dismiss").performClick()
        tag("Protein").performClick()
        text("By meal").assertExists()
        text("Salmon poke bowl").performScrollTo().performClick()
        tag("ingredient1").performScrollTo().performClick()
        text("Half serving").performClick()
        text("Apply").performClick()
        text("697").assertExists()
        ui.runOnIdle { assertEquals(1260.0, book.dayRows.value(Metric.Energy), .001) }
        tag("saveMeal").performScrollTo().performClick()
        ui.runOnIdle {
            val meal = book.dayRows.single { it.label == "Salmon poke bowl" }
            assertEquals(110.0, meal.parts[1].grams, .001)
            assertEquals(180.0, meal.parts[0].grams, .001)
            assertEquals(1117.0, book.dayRows.value(Metric.Energy), .001)
            assertEquals(79.0, book.dayRows.value(Metric.Protein), .001)
            assertEquals(121.0, book.dayRows.value(Metric.Carbs), .001)
        }
        text("Undo").performClick()
        ui.runOnIdle { assertEquals(1260.0, book.dayRows.value(Metric.Energy), .001) }
        tag("tab2").performClick()
        text("Which dinner fits my day?").assertDoesNotExist()
        open("How much water is left?")
        ui.runOnIdle { assertTrue(book.entries.any { it.kind == Kind.Chat && it.note.contains("750 ml left") }) }
        tag("tab4").performClick()
        text("6 exercises  ·  45 min").assertExists()
        tag("startWorkout").performClick()
        ui.runOnIdle {
            val started = requireNotNull(book.active)
            assertEquals("Upper body", started.label)
            assertEquals(6, started.lifts.size)
            book.commit(emptyList(), listOf(started))
            book.select(0)
        }
    }

    @Test
    fun dashboard() {
        sample()
        checkDashboard()
    }

    @Test
    fun dashboardAtThirtyPercentLargerText() {
        fresh()
        ui.runOnIdle {
            val store = book
            ui.activity.setContent {
                val screen = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize
                CompositionLocalProvider(
                    LocalDensity provides Density(screen.width / 360f, 1.30f),
                    LocalJournal provides store,
                ) {
                    Prism { PlatformActions { NouriApp() } }
                }
            }
        }
        fun checkLayout() {
            if (ui.onAllNodesWithTag("week").fetchSemanticsNodes().isEmpty()) tag("pickDay").performClick()
            val dial = ui.onNodeWithTag("goalDial", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val week = tag("week").assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val amount = ui.onNodeWithTag("balance", useUnmergedTree = true).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            assertTrue(week.bottom <= dial.top)
            assertTrue(dial.right < amount.left)
            val cells = listOf("Protein", "Carbs", "Fat").map {
                tag(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            }
            assertTrue(cells.zipWithNext().all { (a, b) -> a.right < b.left && a.top == b.top })
            for (label in listOf("Home", "Progress", "Coach", "Settings", "Workouts"))
                ui.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
        }
        checkLayout()
        snapshot("OPPO-Empty")
        tag("diary").performScrollToNode(hasText("Load sample day"))
        text("Load sample day").performClick()
        ui.waitUntil(20000) { book.entries.any { it.label == "Salmon poke bowl" } }
        ui.onNodeWithContentDescription("Dismiss").performClick()
        tag("diary").performScrollToIndex(0)
        checkLayout()
        text("56%").assertIsDisplayed()
        text("990").assertIsDisplayed()
        text("1,260 of 2,250 kcal").assertIsDisplayed()
        snapshot("OPPO-Today")
        tag("details").performClick()
        text("Change goals").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun dashboardAtLargeType() {
        sample()
        // Use a test-only composition to leave the device's accessibility settings alone.
        for (scale in listOf(1.3f, 1.5f, 2f)) {
            ui.runOnIdle {
                val store = book
                store.select(0)
                store.configure(
                    store.profile.copy(style = "Light", accent = 4, reducedMotion = true)
                )
                ui.activity.setContent {
                    val pixels = LocalDensity.current.density
                    CompositionLocalProvider(
                        LocalDensity provides Density(pixels, scale),
                        LocalJournal provides store,
                    ) {
                        Prism { PlatformActions { NouriApp() } }
                    }
                }
            }
            ui.waitForIdle()
            checkDashboard()
        }
    }

    private fun checkDashboard() {
        // The persistent Add button now marks the top of the action bar.
        val action = tag("add").fetchSemanticsNode().boundsInRoot
        fun check(s: String) {
            val n =
                ui.onNodeWithText(s, useUnmergedTree = true)
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
            val layouts = mutableListOf<TextLayoutResult>()
            n.config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
            assertFalse("Clipped $s", layouts.single().hasVisualOverflow)
            assertTrue("Covered $s", n.boundsInRoot.bottom <= action.top)
        }
        listOf("990", "Protein", "Carbs", "Fat", "82", "152", "33", "/ 140 g", "/ 250 g", "/ 75 g").forEach(::check)
        tag("energy").performTouchInput { swipeRight() }
        check("136.5")
        tag("energy").performTouchInput { swipeLeft() }
        check("82")
        tag("details").performClick()
        text("Change goals").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun logAndEdit() {
        fresh()
        tag("add").performClick()
        ui.onNode(hasText("Manual entry") and hasClickAction() and hasAnyAncestor(isDialog()))
            .performClick()
        tag("inputFood name").performTextReplacement("Black bean wrap")
        tag("saveMeal").assertIsNotEnabled()
        tag("inputCalories per serving").performTextReplacement("355")
        open("Macros")
        tag("inputProtein").performTextReplacement("23")
        tag("servings").performTextReplacement("2")
        tag("saveMeal").assertIsDisplayed().performClick()
        ui.waitForIdle()
        ui.runOnIdle {
            assertEquals(710.0, book.dayRows.value(Metric.Energy), 0.01)
            assertEquals(46.0, Archive(ui.activity).read().entries.value(Metric.Protein), 0.01)
        }
        tag("diary").performScrollToNode(hasTestTag("logMeal"))
        tag("logMeal").performClick()
        input("Food name", "Wrap updated")
        tag("saveMeal").performScrollTo().performClick()
        ui.runOnIdle { assertEquals("Wrap updated", book.dayRows.single().label) }
    }

    @Test
    fun navigationMatchesDashboard() {
        loadWeek()
        val order = listOf(0, 1, 2, 3, 4)
        fun positions() = order.map { tag("tab$it").assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        val home = positions()
        snapshot("Home")
        for (index in listOf(1, 2, 3, 4, 0)) {
            tag("tab$index").performClick().assertIsSelected()
            assertEquals("Tab bounds changed on tab $index", home, positions())
            snapshot(listOf("Home", "Progress", "Coach", "Settings", "Workouts")[index])
        }
        val custom = listOf(0, 4, 2, 1, 3)
        ui.runOnIdle { book.configure(book.profile.copy(tabs = custom)) }
        val reordered = positions()
        assertEquals(home, custom.map { reordered[it] })
        tag("tab1").performClick().assertIsSelected()
        assertEquals(reordered, positions())
    }

    @Test
    fun navigationAndTraining() {
        fresh()
        for (index in listOf(1, 2, 3, 0, 4)) tag("tab$index").performClick().assertIsSelected()
        tag("startWorkout").performScrollTo().performClick()
        text("Add exercise").performClick()
        input("Find an exercise", "Alternating cross")
        open("Alternating cross body hammer curl")
        open("Add to workout")
        text("Reps").performTextReplacement("12")
        text("kg").performTextReplacement("16")
        ui.onNodeWithContentDescription("Complete set").performClick()
        text("Finish").performClick()
        open("Save workout")
        ui.runOnIdle {
            val move = book.entries.single { it.kind == Kind.Workout }.lifts.single()
            assertEquals(12, move.reps)
            assertEquals(16.0, move.kg, 0.001)
            assertNull(book.active)
        }
    }

    @Test
    fun waterDashboard() {
        loadWeek()
        ui.runOnIdle {
            val old = book.dayRows.filter { it.kind == Kind.Water || it.kind == Kind.Steps }
            val times = listOf(7 to 30, 8 to 15, 10 to 30, 12 to 45)
            val glasses = times.mapIndexed { i, (hour, minute) ->
                Entry(Kind.Water, book.today, amount = if (i == 2) 500.0 else 250.0,
                    started = book.today.atTime(hour, minute).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli())
            }
            book.commit(glasses + Entry(Kind.Steps, book.today, amount = 6240.0), old)
        }
        val water = tag("trackerWater").fetchSemanticsNode().boundsInRoot
        val steps = tag("trackerSteps").fetchSemanticsNode().boundsInRoot
        assertTrue(water.right < steps.left && water.top == steps.top && water.bottom == steps.bottom)
        ui.onNode(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "750 ml left")).assertExists()
        text("6,240").assertIsDisplayed()
        snapshot("Today")
        tag("waterPlus").performClick()
        ui.onNode(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "500 ml left")).assertExists()
        snapshot("QuickAdd")
        text("Undo").performClick()
        tag("viewWater").performClick()
        tag("waterGauge").assertIsDisplayed()
        text("4 drinks").assertExists()
        snapshot("Water")
        tag("addWater").performClick()
        text("5 drinks").assertExists()
        text("500 ml left").assertIsDisplayed()
        snapshot("Logged")
        text("Undo").performClick()
        tag("serving500").performClick()
        tag("addWater").performClick()
        text("250 ml left").assertIsDisplayed()
        text("Undo").performClick()
        tag("serving0").performClick()
        tag("saveWaterAmount").performScrollTo().assertIsDisplayed()
        snapshot("Custom")
        tag("waterMore").performClick()
        tag("saveWaterAmount").performClick()
        ui.runOnIdle { assertEquals(1650.0, book.dayRows.value(Metric.Water), .001) }
        text("Undo").performClick()
        ui.onNodeWithContentDescription("Edit daily goal").performClick()
        tag("saveWaterAmount").performScrollTo()
        snapshot("Goal")
        tag("waterLess").performClick()
        tag("saveWaterAmount").performClick()
        ui.runOnIdle {
            assertEquals(1750.0, Archive(ui.activity).read().profile.goal(Metric.Water), .001)
            assertEquals(2250.0, book.profile.goal(Metric.Energy), .001)
        }
        tag("serving500").performClick()
        tag("addWater").performClick()
        text("Goal reached").assertIsDisplayed()
        snapshot("Complete")
        ui.onNodeWithContentDescription("Back to diary").performClick()
        ui.onNode(SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.StateDescription, "Goal reached")).assertExists()
        tag("stepsPlus").performClick()
        ui.runOnIdle { assertEquals(6740.0, book.dayRows.value(Metric.Steps), .001) }
        text("Undo").performClick()
        tag("stepsPlus").performTouchInput { longClick() }
        input("Steps (steps)", "100")
        open("Save Steps")
        ui.runOnIdle { assertEquals(6340.0, book.dayRows.value(Metric.Steps), .001) }
    }

    @Test
    fun waterCorrectionsAndUnits() {
        fresh()
        ui.runOnIdle {
            book.date = book.today.minusDays(1)
            book.configure(book.profile.withWaterGoal(0.0).copy(ounces = true, reducedMotion = true))
        }
        tag("waterPlus").performClick()
        tag("viewWater").performClick()
        text("Set a daily goal").assertIsDisplayed()
        tag("serving0").performClick()
        tag("typeWater").performClick()
        tag("waterInput").performTextReplacement("0")
        tag("saveWaterAmount").assertIsNotEnabled()
        tag("waterInput").performTextReplacement("6.5")
        tag("saveWaterAmount").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(14.5 * 29.57353, book.dayRows.value(Metric.Water), .001) }
        text("Undo").performClick()
        tag("waterHistory").performScrollToNode(hasTestTag("waterEntry"))
        tag("waterEntry").performClick()
        tag("waterMore").performClick()
        tag("saveWaterAmount").performScrollTo().performClick()
        ui.runOnIdle {
            val saved = Archive(ui.activity).read().entries.single()
            assertEquals(book.today.minusDays(1), saved.day)
            assertEquals(9 * 29.57353, saved.amount, .001)
        }
        text("Undo").performClick()
        tag("waterEntry").performClick()
        open("Remove drink")
        open("Confirm removal")
        text("0 drinks").assertExists()
        text("Undo").performClick()
        ui.runOnIdle { assertEquals(8 * 29.57353, book.dayRows.value(Metric.Water), .001) }
    }

    @Test
    fun waterAndUndo() {
        fresh()
        tag("diary").performScrollToNode(hasTestTag("waterPlus"))
        tag("waterPlus").performClick()
        ui.runOnIdle { assertEquals(250.0, book.dayRows.value(Metric.Water), .001) }
        text("Undo").performClick()
        ui.runOnIdle { assertEquals(0.0, book.dayRows.value(Metric.Water), .001) }
    }

    @Test
    fun backupRoundTrip() {
        sample()
        val ctx = ui.activity
        val storage = Archive(ctx)
        val uri = Uri.fromFile(File(ctx.cacheDir, "round-trip.zip"))
        val before = storage.read()
        storage.backup(uri, before)
        val decoded = storage.unpack(uri)
        assertEquals(before, decoded)
        ui.runOnIdle {
            book.restore = decoded
            book.merge()
            assertEquals(before.entries.size, book.entries.size)
        }
    }

    @Test
    fun goalsAndCombine() {
        fresh()
        tag("details").performClick()
        open("Change goals")
        input("Calories (kcal)", "2160")
        open("Save goals")
        ui.runOnIdle {
            assertEquals(2160.0, book.profile.goal(Metric.Energy), .001)
            val entry =
                Entry(
                    Kind.Meal,
                    book.today,
                    "Pasta",
                    group = "Lunch",
                    nutrients = listOf(300.0, 10.0, 40.0, 9.0),
                )
            book.commit(listOf(entry, entry.fresh(book.today)))
            book.notice = null
        }
        tag("diary").performScrollToNode(hasText("Combine"))
        text("Combine").performClick()
        input("New meal name", "Lunch tray")
        // Use the accessible click target as the keyboard changes the sheet's position.
        text("Combine selected")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsEnabled()
            .performSemanticsAction(SemanticsActions.OnClick)
        text("Combine meals").assertDoesNotExist()
        ui.runOnIdle {
            val combined = book.dayRows.single()
            assertEquals("Lunch tray", combined.label)
            assertEquals(600.0, combined.nutrient(Metric.Energy), .01)
            assertEquals(combined.id, Archive(ui.activity).read().entries.single().id)
        }
        text("Undo").performClick()
        ui.runOnIdle { assertEquals(2, book.dayRows.size) }
    }

    @Test
    fun historyAndFavorite() {
        sample()
        tag("add").performClick()
        ui.onNode(hasText("Find food") and hasClickAction() and hasAnyAncestor(isDialog()))
            .performScrollTo()
            .performClick()
        open("Saved")
        open("Yesterday")
        open("Add again")
        ui.runOnIdle {
            assertEquals(2005.0, book.dayRows.value(Metric.Energy), .01)
            book.favorite(book.dayRows.first { it.kind == Kind.Meal })
            assertEquals(1, book.entries.count { it.kind == Kind.Favorite })
        }
        tag("tab1").performClick()
        open("Detailed trends")
        text("Open this day").performScrollTo().performClick()
        tag("tab0").assertIsSelected()
    }

    @Test
    fun timerAndOfflineCoach() {
        fresh()
        tag("add").performClick()
        open("Fasting")
        open("Start now")
        ui.runOnIdle {
            assertNotNull(book.fast)
            book.notice = null
        }
        tag("diary").performScrollToNode(hasText("Fasting timer"))
        text("Fasting timer").performClick()
        open("End fast")
        ui.runOnIdle {
            assertNull(book.fast)
            book.notice = null
        }
        tag("tab2").performClick()
        ui.onNodeWithText("How much protein is left?").performScrollTo().performClick()
        ui.runOnIdle {
            assertTrue(book.entries.single { it.kind == Kind.Chat }.note.contains("100 g left"))
        }
    }

    @Test
    fun backupWithPhotoAndInvalidFile() {
        fresh()
        val ctx = ui.activity
        val storage = Archive(ctx)
        val name = "${java.util.UUID.randomUUID()}.jpg"
        val bytes = byteArrayOf(1, 2, 3, 4)
        File(storage.images, name).writeBytes(bytes)
        val row = Entry(Kind.Photo, photo = name)
        val file = File(ctx.cacheDir, "test-image.zip")
        val uri = Uri.fromFile(file)
        storage.backup(uri, Snapshot(Profile(), listOf(row)))
        val result = storage.unpack(uri).entries.single()
        assertNotEquals(name, result.photo)
        assertArrayEquals(bytes, File(storage.images, result.photo).readBytes())
        file.writeText("invalid")
        assertTrue(runCatching { storage.unpack(uri) }.isFailure)
        assertTrue(storage.read().entries.isEmpty())
    }

    @Test
    fun legacyDiaryAndLinks() {
        fresh()
        val day = book.today
        val diary =
            """{"export":{"app":"Nouri","format_version":"1.5","date_range":{"start":"$day","end":"$day"}},
            "days":[{"date":"$day","water_entries":[{"entry_id":"w","time":"10:00","milliliters":250}],
            "meals":[{"type":"breakfast","items":[{"entry_id":"a","time":"09:12","name":"Oats",
            "calories":420,"protein_g":24,"carbs_g":51,"fat_g":11,"iron_mg":3.7,"sodium_mg":132,
            "ingredients":[{"name":"Milk","quantity_g":100,"calories":60,"protein_g":3}]}]}]}]}"""
        val file = File(ui.activity.cacheDir, "legacy.json").apply { writeText(diary) }
        val snap = readImport(ui.activity, Uri.fromFile(file))
        val food = snap.entries.first()
        assertEquals(3.7, food.nutrient(Metric.Iron), .01)
        assertEquals(132.0, food.nutrient(Metric.Sodium), .01)
        assertEquals(250.0, snap.entries.value(Metric.Water), .01)
        assertEquals("Milk", food.parts.single().name)
        val roundTrip = parseDiary(diaryDocument(snap.entries, day, day))
        assertEquals(snap.entries.map { it.id }, roundTrip.map { it.id })
        val link = shareLink(food.copy(note = "Private"))
        val shared = readLink(link, day).single()
        assertEquals("", shared.note)
        assertEquals(food.nutrients, shared.nutrients)
        assertEquals(food.parts, shared.parts)
        assertTrue(
            runCatching { readLink("https://example.org/add-meal?d=invalid", day) }.isFailure
        )
        ui.runOnIdle {
            book.configure(Profile(name = "Local"))
            repeat(2) {
                book.restore = snap
                book.merge()
            }
            assertEquals("Local", book.profile.name)
            assertEquals(2, book.entries.size)
        }
        file.writeText(diary.replace("\"milliliters\":250", "\"milliliters\":-1"))
        assertTrue(runCatching { readImport(ui.activity, Uri.fromFile(file)) }.isFailure)
        assertEquals(2, Archive(ui.activity).read().entries.size)
    }

    @Test
    fun legacyCloudPhotoAndWorkout() {
        fresh()
        val file = File(ui.activity.cacheDir, "device.zip")
        val fields = org.json.JSONObject()
        fun put(key: String, data: String) {
            fields.put(key, org.json.JSONObject().put("t", "s").put("s", data))
        }
        val t = System.currentTimeMillis()
        put(
            "foodEntries",
            """[{"id":"f","name":"Lentils","calories":240,"timestamp":$t,"mealType":"dinner","imageFilename":"dish.jpg","magnesium":47}]""",
        )
        put("bodyFatEntries", """[{"id":"p","date":$t, "bodyFatFraction":0.2}]""")
        put("weightEntries", """[{"id":"w","date":$t,"weightKg":78}]""")
        put(
            "workoutDiaryStateV1",
            """{"completedSessions":[{"startedAt":$t,"durationSeconds":900,
            "exercises":[{"name":"Curl","sets":[{"reps":8,"weight":22,"weightUnit":"lb","rpe":6}]}]}]}""",
        )
        val json =
            org.json
                .JSONObject()
                .put("format", "fudai-cloud-backup")
                .put("format_version", 1)
                .put("payload", org.json.JSONObject().put("values", fields))
        java.util.zip.ZipOutputStream(file.outputStream()).use { z ->
            z.putNextEntry(java.util.zip.ZipEntry("backup.json"))
            z.write(json.toString().toByteArray())
            z.closeEntry()
            z.putNextEntry(java.util.zip.ZipEntry("photos/dish.jpg"))
            z.write(byteArrayOf(10, 11, 12))
            z.closeEntry()
        }
        val snap = readImport(ui.activity, Uri.fromFile(file))
        assertEquals(4, snap.entries.size)
        assertEquals(47.0, snap.entries.value(Metric.Magnesium), .01)
        assertEquals(20.0, snap.entries.single { it.kind == Kind.Measurement }.amount, .01)
        assertEquals(15.0, snap.entries.value(Metric.Training), .01)
        val set = snap.entries.single { it.kind == Kind.Workout }.lifts.single()
        assertEquals(9.98, set.kg, .01)
        assertEquals(6, set.effort)
        val picture = snap.entries.first().photo
        assertNotEquals("dish.jpg", picture)
        assertArrayEquals(
            byteArrayOf(10, 11, 12),
            File(Archive(ui.activity).images, picture).readBytes(),
        )
        assertTrue(Archive(ui.activity).read().entries.isEmpty())
    }

    @Test
    fun planAndWeeklyReview() {
        fresh()
        ui.runOnIdle { book.open(Panel.ProfileGuide) }
        input("First name (optional)", "Test")
        text("Hydration")
            .performScrollTo()
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        // Both steps have the same button label. Verify the page transition
        // independently of the keyboard and bottom sheet's moving bounds.
        for (step in 2..3) {
            text("Continue").performScrollTo().assertIsEnabled()
                .performSemanticsAction(SemanticsActions.OnClick)
            ui.waitUntil(5000) {
                ui.onAllNodesWithText("Step $step of 3").fetchSemanticsNodes().size == 1
            }
        }
        open("Save my plan")
        ui.runOnIdle {
            assertEquals("Water goal", book.profile.challenge)
            assertEquals("Test", book.profile.name)
            book.notice = null
            book.select(1)
        }
        open("Weekly review")
        ui.runOnIdle { assertEquals(Panel.Review, book.route?.panel) }
        open("Save challenge")
        ui.runOnIdle { assertEquals("Water goal", Archive(ui.activity).read().profile.challenge) }
    }

    @Test
    fun editedRoutineSurvivesRestart() {
        fresh()
        ui.runOnIdle {
            assertTrue(book.movements().size > 400)
            book.open(
                Panel.Plan,
                Entry(Kind.Routine, label = "Legs", lifts = listOf(Lift("Squat", 8))),
            )
        }
        input("Planned minutes (optional)", "45")
        input("Reps", "12")
        text("Duplicate")
            .performScrollTo()
            .assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.OnClick)
        text("Sets · 2").assertExists()
        open("Save routine")
        val plan = Archive(ui.activity).read().entries.single()
        assertEquals(2, plan.lifts.size)
        assertEquals(45.0, plan.amount, .001)
        assertTrue(plan.lifts.all { it.reps == 12 })
    }

    @Test
    fun recipeFromScratch() {
        fresh()
        tag("add").performClick()
        open("Build a recipe")
        input("Recipe name", "Bean pasta")
        input("Servings made", "2")
        input("Ingredient name", "Pasta")
        input("Weight in grams", "150")
        input("Calories (kcal)", "420")
        open("More nutrients")
        input("Fiber (g)", "12")
        open("Fewer nutrients")
        ui.onNode(hasText("Add ingredient") and hasClickAction())
            .performScrollTo()
            .performSemanticsAction(SemanticsActions.OnClick)
        open("Review meal")
        tag("saveMeal").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        val meal = Archive(ui.activity).read().entries.single()
        assertEquals(210.0, meal.nutrient(Metric.Energy), .01)
        assertEquals(75.0, meal.parts.single().grams, .01)
        assertEquals(6.0, meal.nutrient(Metric.Fiber), .01)
    }

    @Test
    fun customTileAndWater() {
        fresh()
        ui.runOnIdle {
            book.configure(
                Profile(
                    tiles = listOf(Metric.Iron, Metric.Fat, Metric.Fiber),
                    glassMl = 350,
                    shortcuts = (0..11).reversed().toList(),
                    alerts = listOf(501, 632),
                    alertDays = listOf(1, 3),
                )
            )
        }
        ui.onNodeWithTag("Iron", useUnmergedTree = true).assertIsDisplayed()
        tag("diary").performScrollToNode(hasTestTag("waterPlus"))
        tag("waterPlus").performClick()
        ui.runOnIdle {
            val stored = Archive(ui.activity).read()
            assertEquals(book.profile, stored.profile)
            assertEquals(350.0, stored.entries.single().amount, .001)
        }
    }

    @Test
    fun healthPreviewAndUndo() {
        fresh()
        val row = Entry(Kind.Workout, label = "Walking", amount = 24.0, note = "Private")
        val external = exerciseRecord(row, 7)
        assertEquals(
            1440L,
            java.time.Duration.between(external.startTime, external.endTime).seconds,
        )
        assertEquals("nouri-${row.id}", external.metadata.clientRecordId)
        assertNull(external.notes)
        val old = Entry(Kind.Steps, amount = 100.0, id = "steps-test")
        val imported = old.copy(amount = 800.0, note = "Health Connect · Sample")
        ui.runOnIdle {
            book.commit(listOf(old))
            book.healthBatch = listOf(imported)
            book.open(Panel.HealthReview)
        }
        open("Import selected source")
        ui.runOnIdle { assertEquals(800.0, book.dayRows.value(Metric.Steps), .001) }
        text("Undo").performClick()
        ui.runOnIdle { assertEquals(100.0, book.dayRows.value(Metric.Steps), .001) }
    }

    @Test
    fun compatiblePreviewSettings() {
        val old = Profile().encode()
        listOf(
                "alertDays",
                "alerts",
                "tiles",
                "shortcuts",
                "aim",
                "glass",
                "challenge",
                "days",
                "targetWeight",
            )
            .forEach { old.remove(it) }
        old.put("goals", org.json.JSONArray(Profile().goals.take(11)))
        assertEquals(Profile(), decodeProfile(old))
        val meal = Entry(Kind.Meal, nutrients = listOf(100.0, 2.0, 12.0, 4.0))
        val record =
            meal.encode().apply {
                remove("parts")
                remove("grams")
            }
        assertEquals(meal, decodeEntry(record))
        assertEquals(0.0, decodeEntry(record).nutrient(Metric.Iron), .001)
    }

    @Test
    fun splitCalendarAndUndo() {
        fresh()
        tag("tab4").performClick()
        open("Weekly plan")
        tag("repeat3").performScrollTo().performClick()
        tag("saveSplit").assertIsNotEnabled()
        tag("repeat3").performScrollTo().performClick()
        tag("saveSplit").performScrollTo().performClick()
        ui.runOnIdle {
            val rows = Archive(ui.activity).read().entries
            assertEquals(3, rows.size)
            assertEquals(listOf(1, 3, 5), rows.flatMap { it.trainingDays() }.sorted())
            assertTrue(rows.all { it.lifts.isNotEmpty() && it.lifts.none { lift -> lift.done } })
        }
        text("Undo").performClick()
        ui.runOnIdle { assertTrue(book.entries.isEmpty()) }
    }

    @Test
    fun monthNavigation() {
        fresh()
        ui.onNodeWithContentDescription("Calendar").performClick()
        ui.onNodeWithContentDescription("Previous month").performClick()
        val desired = java.time.LocalDate.now().minusMonths(1).withDayOfMonth(3)
        ui.onNode(hasContentDescription(desired.format(shortDate)) and hasAnyAncestor(isDialog()))
            .performScrollTo()
            .performClick()
        ui.runOnIdle { assertEquals(desired, book.date) }
        ui.onNodeWithContentDescription("Calendar").performClick()
        ui.onNode(hasText("Today") and hasClickAction() and hasAnyAncestor(isDialog()))
            .performScrollTo()
            .performClick()
        ui.runOnIdle { assertEquals(book.today, book.date) }
    }

    @Test
    fun servingAndRecipeMath() {
        fresh()
        ui.runOnIdle {
            book.open(
                Panel.EditMeal,
                Entry(Kind.Meal, label = "Oats", nutrients = listOf(400.0, 30.0), grams = 100.0),
            )
        }
        open("Calculate portion")
        input("Portion expression", "2 x 3/4")
        open("Use 1.5 servings")
        tag("saveMeal").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        ui.runOnIdle {
            val meal = book.entries.single()
            assertEquals(600.0, meal.nutrient(Metric.Energy), .001)
            assertEquals(150.0, meal.grams, .001)
            assertEquals(45.0, meal.nutrient(Metric.Protein), .001)
        }
    }

    @Test
    fun productFixture() {
        val source =
            org.json
                .JSONObject()
                .put("energy-kcal_100g", 154.0)
                .put("iron_100g", .0026)
                .put("vitamin-a_100g", .000045)
                .put("sodium_100g", .38)
        val facts = productNutrition(source)
        assertEquals(154.0, facts[Metric.Energy.ordinal], .001)
        assertEquals(2.6, facts[Metric.Iron.ordinal], .001)
        assertEquals(45.0, facts[Metric.VitaminA.ordinal], .001)
        assertEquals(380.0, facts[Metric.Sodium.ordinal], .001)
        assertTrue(runCatching { productNutrition(org.json.JSONObject()) }.isFailure)
    }

    @Test
    fun modelStreamFixture() {
        kotlinx.coroutines.runBlocking {
            val stream =
                """: heartbeat

data: {"choices":[{"delta":{"role":"assistant"}}]}

data: {"choices":[{"delta":{"content":"Hello "}}]}

data: {"choices":[{"delta":{"content":"world"}}]}

"""
            val updates = mutableListOf<String>()
            val full = readReply((stream + "data: [DONE]\n").reader().buffered()) { updates += it }
            assertEquals("Hello world", updates.last())
            assertEquals(
                "Hello world",
                full
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content"),
            )
            assertTrue(runCatching { readReply(stream.reader().buffered()) {} }.isFailure)
        }
    }

    @Test
    fun photoPreviewZoom() {
        fresh()
        val row = Entry(Kind.Photo, photo = "${java.util.UUID.randomUUID()}.jpg")
        val file = java.io.File(Archive(ui.activity).images, row.photo)
        val photo =
            android.graphics.Bitmap.createBitmap(150, 80, android.graphics.Bitmap.Config.ARGB_8888)
        try {
            file.outputStream().use {
                photo.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it)
            }
            ui.runOnIdle { book.open(Panel.EditMeal, row) }
            ui.waitUntil(15000) {
                ui.onAllNodesWithContentDescription("Meal photo").fetchSemanticsNodes().isNotEmpty()
            }
            val view = text("View or export photo")
            view.performScrollTo()
            ui.waitForIdle()
            view.assertIsDisplayed().performTouchInput { click() }
            try {
                ui.waitUntil(15000) {
                    ui.onAllNodes(hasText("Zoom") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
                }
            } catch (error: ComposeTimeoutException) {
                snapshot("PhotoViewer-timeout")
                throw AssertionError("Photo file size ${file.length()}, UI " +
                    ui.onAllNodes(isRoot()).printToString(), error)
            }
            text("Export").assertIsDisplayed().assertIsEnabled()
            text("Zoom").assertIsDisplayed().performClick()
            text("Fit").assertIsDisplayed()
            ui.onNodeWithContentDescription("Close photo").performClick()
            text("View or export photo").assertExists()
        } finally {
            photo.recycle()
            file.delete()
        }
    }

    @Test
    fun timerWithoutLocation() {
        fresh()
        ui.activity.getSharedPreferences("timed.session", 0).edit().clear().apply()
        ui.runOnIdle { book.open(Panel.Outdoor) }
        input("Distance in km (optional)", "2.4")
        open("Start timer")
        Thread.sleep(1600)
        open("Pause")
        ui.runOnIdle { book.done() }
        ui.waitForIdle()
        ui.runOnIdle { book.open(Panel.Outdoor) }
        open("Finish activity")
        ui.runOnIdle {
            val activity = book.entries.single()
            assertEquals(Kind.Workout, activity.kind)
            assertTrue(activity.note.startsWith("2.4 km"))
            assertTrue(activity.amount > 0)
        }
    }

    @Test
    fun launcherShortcutsStayInThisInstall() {
        val manager = ui.activity.getSystemService(android.content.pm.ShortcutManager::class.java)
        val shortcuts = manager.manifestShortcuts
        assertEquals(setOf("add", "water", "train", "voice"), shortcuts.map { it.id }.toSet())
        for (item in shortcuts) {
            assertEquals(ui.activity.packageName, item.intent?.component?.packageName)
            assertEquals(MainActivity::class.java.name, item.intent?.component?.className)
        }
    }

    @Test
    fun rhythmGallery() {
        sample()
        val original = ui.activity.intent
        ui.runOnIdle {
            book.commit(listOf(1L, 2L, 4L, 5L).map { Entry(Kind.Meal, book.today.minusDays(it)) })
            book.select(3)
        }
        open("Home screen widgets")
        snapshot("WidgetsMedium")
        open("Small")
        snapshot("WidgetsSmall")
        open("Large")
        snapshot("WidgetsLarge")
        open("Medium")
        ui.runOnIdle { book.configure(book.profile.copy(style = "Light")) }
        snapshot("WidgetsDay")
        ui.onNode(hasContentDescription("Talk to Coach", substring = true)).performScrollTo()
        snapshot("Weekly")
        ui.runOnIdle {
            val ctx = ui.activity
            val p = book.profile
            val view = widgetSummary(ctx, WaterTile::class.java, p, book.entries)
                .apply(ctx, android.widget.FrameLayout(ctx))
            assertTrue(view.performClick())
        }
        ui.waitUntil(5000) { book.archive.read().entries.value(Metric.Water) == 1500.0 }
        ui.runOnIdle {
            book.refresh()
            assertEquals(1500.0, book.dayRows.value(Metric.Water), .001)
            val ctx = ui.activity
            val view = widgetSummary(ctx, WaterTile::class.java, book.profile, book.entries, 120f, 120f)
                .apply(ctx, android.widget.FrameLayout(ctx))
            assertTrue(view.contentDescription.contains("1500 / 2000 ml"))
            assertTrue(widgetSummary(ctx, RhythmTile::class.java, book.profile, book.entries)
                .apply(ctx, android.widget.FrameLayout(ctx)).performClick())
        }
        ui.waitUntil(5000) { book.tab == 1 }
        // ActivityScenario matches the launcher intent when it closes the activity.
        ui.runOnIdle { ui.activity.intent = original }
    }

    @Test
    fun boundWaterWidget() {
        sample()
        val ctx = ui.activity
        check(ctx.packageName == "app.nouri.checks.preview")
        val manager = android.appwidget.AppWidgetManager.getInstance(ctx)
        lateinit var host: android.appwidget.AppWidgetHost
        lateinit var view: android.appwidget.AppWidgetHostView
        val ready = ui.runOnIdle {
            host = android.appwidget.AppWidgetHost(ctx, 913)
            val id = host.allocateAppWidgetId()
            if (!manager.bindAppWidgetIdIfAllowed(id, android.content.ComponentName(ctx, WaterTile::class.java))) {
                host.deleteHost()
                false
            } else {
                host.startListening()
                view = host.createView(ctx, id, manager.getAppWidgetInfo(id))
                manager.updateAppWidgetOptions(id, android.os.Bundle().apply {
                    putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 150)
                    putInt(android.appwidget.AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 160)
                })
                refreshWidget(ctx)
                true
            }
        }
        org.junit.Assume.assumeTrue("Run on disposable emulator with appwidget grantbind", ready)
        fun summary() = view.findViewById<android.view.View>(R.id.shell)?.contentDescription?.toString().orEmpty()
        try {
            ui.waitUntil(5000) { summary().contains("1250 / 2000 ml") }
            ui.runOnIdle { assertTrue(view.findViewById<android.view.View>(R.id.shell).performClick()) }
            ui.waitUntil(5000) { summary().contains("1500 / 2000 ml") }
            ui.runOnIdle {
                book.refresh()
                book.changeWater(500.0)
            }
            ui.waitUntil(5000) { summary().contains("2000 / 2000 ml") }
        } finally {
            ui.runOnIdle { host.stopListening(); host.deleteHost() }
        }
    }

    @Test
    fun rhythmAlerts() {
        fresh()
        val ctx = ui.activity
        check(ctx.packageName == "app.nouri.checks.preview")
        val p = Profile(alerts = listOf(480, 750, 1080), reminderTypes = mapOf(
            480 to ReminderType.Water, 750 to ReminderType.Meal, 1080 to ReminderType.Workout),
            quietStart = 1320, quietEnd = 420)
        assertEquals(p, decodeProfile(p.encode()))
        ui.runOnIdle {
            book.configure(p)
            book.select(3)
        }
        open("Reminders")
        snapshot("Reminders")
        open("Save reminders")
        ui.waitUntil(5000) { book.route == null }
        ui.runOnIdle {
            assertEquals(p, book.profile)
            val minute = 750
            val live = p.copy(quietStart = -1, quietEnd = -1)
            book.configure(live)
            val receiver = CheckIn()
            val alarm = android.content.Intent("app.nouri.REMIND").putExtra("minute", minute)
                .putExtra("due", System.currentTimeMillis() - 1000)
            ctx.getSharedPreferences("nudge.schedule", 0).edit()
                .putLong("app.nouri.REMIND", alarm.getLongExtra("due", 0)).apply()
            ctx.getSharedPreferences("nudge.history", 0).edit().clear().apply()
            receiver.onReceive(ctx, alarm)
        }
        val manager = ctx.getSystemService(android.app.NotificationManager::class.java)
        ui.waitUntil(5000) { manager.activeNotifications.any { it.id == 19 } }
        val notice = manager.activeNotifications.first { it.id == 19 }.notification
        assertEquals("Lunch check-in", notice.extras.getCharSequence(android.app.Notification.EXTRA_TITLE))
        if (java.time.LocalTime.now().hour != 23 || java.time.LocalTime.now().minute < 45) {
            assertEquals("Snooze 15 min", notice.actions.single().title)
            notice.actions.single().actionIntent.send()
            ui.waitUntil(5000) { manager.activeNotifications.none { it.id == 19 } }
        }
        ui.runOnIdle {
            book.commit(listOf(Entry(Kind.Meal, group = "Lunch")))
            val due = System.currentTimeMillis() - 1000
            ctx.getSharedPreferences("nudge.schedule", 0).edit().putLong("app.nouri.LATER", due).apply()
            CheckIn().onReceive(ctx, android.content.Intent("app.nouri.LATER").putExtra("minute", 750)
                .putExtra("due", due))
            assertTrue(manager.activeNotifications.none { it.id == 19 })
            book.configure(Profile())
            scheduleCheckIn(ctx, book.profile, reset = true)
        }
    }

    @Test
    fun releasePreview() {
        sample()
        val ctx = ui.activity
        val originalIntent = ctx.intent
        check(ctx.packageName == "app.nouri.checks.preview")
        val prefs = ctx.releasePrefs()
        prefs.edit().clear().apply()
        ui.runOnIdle { book.select(3) }
        open("App updates")
        snapshot("Updates")
        open("Preview update")
        text("Update now").assertExists()
        snapshot("UpdatePreview")
        open("Update now")
        ui.runOnIdle {
            assertEquals("Preview complete. Nothing was downloaded.", book.notice?.text)
            book.notice = null
        }
        open("Send test notification")
        val manager = ctx.getSystemService(android.app.NotificationManager::class.java)
        ui.waitUntil(5000) { manager.activeNotifications.any { it.id == RELEASE_ID + 1 } }
        assertFalse(prefs.getBoolean("alerts", false))
        val notice = manager.activeNotifications.first { it.id == RELEASE_ID + 1 }.notification
        ui.runOnIdle { book.select(0) }
        notice.contentIntent.send()
        ui.waitUntil(5000) { book.route?.text == SHOW_SAMPLE }
        ui.runOnIdle { ctx.intent = originalIntent }
        open("Remind me later")
        assertNull(prefs.getString("available", null))
        ui.runOnIdle { book.configure(book.profile.copy(style = "Light", reducedMotion = true)) }
        open("What’s new in this version")
        snapshot("WhatsNew")
        open("Got it")
        manager.cancel(RELEASE_ID + 1)
    }

    @Test
    fun simulatedRelease() {
        fresh()
        val ctx = ui.activity
        val originalIntent = ctx.intent
        check(ctx.packageName == "app.nouri.checks.preview")
        val prefs = ctx.releasePrefs()
        prefs.edit().clear().putBoolean("alerts", true).apply()
        val original = """{"draft":false,"prerelease":true,"published_at":"2026-12-24",
            "tag_name":"v0.23.1","body":"- A new sample feature","assets":[{"name":"Nouri.apk",
            "state":"uploaded","size":1000,"browser_download_url":"https://example.org"}]}"""
        val item = readReleases("[$original]")!!
        assertEquals("https://github.com/Shafeeq-Cybersec/nouri-app/releases/download/v0.23.1/Nouri.apk", item.url)
        for (invalid in listOf(original.replace("false","true"), original.replace("uploaded","new"),
            original.replace("0.23.1","0.22.0"), original.replace("0.23.1","0.21.2"),
            original.replace("Nouri.apk","test.apk"))) assertNull(readReleases("[$invalid]"))
        assertEquals("0.23.1", readReleases("[$original," + original.replace("0.23.1","0.23.0") + "]")?.version)
        kotlinx.coroutines.runBlocking {
            assertEquals(item, checkRelease(ctx) { item })
            assertEquals(item, checkRelease(ctx) { error("daily cache bypass") })
        }
        val manager = ctx.getSystemService(android.app.NotificationManager::class.java)
        ui.waitUntil(5000) { manager.activeNotifications.any { it.id == RELEASE_ID } }
        val notice = manager.activeNotifications.first { it.id == RELEASE_ID }.notification
        assertEquals(item.version, prefs.getString("notified", null))
        notice.contentIntent.send()
        ui.waitUntil(5000) { book.route?.text == SHOW_UPDATE }
        ui.runOnIdle { ctx.intent = originalIntent }
        text("A new sample feature").assertExists()
        open("Remind me later")
        assertNull(prefs.cachedRelease())
        assertEquals(item, prefs.cachedRelease(System.currentTimeMillis() + DAY_MS + 100))
        assertEquals(item, prefs.cachedRelease(includeDeferred = true))
        prefs.edit().putBoolean("auto", false).apply()
        kotlinx.coroutines.runBlocking {
            assertNull(checkRelease(ctx) { error("disabled") })
            assertNull(checkRelease(ctx, manual = true) { null })
        }
        assertNull(prefs.cachedRelease(includeDeferred = true))
        prefs.edit().clear().apply()
    }

    private fun journeySamples() = listOf(77.9,77.7,77.8,77.2,77.4,76.9,76.7,76.8,76.1,76.3,76.0)
        .mapIndexed { i, value -> Entry(Kind.Weight, book.today.minusDays(10L - i), amount = value) }

    @Test
    fun signatureGallery() {
        sample()
        val ctx = ui.activity
        check(ctx.packageName == "app.nouri.checks.preview")
        ui.runOnIdle {
            WidgetTheme.Auto.save(ctx)
            book.configure(book.profile.copy(targetWeight = 72.0))
            book.commit(journeySamples() + Entry(Kind.Fast, group = "16", started = System.currentTimeMillis() - 21400000L))
            book.select(3)
        }
        open("Home screen widgets")
        open("Ocean")
        assertEquals(WidgetTheme.Ocean, WidgetTheme.read(ctx))
        open("Large")
        snapshot("BalanceOcean")
        ui.onNode(hasContentDescription("Open timer", substring = true)).performScrollTo()
        snapshot("CaptureOcean")
        ui.onNode(hasContentDescription("Log weight", substring = true)).performScrollTo()
        snapshot("JourneyOcean")
        open("Small")
        open("Midnight")
        snapshot("BalanceSmall")
        open("Medium")
        open("Glass")
        snapshot("BalanceGlass")
        open("Light")
        snapshot("BalanceLight")
        open("Auto")
    }

    @Test
    fun signatureActions() {
        sample()
        val ctx = ui.activity
        val original = ctx.intent
        val b = book
        fun tap(kind: TileKind, id: Int, expect: Panel, width: Float = 320f) {
            ui.runOnIdle {
                b.select(0)
                val widget = widgetSummary(ctx, kind.provider, b.profile, b.entries, width, 162f)
                val view = widget.apply(ctx, android.widget.FrameLayout(ctx))
                assertTrue(view.findViewById<android.view.View>(id).performClick())
            }
            ui.waitUntil(5500) { b.route?.panel == expect }
            ui.runOnIdle { ctx.intent = original }
        }
        try {
            tap(TileKind.Balance, R.id.log_meal, Panel.Food)
            assertEquals("quick", b.route?.text)
            tap(TileKind.Journey, R.id.shell, Panel.Number)
            assertEquals(Kind.Weight, b.route?.entry?.kind)
            tap(TileKind.Fasting, R.id.shell, Panel.Fasting)
            tap(TileKind.Capture, R.id.enter_meal, Panel.EditMeal, 154f)
            tap(TileKind.Balance, R.id.food_camera, Panel.MealScan, 154f)
            ui.runOnIdle { assertNotNull(b.scanner) }
            Thread.sleep(1450)
            snapshot("BalanceScanner")
            tap(TileKind.Capture, R.id.food_camera, Panel.MealScan)
        } finally { ui.runOnIdle { ctx.intent = original } }
    }

    private fun syntheticCode(code: String): android.graphics.Bitmap {
        // Render the public EAN test number, with quiet zones, entirely on the test device.
        val left = "0001101 0011001 0010011 0111101 0100011 0110001 0101111 0111011 0110111 0001011".split(" ")
        val right = left.map { seq -> seq.map { if (it == '0') '1' else '0' }.joinToString("") }
        val parity = "LLLLLL LLGLGG LLGGLG LLGGGL LGLLGG LGGLLG LGGGLL LGLGLG LGLGGL LGGLGL".split(" ")[code[0].digitToInt()]
        val bits = buildString {
            append("101")
            for (i in 1..6) {
                val digit = code[i].digitToInt()
                append(if (parity[i - 1] == 'L') left[digit] else right[digit].reversed())
            }
            append("01010")
            for (i in 7..12) append(right[code[i].digitToInt()])
            append("101")
        }
        val bmp = android.graphics.Bitmap.createBitmap(720, 440, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(android.graphics.Color.WHITE)
        val paint = android.graphics.Paint().apply { color = android.graphics.Color.BLACK }
        bits.forEachIndexed { i, bit ->
            if (bit == '1') c.drawRect(75f + 6*i, 70f, 81f + 6*i, 370f, paint)
        }
        return bmp
    }

    private fun readFrames(bmp: android.graphics.Bitmap, label: Boolean = false): String {
        val result = mutableListOf<String>()
        val reader = PacketReader(label, { result.add(it) }, { result.add(it) }, { error("Detector failed") })
        try {
            val image = com.google.mlkit.vision.common.InputImage.fromBitmap(bmp, 0)
            repeat(3) {
                val latch = java.util.concurrent.CountDownLatch(1)
                reader.process(image) { latch.countDown() }
                assertTrue("Detector timed out on frame $it", latch.await(if (label) 60L else 12L, java.util.concurrent.TimeUnit.SECONDS))
                if (it == 0) assertTrue(result.isEmpty())
            }
            return result.single()
        } finally { reader.close(); bmp.recycle() }
    }

    @Test
    fun indianPackets() {
        fresh()
        val ctx = ui.activity
        check(ctx.packageName == "app.nouri.checks.preview")
        val store = ProductStore(ctx)
        store.clear()
        val numbers = "8901491100519 8901491101844 8901491981699 8901719134852 8901719101038 8901058000290 8901233029856 8901058005639 8901719101014".split(' ')
        val fixtures = numbers.all { File(ctx.cacheDir, "india-$it.json").isFile }
        for (id in numbers) {
            val match = readFrames(syntheticCode(id))
            assertEquals(id, match)
            if (!fixtures) continue
            val json = org.json.JSONObject(File(ctx.cacheDir, "india-$id.json").readText())
            kotlinx.coroutines.runBlocking {
                val first = store.find(match, Profile()) { json }
                val next = store.find(id, Profile()) { error("Unexpected network call") }
                assertFalse(first.cached)
                assertTrue(next.cached)
                assertEquals(first.packet, next.packet)
                val packet = next.packet
                assertEquals(id, packet.code)
                assertEquals(id in listOf("8901058000290", "8901719134852"), packet.warning != null)
                android.util.Log.i("NouriPacketTest", "$id ${packet.name} ${packet.pack} ${packet.warning ?: "OK"}")
            }
        }
        org.junit.Assume.assumeTrue("Copy the public product fixtures into the disposable test cache", fixtures)
        val b = book
        fun load(id: String) {
            ui.runOnIdle { b.open(Panel.Barcode, b.newMeal().copy(code = id)) }
            ui.waitUntil(7000) { ui.onAllNodesWithText("Saved on device").fetchSemanticsNodes().isNotEmpty() }
        }
        load("8901719134852")
        text("Scan nutrition label").assertExists()
        text("Add to diary").assertDoesNotExist()
        snapshot("CheckData")
        ui.runOnIdle { b.done() }
        load("8901491981699")
        text("Add to diary").assertIsNotEnabled()
        tag("packetAmount").performScrollTo().performTextReplacement("30")
        text("Add to diary").assertIsEnabled()
        ui.runOnIdle { b.done(); b.configure(b.profile.copy(style = "Light")) }
        load("8901491101844")
        text("50 g pack").assertExists()
        snapshot("PacketLight")
        open("Half")
        text("25 g").assertExists()
        snapshot("PacketHalf")
        open("Custom")
        tag("packetAmount").performScrollTo().performTextReplacement("30")
        open("Snack")
        open("Add to diary")
        ui.runOnIdle {
            val entry = b.entries.single()
            assertEquals("Snack",entry.group)
            assertEquals("8901491101844",entry.code)
            assertEquals(30.0,entry.grams,.001)
            assertEquals(161.69455,entry.nutrient(Metric.Energy),.01)
        }
        store.clear()
    }

    @Test
    fun printedLabelRecognition() {
        val bmp = android.graphics.Bitmap.createBitmap(720, 485, android.graphics.Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(bmp)
        c.drawColor(android.graphics.Color.WHITE)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.BLACK
            textSize = 40f
        }
        c.drawText("Nutrition per 100 g", 55f, 70f, paint)
        listOf("Energy" to "420 kcal", "Protein" to "12 g", "Carbohydrate" to "66 g", "Total fat" to "12 g")
            .forEachIndexed { i, (name, value) ->
                c.drawText(name, 55f, 150f + i*80, paint)
                c.drawText(value, 480f, 150f + i*80, paint)
            }
        val text = readFrames(bmp, true)
        val facts = requireNotNull(readNutritionLabel(text)) { text }
        assertEquals(420.0, facts.values[0], .1)
        assertEquals(12.0, facts.values[1], .1)
        assertEquals(66.0, facts.values[2], .1)
        assertEquals(12.0, facts.values[3], .1)
    }

    @Test
    fun automaticKurkure() {
        org.junit.Assume.assumeTrue(androidx.test.platform.app.InstrumentationRegistry.getArguments()
            .getString("packetCamera") == "true")
        fresh()
        val ctx = ui.activity
        check(ctx.packageName == "app.nouri.checks.preview")
        val b = book
        val original = ctx.intent
        ProductStore(ctx).clear()
        try {
            ui.runOnIdle {
                widgetSummary(ctx, CaptureTile::class.java, b.profile, b.entries)
                    .apply(ctx, android.widget.FrameLayout(ctx))
                    .findViewById<android.view.View>(R.id.scan_code).performClick()
            }
            ui.waitUntil(6000) { b.route?.panel == Panel.Barcode }
            ui.runOnIdle { ctx.intent = original }
            snapshot("BarcodeCamera")
            ui.waitUntil(25000) { ui.onAllNodesWithText("Review product").fetchSemanticsNodes().isNotEmpty() }
            text("8901491100519").assertExists()
            text("78 g pack").assertExists()
            Thread.sleep(2000)
            snapshot("PacketReview")
            assertTrue(b.entries.isEmpty())
            open("Half")
            open("Add to diary")
            ui.runOnIdle {
                assertEquals(1, b.entries.size)
                val entry = b.entries.single()
                assertEquals(39.0, entry.grams, .001)
                assertEquals(217.23, entry.nutrients.first(), .01)
            }
        } finally { ui.runOnIdle { ctx.intent = original } }
    }

    @Test
    fun captureTools() {
        sample()
        val ctx = ui.activity
        val b = book
        val original = ctx.intent
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        // Intercept system activities on the emulator. No photo or recording is made.
        val cancel = android.app.Instrumentation.ActivityResult(android.app.Activity.RESULT_CANCELED, null)
        val actions = listOf(R.id.speak_meal to android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        for ((id, action) in actions) {
            val monitor = instrumentation.addMonitor(android.content.IntentFilter(action), cancel, true)
            try {
                ui.runOnIdle {
                    b.select(0)
                    widgetSummary(ctx, CaptureTile::class.java, b.profile, b.entries, 154f, 150f)
                        .apply(ctx, android.widget.FrameLayout(ctx))
                        .findViewById<android.view.View>(id).performClick()
                }
                ui.waitUntil(6000) { monitor.hits > 0 }
                ui.runOnIdle {
                    assertEquals(Panel.Scan, b.route?.panel)
                    assertEquals("", b.route?.text)
                }
            } finally {
                instrumentation.removeMonitor(monitor)
                ui.runOnIdle { ctx.intent = original }
            }
        }
    }

    @Test
    fun liveFastingWidget() {
        fresh()
        val ctx = ui.activity
        check(ctx.packageName == "app.nouri.checks.preview")
        val manager = android.appwidget.AppWidgetManager.getInstance(ctx)
        val host = ui.runOnIdle { android.appwidget.AppWidgetHost(ctx, 917) }
        val fast = Entry(Kind.Fast, group = "16", started = System.currentTimeMillis() - 4_200_000L)
        val id = host.allocateAppWidgetId()
        try {
            org.junit.Assume.assumeTrue(manager.bindAppWidgetIdIfAllowed(id,
                android.content.ComponentName(ctx, FastingTile::class.java)))
            val view = ui.runOnIdle {
                host.startListening()
                val v = host.createView(ctx, id, manager.getAppWidgetInfo(id))
                val parent = ctx.findViewById<android.view.ViewGroup>(android.R.id.content)
                val scale = ctx.resources.displayMetrics.density
                parent.addView(v, (320 * scale).roundToInt(), (160 * scale).roundToInt())
                book.commit(listOf(fast))
                v
            }
            fun remaining() = view.findViewById<android.widget.Chronometer>(R.id.remaining)?.text?.toString()
            ui.waitUntil(6000) { remaining()?.isNotEmpty() == true }
            val before = remaining()
            ui.waitUntil(4000) { remaining() != null && before != remaining() }
            ui.runOnIdle { book.commit(listOf(fast.copy(amount = 70.0))) }
            ui.waitUntil(5000) { remaining() == null }
            ui.runOnIdle { (view.parent as android.view.ViewGroup).removeView(view) }
        } finally { ui.runOnIdle { host.stopListening(); host.deleteHost() } }
    }

    @Test
    fun signatureLayouts() {
        sample()
        val ctx = ui.activity
        val b = book
        check(ctx.packageName == "app.nouri.checks.preview")
        val fast = Entry(Kind.Fast, group = "16", started = System.currentTimeMillis() - 21400000L)
        val config = b.profile.copy(targetWeight = 72.0)
        val rows = b.entries + fast + journeySamples()
        val design = androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("design") == "true"
        val sizes = listOf(154 to 150, 320 to 158, 320 to 222)
        for (theme in listOf(WidgetTheme.Midnight, WidgetTheme.Ocean, WidgetTheme.Light, WidgetTheme.Transparent)) {
            for ((width, height) in sizes) {
                val screen = ui.runOnIdle {
                    val frame = android.widget.FrameLayout(ctx)
                    val density = ctx.resources.displayMetrics.density
                    val w = (width * density).roundToInt()
                    val h = (height * density).roundToInt()
                    val bitmap = android.graphics.Bitmap.createBitmap(w, (h+16) * 4, android.graphics.Bitmap.Config.ARGB_8888)
                    val canvas = android.graphics.Canvas(bitmap)
                    canvas.drawColor(0xff5e6582.toInt())
                    for (kind in signatureTiles) {
                        val tile = TileData(kind, config, rows, b.today)
                        val view = signatureViews(ctx, tile, width.toFloat(), height.toFloat(), theme.night(true), theme)
                            .apply(ctx, frame)
                        val exact = android.view.View.MeasureSpec.EXACTLY
                        view.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, exact),
                            android.view.View.MeasureSpec.makeMeasureSpec(h, exact))
                        view.layout(0, 0, w, h)
                        if (kind == TileKind.Balance || kind == TileKind.Capture) {
                            val camera = view.findViewById<android.view.View>(R.id.food_camera)
                            assertEquals("Capture food", camera.contentDescription)
                            assertTrue(camera.isClickable && camera.width > 0 && camera.height > 0)
                        }
                        if (kind == TileKind.Capture) for (id in listOf(R.id.scan_code,R.id.speak_meal,R.id.enter_meal)) {
                            assertTrue(view.findViewById<android.view.View>(id).isClickable)
                        }
                        if (kind == TileKind.Fasting) {
                            val chrono = view.findViewById<android.widget.Chronometer>(R.id.remaining)
                            assertTrue(chrono.isCountDown)
                            assertTrue(chrono.base > android.os.SystemClock.elapsedRealtime())
                        }
                        view.draw(canvas)
                        canvas.translate(0f, h + 16f)
                    }
                    bitmap
                }
                if (design) File(ctx.cacheDir, "Tiles${theme.name}$height.png").outputStream().use {
                    screen.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
                screen.recycle()
            }
        }
    }

    @Test
    fun homescreenWidgets() {
        sample()
        ui.runOnIdle {
            val ctx = ui.activity
            if (androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("design") == "true") {
                // Launcher picker art uses only sample data, never a user's diary.
                check(ctx.packageName == "app.nouri.checks.preview")
                for (kind in TileKind.entries) {
                    val example = book.dayRows + (1L..3L).map { Entry(Kind.Meal, book.today.minusDays(it)) }
                    val tile = TileData(kind, book.profile.copy(targetWeight = 72.0),
                        example + journeySamples() + Entry(Kind.Fast, group = "16", started = System.currentTimeMillis() - 21400000L), book.today)
                    val bitmap = tileArt(ctx, tile, 320f, if (kind == TileKind.Balance) 206f else 140f,
                        true, if (kind in signatureTiles) WidgetTheme.Ocean else WidgetTheme.Auto)
                    File(ctx.cacheDir, "picker_${kind.name.lowercase()}.png").outputStream().use {
                        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                    }
                    bitmap.recycle()
                }
            }
            for ((provider, label) in
                listOf(
                    DailyTile::class.java to "1,260 / 2,250 kcal",
                    WaterTile::class.java to "1250 / 2000 ml",
                    ProteinTile::class.java to "82 / 140 g",
                    VoiceTile::class.java to "Coach",
                )) {
                val widget = widgetSummary(ctx, provider, book.profile, book.dayRows)
                val content = widget.apply(ctx, android.widget.FrameLayout(ctx))
                assertEquals(
                    label,
                    content.findViewById<android.widget.ImageView>(R.id.widget_face).contentDescription.toString(),
                )
            }
        }
    }

    @Test
    fun planFromText() {
        fresh()
        ui.runOnIdle { book.open(Panel.Plan) }
        input("Routine name", "Monday")
        // Invoking the accessible action avoids tapping the previous position while the IME moves.
        fun activate(label: String) {
            text(label)
                .performScrollTo()
                .assertIsDisplayed()
                .assertIsEnabled()
                .performSemanticsAction(SemanticsActions.OnClick)
            ui.waitForIdle()
        }
        activate("Paste exercises")
        activate("Try an example")
        activate("Add 5 sets")
        text("Sets · 5").assertExists()
        activate("Save routine")
        ui.runOnIdle {
            val lifts = book.entries.single().lifts
            assertEquals(5, lifts.size)
            assertEquals(8.0, lifts.last().kg, .01)
        }
    }

    @Test
    fun measurementChart() {
        fresh()
        ui.runOnIdle {
            val row = Entry(Kind.Measurement, book.today, "Waist", 73.0)
            book.commit(listOf(row, row.fresh(book.today.minusDays(10)).copy(amount = 74.0)))
            book.select(1)
        }
        open("Detailed trends")
        open("30 days")
        open("7 days")
        open("14 days")
        text("Calories").performClick()
        text("Waist").performScrollTo().performClick()
        text("First to latest  ·  -1 cm").performScrollTo().assertIsDisplayed()
        open("Open this day")
        tag("tab0").assertIsSelected()
    }

    @Test
    fun requestIsADraft() {
        fresh()
        ui.runOnIdle { book.open(Panel.Scan, book.newMeal(), "Log 350 ml water") }
        open("Review entry")
        ui.runOnIdle { assertTrue(book.entries.isEmpty()) }
        open("Save Water")
        ui.runOnIdle { assertEquals(350.0, book.dayRows.value(Metric.Water), .01) }
    }

    @Test
    fun reportLinksToSource() {
        sample()
        tag("details").performClick()
        open("Ingredient intake")
        open("Oats")
        ui.onNode(hasText("Blueberry oats") and hasAnyAncestor(hasTestTag("ingredientList")))
            .performScrollTo()
            .performClick()
        text("Blueberry oats").assertExists()
        tag("ingredient0").assertExists()
        ui.onNodeWithContentDescription("Edit meal").performClick()
        text("Meal details").assertExists()
    }

    @Test
    fun motionChoiceAndProductFields() {
        fresh()
        ui.runOnIdle {
            book.configure(
                book.profile.copy(reducedMotion = true, productFields = listOf("traces"))
            )
            assertEquals(book.profile, decodeProfile(book.profile.encode()))
            val old =
                book.profile.encode().apply {
                    remove("productFields")
                    remove("reducedMotion")
                }
            assertEquals(Profile(), decodeProfile(old))
            book.open(Panel.Movement, Entry(Kind.Exercise, label = "Push-up"))
        }
        text("Play").assertExists()
        open("Slow")
        ui.runOnIdle { book.open(Panel.ProductFields) }
        text("Traces").assertExists()
    }

    @Test
    fun batchImportAndPhotoLinks() {
        fresh()
        val source = File(ui.activity.cacheDir, "sample.jpg")
        val image =
            android.graphics.Bitmap.createBitmap(320, 140, android.graphics.Bitmap.Config.ARGB_8888)
        source.outputStream().use {
            image.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it)
        }
        image.recycle()
        try {
            val store = ui.runOnIdle { book }
            ui.runOnIdle {
                store.importPhotos(
                    listOf(
                        Uri.fromFile(source),
                        Uri.fromFile(File(source.parentFile, "missing.jpg")),
                    )
                )
            }
            ui.waitUntil(15000) { store.busy.isEmpty() }
            ui.runOnIdle {
                val photo = book.entries.single()
                assertEquals(Kind.Photo, photo.kind)
                assertTrue(book.image(photo).isFile)
                book.commit(listOf(Entry(Kind.Exercise, label = "Cable pull", photo = photo.photo)))
                val reference = summarizePhotos(book.archive.images, book.entries).single()
                assertEquals(2, reference.linked.size)
                assertEquals(book.image(photo).length(), reference.bytes)
                book.open(Panel.Photos)
            }
            open("To log")
            ui.runOnIdle { book.open(Panel.Storage) }
            ui.waitUntil(15000) {
                ui.onAllNodesWithText("2 linked", substring = true)
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            ui.onNodeWithText("2 linked", substring = true).performClick()
            open("Unlink photo")
            open("Remove photo")
            ui.runOnIdle {
                val remaining = book.entries.single { it.kind == Kind.Photo }
                assertTrue(book.image(remaining).isFile)
                assertEquals("", book.entries.single { it.kind == Kind.Exercise }.photo)
            }
        } finally {
            source.delete()
        }
    }

    @Test
    fun recoverMealDraft() {
        fresh()
        ui.runOnIdle { book.open(Panel.EditMeal, book.newMeal()) }
        input("Food name", "Chilli noodles")
        input("Calories (kcal)", "320")
        ui.runOnIdle { book.done() }
        ui.runOnIdle {
            assertTrue(book.entries.isEmpty())
            val loaded = MealDrafts(ui.activity).items.single()
            assertEquals("Chilli noodles", loaded.name)
            assertEquals("320", loaded.values[0])
        }
        tag("diary").performScrollToNode(hasText("Resume meal"))
        text("Resume meal").performClick()
        tag("saveMeal").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        ui.runOnIdle {
            assertEquals(320.0, book.dayRows.value(Metric.Energy), .01)
            assertTrue(MealDrafts(ui.activity).items.isEmpty())
        }
    }

    @Test
    fun pauseAndResume() {
        fresh()
        tag("diary").performScrollToNode(hasText("Flex day"))
        text("Flex day").performClick()
        open("Use flex day")
        text("Goals paused").assertExists()
        ui.runOnIdle {
            assertTrue(book.today in decodeProfile(book.profile.encode()).flexDays)
            assertTrue(book.entries.isEmpty())
            book.open(Panel.Breaks)
        }
        open("Resume goals")
        ui.runOnIdle { assertTrue(book.profile.flexDays.isEmpty()) }
    }

    @Test
    fun patternsAndDailyCard() {
        sample()
        ui.runOnIdle { book.open(Panel.Patterns) }
        open("30 days")
        text("Most repeated meal").assertExists()
        open("Day")
        ui.runOnIdle { book.open(Panel.DayCard) }
        ui.waitUntil(15000) {
            ui.onAllNodesWithText("Save image").fetchSemanticsNodes().isNotEmpty()
        }
        open("Light")
        ui.waitUntil(15000) {
            ui.onAllNodesWithText("Share image").fetchSemanticsNodes().isNotEmpty()
        }
        ui.runOnIdle {
            val bitmap = renderDay(ui.activity, book.dayRows, book.date, book.profile, false)
            assertEquals(1080, bitmap.width)
            assertEquals(1440, bitmap.height)
            bitmap.recycle()
        }
    }

    @Test
    fun localPlate() {
        sample()
        ui.runOnIdle { book.open(Panel.Scan, book.newMeal(), "half a rice bowl and Greek yogurt") }
        open("Review portions")
        open("Adjust individual portions")
        ui.onAllNodesWithText("½").onLast().performScrollTo().performClick()
        open("Apply portions")
        tag("saveMeal").performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        ui.runOnIdle {
            val row = book.entries.single { it.label == "Rice bowl + Greek yogurt" }
            assertEquals(420.0, row.nutrient(Metric.Energy), .01)
            assertEquals(2, row.parts.size)
            assertTrue(book.drafts.items.isEmpty())
        }
    }

    private fun captureExamples() {
        val device =
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation
        val out = File(ui.activity.cacheDir, "showcase").apply { mkdirs() }
        fun capture(label: String, show: () -> Unit) {
            ui.runOnIdle {
                book.done()
                book.notice = null
                show()
            }
            ui.waitForIdle()
            Thread.sleep(1050)
            val image = requireNotNull(device.takeScreenshot())
            File(out, "$label.png").outputStream().use {
                image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
            }
            image.recycle()
        }
        capture("home") { book.select(0) }
        capture("patterns") { book.open(Panel.Patterns) }
        capture("flex") { book.open(Panel.Breaks) }
        capture("daily") { book.open(Panel.DayCard) }
        capture("plate") {
            book.open(Panel.Scan, book.newMeal(), "half a rice bowl and Greek yogurt")
        }
        capture("light") { book.configure(book.profile.copy(style = "Light", accent = 1)) }
        ui.runOnIdle { book.configure(book.profile.copy(style = "Dark", accent = 0)) }
        capture("ingredients") { book.open(Panel.Ingredients) }
        capture("request") { book.open(Panel.Scan, book.newMeal(), "Log 350 ml water") }
        capture("product") { book.open(Panel.ProductFields) }
        capture("motion") {
            book.configure(book.profile.copy(reducedMotion = true))
            book.open(
                Panel.Movement,
                Entry(Kind.Exercise, label = "Push-up", group = "Chest", note = "Bodyweight"),
            )
        }
        ui.runOnIdle { book.configure(book.profile.copy(reducedMotion = false)) }
        capture("add") { book.open(Panel.Add) }
        capture("progress") { book.select(1) }
        capture("review") { book.open(Panel.Review) }
        capture("coach") { book.select(2) }
        capture("settings") { book.select(3) }
        capture("setup") { book.open(Panel.ProfileGuide) }
        capture("workouts") { book.select(4) }
        capture("plan") { book.open(Panel.Split) }
        capture("timer") { book.open(Panel.Outdoor) }
        capture("month") {
            book.select(0)
            book.open(Panel.Month)
        }
        capture("routine") {
            book.select(4)
            book.open(
                Panel.Plan,
                Entry(
                    Kind.Routine,
                    label = "Upper body",
                    lifts = listOf(Lift("Hammer curl", 10, 12.0), Lift("Lateral raise", 8, 6.0)),
                ),
            )
        }
        capture("controls") { book.open(Panel.Layout) }
        capture("recipe") {
            book.open(
                Panel.Recipe,
                Entry(
                    Kind.Meal,
                    label = "Blueberry oats",
                    amount = 1.0,
                    parts =
                        listOf(
                            Portion("Oats", 65.0, listOf(250.0)),
                            Portion("Greek yogurt", 135.0, listOf(110.0)),
                            Portion("Blueberries", 105.0, listOf(60.0)),
                        ),
                ),
            )
        }
        ui.runOnIdle { book.select(0) }
    }

    @Test
    fun seedPreview() {
        sample()
        if (
            androidx.test.platform.app.InstrumentationRegistry.getArguments()
                .getString("showcase") == "true"
        )
            captureExamples()
        ui.runOnIdle {
            assertEquals(
                1260.0,
                Archive(ui.activity)
                    .read()
                    .entries
                    .filter { it.day == book.today }
                    .value(Metric.Energy),
                .001,
            )
        }
    }
}
