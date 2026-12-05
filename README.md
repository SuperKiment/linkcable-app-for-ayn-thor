# LinkCable Dual

Application Android personnelle pour AYN Thor : joue à [linkcable.app](https://linkcable.app) avec les deux écrans DS répartis sur les deux écrans du Thor.

- Écran du haut : écran DS du haut, en 4:3 centré (bouton ☰ ou touche Retour : interface du site, menu, sauvegardes, chat).
- Écran du bas : écran DS du bas, tactile renvoyé au jeu.
- Manette intégrée convertie en clavier (A=X, B=Z, X=S, Y=A, L=Q, R=W, Start=Entrée, Select=Retour arrière, L3=Mic).

Usage personnel uniquement. Pas de redistribution sans accord du développeur du site.

## Build et installation

```
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Prérequis : JDK 21, Android SDK avec `platforms;android-37.2`.

## À savoir

- Moteur : GeckoView (Firefox embarqué). La WebView système du Thor (Chromium 109, 32 bits, non mise à jour) plante avec les ROM DS de 256 Mo.
- Les sauvegardes du site sont stockées dans l'app, séparées de Chrome : exporter ses saves depuis Chrome (« Bring my save ») avant de basculer.
- Si les touches du site ont été changées, adapter `KeyMapper.kt`. Si A/B sont inversés, changer `KeyMapper.swapFaceButtons`.
