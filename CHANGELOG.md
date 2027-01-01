# Changelog

Versions before 0.20.0 were private. Their code is not in this repository.

## 0.22.0, 2027-01-01

- Create has three tabs: Content, Text and Image. The button with an arrow beside "Set as wallpaper" opens Export, with file name, format, size, "Share" and "Save to Pictures".
- Text opens with font, color and "Adjust colors for readability". Weight, italic, opacity and spacing are under "Weight and spacing".
- "Exact values" in Text holds the sliders for size, width and position. In Image it holds zoom and position. Fingers on the full-screen preview do the same.
- "Adjust" in Image now includes the settings of "Overlay". "Darken or lighten" is in view above it.
- The locks are gone. The dice beside the wallpaper and the quote change one and keep the other. "Random both" changes both, also where a lock was set before.
- A typed file name is kept when Export closes. Before, setting a wallpaper from another tab reset it.
- On a narrow screen the main button says "Set wallpaper".

## 0.21.0, 2027-01-01

- The full-screen preview takes gestures. A drag moves the quote or the image, whichever it starts on. Two fingers change the text size or the image zoom.
- A tap on the quote in full screen shows a frame with two side handles for the text width, and the buttons "Font", "Color" and "Edit". A tap beside the quote hides them, and the next one closes full screen.
- "Undo" takes back the last 30 changes in Create, one drag or slide at a time. It stands beside the preview, and in full screen after a gesture. Closing the app clears it.
- The first time in full screen, a message names the gestures.
- During a gesture the full-screen preview is drawn with fewer pixels, and sharp again afterwards.
- The sliders stay, for exact values and for TalkBack.

## 0.20.0, 2027-01-01

- The source "Skeletor" with its 567 quotes is removed, because no permission for them is recorded. The account `@skeletor@mas.to` can still be added under Settings, Add a quote source.
- Random quotes that came from it now come from "Classics". Favorites, own quotes and saved wallpapers stay.
- The Release workflow signs the APK on GitHub after an approval and publishes an F-Droid repo on GitHub Pages.
- The app has a new signing key. A version from before the F-Droid repo must be uninstalled first. Save a backup in Settings before that. It leaves out image files.

## 0.19.0, 2027-01-01

- The app comes with 10 sample wallpapers. They are drawn for this project and free for any use (CC0). They need no network.
- The quote source "Classics" holds 20 quotes from books in the public domain, each with its book and a link to Project Gutenberg.
- Settings has a switch for each. A new installation no longer opens with an empty Images screen.
- "All images" as the source of random wallpapers includes the samples.

## 0.18.0, 2027-01-01

- A dragged quote snaps to the middle and the edges of its area. A quote dragged along one axis keeps its place on the other. A green line shows each snap.
- While the quote is dragged, a dashed frame shows its box on every tab of Create.
- Images has two tabs: "Images" and "Saved wallpapers". The second shows saved and recent wallpapers as tiles and replaces the dialog in Create.
- "Saved" beside "Set as wallpaper" opens the saved wallpapers.
- The Release workflow on GitHub builds an unsigned APK. A later step signs it for an F-Droid repo.

## 0.17.0, 2026-12-30

- Create has four tabs in one row: Content, Text, Image and Export. "Position" opens at the top of Text, and "Size" at the end of Export.
- "Adjust" and "Overlay" in Image are folded. "Fine position" holds the two position sliders.
- Saved and recent wallpapers share one dialog, both with drawings.
- "New quote" is gone from Content. The dialog behind the Quote field has it.
- The default font is gone from Settings. New wallpapers and "Reset text and position", the new name of "Reset text formatting", use Lora.
- Settings no longer repeats "Add images", "Browse", "Random quote" and "Quote file format". Images, Quotes and "Add a quote source" have them.
- Random wallpapers no longer come from "Favorites on this device" or "Shown in Images". The first becomes "Favorites", which skips images that cannot load offline. The second becomes "All images".

## 0.16.1, 2026-12-30

- Settings says that removing the app deletes saved wallpapers. The old text said that saved wallpapers stay, which is true only of the files in Pictures/QuoteWall.

## 0.16.0, 2026-12-30

- "Save" in Create keeps the image, the quote and all settings of a wallpaper. "Saved wallpapers" in Content shows each with a small drawing, opens it and deletes it.
- Opening a saved or recent wallpaper puts the one it replaces among the recent ones, so no work is lost.
- Backups hold saved wallpapers. One with an image from the phone keeps its quote and settings, and gets a gradient.
- Removing an image or a folder warns when a saved wallpaper shows it.
- "Save image" is now "Save to Pictures".

## 0.15.0, 2026-12-30

- Ten new fonts: Playfair Display, Cormorant Garamond, Cinzel, Roboto Slab, Special Elite, Josefin Sans, Oswald, Caveat, Dancing Script and Grenze Gotisch.
- Four fonts that look like Inter or Lora are removed. Roboto and Noto Sans become Inter. Noto Serif and Source Serif 4 become Lora.
- The text settings show only the weights that a font has, and "Italic" only where the font has an italic.
- The APK shrinks from 17.7 to 10.1 MB.

## 0.14.0, 2026-12-29

- Create: "Set as wallpaper" is on screen on every tab.
- New wallpapers have the size of this screen. An open wallpaper of 1080 × 2400, the old standard, changes once to the size of this screen.
- Random wallpapers can come from "All images", the new default. With no own quotes, random quotes come from Skeletor. The update changes these only where the old source was empty.
- Size: "This screen", "Image size", "Rotate" and a custom size replace the list of 16 sizes.
- Settings no longer repeats the output size, the image format and the source of random wallpapers. Create holds them.
- Position no longer has margins. They are fixed at the old standard.
- "Darken or lighten" is one slider.
- The quote form has no language field, and quotes have no "Duplicate" button. A stored language stays.
- "Export my quotes" as JSON or CSV moved to Settings, below Backup. Selected quotes export from Quotes as before.

## 0.13.0, 2026-12-29

- Create: a small warning sign beside the preview replaces the warning about an enlarged image. A tap on it shows the text.
- Settings no longer has the switch that stores favorites offline. Stored copies stay, and "Download" in the image details stores a single image.
- A folder without images no longer claims that the folders inside it are not read.
- An image without a free license can no longer be queued for download. The button was hidden before, but the command did not check.
- New tests draw random wallpapers from a folder with subfolders.

## 0.12.1, 2026-12-29

- Shorter texts: empty pages, Add images, Position, Settings and the source "Skeletor" no longer repeat their buttons or explain how the app works.
- Image details name the state of a copy only while it waits, loads or has failed. "Remove local copy" shows its size.
- With quotes selected, the buttons read "Export selected as JSON" and "Export selected as CSV".
- Settings no longer shows the app's storage and the free space. Android shows both.

## 0.12.0, 2026-12-29

- A chosen folder now includes all folders inside it. Folders added earlier follow at the next start. Hidden files and folders, such as `.thumbnails`, are skipped.
- The Favorites tab is removed. In Images, the source "Favorites" shows the images with a heart.
- The Templates tab in Create is removed, with ready-made and saved templates. "Recent wallpapers" moved to Content.
- Backups no longer contain templates. Older backups still load, without them.

## 0.11.1, 2026-12-29

- A tap in the first moment after the start is kept until the saved data has loaded. It could be lost before, and could overwrite saved data.
- The pages show "Loading" until then.

## 0.11.0, 2026-12-29

- 567 Skeletor quotes come with the app as the source "Skeletor", and work offline. Settings can switch it off.
- The first start removes the Mastodon source `@skeletor@mas.to`, because the included quotes replace it. Other accounts stay.
- The app no longer has special settings for that account. Mastodon accounts work as before.
- JSON files with `null` in an empty field, such as `"author": null`, now import. Every such row used to count as invalid.

## 0.10.0, 2026-12-28

- Discover is now Images. It shows your own images: single files, folders on the phone, web addresses and image lists.
- "Add images" takes a picture from the phone, a folder, or up to 200 web addresses, one per line. JPEG, PNG and WebP work.
- A folder is read again at every start. Its images stay in place, and a favorite from it is copied into the app.
- The search in Wikimedia Commons, NASA and Openverse is removed, with its settings. Favorites from these services stay and still load.
- The first start erases a stored Openverse key.
- Wikiquote, Mastodon and lists in JSON work as before.

## 0.9.0, 2026-12-28

- Create: a tap on the preview shows it on the whole screen, drawn with more pixels. The next tap or Back returns.
- A finger that moves less than 8 dp on the preview no longer moves the quote.

## 0.8.1, 2026-12-28

- The web app and the WebView APK are removed.
- The app looks and works as in 0.8.0. The message for an unreachable server no longer mentions CORS.
- The desktop test now checks JPEG, PNG and WebP exports against the preview, which the browser tests did before.

## 0.8.0, 2026-12-28

Both apps:

- Create, Wallpaper has a "Gradient" button that opens the background controls. The chosen wallpaper stays, and Background brings it back.
- Twelve ready-made gradients. Choosing one keeps the angle.

## 0.7.3, 2026-12-28

- The native app loads 2 pictures for the screen at a time. It used to load 3.

## 0.7.2, 2026-12-28

- Every request of the native app names the repository as contact address, which Wikimedia's robot policy asks for.

## 0.7.1, 2026-12-28

- Openverse pictures from Wikimedia Commons load as scaled copies. Wikimedia refuses full originals for 10 minutes after a few requests.
- After error 429 the app waits as long as the server asks, up to 30 seconds, for all pictures of that server. It used to ask again after 2 seconds.
- A failed tile names the server of the second address.

## 0.7.0, 2026-12-28

- Quotes and sources are lists with divider lines. Cards, and the filled button on every quote, are gone.
- "Compose" and "Use in a composition" are now "Make wallpaper".
- Favorites show a download state only while it runs or after it fails.
- Shorter notes in Settings and in dialogs. `docs/ui.md` holds the rules.

## 0.6.0, 2026-12-28

- Each Mastodon source can end its quotes at chosen phrases.
- @skeletor@mas.to gets its settings filled in, and its stored quotes are shortened when the app starts.

## 0.5.1, 2026-12-28

- Openverse thumbnails that answer 424 are tried again, and a failed tile names the error of both addresses.
- Image descriptions that contain quotation marks further on are kept whole.

## 0.5.0, 2026-12-28

- A Mastodon source can use image alt text as quotes instead of the posts' own text.

## 0.4.1, 2026-12-28

- Openverse: picture requests exclude AVIF by naming the readable formats, and the original stands in for a failed thumbnail.
- Tiles say "Loading", or why a picture could not load.
- Mastodon: more ways to write an account, WebFinger lookup, posts up to 1000 characters, and errors shown as a message.
- "Random quote" on an empty source loads it.

## 0.4.0, 2026-12-28

- A Mastodon account can be a quote source: up to 200 public posts, without a login.
- "Random quote" draws one quote from any quote source and opens Create.
- Exports with a Mastodon post carry a credit file with the account and the post's address.

## 0.3.1, 2026-12-28

- Openverse thumbnails load. Their server refused requests that accept images only.
- Openverse has a search button, and typed words no longer look like a search without results.
- Settings has a smallest resolution for Discover, 1080 pixels on the shorter side by default.
- "Load more" stays available when the filters leave out a whole page.

## 0.3.0, 2026-12-28

Native app:

- Wallpapers from the NASA Image Library and Openverse, with an optional Openverse key of your own.
- Quotes from Wikiquote: search, open a page, compose, or copy to your quotes. Exports carry the credit.

Both apps:

- A quote source can be a file from this device: JSON, CSV or text.
- Settings shows the quote file format and saves examples and a JSON Schema.
- Quotes keep the address of the page they came from. `id` is now optional in quote manifests.

## 0.2.0, 2026-12-27

- Native Android app: Blood draws the interface with Vulkan, without a WebView. Not yet run on a device.
- It has its own app id and installs beside the WebView app. A backup file moves the data.
- The WebView app is now named `quotewall-web-VERSION.apk`.

## 0.1.0, 2026-12-27

First release, phases 0 to 5 of the specification.

- Discover: Wikimedia Commons search, 12 categories, shape filter, details with license and credit.
- Favorites: search, sort, filters, random pick, own images, optional offline copies.
- Quotes: collections, tags, JSON, CSV and text import with a preview, JSON and CSV export.
- Create: live preview, independent random picks with locks, typography, drag, 9 positions, image adjustments.
- Export: JPEG, PNG and lossless WebP up to the chosen size, with a credit file when the license needs one.
- Templates, custom wallpaper and quote sources, backup and restore.
- Android app (APK) that sets the home and lock screen wallpaper. Not yet run on a device.
- Installable, works offline and in a subfolder, asks before it applies an update.
