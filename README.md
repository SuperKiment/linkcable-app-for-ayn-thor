# LinkCable Dual

Application Android personnelle pour AYN Thor : joue à [linkcable.app](https://linkcable.app) avec les deux écrans DS répartis sur les deux écrans du Thor.

- Écran du haut : jeu à gauche (DS : écran du haut en 4:3 pleine hauteur ; GBA : ×6), et à droite une colonne avec les panneaux du site (salon, joueurs et partenaires, Pokémon sauvages, équipe, soul link, chat…).
- Écran du bas : écran DS du bas, tactile renvoyé au jeu.
- « ☰ Menu du site » (en tête de colonne), Retour ou R3 : bascule vers l'interface complète du site (réglages, vitesse, son, états…).

## Manette

| Commande | Action |
|---|---|
| Croix, A, B, X, Y, L1, R1, Start, Select | boutons DS/GBA |
| L3 | micro DS |
| R2 | turbo (touche du site) |
| R3 ou Retour | ferme la fenêtre ou liste ouverte, sinon interface complète du site / retour au jeu |
| Stick droit (vertical) | défiler la colonne de panneaux |
| L2 + ↑ / ↓ | panneau précédent / suivant |
| L2 + Select | ouvrir le chat (clavier) |
| L2 + L1 | sauvegarder l'état (slot courant) |
| L2 + R1 | charger l'état (« Undo » du site pour annuler) |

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
