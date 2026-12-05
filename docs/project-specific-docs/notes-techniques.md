# Notes techniques

## Site linkcable.app (relevé dans `play-*.js`, déc. 2026)
- Découpe propre : `localStorage` `screen-split=50` + `screen-arrange=stacked` → `#screen` 256×384, moitié haute = écran du haut. Forcé au document-start.
- `#screen` : contexte 2D. Le site dessine une frame 256×384 (`putImageData` sur un canvas hors écran puis `drawImage`).
- Tactile : `pointerdown/move/up/cancel` sur `#screen`, position via `clientX/Y` et `getBoundingClientRect`. Le gestionnaire appelle `setPointerCapture` : lève une exception sur un événement synthétique → patché.
- Clavier DS par défaut : A=X, B=Z, X=S, Y=A, L=Q, R=W, Start=Return, Select=Backspace, Mic=M ; lu via `KeyboardEvent.code` pour les lettres (`kc()`). Clés perso : `ds:keys`. `controlsSource=keyboard` forcé.
- Pas de CSP ; COEP `require-corp`.

## AYN Thor
- WebView système : `com.android.webview` 109, `primaryCpuAbi=armeabi-v7a` (renderer 32 bits), seul fournisseur autorisé → crash ROM 256 Mo. D'où GeckoView.
- Écran du bas : display id 4 « Screen-2 », 1080×1240, `FLAG_PRESENTATION`. Le launcher AYN tourne derrière (`rip.moth.cocoonshell/.ExternalDisplayActivity`) : la Presentation doit rester focusable sinon le launcher prend la manette après un toucher en bas.

## Architecture (GeckoView)
- `assets/ext/` : extension intégrée, content script au document-start qui injecte le code page (CSS, patchs, capture, tactile).
- Pont : WebSocket `ws://127.0.0.1:47821` (`LocalBridge.kt`), origine `https://linkcable.app` exigée. Page → app : frames binaires (uint16 w, h + RGBA), `mode:*`. App → page : `t:type,x,y`, `ui`, `e:<js>` (debug).
- Gecko exige la permission `PERMISSION_LOCAL_DEVICE_ACCESS` pour localhost : accordée dans `onContentPermissionRequest`.
- Touches : `session.textInput.onKeyDown/Up` avec scan codes evdev (Gecko en tire `KeyboardEvent.code`).
- Outillage : AGP 9.5.3, Gradle 9.9.3, KGP 2.4.21 (aligné sur la stdlib de GeckoView), compileSdk 37.2.

## Test (build debug)
- `adb shell am start -n app.linkcable.dual/.MainActivity -d <url> --es rom <chemin>` : le prochain sélecteur de fichier reçoit ce fichier (ROM copiée dans `/sdcard/Android/data/app.linkcable.dual/files/`).
- `--es js '<code>'` : exécute du JS dans la page, résultat dans logcat (`lcd eval`). `click()` sur un `<input type=file>` est bloqué sans geste : taper avec `adb shell input -d 0 tap x y` (coordonnées CSS × devicePixelRatio).

## Connexion (Google, Patreon)
- Le site ouvre `/auth/login` (ou `/auth/patreon`) avec `window.open(..., "popup")`, puis la popup prévient la page par `BroadcastChannel("signin")` → rechargement.
- GeckoView : `NavigationDelegate.onNewSession` crée une session popup affichée par-dessus l'écran du haut (`popupView`), navigation libre dedans, fermée par `window.close` ou Retour.
