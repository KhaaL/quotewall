# Capability matrix, Blood 0.0.25

Every row marked verified was compiled and run in this project on Linux x86-64. The Android build runs on a phone.

## Available and verified

| Capability | Evidence |
| --- | --- |
| Compiler, checker, linter, test runner | `blood check`, `blood lint`, `blood test` |
| Shared library for ARM64, `android-arm64` with `--emit cdylib` | `tools/native.mjs` |
| Java calls Blood, Blood calls Java | `@export` in `native/android/main.blood` and `draw.blood`, through `bridge.c` |
| Typed effects with test layers | `core/domain/effects.blood` |
| Capability limits per package | `caps: []` in `core/package.blood` |
| Typed errors | `fails { ... }` in imports, manifests and rendering |
| JSON | `std.json` derive and document reader |
| CSV | Package `csv` |
| HTML entity decoding | Package `html` |
| Image decoding: JPEG, PNG, WebP | Package `image` |
| Image encoding: JPEG with quality, PNG, lossless WebP | Package `image` |
| Property tests | Package `verify` |

## Available but experimental

| Capability | State |
| --- | --- |
| The language itself | Pre-alpha, with no backward compatibility before 1.0 |
| Ownership checker | The project documents known gaps |
| TLS and cryptography | Unaudited. QuoteWall uses neither |
| Package `ui`, native windows | Used headless on Linux to render the native screens. No desktop window was opened |
| Package `bsqlite` | Not used, see decision 6 |
| Android target and `ui.android` | Runs on ARM64 phones |
| iOS target | Cross-compile only, according to `docs/targets.md`. Not compiled here |
| Pictures in `ui.android` | The image store ends at 16 MB in total |
| C sources of a package | Headers must lie in the package or a system folder. So the Android host files are copied into `native/android` |

## Missing

| Capability | Effect |
| --- | --- |
| Lossy WebP encoding | WebP export is lossless, so it has no quality setting |
| APIs that set a system wallpaper | See the roadmap |

## Implemented through host bindings

Network, files, text measuring and drawing, file picking, saving, sharing, clipboard, setting the wallpaper.
