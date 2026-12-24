# Nouri download website

The [live website](https://shafeeq-cybersec.github.io/nouri-app/) and [privacy policy](https://shafeeq-cybersec.github.io/nouri-app/privacy.html) run on GitHub Pages. The [website repository](https://github.com/Shafeeq-Cybersec/nouri-app) hosts the site and preview releases. The header and footer link to the public [Android source code](https://github.com/Shafeeq-Cybersec/nouri-android).

The three download controls start a verified transfer of Nouri 0.22.0, build 41, 109.5 MB. The [Pages workflow](https://github.com/Shafeeq-Cybersec/nouri-app/blob/main/.github/workflows/pages.yml) checks the release APK against the byte count and SHA-256 on the page and in the manifest. The browser checks the same file again before saving it. A mismatch blocks the save. Canceling the dialog aborts the transfer.

The [website QR code](https://shafeeq-cybersec.github.io/nouri-app/downloads/nouri-qr.png) opens the homepage. The [download QR code](https://shafeeq-cybersec.github.io/nouri-app/downloads/nouri-apk-qr.png) and the copied download link open [the verifier](https://shafeeq-cybersec.github.io/nouri-app/#get). The visitor chooses when to start the transfer. GitHub counts direct release asset requests, including cache misses during deployment. Website downloads use the Pages copy and have no separate counter.

The [widget gallery](https://shafeeq-cybersec.github.io/nouri-app/#widgets) uses the nine Android launcher previews from `app/src/main/res/drawable-nodpi/picker_*.png`. Their copies in `website/assets/widgets/` omit the `picker_` prefix. Keep Daily Balance selected by default.

## Integrity alerts

Only a complete download from the live GitHub Pages site with an incorrect SHA-256 sends an automatic failure report. A separate [Netlify Free service](https://github.com/Shafeeq-Cybersec/nouri-app/tree/main/alerts) accepts reports for branded delivery by a private Google Apps Script worker. Netlify Forms provides plain email when the worker is inactive. The website confirms receipt of the report, independently of final inbox delivery. A missing confirmation leaves the download blocked. A 15-minute window groups repeat failures. Local selections, cancellations and successful checks do not send anything to that service.

When changing the release version, update and deploy the [alert service](https://github.com/Shafeeq-Cybersec/nouri-app/blob/main/alerts/README.md) with the corresponding version. The public website and its offline ZIP contain only browser code. Keep Netlify settings and generated inbox metadata out of the Android repository.

## Run a local preview

On a fresh checkout, put the matching preview APK in `website/downloads/`. Git ignores the binary. From the Android repository root, run these commands in PowerShell to serve the same versioned path as Pages.

```powershell
$apk = 'website/downloads/Nouri.apk'
$expected = (Get-Content website/downloads/SHA256SUMS.txt).Split(' ')[0]
if ((Get-FileHash -LiteralPath $apk -Algorithm SHA256 -ErrorAction Stop).Hash -ne $expected) { throw 'APK checksum mismatch' }
New-Item -ItemType Directory -Path website/downloads/0.22.0 -Force | Out-Null
Copy-Item -LiteralPath $apk -Destination website/downloads/0.22.0/Nouri.apk
python -m http.server 4173 --bind 127.0.0.1 --directory website
```

Open [the local preview](http://127.0.0.1:4173/). The QR codes point to the public website even when the site is opened locally. If you open `index.html` directly from the extracted distribution ZIP, select the bundled `downloads/Nouri.apk` when prompted. The browser verifies the selected file locally.

Stop the local server with Ctrl+C.

## Update the release

1. Publish `Nouri.apk` and its checksum under a new version tag in the public download repository’s Releases tab. Replace the local pair under `website/downloads/`. Update the version, date, exact byte count, displayed size, minimum Android version, manual release link, checksum and release notes in `index.html`. The download QR destination stays stable.
2. Compare the text of `privacy.html` with `assets/privacy.txt` inside the APK, including the configured contact. The Gradle policy template contains placeholders.
3. Review the [showcase](gallery.md) screenshots. The site uses WebP and PNG captures with fictional data. Check the widget picker and both themes. Verify the version in the App updates screenshot, social metadata and QR dialog.
4. Keep the public site files in sync with the separate `nouri-app` checkout. Keep the APK in Releases, app code in `nouri-android` and signing materials outside both repositories. Update the public README. GitHub Actions stages and deploys the site on pushes to `nouri-app/main`.
5. Verify the published link and QR codes while signed out. Compare the downloaded APK against the release digest. Package the local contents of `website/` with `index.html` at the archive root.

## Design assets

The fork mark uses the Android [Ocean Fork path](../app/src/main/res/values/nouri_identity.xml). Inter and DM Sans are subsets of the bundled app fonts. Their licenses and the photography credits accompany the assets. The bundled MIT-licensed [qrcode-generator](https://github.com/kazuhikoarase/qrcode-generator) is version 2.0.4.

## Day and night modes

Use the moon or sun in the header to switch the scenery and dashboard. Daylight is the default. Where allowed, the page saves this choice in the browser’s local storage under `nouri-appearance`. Newsreader Italic is bundled with its SIL Open Font License.

The built-in imagegen tool produced [the day illustration](../website/assets/coast-day.webp) with this prompt.

```text
Use case: stylized-concept
Asset type: full bleed ultra wide landscape background art for a premium wellness app homepage, 2.15:1 aspect. Artwork only.
Paint an exquisite, airy summer coastal panorama, viewed from slightly above the sea. A luminous dreamy expanse of sky blue with delicate soft feathery white gouache clouds up high on the far right, a distant clear blue horizon very low down, overlapping headlands fading into mist in the distance on the far right. Sunlit turquoise to rich cerulean azure ocean, paths of sparkling sunlight across the gently rolling sea made of little crisp white painterly flecks and dashes, long shallow curved parallel bands of white foam. A few tiny white triangular sails far away out at sea around the center of the picture, and a tiny group of 3 graceful distant seabirds in flight silhouetted against the sky near center. Sublime freshness. A quietly joyful, meditative sense of scale. In the very bottom right corner, a rocky coastal outcrop covered in lush teal soft painterly pine foliage and a few delicate white wildflowers catching light to frame the blue sea, mostly cropped right out of the picture.
Precise composition: VERY LOW HORIZON at 74 percent of frame height. Sky fills almost three quarters, water only the bottom quarter. Intentionally asymmetric. The upper LEFT 48 percent must be minimal, very bright barely tinted powder blue sky grading smoothly to a luminous warm white mist down towards the horizon, almost blank so it can carry dark type later. The ocean fades into light sun haze too on the left. The richest most vivid saturated azure water and cliffs and clouds are concentrated on the far right side. Top edge soft clear pastel sky blue. Let the center area breathe, no large objects.
Style: contemporary Japanese background painting for a high-budget animated film, hand painted gouache on slightly grainy paper, elegant, sophisticated editorial design, soft atmospheric perspective, painterly organic brush marks, clean and polished. Beautiful light direction. Artful colors, ultramarine, cobalt and sparkling aquamarine water, luminous white mist and crisp accents. No yellow sun disc. No phones, no people, no buildings, no text, no logos, no borders, no lettering or UI. Wide landscape.
```

It used the day illustration as the reference for [the night illustration](../website/assets/coast-night.webp) with this prompt.

```text
Use case: lighting-weather. Image 1 is the edit target. Make a night companion to this wide, painterly coastal vista, preserving exactly the original framing, composition, size, every detail, hand painted gouache style, and horizon height. Change the time of day to a beautiful magical moonlit clear deep marine blue night. A SMALL delicate silver crescent moon at 44 percent across from the LEFT edge and 31 percent down, a sprinkling of fine tiny diamond-like stars in the sky, glowing deep sapphire blue towards the right-hand horizon. Soft subtle silver light edges to the clouds. Sparkling moonlight reflected in turquoise and deep cobalt waves, shimmering white lights dotted on the distant right cliffs, near pine branch in silhouette. Dark rich ink navy blue left side including the horizon as white type will go over that area later. No pink or purple, stay in the indigo navy blue family. No logos, no devices, no text, no borders, no lettering. Wide landscape, same aspect as input.
```

## Gallery texture

The built-in imagegen tool produced [the gallery wave texture](../website/assets/ocean.webp) with the following prompt.

```text
Use case: stylized-concept
Asset type: wide 2.1:1 premium website hero background artwork, edge to edge, background only.
Create a serene, luminous high-key abstract ocean blue wallpaper for a luxury mobile app. Pure atmospheric near-white pearl sky that gradually shifts to ice blue on the right. Flowing across the BOTTOM and up the right edge, a breathtaking sculptural ocean wave with sweeping long, gracefully layered curves of translucent BLUE WATER like gossamer glass and silk. Delicate white sunlit edges, finely detailed rippled parallel filament textures and shimmering glints of refracted light in the curved water. Fluid, fresh, smooth, minimal, elegant Apple-quality 3D macro water meets modern abstract wallpaper. Vary the depths of the overlapping transparent waves in pale glacier blue, bright cyan, azure and richer saturated deep ocean blue along the bottom right. A subtle scattering of tiny sparkling bright specks here and there along the waterline.
Composition is critical: the left 48 percent is very pale, luminous nearly white empty space for future text all the way down to 85 percent of image height. A very low, soft pale blue swell only at the bottom left, dipping down near 30% x then arcing upward in a powerful rising diagonal curve across the right-hand half, the highest crest goes right OFF the right edge at 35% from top, giving elegant movement. Richer blue, more contrast on the right. Full bleed. Top 30 percent is very light blue to almost white air throughout. No horizon, no clouds, no beach, no illustration outlines, no hard stripes, no neon, no solid blobs. No text, no logos, no icons, no objects, no UI, no devices, no typography, no border. Wide landscape.
```
