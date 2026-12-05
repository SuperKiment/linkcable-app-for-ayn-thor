package app.linkcable.dual

import android.Manifest
import androidx.appcompat.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Display
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PermissionDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSession.PromptDelegate.FilePrompt
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebExtension
import java.io.File
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private lateinit var geckoView: GeckoView
    private lateinit var popupView: GeckoView
    private var popup: GeckoSession? = null
    private lateinit var session: GeckoSession
    private val renderer = FrameRenderer()
    private var presentation: BottomPresentation? = null
    private lateinit var displayManager: DisplayManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var bridge: LocalBridge

    private var filePrompt: Pair<FilePrompt, GeckoResult<PromptDelegate.PromptResponse>>? = null
    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val (prompt, result) = filePrompt ?: return@registerForActivityResult
        filePrompt = null
        result.complete(if (uri != null) prompt.confirm(this, uri) else prompt.dismiss())
    }

    private var micCallback: PermissionDelegate.Callback? = null
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        micCallback?.let { if (ok) it.grant() else it.reject() }
        micCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        geckoView = GeckoView(this)
        // Fenêtres ouvertes par le site (connexion Google, Patreon), affichées par-dessus le jeu.
        popupView = GeckoView(this).apply { visibility = View.GONE }
        setContentView(FrameLayout(this).apply {
            addView(geckoView)
            addView(popupView)
        })
        hideSystemBars()

        bridge = LocalBridge(onFrame = renderer::draw, onText = ::onPageText)

        val rt = runtime(this)
        session = GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(false).build())
        session.navigationDelegate = navigationDelegate
        session.promptDelegate = promptDelegate
        session.permissionDelegate = permissionDelegate
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCrash(s: GeckoSession) = restartSession()
            override fun onKill(s: GeckoSession) = restartSession()
        }
        session.open(rt)
        geckoView.setSession(session)

        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        displayManager.registerDisplayListener(displayListener, mainHandler)
        showPresentation()

        val start = intent?.data?.takeIf { isSite(it) }?.toString() ?: "$ORIGIN/"
        extension!!.accept({ session.loadUri(start) }, { session.loadUri(start) })
        handleDebugIntent(intent)
    }

    private fun restartSession() {
        Log.e(TAG, "Processus de contenu Gecko perdu, rechargement")
        mainHandler.post {
            session.close()
            session.open(runtime(this))
            geckoView.releaseSession()
            geckoView.setSession(session)
            session.loadUri("$ORIGIN/")
        }
    }

    // --- Pont avec la page ---------------------------------------------------------------

    /** Thread de lecture du pont. */
    private fun onPageText(s: String) {
        when {
            s == "mode:ds" -> {}
            s == "mode:gba" -> renderer.drawIdle("Partie GBA : un seul écran")
            s.startsWith("mode:") -> renderer.drawIdle(if (s == "mode:other") "Partie à un écran" else "LinkCable Dual")
        }
    }

    private fun sendTouch(type: String, x: Float, y: Float) = bridge.send("t:$type,${x.toInt()},${y.toInt()}")

    // --- Navigation, fichiers, permissions ------------------------------------------------

    private val navigationDelegate = object : GeckoSession.NavigationDelegate {
        override fun onLoadRequest(
            s: GeckoSession,
            request: GeckoSession.NavigationDelegate.LoadRequest,
        ): GeckoResult<AllowOrDeny>? {
            val uri = Uri.parse(request.uri)
            if (isSite(uri) || uri.scheme == "about" || uri.scheme == "blob" || uri.scheme == "data") {
                return GeckoResult.allow()
            }
            try {
                startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (_: ActivityNotFoundException) {}
            return GeckoResult.deny()
        }

        override fun onNewSession(s: GeckoSession, uri: String): GeckoResult<GeckoSession> {
            closePopup()
            val p = GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(false).build())
            p.promptDelegate = promptDelegate
            p.permissionDelegate = permissionDelegate
            p.contentDelegate = object : GeckoSession.ContentDelegate {
                override fun onCloseRequest(session: GeckoSession) = closePopup()
                override fun onCrash(session: GeckoSession) = closePopup()
            }
            popup = p
            mainHandler.post {
                popupView.setSession(p)
                popupView.visibility = View.VISIBLE
                popupView.requestFocus()
            }
            return GeckoResult.fromValue(p)
        }
    }

    /** Ferme la fenêtre ouverte par le site (window.close, Retour, crash). */
    private fun closePopup() {
        val p = popup ?: return
        popup = null
        mainHandler.post {
            popupView.visibility = View.GONE
            popupView.releaseSession()
            p.close()
        }
    }

    private val promptDelegate = object : PromptDelegate {
        override fun onFilePrompt(s: GeckoSession, prompt: FilePrompt): GeckoResult<PromptDelegate.PromptResponse> {
            val result = GeckoResult<PromptDelegate.PromptResponse>()
            debugRom?.let { path ->
                // Build debug : fichier fourni par l'intent de test, sans sélecteur.
                debugRom = null
                result.complete(prompt.confirm(this@MainActivity, Uri.fromFile(File(path))))
                return result
            }
            filePrompt?.let { (p, r) -> r.complete(p.dismiss()) }
            filePrompt = prompt to result
            try {
                pickFile.launch(arrayOf("*/*"))
            } catch (_: ActivityNotFoundException) {
                filePrompt = null
                result.complete(prompt.dismiss())
            }
            return result
        }

        // Liste déroulante <select> : GeckoView n'affiche rien sans ce délégué.
        override fun onChoicePrompt(
            s: GeckoSession,
            prompt: PromptDelegate.ChoicePrompt,
        ): GeckoResult<PromptDelegate.PromptResponse> {
            val result = GeckoResult<PromptDelegate.PromptResponse>()
            val choices = prompt.choices.flatMap { c -> c.items?.toList() ?: listOf(c) }
                .filter { !it.separator && !it.disabled }
            val labels = choices.map { it.label }.toTypedArray()
            val builder = AlertDialog.Builder(this@MainActivity)
                .setOnCancelListener { result.complete(prompt.dismiss()) }
            if (prompt.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE) {
                val checked = choices.map { it.selected }.toBooleanArray()
                builder.setMultiChoiceItems(labels, checked) { _, i, on -> checked[i] = on }
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        result.complete(prompt.confirm(choices.filterIndexed { i, _ -> checked[i] }
                            .map { it.id }.toTypedArray()))
                    }
            } else {
                builder.setSingleChoiceItems(labels, choices.indexOfFirst { it.selected }) { d, i ->
                    result.complete(prompt.confirm(choices[i]))
                    d.dismiss()
                }
            }
            builder.show()
            return result
        }

        override fun onAlertPrompt(
            s: GeckoSession,
            prompt: PromptDelegate.AlertPrompt,
        ): GeckoResult<PromptDelegate.PromptResponse> {
            val result = GeckoResult<PromptDelegate.PromptResponse>()
            AlertDialog.Builder(this@MainActivity).setMessage(prompt.message)
                .setOnDismissListener { result.complete(prompt.dismiss()) }
                .setPositiveButton(android.R.string.ok, null).show()
            return result
        }

        override fun onButtonPrompt(
            s: GeckoSession,
            prompt: PromptDelegate.ButtonPrompt,
        ): GeckoResult<PromptDelegate.PromptResponse> {
            val result = GeckoResult<PromptDelegate.PromptResponse>()
            AlertDialog.Builder(this@MainActivity).setTitle(prompt.title).setMessage(prompt.message)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    result.complete(prompt.confirm(PromptDelegate.ButtonPrompt.Type.POSITIVE))
                }
                .setNegativeButton(android.R.string.cancel) { _, _ ->
                    result.complete(prompt.confirm(PromptDelegate.ButtonPrompt.Type.NEGATIVE))
                }
                .setOnCancelListener { result.complete(prompt.dismiss()) }
                .show()
            return result
        }
    }

    private val permissionDelegate = object : PermissionDelegate {
        override fun onContentPermissionRequest(
            s: GeckoSession,
            perm: PermissionDelegate.ContentPermission,
        ): GeckoResult<Int> {
            // Accès à localhost (pont WebSocket), stockage persistant (sauvegardes), son.
            val allowed = isSite(Uri.parse(perm.uri)) && perm.permission in setOf(
                PermissionDelegate.PERMISSION_LOCAL_DEVICE_ACCESS,
                PermissionDelegate.PERMISSION_PERSISTENT_STORAGE,
                PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE,
                PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE,
            )
            return GeckoResult.fromValue(
                if (allowed) PermissionDelegate.ContentPermission.VALUE_ALLOW
                else PermissionDelegate.ContentPermission.VALUE_DENY
            )
        }

        override fun onAndroidPermissionsRequest(
            s: GeckoSession,
            permissions: Array<out String>?,
            callback: PermissionDelegate.Callback,
        ) {
            if (permissions?.all { it == Manifest.permission.RECORD_AUDIO } == true &&
                ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                micCallback?.reject()
                micCallback = callback
                askMic.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                callback.grant()
            }
        }

        override fun onMediaPermissionRequest(
            s: GeckoSession,
            uri: String,
            video: Array<out PermissionDelegate.MediaSource>?,
            audio: Array<out PermissionDelegate.MediaSource>?,
            callback: PermissionDelegate.MediaCallback,
        ) {
            val mic = audio?.firstOrNull()
            if (isSite(Uri.parse(uri)) && mic != null && video.isNullOrEmpty()) callback.grant(null, mic)
            else callback.reject()
        }
    }

    // --- Écran du bas ---------------------------------------------------------------------

    private fun bottomDisplay(): Display? =
        displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
            .firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
            ?: displayManager.displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }

    private fun showPresentation() {
        val d = bottomDisplay()
        if (d == null) {
            Log.w(TAG, "Aucun écran secondaire trouvé")
            dismissPresentation()
            return
        }
        if (presentation?.display?.displayId == d.displayId) return
        dismissPresentation()
        Log.i(TAG, "Écran du bas : id=${d.displayId} ${d.name} ${d.mode.physicalWidth}x${d.mode.physicalHeight}")
        presentation = BottomPresentation(this, d, renderer, ::sendTouch, ::handleKey, ::handleMotion).also {
            try {
                it.show()
            } catch (e: WindowManager.InvalidDisplayException) {
                Log.w(TAG, "Presentation impossible", e)
                presentation = null
            }
        }
    }

    private fun dismissPresentation() {
        presentation?.dismiss()
        presentation = null
        renderer.holder = null
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = showPresentation()
        override fun onDisplayRemoved(displayId: Int) {
            if (presentation?.display?.displayId == displayId) dismissPresentation()
        }
        override fun onDisplayChanged(displayId: Int) {}
    }

    // --- Manette ----------------------------------------------------------------------------

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = handleKey(event) || super.dispatchKeyEvent(event)

    private fun handleKey(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK || event.keyCode == KeyEvent.KEYCODE_BUTTON_THUMBR) {
            // Retour : ferme la fenêtre de connexion si ouverte, sinon affiche / masque l'interface du site.
            // Ne ferme jamais l'app.
            if (event.action == KeyEvent.ACTION_UP) {
                if (popup != null) closePopup() else bridge.send("ui")
            }
            return true
        }
        if (popup != null) return false // saisie normale dans la fenêtre de connexion
        if (handleShortcut(event)) return true
        val mapped = KeyMapper.translate(event) ?: return false
        when (mapped.action) {
            KeyEvent.ACTION_DOWN -> session.textInput.onKeyDown(mapped.keyCode, mapped)
            KeyEvent.ACTION_UP -> session.textInput.onKeyUp(mapped.keyCode, mapped)
        }
        return true
    }

    /**
     * L2 sert de modificateur (aucun effet en jeu) : L2+L1 sauvegarde l'état (Maj+F1 sur le site),
     * L2+R1 charge l'état (F1) (raccourcis du site par défaut : « F1-F4 load, Shift+F1-F4 save »),
     * L2+haut/bas passe au panneau précédent/suivant, L2+Select ouvre le chat.
     */
    private var l2Down = false

    private fun handleShortcut(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L2) {
            l2Down = event.action == KeyEvent.ACTION_DOWN
            return true
        }
        if (!l2Down) return false
        val nav = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> "panel:prev"
            KeyEvent.KEYCODE_DPAD_DOWN -> "panel:next"
            KeyEvent.KEYCODE_BUTTON_SELECT -> "chat"
            else -> null
        }
        if (nav != null) {
            if (event.action == KeyEvent.ACTION_DOWN) bridge.send(nav)
            return true
        }
        if (event.keyCode != KeyEvent.KEYCODE_BUTTON_L1 && event.keyCode != KeyEvent.KEYCODE_BUTTON_R1) return false
        if (event.repeatCount > 0) return true
        val save = event.keyCode == KeyEvent.KEYCODE_BUTTON_L1
        val meta = if (save) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        val key = KeyEvent(
            event.downTime, event.eventTime, event.action, KeyEvent.KEYCODE_F1, 0, meta,
            KeyCharacterMap.VIRTUAL_KEYBOARD, SCAN_F1, KeyEvent.FLAG_FROM_SYSTEM, InputDevice.SOURCE_KEYBOARD,
        )
        when (event.action) {
            KeyEvent.ACTION_DOWN -> session.textInput.onKeyDown(key.keyCode, key)
            KeyEvent.ACTION_UP -> session.textInput.onKeyUp(key.keyCode, key)
        }
        return true
    }

    // Stick droit (axe vertical) : défilement de la colonne de panneaux, répété tant qu'il est incliné.
    private var scrollAxis = 0f
    private val scrollTick = object : Runnable {
        override fun run() {
            if (abs(scrollAxis) < STICK_DEAD_ZONE) return
            bridge.send("scroll:${(scrollAxis * SCROLL_SPEED).toInt()}")
            mainHandler.postDelayed(this, 16)
        }
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean = handleMotion(event) || super.onGenericMotionEvent(event)

    private fun handleMotion(event: MotionEvent): Boolean {
        if (event.source and InputDevice.SOURCE_JOYSTICK != InputDevice.SOURCE_JOYSTICK ||
            event.actionMasked != MotionEvent.ACTION_MOVE
        ) return false
        val was = abs(scrollAxis) >= STICK_DEAD_ZONE
        scrollAxis = event.getAxisValue(MotionEvent.AXIS_RZ)
        if (!was && abs(scrollAxis) >= STICK_DEAD_ZONE) mainHandler.post(scrollTick)
        return false
    }

    // --- Test (build debug) ---------------------------------------------------------------

    private var debugRom: String? = null

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.data?.takeIf { isSite(it) }?.let { session.loadUri(it.toString()) }
        handleDebugIntent(intent)
    }

    /**
     * Build debug uniquement : `--es rom <chemin>` répond au prochain sélecteur de fichier,
     * `--es js <code>` exécute du JS dans la page (résultat dans logcat, tag GeckoConsole).
     */
    private fun handleDebugIntent(intent: Intent?) {
        if (!BuildConfig.DEBUG || intent == null) return
        intent.getStringExtra("rom")?.let { debugRom = it }
        intent.getStringExtra("js")?.let { bridge.send("e:$it") }
    }

    // --- Cycle de vie -----------------------------------------------------------------------

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onDestroy() {
        displayManager.unregisterDisplayListener(displayListener)
        dismissPresentation()
        closePopup()
        bridge.close()
        session.close()
        super.onDestroy()
    }

    private fun hideSystemBars() {
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun isSite(uri: Uri?): Boolean {
        val host = uri?.host ?: return false
        return uri.scheme == "https" && (host == HOST || host.endsWith(".$HOST"))
    }

    companion object {
        const val TAG = "LinkCableDual"
        const val HOST = "linkcable.app"
        const val ORIGIN = "https://$HOST"

        private var sharedRuntime: GeckoRuntime? = null
        private var extension: GeckoResult<WebExtension>? = null

        private const val DENSITY = 1.75f
        private const val STICK_DEAD_ZONE = 0.25f
        private const val SCAN_F1 = 59
        private const val SCROLL_SPEED = 14f

        /** Copie la config Gecko des assets vers un fichier (Gecko lit un chemin). */
        private fun geckoConfig(context: Context): String {
            val f = File(context.filesDir, "gecko-config.yaml")
            context.assets.open("gecko-config.yaml").use { i -> f.outputStream().use { i.copyTo(it) } }
            return f.absolutePath
        }

        /** Un seul GeckoRuntime par processus. */
        fun runtime(context: Context): GeckoRuntime = sharedRuntime ?: GeckoRuntime.create(
            context.applicationContext,
            GeckoRuntimeSettings.Builder()
                .configFilePath(geckoConfig(context))
                // Viewport CSS plus large (1920×1080 px physiques → ~1097×617 px CSS) : place pour les panneaux du site.
                .displayDensityOverride(DENSITY)
                .remoteDebuggingEnabled(BuildConfig.DEBUG)
                .consoleOutput(BuildConfig.DEBUG)
                .build(),
        ).also { rt ->
            sharedRuntime = rt
            extension = rt.webExtensionController
                .ensureBuiltIn("resource://android/assets/ext/", "lcd@linkcable.dual")
                .also {
                    it.accept(
                        { Log.i(TAG, "Extension chargée") },
                        { e -> Log.e(TAG, "Extension non chargée", e) },
                    )
                }
        }
    }
}
