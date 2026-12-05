package app.linkcable.dual

import android.os.Handler
import android.os.HandlerThread
import android.util.Base64
import android.util.Log
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/**
 * Serveur WebSocket minimal sur 127.0.0.1, un seul client (la page linkcable.app) à la fois.
 * Page → app : frames binaires (en-tête largeur/hauteur uint16 LE + RGBA) et messages texte (mode:…).
 * App → page : messages texte (tactile, commandes).
 * Les callbacks sont appelés sur le thread de lecture.
 */
class LocalBridge(
    private val onFrame: (ByteBuffer, Int, Int) -> Unit,
    private val onText: (String) -> Unit,
) {
    private val server = ServerSocket().apply {
        reuseAddress = true
        bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), PORT), 1)
    }
    @Volatile private var client: Socket? = null
    @Volatile private var out: OutputStream? = null
    private val sender = HandlerThread("lcd-send").apply { start() }
    private val sendHandler = Handler(sender.looper)
    @Volatile private var closed = false

    init {
        Thread({ acceptLoop() }, "lcd-bridge").start()
    }

    /** Envoie un message texte à la page (thread quelconque). */
    fun send(text: String) {
        sendHandler.post {
            val o = out ?: return@post
            try {
                val payload = text.toByteArray()
                synchronized(o) { writeFrame(o, 0x1, payload) }
            } catch (e: IOException) {
                Log.w(TAG, "Envoi impossible", e)
            }
        }
    }

    fun close() {
        closed = true
        try { server.close() } catch (_: IOException) {}
        try { client?.close() } catch (_: IOException) {}
        sender.quitSafely()
    }

    private fun acceptLoop() {
        while (!closed) {
            val s = try { server.accept() } catch (_: IOException) { break }
            // Le plus récent remplace l'ancien (rechargement de page).
            try { client?.close() } catch (_: IOException) {}
            client = s
            Thread({ serve(s) }, "lcd-client").start()
        }
    }

    private fun serve(s: Socket) {
        try {
            s.tcpNoDelay = true
            val input = DataInputStream(s.getInputStream().buffered(1 shl 16))
            val o = s.getOutputStream()
            if (!handshake(input, o)) return
            out = o
            Log.i(TAG, "Page connectée")
            readLoop(input, o)
        } catch (e: IOException) {
            Log.d(TAG, "Pont fermé : $e")
        } finally {
            if (client === s) { out = null; client = null }
            try { s.close() } catch (_: IOException) {}
        }
    }

    private fun handshake(input: DataInputStream, o: OutputStream): Boolean {
        var key: String? = null
        var origin: String? = null
        while (true) {
            val line = readLine(input) ?: return false.also { Log.w(TAG, "Handshake interrompu") }
            if (BuildConfig.DEBUG) Log.d(TAG, "> $line")
            if (line.isEmpty()) break
            val i = line.indexOf(':')
            if (i <= 0) continue
            val name = line.substring(0, i).trim().lowercase()
            val value = line.substring(i + 1).trim()
            when (name) {
                "sec-websocket-key" -> key = value
                "origin" -> origin = value
            }
        }
        if (key == null || origin != ALLOWED_ORIGIN) {
            Log.w(TAG, "Connexion refusée (origine $origin)")
            o.write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".toByteArray())
            return false
        }
        val accept = Base64.encodeToString(
            MessageDigest.getInstance("SHA-1").digest((key + GUID).toByteArray()), Base64.NO_WRAP
        )
        o.write(
            ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: $accept\r\n\r\n").toByteArray()
        )
        o.flush()
        return true
    }

    private fun readLoop(input: DataInputStream, o: OutputStream) {
        var buf = ByteArray(0)
        var msg = ByteArray(0)
        var msgLen = 0
        var msgOpcode = 0
        val mask = ByteArray(4)
        while (true) {
            val b0 = input.readUnsignedByte()
            val b1 = input.readUnsignedByte()
            val fin = b0 and 0x80 != 0
            val opcode = b0 and 0x0f
            var len = (b1 and 0x7f).toLong()
            if (len == 126L) len = input.readUnsignedShort().toLong()
            else if (len == 127L) len = input.readLong()
            if (len > MAX_MESSAGE) throw IOException("Message trop gros : $len")
            val masked = b1 and 0x80 != 0
            if (masked) input.readFully(mask)
            val n = len.toInt()
            if (buf.size < n) buf = ByteArray(n)
            input.readFully(buf, 0, n)
            if (masked) for (i in 0 until n) buf[i] = (buf[i].toInt() xor mask[i and 3].toInt()).toByte()

            when (opcode) {
                0x8 -> { synchronized(o) { writeFrame(o, 0x8, ByteArray(0)) }; return }
                0x9 -> synchronized(o) { writeFrame(o, 0xA, buf.copyOf(n)) }
                0xA -> {}
                0x0, 0x1, 0x2 -> {
                    if (opcode != 0) { msgOpcode = opcode; msgLen = 0 }
                    if (msgLen + n > MAX_MESSAGE) throw IOException("Message trop gros")
                    if (msg.size < msgLen + n) msg = msg.copyOf(maxOf(msgLen + n, msg.size * 2))
                    System.arraycopy(buf, 0, msg, msgLen, n)
                    msgLen += n
                    if (fin) dispatch(msgOpcode, msg, msgLen)
                }
            }
        }
    }

    private fun dispatch(opcode: Int, data: ByteArray, len: Int) {
        if (opcode == 0x1) {
            onText(String(data, 0, len))
            return
        }
        if (len < 4) return
        val bb = ByteBuffer.wrap(data, 0, len).order(ByteOrder.LITTLE_ENDIAN)
        val w = bb.short.toInt() and 0xffff
        val h = bb.short.toInt() and 0xffff
        if (len - 4 != w * h * 4) return
        onFrame(bb.slice(), w, h)
    }

    private fun writeFrame(o: OutputStream, opcode: Int, payload: ByteArray) {
        val header = when {
            payload.size < 126 -> byteArrayOf((0x80 or opcode).toByte(), payload.size.toByte())
            payload.size < 65536 -> byteArrayOf(
                (0x80 or opcode).toByte(), 126, (payload.size shr 8).toByte(), payload.size.toByte()
            )
            else -> throw IOException("Message sortant trop gros")
        }
        o.write(header)
        o.write(payload)
        o.flush()
    }

    private fun readLine(input: DataInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return null
            if (c == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length > 8192) return null
            sb.append(c.toChar())
        }
    }

    companion object {
        const val PORT = 47821
        private const val TAG = "LinkCableDual"
        private const val ALLOWED_ORIGIN = "https://linkcable.app"
        private const val GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val MAX_MESSAGE = 4 shl 20
    }
}
