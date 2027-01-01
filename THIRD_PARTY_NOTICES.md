# Third-party notices

QuoteWall is GPL-3.0-or-later. The parts below keep their own licenses. The build joins this file,
`licenses/`, the font licenses and `LICENSE` into one text in the APK, which Settings can save.

## Code compiled into `libapp.so`

| Part | Version | License | Text |
| --- | --- | --- | --- |
| Blood standard library | 0.0.25 | MIT | `licenses/blood-LICENSE.txt` |
| Blood packages `image`, `csv`, `html` | 0.1.0 at tag v0.0.25 | MIT | `licenses/blood-LICENSE.txt` |
| Blood packages `ui`, `ui.android`, `ui.tokens` and the Android host (Java and C) | tag v0.0.25 | MIT | `licenses/blood-LICENSE.txt` |
| Works inside Blood (Unicode data, musl, FDLIBM and others) | with 0.0.25 | Various permissive | `licenses/blood-THIRD-PARTY-NOTICES.txt`, `licenses/blood-UNICODE-LICENSE.txt` |

The Java and C files in `native/android` that come from Blood are unchanged copies.
The Blood notices cover the whole toolchain. Only a part of that list ends up in the app.

## Quotes

`data/classics.json` holds passages from books in the public domain.

## Wallpapers

The sample wallpapers were made for this project and are dedicated to the public domain under CC0-1.0, https://creativecommons.org/publicdomain/zero/1.0/.

## Fonts

Each license text is in `licenses/fonts`, under the name of the family.

| Family | Copyright | License |
| --- | --- | --- |
| Caveat | 2014 The Caveat Project Authors | SIL OFL 1.1 |
| Cinzel | 2020 The Cinzel Project Authors | SIL OFL 1.1 |
| Cormorant Garamond | 2015 The Cormorant Project Authors | SIL OFL 1.1 |
| Dancing Script | 2016 The Dancing Script Project Authors, Reserved Font Name "Dancing Script" | SIL OFL 1.1 |
| Grenze Gotisch | 2020 The Grenze Gotisch Project Authors | SIL OFL 1.1 |
| Inter | 2020 The Inter Project Authors | SIL OFL 1.1 |
| Josefin Sans | 2010 The Josefin Sans Project Authors, Reserved Font Name "Josefin Sans" | SIL OFL 1.1 |
| Lora | 2011 The Lora Project Authors, Reserved Font Name "Lora" | SIL OFL 1.1 |
| Montserrat | 2024 The Montserrat.Git Project Authors | SIL OFL 1.1 |
| Oswald | 2016 The Oswald Project Authors | SIL OFL 1.1 |
| Playfair Display | 2017 The Playfair Display Project Authors, Reserved Font Name "Playfair Display" | SIL OFL 1.1 |
| Roboto Slab | 2018 The Roboto Slab Project Authors | Apache-2.0 |
| Special Elite | 2010 Brian J. Bonislawsky DBA Astigmatic (AOETI) | Apache-2.0 |

## Used for building and testing, never shipped

| Part | License |
| --- | --- |
| Blood package `verify` 0.1.0 | MIT |
| `android-all` 13 and 15 (Android class libraries) and `dalvik-dx` 16.0.1, build tools for the APK | Apache-2.0 |
