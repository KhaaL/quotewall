# Roadmap

The Android app exists, see [android](android.md). The web version ended with 0.8.0.
Work goes into the Android app only. A Linux application is paused and not started. `native/ui` already renders on Linux without a window.

## Next

Complete the phone checks in [android](android.md).

## If Linux is taken up again

The core compiles without changes. Each native host must answer the commands in `core/app/state.blood`.
`native/ui` supplies the screens and is laid out for phones and tablets.
Network access should go through the operating system, because Blood TLS is unaudited.

## Wallpaper interface

This Blood code was compiled and tested with 0.0.25. It is a design, and the application does not contain it yet.

```blood
@derive(Eq)
pub enum Target { Home, Lock, HomeAndLock, Desktop, Display { id: str } }

@derive(Copy, Eq)
pub enum SetError { Unsupported, Denied, Unreadable, Failed }

/// One layer per platform. `targets` returns an empty list when nothing can be set.
pub service WallpaperHost {
    fn targets() -> Vec<Target>;
    fn set(path: str, target: Target) -> () fails { SetError };
}
```

| Platform | Mechanism to evaluate | Targets |
| --- | --- | --- |
| Android | `WallpaperManager`, used through Java | Home, lock, both |
| GNOME | `gsettings`, `org.gnome.desktop.background` | Desktop |
| KDE Plasma | Plasma scripting over D-Bus | Desktop, one display |
| Other Linux desktops | The XDG desktop portal for wallpapers | Desktop, lock |

Each layer must detect its desktop at run time and return an empty list when it finds none.

The list of desktop sizes was removed in 0.14.0 and should return with the Linux version.

## Later candidates

- Wikiquote in other languages.
- ZIP backup with images.
- User fonts.
- Lossy WebP, when the `image` package offers it.
