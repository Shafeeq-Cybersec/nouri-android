# Developing Nouri

[Project overview](../README.md) · [Screen gallery](gallery.md)

## Build targets

The Android app is a single Gradle module. Use SDK 37, a JDK that can launch the wrapper, and the JDK 25 toolchain selected by [Gradle’s daemon criteria](../gradle/gradle-daemon-jvm.properties). The app compiles Java 17 bytecode, supports Android 9 and newer, and targets API 36. Point `ANDROID_HOME` at the SDK or let Android Studio create an untracked `local.properties`.

| Target | Application ID | Command |
| --- | --- | --- |
| Standard debug | `app.nouri.journal` | `./gradlew :app:assembleDebug` |
| Preview with examples | `app.nouri.journal.preview` | `./gradlew -PisolatedPreview :app:assembleDebug` |
| Disposable UI checks | `app.nouri.checks.preview` | `./gradlew -PisolatedPreview -I tools/test-only.gradle :app:assembleDebug :app:assembleDebugAndroidTest` |

The standard and Preview builds write to the same output directory. Build the intended variant before installing. On Windows replace `./gradlew` with `.\gradlew.bat`.

## Verification

```sh
./gradlew -PisolatedPreview :app:testDebugUnitTest :app:lintRelease
node --test support/worker.test.mjs
```

**Use a disposable emulator for instrumentation.** The UI suite writes sample data and resets its test diary. Start an empty emulator and ensure it is the only connected Android target before running the following command. The test-only Gradle script gives the runner a separate app identity.

```sh
./gradlew -PisolatedPreview -I tools/test-only.gradle :app:connectedDebugAndroidTest
```

See the [UI scenarios](../app/src/androidTest/java/app/nouri/NouriFlows.kt) and [connection tests](../app/src/androidTest/java/app/nouri/SavedConnectionTest.kt). Provider tests use fixtures. Some photo scenarios require an optional local image and skip when it is absent.

### Reminders, home screen widgets and updates

The isolated UI checks include `rhythmAlerts`, `rhythmGallery`, `homescreenWidgets`, `boundWaterWidget`, `releasePreview` and `simulatedRelease`. The host test needs a temporary binding grant on the disposable emulator. Replace SERIAL with the emulator serial. Grant the permission after installing the test build. Revoke it when the test finishes.

```sh
adb -s SERIAL shell pm grant app.nouri.checks.preview android.permission.POST_NOTIFICATIONS
adb -s SERIAL shell appwidget grantbind --package app.nouri.checks.preview --user 0
adb -s SERIAL shell am instrument -w -e class app.nouri.NouriFlows#boundWaterWidget app.nouri.checks.preview.test/androidx.test.runner.AndroidJUnitRunner
adb -s SERIAL shell appwidget revokebind --package app.nouri.checks.preview --user 0
```

With `-e design true`, the widget test exports nine picker previews into the test app’s cache. The previews use fixtures. The gallery and launcher share `WidgetArt.kt` and `WidgetPainter.kt`. The launcher uses a native Android Chronometer for active fasts.

The widget checks are `homescreenWidgets`, `boundWaterWidget`, `signatureActions`, `signatureGallery`, `signatureLayouts`, `liveFastingWidget` and `captureTools`. On the disposable emulator, grant the test package camera access for the capture checks and widget binding for the two host tests. The voice test intercepts the system intent. Use a virtual scene camera for the food scanner preview.

### Hands-free barcode checks

Use the isolated test application on a disposable emulator. The scanner processes real ML Kit frames. `printedLabelRecognition` checks an English nutrition table. `indianPackets` renders nine EAN-13 barcodes for Kurkure, Lay’s, Parle-G, Maggi and Cadbury Dairy Milk. To exercise product parsing and offline reuse, put the matching Open Food Facts v2 responses in the test application's private `cache/india-<code>.json` files using the numbers in `NouriFlows.indianPackets`. The catalogue changes over time, so compare the two expected warning cases with the responses before changing assertions. The fixtures are for testing only.

For `automaticKurkure`, use an emulator rear camera with an image of the EAN-13 code `8901491100519` centered in the viewfinder, internet access, camera permission and the instrumentation flag `-e packetCamera true`. The test opens the Quick Capture widget action, waits for the product without pressing a shutter, checks that nothing has been logged and then saves a half portion. This live test expects the 78 g listing.

### Opt-in checks on a physical phone

Use the isolated QA build and its matching instrumentation APK. Verify that the runner targets `app.nouri.checks.preview` before starting. Select one method at a time with `adb -s SERIAL shell am instrument -w -e class app.nouri.PhoneChecks#METHOD -e FLAG VALUE app.nouri.checks.preview.test/androidx.test.runner.AndroidJUnitRunner`. These checks replace the QA diary with sample data. Each needs its corresponding flag.

| Method | Flag | Value | Check |
| --- | --- | --- | --- |
| `scheduledReminder` | `liveReminder` | `true` | Allow notifications for the QA app. Run once with Alarms & reminders off and `-e expectPrecise false`, then again with access on and `-e expectPrecise true`. The awake-device check measures actual posting lag, requires less than five seconds in precise mode, verifies the 15-minute snooze schedule when available and cancels test alarms. Read `NouriQA` in logcat. |
| `wrapper` | `livePacket` | `true` | Allow camera access and present a retail barcode. Both an exact listing and a recognized code without a listing must leave the diary unchanged. Compare product identity with the physical pack separately. |
| `missingProductRoundTrip` | `missingCode` | A valid retail code that returns 404 | Check the live missing-product path, enter a synthetic portion in the test diary and scan the same code again. |
| `repeatedWidgetWrites` | `timings` | `true` | Measure main-thread work on a 1,200-entry diary. Check `NouriQA` in logcat. Times exclude asynchronous launcher rendering. |

### Publishing

The website APK uses `app.nouri.journal.preview`. Its updater checks published GitHub releases including prereleases with a numeric `vX.Y.Z` tag and an uploaded `Nouri.apk`. It ignores drafts and versions at or below the installed version. Use a higher version name and code and the same signing identity for the next downloadable update. Review `thisRelease` in `ReleaseScreen.kt` before each release. The separate standard package does not offer the preview APK.

## Source map

| Area | Start here |
| --- | --- |
| App state and local storage | [Journal](../app/src/main/java/app/nouri/Journal.kt) · [Archive](../app/src/main/java/app/nouri/Archive.kt) |
| Reminders and widgets | [Schedule](../app/src/main/java/app/nouri/Glance.kt) · [Reminder logic](../app/src/main/java/app/nouri/Reminders.kt) · [Widgets](../app/src/main/java/app/nouri/Widgets.kt) |
| Preview updates | [Release checks](../app/src/main/java/app/nouri/Releases.kt) · [Dialogs](../app/src/main/java/app/nouri/ReleaseScreen.kt) |
| First launch and [personalized goals](personalized-plan.md) | [Onboarding](../app/src/main/java/app/nouri/Onboarding.kt) · [PlanEstimate](../app/src/main/java/app/nouri/PlanEstimate.kt) · [PlanReview](../app/src/main/java/app/nouri/PlanReview.kt) |
| Food search and logging | [FoodCatalog](../app/src/main/java/app/nouri/FoodCatalog.kt) · [QuickFood](../app/src/main/java/app/nouri/QuickFood.kt) |
| Photo recognition | [MealScan](../app/src/main/java/app/nouri/MealScan.kt) · [OfflineFood](../app/src/main/java/app/nouri/OfflineFood.kt) · [GeminiMeal](../app/src/main/java/app/nouri/GeminiMeal.kt) |
| Portions and repeat scans | [ScanNutrition](../app/src/main/java/app/nouri/ScanNutrition.kt) · [ScanCache](../app/src/main/java/app/nouri/ScanCache.kt) |
| Provider selection and keys | [Connections](../app/src/main/java/app/nouri/Connections.kt) · [ConnectionVault](../app/src/main/java/app/nouri/ConnectionVault.kt) |
| Preview data | [Examples](../app/src/preview/java/app/nouri/Examples.kt) |

### Nutrition data

The [importer](../tools/import_foods.py) describes the two USDA FoodData Central downloads needed to regenerate the bundled catalog. It also records the ingredient weights for Nouri recipe estimates. A normal build uses the packaged catalog and the [AIY food classifier](../app/src/main/assets/licenses/aiy-food.txt) without fetching datasets.

A repeat import can use a local fingerprint of the normalized image to load the initial result. The private cache is limited to 32 estimates and reuses results for up to seven days. Scans with a note are excluded. Choosing **Forget this estimate** in the review menu removes the cached item. Portions and cooking adjustments apply to the current meal.

## Release configuration

Keep signing files, service credentials and provider keys outside this repository. App users enter their own provider keys inside Nouri. Builds do not require a bundled model API key.

For a store build, set the following values through private CI configuration or user-level Gradle properties.

| Configuration | Purpose |
| --- | --- |
| `nouriPublisher`, `nouriContact` | Public publisher and support details for the generated policy |
| `nouriPolicyUrl`, `nouriReportUrl` | Published HTTPS privacy page and report endpoint |
| `nouriMetaAppId` | Optional public identifier for [Instagram Stories](story-sharing.md) |
| `NOURI_UPLOAD_STORE`, `NOURI_UPLOAD_ALIAS` | Environment variables for the private upload keystore and alias |
| `NOURI_STORE_PASSWORD`, `NOURI_KEY_PASSWORD` | Passwords supplied through the build environment |

Run `./gradlew :app:generateNouriPrivacy` to render the [policy template](privacy-policy.txt) and inspect the generated site in `app/build/nouri-site`. The optional [support worker](../support/worker.mjs) serves those assets and accepts reports at `/reports`. Its [example configuration](../support/wrangler.example.toml) requires a private namespace and a rate-limit binding.

Run `./gradlew :app:playCandidate` only after setting up the standard package, signing identity, published policy and report service. This task builds and checks artifacts locally. It does not submit to Google Play.
