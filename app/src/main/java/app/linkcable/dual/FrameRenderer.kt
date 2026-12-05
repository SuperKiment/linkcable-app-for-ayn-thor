package app.linkcable.dual

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.Log
import android.view.SurfaceHolder
import java.nio.ByteBuffer

/**
 * Dessine une frame RGBA (disposition d'ImageData) dans une Surface :
 * rectangle centré au ratio de la frame, sans filtrage (pixels nets).
 * Appelé depuis un seul thread (celui des messages de frame).
 */
class FrameRenderer {

    private var bitmap: Bitmap? = null
    private val paint = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private val src = Rect()

    /** Rectangle de jeu dans la Surface, lu par le thread UI pour le tactile. */
    @Volatile var target = RectF()
        private set
    @Volatile var frameWidth = 256
        private set
    @Volatile var frameHeight = 192
        private set

    @Volatile var holder: SurfaceHolder? = null
    @Volatile var surfaceWidth = 0
    @Volatile var surfaceHeight = 0

    private var frames = 0
    private var statsAt = 0L

    /** [pixels] : RGBA, [w]×[h] octets × 4, à partir de la position courante. */
    fun draw(pixels: ByteBuffer, w: Int, h: Int) {
        if (BuildConfig.DEBUG) {
            frames++
            val now = System.nanoTime()
            if (now - statsAt > 5_000_000_000L) {
                if (statsAt != 0L) Log.d("LinkCableDual", "Écran du bas : ${frames / 5f} fps")
                frames = 0
                statsAt = now
            }
        }
        val bmp = bitmap?.takeIf { it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap = it }
        bmp.copyPixelsFromBuffer(pixels)
        frameWidth = w
        frameHeight = h
        render { c ->
            c.drawColor(Color.BLACK)
            src.set(0, 0, w, h)
            c.drawBitmap(bmp, src, target, paint)
        }
    }

    /** Écran du bas sans jeu DS (accueil, partie GBA) : titre + aide-mémoire des commandes. */
    fun drawIdle(message: String) {
        render { c ->
            c.drawColor(Color.BLACK)
            val lineH = c.height / (CONTROLS.size + 4f)
            titlePaint.textSize = lineH * 0.75f
            keyPaint.textSize = lineH * 0.55f
            descPaint.textSize = lineH * 0.55f
            var y = lineH * 1.6f
            c.drawText(message, c.width / 2f, y, titlePaint)
            y += lineH * 1.4f
            val col = c.width * 0.42f
            for ((key, desc) in CONTROLS) {
                c.drawText(key, col - lineH * 0.4f, y, keyPaint)
                c.drawText(desc, col + lineH * 0.4f, y, descPaint)
                y += lineH
            }
        }
    }

    private val titlePaint = Paint().apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; isAntiAlias = true }
    private val keyPaint = Paint().apply {
        color = Color.rgb(230, 90, 90); textAlign = Paint.Align.RIGHT; isAntiAlias = true
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val descPaint = Paint().apply { color = Color.LTGRAY; textAlign = Paint.Align.LEFT; isAntiAlias = true }

    private inline fun render(block: (Canvas) -> Unit) {
        val h = holder ?: return
        val sw = surfaceWidth
        val sh = surfaceHeight
        if (sw == 0 || sh == 0) return
        updateTarget(sw, sh)
        val c = try { h.lockHardwareCanvas() } catch (_: Exception) { null } ?: return
        try {
            block(c)
        } finally {
            try { h.unlockCanvasAndPost(c) } catch (_: Exception) {}
        }
    }

    private fun updateTarget(sw: Int, sh: Int) {
        val scale = minOf(sw.toFloat() / frameWidth, sh.toFloat() / frameHeight)
        val w = frameWidth * scale
        val h = frameHeight * scale
        val l = (sw - w) / 2f
        val t = (sh - h) / 2f
        val r = target
        if (r.left != l || r.top != t || r.width() != w || r.height() != h) target = RectF(l, t, l + w, t + h)
    }

    companion object {
        /** Aide-mémoire affiché sur l'écran du bas (à garder en phase avec le README). */
        private val CONTROLS = listOf(
            "R2" to "turbo",
            "R3 / Retour" to "menu complet du site",
            "Stick droit" to "défiler les panneaux",
            "L2 + ↑ ↓" to "panneau précédent / suivant",
            "L2 + Select" to "chat",
            "L2 + L1" to "sauvegarder l'état",
            "L2 + R1" to "charger l'état",
            "L3" to "micro DS",
        )
    }
}
