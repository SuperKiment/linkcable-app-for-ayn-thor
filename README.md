# LinkCable Dual

Unofficial Android app for the **AYN Thor** (dual-screen handheld) to play [linkcable.app](https://linkcable.app) — the online multiplayer Pokémon emulator — using both screens like a real DS.

- **Top screen**: the game on the left (DS top screen in 4:3 at full height, or GBA games scaled up), and on the right a column with the site's panels: room, players and partners, wild Pokémon in the area, party, Soul Link, chat…
- **Bottom screen**: the DS bottom screen, with touch input forwarded to the game. Outside DS games it shows a short help.
- **Controller**: the Thor's built-in controller is handled by the site itself (Gamepad API), exactly like a controller in a desktop browser.
- Multiplayer, Google sign-in and cloud saves work as on the website.

> This is a personal, unofficial project, not affiliated with linkcable.app. It only displays the website; it contains no game, ROM or site code. You need your own ROMs.

## Requirements

- AYN Thor (two screens; the app needs Android 11+). Other Android devices will run it, but the dual-screen split needs a second display.
- An internet connection and your own DS / GBA ROM files.

## Install

1. Download `LinkCableDual-<version>.apk` from the [Releases](../../releases) page, on the Thor or on a PC.
2. On the Thor, open the APK with a file manager and allow "Install unknown apps" for that file manager when asked.
   From a PC with USB debugging enabled you can instead run:
   ```
   adb install -r LinkCableDual-<version>.apk
   ```
3. Launch **LinkCable Dual**. The first start takes a few seconds (the embedded browser engine initializes).

To update, install the new APK over the old one: your sign-in and saves are kept.

## Use

1. Sign in (optional) with the site's **Sign in** button; the Google sign-in window opens inside the app.
2. Host or join a room, then pick your ROM when the site asks for it (any folder of the Thor's storage).
3. Play. The top screen switches automatically to the game layout; the bottom screen shows the DS touch screen.

### Controls

| Input | Action |
|---|---|
| Controller | handled by the site: change the mapping in **Settings > Controls > Remap "Controller"** |
| Touch on the bottom screen | DS stylus |
| Touch on the top screen | site panels (chat, party, settings…) |
| **Back** | closes the open window or list (settings, trade…); otherwise toggles the full site interface. It never closes the app. |
| **☰ Site menu** (top of the panel column) | toggles the full site interface (settings, sound, save states…) |

The game speed is locked to ×1 (the speed selector is hidden).

### Saves

Saves are stored by the site inside the app, **separately from Chrome**. If you already played in Chrome, export your save there first (or use the site's cloud saves), then import it in the app. Uninstalling the app deletes its local data.

## Build from source

Requirements: JDK 21, Android SDK with `platforms;android-37.2` (the Gradle wrapper downloads the rest).

```
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk
./gradlew installDebug         # debug build on a connected device
```

## Technical notes

- Engine: **GeckoView** (embedded Firefox). The Thor's system WebView (Chromium 109, 32-bit, not updatable) crashes with 256 MB DS ROMs.
- The DS bottom half is copied from the page's canvas to the second screen through a local WebSocket (127.0.0.1, accepted only from linkcable.app) and drawn on an Android `Presentation`.
- The site is forced into its desktop layout (fine pointer, density override) so all panels are shown.

## License / disclaimer

Personal project, provided as is. linkcable.app and its content belong to their authors; Pokémon is a trademark of Nintendo / Game Freak / The Pokémon Company. Use only ROMs you legally own.
