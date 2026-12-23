<p align="center">
  <a href="docs/gallery.md"><img src="docs/showcase/nouri.jpg" width="100%" alt="Nouri for Android, with the same sample day in light and dark mode"></a>
</p>

<p align="center">
  <a href="docs/gallery.md"><strong>Explore the screens</strong></a> &nbsp; · &nbsp;
  <a href="#run-nouri">Run Nouri</a> &nbsp; · &nbsp;
  <a href="#connect-a-model">Connect a model</a> &nbsp; · &nbsp;
  <a href="docs/development.md">Developer guide</a>
</p>

# Nouri for Android

Nouri brings meals, hydration, activity and weekly progress into one Android journal. Start without an account, search **13,232 foods and recipes** offline, and keep your diary on your device. If you want a second opinion on a meal, connect an image model with your own key.

**Preview 0.21.0** &nbsp; · &nbsp; Android 9+ &nbsp; · &nbsp; Kotlin &nbsp; · &nbsp; Jetpack Compose &nbsp; · &nbsp; LiteRT

[![Meal review with a salmon bowl, portion sizes, cooking adjustments and itemized nutrition](docs/showcase/scanner.jpg)](docs/showcase/scan.png)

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
| [Appearance](docs/gallery.md#today) | Choose from 20 accents, switch between light and dark, and customize your daily targets. |

## Run Nouri

Open the project in Android Studio with **Android SDK 37** installed. The Gradle wrapper uses the JDK 25 daemon toolchain. For a sample diary, build the separate Preview app from the repository root.

```sh
./gradlew -PisolatedPreview :app:assembleDebug
```

On Windows, use `gradlew.bat` in place of `./gradlew`. Install `app/build/outputs/apk/debug/app-debug.apk` on a test device. On an empty **Today** screen, choose **Load sample day** or **Load sharing examples**. All screenshots here use fictional data from Preview.

The standard build uses `app.nouri.journal`. Preview uses `app.nouri.journal.preview` and has its own storage. To update an existing installation in place, use the same application ID and signing identity. See the [build and testing guide](docs/development.md).

## Connect a model

Open **Settings → Coach access**. Add a key inside Nouri, test the connection and select separate defaults for **Coach** and **Food scanning**. For example, Groq can answer Coach questions while Gemini handles photos. OpenAI, OpenRouter and custom compatible endpoints are also supported. Food scanning requires an image-capable model.

- Keys can stay in memory for the session. **Remember on this device** encrypts a saved key for each provider using Android Keystore. Saved keys are excluded from diary exports.
- **Gemini if unsure** is off by default. When enabled, new scans with an uncertain local result can send the selected photo to Gemini automatically. Provider charges may apply. Turn it off in the scanner or in Coach access.
- Diary backups can contain photos and health information. Store them privately. Read the [privacy policy template](docs/privacy-policy.txt) before configuring a deployment.

## Project and credits

The [developer guide](docs/development.md) covers source layout, tests, the food catalog and release configuration. Application code is provided under the [MIT license](LICENSE). The offline classifier, fonts, icons and sample photography have [separate notices](app/src/main/assets/licenses). Food data comes from [USDA FoodData Central](https://fdc.nal.usda.gov/). Nouri’s recipe estimates use combinations of those ingredients.
