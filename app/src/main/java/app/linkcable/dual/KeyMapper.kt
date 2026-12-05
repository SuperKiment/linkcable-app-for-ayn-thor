package app.linkcable.dual

import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent

/**
 * Convertit les boutons de la manette du Thor en touches clavier, selon la
 * configuration clavier DS par défaut de linkcable.app :
 * A=X, B=Z, X=S, Y=A, L=Q, R=W, Start=Entrée, Select=Retour arrière, Mic=M (L3), croix=flèches,
 * turbo=Espace (R2).
 * Si les touches ont été changées dans les réglages du site, adapter cette table.
 */
object KeyMapper {

    /**
     * Sur le Thor (étiquettes Nintendo, réglage AYN flip_button_layout=0), le bouton étiqueté A
     * envoie BUTTON_A : correspondance directe, vérifiée en jeu par l'utilisateur.
     * Mettre à true si les boutons sont inversés dans les réglages AYN.
     */
    var swapFaceButtons = false

    private fun table(): Map<Int, Int> {
        val a = if (swapFaceButtons) KeyEvent.KEYCODE_Z else KeyEvent.KEYCODE_X
        val b = if (swapFaceButtons) KeyEvent.KEYCODE_X else KeyEvent.KEYCODE_Z
        val x = if (swapFaceButtons) KeyEvent.KEYCODE_A else KeyEvent.KEYCODE_S
        val y = if (swapFaceButtons) KeyEvent.KEYCODE_S else KeyEvent.KEYCODE_A
        return mapOf(
            KeyEvent.KEYCODE_BUTTON_A to a,
            KeyEvent.KEYCODE_BUTTON_B to b,
            KeyEvent.KEYCODE_BUTTON_X to x,
            KeyEvent.KEYCODE_BUTTON_Y to y,
            KeyEvent.KEYCODE_BUTTON_L1 to KeyEvent.KEYCODE_Q,
            KeyEvent.KEYCODE_BUTTON_R1 to KeyEvent.KEYCODE_W,
            KeyEvent.KEYCODE_BUTTON_START to KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_BUTTON_SELECT to KeyEvent.KEYCODE_DEL,
            KeyEvent.KEYCODE_BUTTON_THUMBL to KeyEvent.KEYCODE_M,
            KeyEvent.KEYCODE_BUTTON_R2 to KeyEvent.KEYCODE_SPACE, // turbo du site
            KeyEvent.KEYCODE_DPAD_UP to KeyEvent.KEYCODE_DPAD_UP,
            KeyEvent.KEYCODE_DPAD_DOWN to KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT to KeyEvent.KEYCODE_DPAD_LEFT,
            KeyEvent.KEYCODE_DPAD_RIGHT to KeyEvent.KEYCODE_DPAD_RIGHT,
        )
    }

    private var cached = table()
    private var cachedLayout = swapFaceButtons

    /** Code clavier correspondant, ou null si le bouton n'est pas mappé. */
    fun map(keyCode: Int): Int? {
        if (cachedLayout != swapFaceButtons) {
            cached = table(); cachedLayout = swapFaceButtons
        }
        return cached[keyCode]
    }

    /** Scan codes Linux (evdev) : Gecko en déduit KeyboardEvent.code, que le site lit pour les lettres. */
    private val scanCodes = mapOf(
        KeyEvent.KEYCODE_X to 45, KeyEvent.KEYCODE_Z to 44, KeyEvent.KEYCODE_S to 31, KeyEvent.KEYCODE_A to 30,
        KeyEvent.KEYCODE_Q to 16, KeyEvent.KEYCODE_W to 17, KeyEvent.KEYCODE_M to 50,
        KeyEvent.KEYCODE_ENTER to 28, KeyEvent.KEYCODE_DEL to 14, KeyEvent.KEYCODE_SPACE to 57,
        KeyEvent.KEYCODE_DPAD_UP to 103, KeyEvent.KEYCODE_DPAD_DOWN to 108,
        KeyEvent.KEYCODE_DPAD_LEFT to 105, KeyEvent.KEYCODE_DPAD_RIGHT to 106,
    )

    /** KeyEvent clavier équivalent (même action, même répétition). */
    fun translate(e: KeyEvent): KeyEvent? {
        val code = map(e.keyCode) ?: return null
        return KeyEvent(
            e.downTime, e.eventTime, e.action, code, e.repeatCount, 0,
            KeyCharacterMap.VIRTUAL_KEYBOARD, scanCodes[code] ?: 0, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD,
        )
    }
}
