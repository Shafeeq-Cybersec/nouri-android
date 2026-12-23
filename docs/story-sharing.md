# Sharing meals and days

Hold a meal in Today or tap the share icon in the meal view. For the day's combined nutrition, scroll to Share day. Choose Spotlight, Editorial, Orbit or Receipt, then select Story (1080 × 1920), Portrait (1080 × 1350) or Square (1080 × 1080).

Photo lets you use a photo from the day, pick one from your library or switch to an illustration. Details controls the title, macros, date and optional breakdown. These edits only affect the image. Tap the preview to check the final crop before sharing. The menu also provides the original text, meal link and classic daily card options.

## What I Ate Today

Scroll below the meals in Today and open What I Ate Today, or use the menu in a share preview. Mosaic, Stack and Filmstrip can include one to six meals, with illustrations for missing photos. The first tile starts with the meal you opened or the highest-energy photographed meal. Tap Meals to select and reorder tiles. The total includes only selected meals. Tap Details to edit the title or hide meal names, per-photo energy, macros and branding. Tap the card to check it at full size. All three aspect ratios support the same save and share actions as the other story templates.

## Nutrition stickers

Open Nutrition stickers below the diary, from a meal’s menu or from a share preview. Customize selects the meal and controls macros, the Nouri mark and ink color. Choose Pop, Minimal, Ring or Ticket, then drag, pinch or resize the sticker over a photo to check its placement. Change photo selects the background for this image. It leaves the meal in the diary untouched.

With a photo selected, Download saves the photo and sticker together at the preview crop, size and position. Choose Share photo with sticker from the menu to send the same image. Neither export includes editing controls.

Copy sticker places just the transparent PNG on the Android clipboard. Paste into a destination that supports PNG images. Save sticker only and Share sticker in the menu also keep the background transparent. Without a photo, Download saves the transparent sticker directly.

The separate preview build offers Load sharing examples on an empty Today. It adds three example meals and a water entry if none exists. The sample week action is still available on a fresh install.

## Branding

The Ocean Fork symbol and outlined Nouri name appear in exported artwork and previews. The symbol uses the launcher outline. The logo is blue on light cards and uses a contrasting ink over photos and dark backgrounds. Show Nouri controls both the symbol and name in What I Ate Today and Nutrition stickers, including the photo download and transparent sticker.

## Android integration

Share sends a flattened PNG to the Android chooser with a temporary read grant. Save writes to Pictures/Nouri on Android 10 or later and opens the document picker on Android 9. Image previews and saves render locally. Only the selected pixels and visible labels are included. The picker photo is never attached as a separate file.

The Instagram button uses the installed Instagram app's image targets. For direct Story composition, supply the registered public Meta app ID as the Gradle property `nouriMetaAppId` and rebuild. Never put an app secret or access token here. With that ID the Story format tries the [Instagram Stories intent](https://developers.facebook.com/docs/instagram-platform/sharing-to-stories/) first. If the destination is unavailable, use Save and pick the PNG in Instagram Stories. No button posts automatically.

## Testing

Use a disposable emulator for NouriFlows. The test suite resets its preview diary. The sharing tests cover the sizes, PNG round trip, read grants, missing values, privacy switches, photo selection, gallery save, custom title and access to the earlier share options. Verify the Instagram composer on a device with the official app and a configured public app ID before release.
