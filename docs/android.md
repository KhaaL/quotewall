# Android app

| | Version 0.22.0 |
| --- | --- |
| Interface | Blood packages `ui` and `ui.android`, drawn with Vulkan |
| Build script | `tools/native.mjs` |
| App id | `app.quotewall` |
| Size | 12.4 MB, of which 7.9 MB are fonts |
| Needs | Android 10, 64-bit ARM, Vulkan 1.1 |

It sets the wallpaper directly and needs no host. The user runs it on a phone, and those reports are in [test results](test-results.md).

![Images from a folder, the dialog for adding images, favorites, Settings, Quotes, wallpaper details, saved wallpapers and Create, rendered on Linux](native-screens.png)

## How it works

```text
 touch, keyboard, reader -> BloodView (Java) -> main.blood -> qw.native: Msg -> qw.App
                                                                                 |
 Vulkan <- ui.android <- qw.native: draw <- new state <-------------------- commands
                                                                                 |
                        BloodView.postEvent <- Engine (Java): network, files, wallpaper
```

- `native/ui` (`qw.native`) holds the screens. It has `caps: []` and uses `qw.App` and its events.
- `native/android` (`qw.android`) exports the functions that `BloodView` calls and sends commands to `Engine`.
- Pictures travel as RGBA pixels. Thumbnails have a budget of 9 MB, because the Android image store of `ui` ends at 16 MB.
- Downloads, previews and exports run on Java threads, each with its own Blood `Studio`.
- All documents of one event are written to `pending` first, then moved. A start completes an interrupted save.

## Parts that are not Blood

| Part | Lines | Reason |
| --- | --- | --- |
| `BloodView`, `BloodEditor`, `BloodAccessibility` | copied | Blood's own Android host. Android creates views, keyboards and screen reader trees only in Java |
| `native/android/android/`, `mac/`, `ui_*.h` | copied | The C half of Blood's host: Vulkan setup and shaders. Unchanged |
| `bridge.c` | 231 | JNI is a C interface. It converts arrays and forwards calls |
| `MainActivity` | 186 | Activity, file and folder pickers, links, system bars |
| `Engine` | 670 | Executes commands: network, storage, folders, workers |
| `Net` | 120 | HTTPS through Android, because Blood's TLS is unaudited |
| `Store` | 145 | Document and image files |
| `Studio`, `Glyphs`, `Failure` | 228 | Calls the Blood painter and rasterizes text masks with Android's fonts |
| `Folder` | 93 | Folders chosen by the user can be read only through `ContentResolver` |
| `Output` | 77 | Gallery, share sheet and `WallpaperManager` exist only as Java APIs |
| `tools/Desugar.java` | 221 | Build tool. The dex converter on Maven Central refuses lambdas, and `BloodView` has them |

Rules, texts, layout, drawing and image work are in Blood.

## Behavior

- "Set as wallpaper" offers the home screen, the lock screen or both.
- The system crops or scales an image that has another shape than the screen. Pick "This screen" under Export, Size to avoid that.
- Images are saved in `Pictures/QuoteWall`, other files in `Download/QuoteWall`.
- Sharing saves the image first. The credit goes along as text.
- Removing the app deletes quotes, favorites and saved wallpapers. System backup is off, because it would copy private quotes to a cloud account. Use the backup file in Settings.
- The permissions are network access, network state and setting the wallpaper. None opens a prompt. Images and folders come through Android's pickers.

## Build

Java 21, `aapt2`, `zipalign` and `apksigner` are needed. On Ubuntu:

```bash
sudo apt install aapt zipalign apksigner zip
```

Make a signing key once, and keep it. Android refuses an update that has another key.

```bash
keytool -genkeypair -storetype PKCS12 -keystore quotewall-signing.p12 -alias quotewall -keyalg RSA -keysize 3072 -validity 10950 -dname "CN=QuoteWall"
```

Set `QUOTEWALL_KEYSTORE` to that file and `QUOTEWALL_KEY_PASSWORD` to its password.

The build also needs `ANDROID_NDK_HOME`. It names an Android NDK, or the folder that `tools/android-sysroot.sh` makes.

```bash
node tools/native.mjs
```

The result is in `.build/`. Raise the version code in the script for every update.
Class libraries, the dex converter and the fonts are downloaded and checked by hash. No Android SDK is used.

## State of testing

- `node tests/native/run.mjs` loads the Blood code, `bridge.c`, `Engine`, `Store`, `Net` and `Studio` into a desktop Java VM. It adds a source, composes, sets a wallpaper and restarts. It exports JPEG, PNG and WebP and compares each with the preview. It reads a folder and adds web addresses. It pinches the full-screen preview and takes that back. All 71 checks pass.
- That test uses stand-ins for `BloodView`, `Glyphs`, `MainActivity`, `Folder` and `Output`.
- `blood test qw.native` lays out all screens at three sizes and tests touch, Back and the picture budget.
- `blood build qw.shots.main` makes a program that renders the screens to PNG on Linux.
- No automatic test covers `BloodView`, Vulkan drawing, `Glyphs`, `MainActivity`, `Folder` and `Output`. They run only on a phone.
- The Release workflow builds, signs and publishes a version as an F-Droid repo on GitHub Pages.
- GitHub builds the app with the official NDK, version 30, and a throwaway key. The APKs for phones so far used the sysroot from `tools/android-sysroot.sh`. The APK built with the official NDK was not run on a phone.

## Check on a phone

1. Install, open, and see that the bars do not cover the page. A black or empty window points to Vulkan.
2. Add an image, a folder and two web addresses. Scroll Images, open a picture, and use the back gesture. Add a photo to a folder inside the folder and restart the app.
3. Write a quote with the keyboard, including a suggestion and an emoji.
4. Make a wallpaper, drag the quote upward and let it snap to the middle, tap the preview to fill the screen, and drag and pinch the quote and the image there. Tap the quote, pull a side handle, change the font, and press Undo. Tap beside the quote twice, and set the lock screen, then the home screen.
5. Open Export, change the format and the size, then save and share. Find the file in the gallery.
6. Search Wikiquote and open a result. Draw a random quote from Classics in airplane mode. Then add `examples/quotes.json` and a Mastodon account as quote sources.
7. Import `examples/quotes.csv`, save a backup, and restore it.
8. Rotate, switch to the dark theme, and leave the app for a minute.
9. Turn on airplane mode, restart, and compose with a downloaded favorite.
10. Turn on TalkBack and move through Create.

If the app fails to start, `adb logcat -s QuoteWall BloodAndroid AndroidRuntime` shows the reason.
