# HANDOFF

## Dernière action
2026-12-05 : v0.1 GeckoView fonctionnelle sur le Thor. Vérifié : Noir/Blanc (256 Mo) démarre, écran DS du haut en haut (4:3), écran DS du bas en bas, tactile mappé au bon point, manette OK (confirmé par l'utilisateur).

## Reprendre ici
Non vérifié : fluidité 60 fps / CPU, multijoueur avec un joueur PC, persistance de la sauvegarde après relance, Mic, accès menu via ☰/Retour, inversion A/B à confirmer. APK debug 216 Mo (libs non compressées) : envisager `packaging.jniLibs.useLegacyPackaging = true`.

## Accès
adb : `svc power stayon usb` activé sur le Thor pour les tests ; Wi-Fi réactivé et mode avion désactivé par Claude.
