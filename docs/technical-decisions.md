# Technical decisions

## Decisions

1. **Blood core, thin host.** The core returns state and commands. Every rule stays testable without a phone.
2. **One interface.** `native/ui` serves Android and later Linux. Two sets of views meant that each control was built twice, so the web version was removed after 0.8.0.
3. **Java services on Android.** Network, files and text masks go through Android. Blood's TLS is unaudited, and the project does not write a font engine.
4. **Text through a canvas.** Blood wraps lines and places them. The host measures and rasterizes glyphs.
5. **Encoding in Blood.** Files contain only pixels, so source metadata such as GPS cannot leak into an export.
6. **JSON documents.** The data is small and always loaded whole. A database engine would add size without a benefit.
7. **Images from the user.** The search services limited requests and failed often, with errors 424 and 429. Since 0.10.0 the user brings files, folders, addresses and lists.
8. **Bundled fonts.** Thirteen families take 7.9 MB, so exports look the same on every phone.
9. **No npm packages.** The build scripts use only Node.js.

## Deviations from the specification

| Topic | What was built |
| --- | --- |
| Folder names | `core/` and `native/` replace `src/`, because Blood packages set the boundary |
| Repository layer | Storage rules are part of `core/app`. A separate folder would only forward calls |
| Offline copies | The original file, at most 40 MB |
| Backup | JSON only. The optional ZIP with images was not built |

## Assumptions

- License details in image lists are correct. The app shows the source link so that a person can check.

## Known limitations

- Wikiquote was never contacted from the build machine. Its reader follows documentation and search excerpts.
- The Mastodon reader follows the documentation and the server's source code. No live server was contacted.
- A quote file is read once. Android could grant lasting access, but the app does not ask for it.
- Wikiquote works in English only, because section names decide what is skipped.
- Images show up twice when a folder and a folder inside it are both added.
- Templates saved before 0.12.0 stay in the app's storage, but nothing reads them.
- Android does not allow access to the top of the storage or to the whole Download folder. Choose a folder inside it.
- HEIC and AVIF pictures are not shown, because Blood cannot decode them.
- An address that contains a blank must write it as `%20`.
- A favorite whose folder file changed keeps the older copy.
- WebP is lossless and larger than JPEG.
- Users cannot add fonts. A character missing from the chosen font falls back to a system font.
- The output limit is 24 megapixels by default. Settings can change it, and a phone with little memory can fail earlier.
- Offline copies and the user's own images are missing from backups.
- Automatic tests run on a desktop Java VM, because no Android device is attached to the build machine.
- The app runs on 64-bit ARM only and needs Vulkan 1.1. The WebView APK for other phones was removed with the web version.

## Defects found by testing

- Image servers answer bursts with 429. Downloads now try again after 2 and 4 seconds, and thumbnails up to three times.
- Wikimedia's 429 answers ask for 10 seconds for a scaled copy and 600 seconds for an original. The app now keeps to that time.
- The app accepted taps before its saved data had arrived, and a save could then overwrite that data. A slower machine at GitHub found it. Early events now wait.
- The native app never loaded its data: a command without values arrives as plain text, and Java expected an object. The desktop test found it.
- A message in the native app blocked all touches, because the `overlay` style makes a layer modal.
- Dragging the quote upward in the native app would have scrolled. The app now claims the touch when it starts on the preview.
