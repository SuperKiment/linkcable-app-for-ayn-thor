# HANDOFF

## Dernière action
2026-12-05 : v0.2 ergonomie, testée sur le Thor (Noir/Blanc + Unbound GBA).
- Mise en page bureau du site (densité Gecko 1.75 + pointeur fin) : jeu à gauche, colonne de panneaux à droite (salon/joueurs/partenaires, sauvages, équipe, chat…).
- GBA : jeu ×6 centré + colonne ; écran du bas = aide-mémoire des commandes (aussi hors partie).
- Raccourcis : R2 turbo, R3/Retour menu complet, stick droit défilement, L2+↑↓ panneaux, L2+Select chat, L2+L1/R1 sauver/charger l'état (vérifiés : toasts « State saved / Slot 1 loaded »).
- Clavier virtuel en surimpression, le jeu ne rétrécit plus.
- Mesures : 60 fps émulateur/rAF ; écran du bas ~50 fps animé.

## Reprendre ici
Non vérifié : multijoueur réel avec le partenaire connecté, micro, persistance après redémarrage complet du Thor, inversion A/B (à confirmer par l'utilisateur).
Pistes : alertes chat/partenaire plus visibles par-dessus le jeu (le site a déjà des toasts de chat sur le jeu), messages rapides prédéfinis, APK release plus léger.

## Accès
Tests automatisés via `--es js` / `--es rom` (build debug, voir notes-techniques.md) et `adb shell input -d 0 keyevent --longpress` (un appui simple est trop court pour l'émulateur). Le Thor est en « AC », pas « USB ».
