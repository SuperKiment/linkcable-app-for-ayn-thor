package app.linkcable.dual

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.view.Display
import android.view.KeyEvent
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebMessagePortCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val renderer = FrameRenderer()
    private var presentation: BottomPresentation? = null
    private lateinit var displayManager: DisplayManager

    private val frameThread = HandlerThread("lcd-frames").apply { start() }
    private val frameHandler = Handler(frameThread.looper)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var nativePort: WebMessagePortCompat? = null
    private var injectScript = ""
    private var documentStartInjected = false

    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private val pickFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        fileCallback?.onReceiveValue(uri?.let { arrayOf(it) })
        fileCallback = null
    }

    private var pendingPermission: PermissionRequest? = null
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        pendingPermission?.let { if (ok) it.grant(it.resources) else it.deny() }
        pendingPermission = null
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        webView = WebView(this)
        setContentView(webView)
        hideSystemBars()
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
        }
        webView.isFocusable = true
        webView.isFocusableInTouchMode = true

        injectScript = "window.__LCD_CSS=" + JSONObject.quote(asset("inject.css")) + ";\n" + asset("inject.js")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(webView, injectScript, setOf(ORIGIN))
            documentStartInjected = true
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (isSite(request.url)) return false
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, request.url))
                } catch (_: ActivityNotFoundException) {}
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                if (!documentStartInjected && isSite(Uri.parse(url))) view.evaluateJavascript(injectScript, null)
            }

            override fun onRenderProcessGone(view: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                // Sans ça, un plantage du renderer tue toute l'app. On recrée l'activité à la place.
                Log.e(TAG, "Renderer WebView perdu (crash=${detail.didCrash()})")
                recreate()
                return true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                if (!isSite(Uri.parse(url))) return
                if (!documentStartInjected) view.evaluateJavascript(injectScript, null)
                openChannel()
                view.requestFocus()
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                view: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams,
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    pickFile.launch(arrayOf("*/*"))
                    true
                } catch (_: ActivityNotFoundException) {
                    fileCallback = null
                    false
                }
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                if (!isSite(request.origin) || request.resources.any { it != PermissionRequest.RESOURCE_AUDIO_CAPTURE }) {
                    request.deny()
                    return
                }
                if (ContextCompat.checkSelfPermission(this@MainActivity, Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED
                ) {
                    request.grant(request.resources)
                } else {
                    pendingPermission?.deny()
                    pendingPermission = request
                    askMic.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }

        displayManager = getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        displayManager.registerDisplayListener(displayListener, mainHandler)
        showPresentation()

        if (savedInstanceState == null) webView.loadUrl(intent?.data?.takeIf { isSite(it) }?.toString() ?: "$ORIGIN/")
        else webView.restoreState(savedInstanceState)
    }

    // --- Canal natif <-> page -------------------------------------------------------------

    private fun openChannel() {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.CREATE_WEB_MESSAGE_CHANNEL) ||
            !WebViewFeature.isFeatureSupported(WebViewFeature.POST_WEB_MESSAGE)
        ) {
            Log.w(TAG, "WebMessageChannel non supporté : écran du bas désactivé")
            return
        }
        nativePort?.close()
        val ports = WebViewCompat.createWebMessageChannel(webView)
        val port = ports[0]
        nativePort = port
        port.setWebMessageCallback(frameHandler, object : WebMessagePortCompat.WebMessageCallbackCompat() {
            override fun onMessage(p: WebMessagePortCompat, message: WebMessageCompat?) {
                if (message != null) onPageMessage(message)
            }
        })
        val ab = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_ARRAY_BUFFER)
        WebViewCompat.postWebMessage(
            webView,
            WebMessageCompat(if (ab) "lcd-init:ab" else "lcd-init:str", arrayOf(ports[1])),
            Uri.parse(ORIGIN),
        )
        Log.i(TAG, "Canal ouvert (ArrayBuffer : $ab)")
    }

    /** Thread des frames. */
    private fun onPageMessage(m: WebMessageCompat) {
        if (m.type == WebMessageCompat.TYPE_ARRAY_BUFFER) {
            val buf = ByteBuffer.wrap(m.arrayBuffer).order(ByteOrder.LITTLE_ENDIAN)
            if (buf.remaining() < 4) return
            val w = buf.short.toInt() and 0xffff
            val h = buf.short.toInt() and 0xffff
            if (buf.remaining() != w * h * 4) return
            renderer.draw(buf.slice(), w, h)
            return
        }
        val s = m.data ?: return
        when {
            s.startsWith("f:") -> {
                val parts = s.substring(2).split(',', limit = 3)
                if (parts.size != 3) return
                val w = parts[0].toInt()
                val h = parts[1].toInt()
                val bytes = Base64.decode(parts[2], Base64.DEFAULT)
                if (bytes.size == w * h * 4) renderer.draw(ByteBuffer.wrap(bytes), w, h)
            }
            s == "mode:ds" -> {}
            s.startsWith("mode:") -> renderer.drawIdle(if (s == "mode:other") "Partie à un écran" else "LinkCable Dual")
        }
    }

    private fun sendTouch(type: String, x: Float, y: Float) {
        val port = nativePort ?: return
        try {
            port.postMessage(WebMessageCompat("t:$type,${x.toInt()},${y.toInt()}"))
        } catch (e: Exception) {
            Log.w(TAG, "Envoi tactile impossible", e)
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
        presentation = BottomPresentation(this, d, renderer, ::sendTouch, ::handleKey).also {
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
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            // Retour : affiche / masque l'interface du site (menu, sauvegardes, chat), ne ferme pas l'app.
            if (event.action == KeyEvent.ACTION_UP) {
                nativePort?.postMessage(WebMessageCompat("ui"))
                    ?: if (webView.canGoBack()) webView.goBack() else Unit
            }
            return true
        }
        val mapped = KeyMapper.translate(event) ?: return false
        if (!webView.hasFocus()) webView.requestFocus()
        webView.dispatchKeyEvent(mapped)
        return true
    }

    // --- Cycle de vie -----------------------------------------------------------------------

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        displayManager.unregisterDisplayListener(displayListener)
        dismissPresentation()
        nativePort?.close()
        webView.destroy()
        frameThread.quitSafely()
        super.onDestroy()
    }

    private fun hideSystemBars() {
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private fun asset(name: String) = assets.open(name).bufferedReader().use { it.readText() }

    private fun isSite(uri: Uri?): Boolean {
        val host = uri?.host ?: return false
        return uri.scheme == "https" && (host == HOST || host.endsWith(".$HOST"))
    }

    companion object {
        const val TAG = "LinkCableDual"
        const val HOST = "linkcable.app"
        const val ORIGIN = "https://$HOST"
    }
}
