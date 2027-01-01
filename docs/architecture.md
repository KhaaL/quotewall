# Architecture

One Blood core holds all state and rules. A host executes its commands and reports back as events.

```text
 touch, key or answer -> Event -> qw.App: update state -> commands
                           ^                 |               |
                           |            native/ui: draw      |
                           +---- result ---- host: network, files, images
```

## Layers

| Layer | Folder | Holds |
| --- | --- | --- |
| Domain | `core/domain` | Wallpapers, licenses, quotes, import and export, styles, settings, backup, random picks |
| Repository | `core/providers`, storage rules in `core/app` | Image lists, folders, web addresses, Wikiquote, Mastodon, stored documents |
| Application | `core/app` | `App`, `Event`, `Cmd`, all state transitions |
| Rendering | `core/render` | Cropping, wrapping, contrast, compositing, encoding |
| Presentation | `native/ui` | Views with Blood's `ui` package |
| Platform, Android | `native/android` | Exports for `BloodView`, JNI, Java services |

`core/package.blood` sets `caps: []`. The compiler then refuses file, network and clock access in `core`. `native/ui/package.blood` does the same for the screens.

## Effects

| Kind | Mechanism | Used for |
| --- | --- | --- |
| Synchronous | Blood services `Clock`, `Entropy`, `Glyphs` | Time, one random seed, text measuring and drawing |
| Asynchronous | `Cmd` values answered by events | Network, storage, images, files, sharing |

Tests replace the services with `Clock.Fixed`, `Entropy.Fixed` and `Glyphs.Mono`.
`core/app/fake_host_tests.blood` answers commands in memory, so tests cover restarts and failed downloads without a phone.

Stored documents carry a version, now 2. `App.renew` runs once when it rises, and replaces defaults from before 0.14.0.

Random picks use a seeded generator inside the state. The same seed and events give the same picks.

## Included data

The core cannot read files, and Blood cannot embed one. So the host reads `classics.json` and `wallpapers.json` from the APK and sends their texts with `boot`.
The address of a sample wallpaper is `app:wallpapers/NAME.jpg`. The host opens that file in the APK.
A missing or damaged file leaves the source out, and everything else works.

## Rendering

1. The app sends a composition as JSON to a Java thread with its own `Studio`.
2. Blood reads the header and refuses more than 40 megapixels before it decodes.
3. JPEG files decode at a reduced scale when the output needs fewer pixels.
4. Blood crops, adjusts, blurs and shades the image. Sizes are thousandths of the shorter side.
5. Blood wraps the text. Android's `Canvas` returns coverage masks, and Blood blends them with color, outline, shadow and box.
6. The preview returns pixels, 1000 on its longer side. The full-screen preview gets 1.75 million, because the image store of `ui` has room for 7 MB. During a gesture it has 1000 on its longer side too. The export encodes JPEG, PNG or WebP in Blood.

Preview and export call the same `render` function with different sizes.
Exports and downloads run one at a time on one thread. Previews have another, and only the newest waiting request is drawn.

## Gestures and Undo

1. `native/ui` decides at the first touch what the finger holds: the quote, a handle or the image. It sends `drag`, `widen` or `pan` with fractions of the output, then `drag_end`.
2. Two fingers arrive as `EV_PINCH` and become `pinch`. Android reports no end of a pinch. A 250 ms timer finds it and asks for the sharp preview.
3. `App.send` compares the composition before and after each event. `note_step` keeps the older one when they differ. Events of one drag, pinch or slide share a step.
4. The steps stay in memory and are never stored.

## Folders

1. `PickFolder` opens Android's folder picker. The app keeps read access to the chosen folder.
2. `ScanFolder` lists it and all folders inside it on its own Java thread. Names that start with a dot are skipped. The command names the images already measured, so only new files are opened.
3. The core turns the answer into a source of `content:` addresses. Each ends in the time of the last change, so a changed file counts as a new image.
4. Pictures, previews and downloads read these addresses through `Folder`, and all others through `Net`.

## Storage

| Place in the app's private folder | Content |
| --- | --- |
| `docs` | JSON documents: settings, quotes, favorites, sources, saved and recent wallpapers, editor |
| Images and thumbnails | Offline copies and the user's own images |
| Cache | Thumbnails of image lists and folders |

All documents of one event are written to `pending` first, so a cut-off save leaves the old or the new state whole.
A document that cannot be read moves to `damaged:KEY`, and the app continues.
Data written by a newer version opens read-only. `migrate` in `core/app/state.blood` is the place for upgrades.

Java and C files, with the reason for each, are listed in [android](android.md).
