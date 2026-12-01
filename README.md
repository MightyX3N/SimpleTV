# SimpleTV

A lightweight home screen for Android TV, Google TV and projectors that makes the TV behave like a TV without smart features: you pick an input and watch.

- **Inputs first.** HDMI and other inputs as big tiles, renamed the way you like (PlayStation, PC …). Apps like a remote play app can be pinned next to them.
- **Apps tab (optional).** For the one or two apps your console or box can't run. Can be switched off for an inputs-only TV.
- **TV channels.** IPTV with a channel list and program guide: free-to-air channels for your country from the [Free-TV list](https://github.com/Free-TV/IPTV), or your own M3U playlist and XMLTV guide.
- **Lightweight.** Setup turns off what isn't needed: Google TV's home screen, recommendations, ambient mode, Assistant, maker promotions. Apps are turned off, not deleted, and can all be turned back on.
- **Projectors.** Finds the maker's own settings screens (focus, keystone, picture, sound) so they stay reachable from SimpleTV.
- **Updates itself** from the releases on this page.

## Install

Every release has:

| File | What it is |
| --- | --- |
| `SimpleTV-<version>.apk` | The TV app. Its setup runs on the TV itself. |
| `SimpleTV-Installer-Windows-<version>.zip` (also Linux, macOS) | The desktop installer. Unzip and run it. It includes the TV app. |

Both need **USB debugging** turned on once on the TV:
Settings › Device preferences › About › press *Build* 7 times, then Settings › Device preferences › Developer options › *USB debugging*.

### Setup on the TV
1. Put the APK on the TV and open it (or install it with `adb install`).
2. SimpleTV connects to the TV's own debugging. Tick **Always allow from this computer** and press **Allow** on the popup.
3. Go through *Found on your TV*, *TV channels* and *What to turn off*, then *Turn off & finish*.

On many TVs USB debugging also works over the network (port 5555), which is what lets SimpleTV set itself up. If a TV doesn't allow that, use the desktop installer.

### Desktop installer
1. Unzip and run *SimpleTV Installer* on a computer on the same network as the TV(s).
2. Tick one or more TVs (or add one by address; for Android 11+ wireless debugging also type the pairing code) and press **Allow** on each TV.
3. Choose **Everything here on the PC** to do the whole setup on the computer, or **Send to the TV and finish there** to finish with the remote.
4. Choices can be saved as a profile, handy when setting up several TVs.

### Before uninstalling
Use **Settings › About this TV › Undo setup** (or *Undo everything* in the desktop installer) first. It turns every app SimpleTV turned off back on, so the TV has its normal home screen again.

## Building

Needs JDK 17+ and the Android SDK.

```
./gradlew :core:test            # shared logic tests
./gradlew :app:assembleDebug    # TV app
./gradlew :desktop:run          # desktop installer
```

Releases are built by GitHub Actions when a tag like `v1.0.0` is pushed (`v1.1.0-beta.1` makes a beta). The APK is signed with the key in the repository secrets `KEYSTORE_BASE64` and `KEYSTORE_PASSWORD` (alias `simpletv`).

Project layout: `core/` shared logic (playlists, guide, what to turn off, setup plan), `app/` the TV app, `desktop/` the desktop installer.

## Built with

- [Kadb](https://github.com/flyfishxu/Kadb) (Apache 2.0): talks to the TV's debugging, on the TV and on the computer
- [AndroidX Media3 / ExoPlayer](https://github.com/androidx/media) (Apache 2.0): TV channel playback
- [Compose Multiplatform](https://github.com/JetBrains/compose-multiplatform) (Apache 2.0): desktop installer
- [JmDNS](https://github.com/jmdns/jmdns) (Apache 2.0): finds TVs with wireless debugging
- The [Free-TV/IPTV](https://github.com/Free-TV/IPTV) channel lists are loaded from their GitHub links at runtime and never copied into SimpleTV.
