# Test results

Run on 2027-01-01 on Linux x86-64 with Blood 0.0.25, Node.js 22 and Java 21.

| Check | Result |
| --- | --- |
| `blood check` | ok |
| `blood lint` | 0 findings. Four rules are switched off in `blood-lint.json` |
| `blood test qw`, `blood test qw.native` | 178 and 34 passed, 0 failed. The first number includes the second |
| `node tests/native/run.mjs` | 71 of 71 checks passed |

The lint rules switched off are `swappable_str_params`, `silent_catch`, `silent_try_discard` and `conditional_assert`.

Twelve deliberate bugs were put into copies of the core. Each made at least one Blood test fail.
That check ran on an early version and was not repeated.

## Native app on a desktop Java VM

The test loads the Linux build of `native/android` with its real `bridge.c`, `Engine`, `Store`, `Net` and `Studio`.
A local HTTPS server holds the sample source. Presses use the tree that TalkBack would read.
JPEG, PNG and WebP exports are read back. Type and pixel size must match, and no Exif, XMP or GPS mark may appear.
The preview and the export, both reduced to 60 by 60, must differ by less than 3 of 255 on average. The largest difference was 0.36.
A ready-made gradient must show its two colors at the top and the bottom. A plain background must hold at most 4 colors.
The server's log must not contain the quote.
The app must start with the 20 quotes of `data/classics.json` and the 10 sample wallpapers, and must not store them again. One sample must appear in the preview.
A folder with three pictures, one more two folders deeper, one damaged file, one HEIC name, one text file and a hidden folder must give four images and two left out. A second reading may open only the new file. The random button must then draw all five images, also the one two folders deeper, and that one must export.
A stand-in lists that folder, so Android's own folder access was not tested.
Two web addresses must become stored images with one request each, and an address of a page must report why it failed.
It also checks thumbnails, a typed quote, a 1080 x 2400 JPEG, the lock screen target, Back, a restart, an interrupted save, size limits and refused HTTP.
A pinch must zoom the image in the full-screen preview, first in a small drawing and then in a sharp one. Undo must bring back the same pixels. How smooth gestures are on a phone was not measured.
One run with `-Xcheck:jni` gave no warning about the app's own calls. Text drawing by Java's desktop classes gave 495.

## Wikiquote

No live search succeeded. The tests use made-up answers in the documented shape, and 350 damaged variants of them.

## Picture servers

Version 0.7.0 showed "error 424, other address error 429" on a phone. The picture servers were then asked directly on 2026-12-28, three requests at a time:

| Request | Answers |
| --- | --- |
| 30 Flickr files, 1024 pixels | 29 times 200, one 410 |
| 15 Wikimedia originals | 6 times 200, 9 times 429 with `Retry-After: 600` |
| 15 Wikimedia copies, 500 pixels | 9 times 200, 6 times 429 with `Retry-After: 10`. After 10 seconds 3 more arrived, and 3 still failed after 34 seconds |

Version 0.10.0 removed these services. The numbers still matter for web addresses that lead to Wikimedia.
Decoding was tried with 11 files. All JPEG, PNG, GIF and WebP variants worked, and AVIF did not.

## Mastodon

No live request was made. The tests use made-up posts with the markup of Mastodon's own formatter, cut off at every byte.
The desktop test reads an account over HTTPS from a local server, with a second page.

## Not tested

The drawing and keyboard code of `BloodView` on Android in an automatic test, an APK built with the official Android NDK, the folder picker, export time and memory on a phone, sharing to other apps, and screen readers.
