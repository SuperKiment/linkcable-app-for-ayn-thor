package app.linkcable.dual

import android.app.Presentation
import android.content.Context
import android.os.Bundle
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager

/**
 * Écran du bas : affiche la moitié basse du canvas DS et renvoie le tactile.
 * [onTouch] reçoit (type, x, y) en coordonnées de la frame (0..largeur, 0..hauteur).
 * [onKey] reçoit les touches manette quand l'écran du bas a le focus.
 * [onFocus] est appelé quand l'écran du bas prend le focus (la page doit rester active pour la manette).
 */
class BottomPresentation(
    context: Context,
    display: Display,
    val renderer: FrameRenderer,
    private val onTouch: (String, Float, Float) -> Unit,
    private val onKey: (KeyEvent) -> Boolean,
    private val onMotion: (MotionEvent) -> Boolean,
    private val onFocus: () -> Unit,
) : Presentation(context, display) {

    @Suppress("ClickableViewAccessibility")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Focusable exprès : un toucher en bas donne le focus à l'écran du bas. Sans fenêtre focusable ici,
        // le focus (et la manette) irait au launcher AYN de l'écran du bas. Les touches sont relayées via onKey.
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val view = SurfaceView(context)
        view.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) {}
            override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, hgt: Int) {
                renderer.surfaceWidth = w
                renderer.surfaceHeight = hgt
                renderer.holder = h
            }
            override fun surfaceDestroyed(h: SurfaceHolder) {
                renderer.holder = null
            }
        })
        view.setOnTouchListener { _, e -> handleTouch(e); true }
        setContentView(view)
        window?.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private var down = false

    private fun handleTouch(e: MotionEvent) {
        val r = renderer.target
        if (r.width() <= 0f) return
        val fx = ((e.x - r.left) / r.width() * renderer.frameWidth).coerceIn(0f, renderer.frameWidth - 1f)
        val fy = ((e.y - r.top) / r.height() * renderer.frameHeight).coerceIn(0f, renderer.frameHeight - 1f)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!r.contains(e.x, e.y)) return
                down = true
                onTouch("pointerdown", fx, fy)
            }
            MotionEvent.ACTION_MOVE -> if (down) onTouch("pointermove", fx, fy)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (down) {
                down = false
                onTouch("pointerup", fx, fy)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) onFocus()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = onKey(event) || super.dispatchKeyEvent(event)

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        onMotion(event) || super.dispatchGenericMotionEvent(event)
}
