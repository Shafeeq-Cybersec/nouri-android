<p align="center">
  <a href="docs/gallery.md"><img src="docs/showcase/nouri.jpg" width="100%" alt="Nouri for Android, with the same sample day in light and dark mode"></a>
</p>

<p align="center">
  <a href="https://shafeeq-cybersec.github.io/nouri-app/"><strong>Download Nouri</strong></a> &nbsp; · &nbsp;
  <a href="https://shafeeq-cybersec.github.io/nouri-app/#widgets">Preview the widgets</a> &nbsp; · &nbsp;
  <a href="docs/gallery.md"><strong>Explore the screens</strong></a> &nbsp; · &nbsp;
  <a href="#run-nouri">Run Nouri</a> &nbsp; · &nbsp;
  <a href="#connect-a-model">Connect a model</a> &nbsp; · &nbsp;
  <a href="docs/development.md">Developer guide</a>
</p>

# Nouri for Android

Nouri brings meals, hydration, activity and weekly progress into one Android journal. Start without an account, search **13,232 foods and recipes** offline, and keep your diary on your device. If you want a second opinion on a meal, connect an image model with your own key.

**Nouri 0.22.0** &nbsp; · &nbsp; Android 9+ &nbsp; · &nbsp; Kotlin &nbsp; · &nbsp; Jetpack Compose &nbsp; · &nbsp; LiteRT

[Android preview, build 41](https://github.com/Shafeeq-Cybersec/nouri-app/releases/tag/v0.22.0) · [Installation guide](https://shafeeq-cybersec.github.io/nouri-app/#installation) · [Privacy](https://shafeeq-cybersec.github.io/nouri-app/privacy.html)

## Small habits. Lasting change.

Choose a goal on first launch or open **Settings → Personalized plan**. Review estimated daily energy, protein, carbs, fat and water before saving. Choose **Just track my meals** to skip body questions and keep your current targets. The calculator runs on your device without an account or model connection.

Existing diaries keep their goals on update. Read [how estimates and saved answers work](docs/personalized-plan.md).

## Keep a daily rhythm

In **Settings → Reminders**, choose meal, water, workout or general check-ins. Select your days and quiet hours, then save. Nouri checks your diary before each alert and again after a 15-minute snooze.

For closer timing on Android 12 and later, add a time and tap **Enable precise timing**. Allow **Alarms & reminders** for Nouri, then return and save. Without this optional access, Android may group alerts and send them later. Battery restrictions can affect either mode. If you revoke access, reopen Nouri to restore approximate scheduling.

## Home screen widgets

<a href="https://shafeeq-cybersec.github.io/nouri-app/#widgets"><img src="app/src/main/res/drawable-nodpi/picker_balance.png" width="410" alt="Daily Balance with three goal rings, food search and meal camera shortcuts"></a>

[Try all nine previews on the website](https://shafeeq-cybersec.github.io/nouri-app/#widgets).

Open **Settings → Home screen widgets** to preview your diary in three sizes. Pick Auto, Midnight, Light, Ocean or Glass. Glass lets your wallpaper show through. The theme applies to all nine widgets on this device. Tap **Add widget** to request placement from your launcher.

- **Daily Balance** shows your calorie, protein and water progress. The camera opens the meal scanner. **Log meal** opens food search. Tap the rings to view today.
- **Quick Capture** offers the food camera, barcode camera, voice input and manual entry.
- **Fasting Timer** shows a countdown and local finish time. Open it to choose a duration, start or end an interval.
- **Weight Journey** plots your latest recorded weight for each of up to 30 weigh-in days. Tap to log a new measurement.
- **Today, Water, Protein, Consistency and Coach** give you focused shortcuts. Tapping Water adds your usual serving. Edit or remove it in the water diary. Streaks count days with meals, photos or workouts.

## App updates

The downloadable preview includes **Settings → App updates**. It checks GitHub for new releases about once a day when online. You can switch off automatic checks, opt in to alerts, or try a simulated update. Real downloads open in your browser and require you to approve installation. For an earlier preview without this setting, [install the latest APK](https://shafeeq-cybersec.github.io/nouri-app/#installation) over the existing app.

[![Meal review with a salmon bowl, portion sizes, cooking adjustments and itemized nutrition](docs/showcase/scanner.jpg)](docs/showcase/scan.png)

## From barcode to portion

Open **Barcode** from Quick Capture or the food diary and point the camera at the bars. Once the same valid code appears in two frames, Nouri opens the product without a shutter tap. Check the name and photo against your packet, choose Full pack, Half or Custom, then tap **Add to diary**. When a listing has no net weight, enter the amount you ate. A serving can be smaller than the whole packet.

New lookups use [Open Food Facts](https://world.openfoodfacts.org/). Recent results work offline while cached. If a listing is missing or the numbers look wrong, choose **Scan nutrition label**. Keep the printed English nutrient names and numbers together in the frame. Check the values, the column they refer to and your portion before saving. You can also type a barcode or enter a meal by hand.

If you save a missing product by entering a meal or reading its label, Nouri can recognize that code from your diary offline. **From your diary** shows your last saved portion. Review it before logging another serving. You can still choose **Check Open Food Facts** to refresh the listing.

## From photo to food log

1. **Identify the meal.** Take a photo or choose one from Gallery. Nouri runs a food classifier on the device. Pick a match, search by name, or ask your connected model for help with a mixed plate.
2. **Check the ingredients.** Nouri uses the estimated weights to scale nutrition from matching food records. Each item shows its source. When the library has no clear match, the model’s estimate stays visible.
3. **Adjust and log.** Choose a portion, account for oil or ghee, or edit individual weights. Review the total before adding the meal to your diary.

The same photo can reopen a **saved estimate** without another provider request. Choose **Re-analyze** to review it again. A saved result gives you a consistent starting point. A photo alone cannot determine hidden ingredients, precise weights or allergens.

[![Water tracker, offline Coach and weekly protein chart on three Android screens](docs/showcase/daily.jpg)](docs/gallery.md#daily-routines)

## Make it yours

| | What you can do |
| --- | --- |
| [Food diary](docs/gallery.md#food-and-portions) | Search by quantity, repeat a meal, scan a barcode or nutrition label, and save a favorite. |
| [Daily routines](docs/gallery.md#daily-routines) | Log a glass of water, follow a workout routine, and compare daily protein, calories and water across a week. |
| [Coach](#connect-a-model) | Ask about your diary offline or connect a provider for text and voice conversations. |
| [Sharing](docs/story-sharing.md) | Turn a meal into a story card, assemble **What I Ate Today**, or export a nutrition sticker. |
| [Appearance](docs/gallery.md#today) | New profiles start with Ocean Blue. Choose from 20 accents in light or dark mode. Updates preserve your selection. |

## Run Nouri

Open the project in Android Studio with **Android SDK 37** installed. The Gradle wrapper uses the JDK 25 daemon toolchain. For a sample diary, build the separate Preview app from the repository root.

```sh
./gradlew -PisolatedPreview :app:assembleDebug
```

On Windows, use `gradlew.bat` in place of `./gradlew`. Install `app/build/outputs/apk/debug/app-debug.apk` on a test device. On an empty **Today** screen, choose **Load sample day** or **Load sharing examples**. All screenshots here use fictional data from Preview.

Both builds appear as **Nouri** on Android. The standard build uses `app.nouri.journal`. Preview uses `app.nouri.journal.preview` and has its own storage. To update an existing installation in place, use the same application ID and signing identity. See the [build and testing guide](docs/development.md).

## Connect a model

Open **Settings → Coach access**. Add a key inside Nouri and select separate defaults for **Coach** and **Food scanning**. For example, Groq can answer Coach questions while Gemini handles photos. OpenAI, OpenRouter and custom compatible endpoints are also supported. Food scanning requires an image-capable model.

- Keys can stay in memory for the session. **Remember on this device** encrypts a saved key for each provider using Android Keystore. Saved keys are excluded from diary exports.
- Gemini defaults to **3.5 Flash-Lite** for Coach and food photos. Choose **3.6 Flash** or **3.8 Flash** manually in the model picker. [Check your project limits in AI Studio](https://aistudio.google.com/rate-limit). The optional connection test uses one request. Nouri waits for you to retry if Gemini is busy or reaches a limit.
- **Gemini if unsure** is off by default. When enabled, new scans with an uncertain local result can send the selected photo to Gemini automatically. Provider charges may apply. Turn it off in the scanner or in Coach access.
- Diary backups can contain photos and health information. Store them privately. Read the [privacy policy template](docs/privacy-policy.txt) before configuring a deployment.

## Project and credits

The [developer guide](docs/development.md) covers source layout, tests, the food catalog and release configuration. Application code is provided under the [MIT license](LICENSE). The offline classifier, fonts, icons and sample photography have [separate notices](app/src/main/assets/licenses). Food data comes from [USDA FoodData Central](https://fdc.nal.usda.gov/). Nouri’s recipe estimates use combinations of those ingredients.
