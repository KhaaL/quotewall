# QuoteWall

QuoteWall puts a quote on a picture or a gradient and sets it as the wallpaper of an Android phone.
There is no account, no server of its own and no tracking. Pictures are opened, composed and saved on the phone.

![Images from a folder, the dialog for adding images, favorites, Settings, Quotes, wallpaper details, saved wallpapers and Create](docs/native-screens.png)

## Install

The app needs Android 10, a 64-bit ARM processor and Vulkan 1.1. Add this address in F-Droid under Settings, Repositories:

```
https://khaal.github.io/quotewall/repo?fingerprint=8348E7179A520EDC1827D82F454288E64C506EC5D466D7F97246E4FF6E20A81C
```

## What comes with it

- "Samples" holds 10 drawn pictures, free for any use (CC0). They are in [`examples/wallpapers`](examples/wallpapers).
- "Classics" holds 20 quotes from books in the public domain. They are in [`data/classics.json`](data/classics.json).

Settings has a switch for each.

## Add images

"Add images" takes JPEG, PNG and WebP.

| Way | What happens |
| --- | --- |
| Choose an image | The app keeps a copy |
| Choose a folder | The images stay in the folder. It is read again at every start, with all folders inside it |
| Web addresses, one per line | The app downloads each image once and keeps a copy |

Settings, Add an image list reads a JSON file from a server. [providers](docs/providers.md) has the format, and [`examples`](examples/) holds a working list.

## Add quotes

Quotes can be typed, searched on Wikiquote, read from a Mastodon account, or imported from a file.
The import shows new, duplicate and invalid entries first.

| Format | Content |
| --- | --- |
| JSON | QuoteWall files, and `[{"quote": "...", "name": "..."}]` from Quotes Status Creator |
| CSV | Header `quote,author,collection,tags,source,url,language`. Only `quote` is required |
| TXT | One quote per line |

## Gestures

A tap on the preview in Create fills the screen. There, fingers edit the wallpaper:

| Gesture | On the quote | On the image |
| --- | --- | --- |
| Drag | Moves it | Moves it |
| Two fingers | Change the text size | Zoom |
| Drag a side handle | Changes the text width | |
| Tap | Shows or hides the handles, "Font", "Color" and "Edit" | Hides them, or closes full screen |

"Undo" takes back the last 30 changes.

## Where data is kept

- Quotes, favorites and copied images are in the app's own storage. Removing the app deletes them.
- "Save a backup" in Settings writes them to a file, without the images.
- Exported wallpapers are ordinary files in `Pictures/QuoteWall`. The app never deletes those.

## Build and test

The app is written in [Blood](https://github.com/anomalyco/blood) 0.0.25 and compiled to ARM code. Java connects it to Android.
Blood is pre-alpha software, so a new compiler version can require changes here.

Install Blood on Linux or macOS:

```bash
curl -fsSLO https://github.com/anomalyco/blood/raw/HEAD/tools/install/install.sh && sh install.sh
```

```bash
export PATH="$HOME/.blood/bin:$PATH"
```

The scripts also need Node.js 22 and the Android tools listed in [android](docs/android.md). This puts the APK in `.build/`:

```bash
node tools/native.mjs
```

Then run the tests. None of them contacts a real service.

```bash
blood check && blood lint && blood test
```

```bash
node tests/native/run.mjs
```

## Documents

| Document | Content |
| --- | --- |
| [contributing](docs/contributing.md) | Rules for changes |
| [architecture](docs/architecture.md) | The event and command loop |
| [android](docs/android.md) | The APK: design, build, signing, open tests |
| [privacy](docs/privacy.md) | Every network request |
| [licensing](docs/licensing.md) | Code, fonts, images and quotes |
| [technical-decisions](docs/technical-decisions.md) | Choices, reasons and known limitations |
| [capabilities](docs/capabilities.md) | What Blood 0.0.25 provides, what is missing |
| [roadmap](docs/roadmap.md) | Next platforms |
| [test-results](docs/test-results.md) | The last test run |

License: [GPL-3.0-or-later](LICENSE). Other parts are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
