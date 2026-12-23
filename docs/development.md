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

## Source map

| Area | Start here |
| --- | --- |
| App state and local storage | [Journal](../app/src/main/java/app/nouri/Journal.kt) · [Archive](../app/src/main/java/app/nouri/Archive.kt) |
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
