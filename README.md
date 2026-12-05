# LinkCable Dual

Application Android personnelle pour AYN Thor : joue à [linkcable.app](https://linkcable.app) avec les deux écrans DS répartis sur les deux écrans du Thor.

- Écran du haut : jeu à gauche (DS : écran du haut en 4:3 pleine hauteur ; GBA : ×6), et à droite une colonne avec les panneaux du site (salon, joueurs et partenaires, Pokémon sauvages, équipe, soul link, chat…).
- Écran du bas : écran DS du bas, tactile renvoyé au jeu.
- « ☰ Menu du site » (en tête de colonne), Retour ou R3 : bascule vers l'interface complète du site (réglages, vitesse, son, états…).

## Manette

Gérée entièrement par le site (API Gamepad) : boutons et remappage dans Réglages > Controls > Remap « Controller ».
L'app n'intercepte que Retour : ferme la fenêtre ouverte (réglages, liste…), sinon bascule l'interface complète du site. Ne ferme jamais l'app.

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
