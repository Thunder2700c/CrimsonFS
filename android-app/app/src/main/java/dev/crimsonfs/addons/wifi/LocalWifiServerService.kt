package dev.crimsonfs.addons.wifi

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import dev.crimsonfs.core.FileOps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import kotlin.random.Random

data class WifiServerState(
    val running: Boolean = false,
    val url: String = "",
    val pin: String? = null,
    val rootPath: String = "",
    val statusText: String = "Stopped",
)

/**
 * Lightweight pure-Kotlin local Wi-Fi HTTP/1.1 server (zero Netty/Ktor bloat).
 * - Explicit start/stop only (never starts at boot).
 * - Binds strictly to private LAN IPv4 address.
 * - Optional random 6-digit PIN gate.
 * - Path-traversal guarded (`FileOps.isSameOrDescendant`).
 */
class LocalWifiServerService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var serverSocket: ServerSocket? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL_ID, "Local Wi-Fi Server", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> stopServer()
            ACTION_START -> {
                val rootPath = intent.getStringExtra(EXTRA_ROOT) ?: return START_NOT_STICKY
                val usePin = intent.getBooleanExtra(EXTRA_USE_PIN, true)
                startServer(rootPath, usePin)
            }
        }
        return START_NOT_STICKY
    }

    private fun startServer(rootPath: String, usePin: Boolean) {
        stopSocketOnly()
        val lanIp = findPrivateLanIpv4()
        if (lanIp == null) {
            _state.value = WifiServerState(running = false, statusText = "Connect to Wi-Fi first (no private LAN IP found).")
            stopSelf()
            return
        }
        val pin = if (usePin) "%06d".format(Random.nextInt(100_000, 1_000_000)) else null
        val rootDir = File(rootPath).canonicalFile
        val port = 8844
        val ss = runCatching { ServerSocket(port, 16, java.net.InetAddress.getByName(lanIp)) }
            .getOrElse {
                _state.value = WifiServerState(running = false, statusText = "Could not bind $lanIp:$port (${it.message})")
                stopSelf()
                return
            }
        serverSocket = ss
        val url = "http://$lanIp:$port/"
        _state.value = WifiServerState(running = true, url = url, pin = pin, rootPath = rootDir.absolutePath, statusText = "Running on LAN")
        startForeground(NOTIF_ID, buildNotification(url, pin))

        scope.launch {
            while (!ss.isClosed) {
                val client = runCatching { ss.accept() }.getOrNull() ?: break
                launch { handleClient(client, rootDir, pin) }
            }
        }
    }

    private fun handleClient(socket: Socket, rootDir: File, pin: String?) {
        socket.use { s ->
            s.soTimeout = 30_000
            val inp = BufferedInputStream(s.getInputStream())
            val out = BufferedOutputStream(s.getOutputStream())
            val reqLine = readLineAscii(inp) ?: return
            val parts = reqLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0]
            val target = parts[1]
            val headers = HashMap<String, String>()
            while (true) {
                val line = readLineAscii(inp) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
            }

            val pathPart = target.substringBefore('?')
            val queryPart = target.substringAfter('?', "")
            val params = queryPart.split('&').mapNotNull { kv ->
                val eq = kv.indexOf('=')
                if (eq > 0) URLDecoder.decode(kv.substring(0, eq), "UTF-8") to URLDecoder.decode(kv.substring(eq + 1), "UTF-8") else null
            }.toMap()

            if (pin != null) {
                val cookie = headers["cookie"] ?: ""
                val authed = cookie.contains("crimson_pin=$pin") || params["pin"] == pin
                if (!authed) {
                    val html = "<html><body style='background:#0B0B0F;color:#F5F5F7;font-family:sans-serif;padding:2rem'><h2>CrimsonFS Wi-Fi PIN</h2><form method='GET'><input name='pin' placeholder='6-digit PIN' style='padding:8px'/><button style='padding:8px 14px'>Enter</button></form></body></html>"
                    sendText(out, "401 Unauthorized", "text/html; charset=utf-8", html)
                    return
                }
            }

            val rel = (params["path"] ?: "").replace('\\', '/').trimStart('/')
            val resolved = File(rootDir, rel).canonicalFile
            if (!FileOps.isSameOrDescendant(rootDir.canonicalPath, resolved.canonicalPath)) {
                sendText(out, "403 Forbidden", "text/plain", "Blocked path traversal.")
                return
            }

            val cookieHeader = if (pin != null) "Set-Cookie: crimson_pin=$pin; Path=/; HttpOnly\r\n" else ""

            when {
                method == "PUT" && pathPart == "/upload" -> {
                    val len = headers["content-length"]?.toLongOrNull() ?: 0L
                    resolved.parentFile?.mkdirs()
                    val tmp = File(resolved.parentFile, "${resolved.name}.crimson.tmp")
                    FileOutputStream(tmp).use { fos ->
                        val buf = ByteArray(64 * 1024)
                        var rem = len
                        while (rem > 0L) {
                            val n = inp.read(buf, 0, minOf(buf.size.toLong(), rem).toInt())
                            if (n <= 0) break
                            fos.write(buf, 0, n)
                            rem -= n
                        }
                        fos.fd.sync()
                    }
                    if (resolved.exists()) resolved.delete()
                    tmp.renameTo(resolved)
                    sendText(out, "200 OK", "text/plain", "Uploaded ${resolved.name}", cookieHeader)
                }
                method == "GET" && pathPart == "/download" && resolved.isFile -> {
                    val hdr = "HTTP/1.1 200 OK\r\n${cookieHeader}Content-Type: application/octet-stream\r\nContent-Disposition: attachment; filename=\"${resolved.name.replace("\"", "_")}\"\r\nContent-Length: ${resolved.length()}\r\nConnection: close\r\n\r\n"
                    out.write(hdr.toByteArray(Charsets.ISO_8859_1))
                    FileInputStream(resolved).use { fis -> fis.copyTo(out, 256 * 1024) }
                    out.flush()
                }
                method == "GET" -> {
                    val dir = if (resolved.isDirectory) resolved else rootDir
                    val entries = dir.listFiles().orEmpty().sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
                    val curRel = dir.relativeTo(rootDir).path.replace('\\', '/')
                    val body = buildString {
                        append("<!doctype html><html><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>CrimsonFS LAN</title>")
                        append("<style>body{background:#0B0B0F;color:#F5F5F7;font-family:system-ui,sans-serif;max-width:780px;margin:auto;padding:16px}a{color:#E11D48;text-decoration:none}li{padding:8px;border-bottom:1px solid #252532;display:flex;justify-content:space-between}</style></head><body>")
                        append("<h2>CrimsonFS · /${escapeHtml(curRel)}</h2>")
                        if (curRel.isNotEmpty()) {
                            val parentRel = FileOps.parentDirOf(dir.absolutePath, rootDir.absolutePath)?.let { File(it).relativeTo(rootDir).path } ?: ""
                            append("<p><a href='/?path=${URLEncoder.encode(parentRel, "UTF-8")}'>.. Parent folder</a></p>")
                        }
                        append("<ul>")
                        entries.forEach { f ->
                            val r = f.relativeTo(rootDir).path.replace('\\', '/')
                            val enc = URLEncoder.encode(r, "UTF-8")
                            if (f.isDirectory) {
                                append("<li><a href='/?path=$enc'>[DIR] ${escapeHtml(f.name)}</a><span>Folder</span></li>")
                            } else {
                                append("<li><a href='/download?path=$enc'>${escapeHtml(f.name)}</a><span>${FileOps.formatBytes(f.length())}</span></li>")
                            }
                        }
                        append("</ul></body></html>")
                    }
                    sendText(out, "200 OK", "text/html; charset=utf-8", body, cookieHeader)
                }
                else -> sendText(out, "404 Not Found", "text/plain", "Not found")
            }
        }
    }

    private fun sendText(out: BufferedOutputStream, status: String, mime: String, body: String, extraHdr: String = "") {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val hdr = "HTTP/1.1 $status\r\n${extraHdr}Content-Type: $mime\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(hdr.toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun readLineAscii(inp: BufferedInputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = inp.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) return sb.toString().trimEnd('\r')
            if (sb.length < 8192) sb.append(b.toChar())
        }
    }

    private fun escapeHtml(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun findPrivateLanIpv4(): String? {
        return runCatching {
            val ifaces = NetworkInterface.getNetworkInterfaces() ?: return null
            for (ni in ifaces) {
                if (!ni.isUp || ni.isLoopback) continue
                for (addr in ni.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                        return addr.hostAddress
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun stopSocketOnly() {
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun stopServer() {
        stopSocketOnly()
        _state.value = WifiServerState(running = false, statusText = "Stopped")
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun buildNotification(url: String, pin: String?): Notification {
        val stopIntent = Intent(this, LocalWifiServerService::class.java).apply { action = ACTION_STOP }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val stopPi = PendingIntent.getService(this, 2, stopIntent, flags)
        val text = if (pin != null) "$url · PIN $pin" else url
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("CrimsonFS Wi-Fi Server running")
            .setContentText(text)
            .setOngoing(true)
            .addAction(0, "Stop", stopPi)
            .build()
    }

    override fun onDestroy() {
        stopSocketOnly()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "crimson_wifi_server"
        private const val NOTIF_ID = 1002
        private const val ACTION_START = "dev.crimsonfs.wifi.START"
        private const val ACTION_STOP = "dev.crimsonfs.wifi.STOP"
        private const val EXTRA_ROOT = "root"
        private const val EXTRA_USE_PIN = "use_pin"

        private val _state = MutableStateFlow(WifiServerState())
        val state: StateFlow<WifiServerState> = _state

        fun start(context: Context, rootPath: String, usePin: Boolean) {
            val intent = Intent(context, LocalWifiServerService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_ROOT, rootPath)
                putExtra(EXTRA_USE_PIN, usePin)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, LocalWifiServerService::class.java).apply { action = ACTION_STOP })
        }
    }
}
