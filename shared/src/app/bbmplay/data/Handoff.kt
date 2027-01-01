package app.bbmplay.data

import java.io.File
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * A television has no files and a poor keyboard. While its import page is open, a phone or computer in the same
 * network can hand over a link or a file through a small page. The code on the screen is asked for each time, a few wrong
 * ones close the door, and nothing but this one page can be reached.
 */
class Handoff(private val dir: File, private val host: Inet4Address? = where(), private val link: (String) -> Unit, private val file: (Picked) -> Unit) {
    /** In plain digits whatever the language of the television: a phone may have no others. */
    val code = "%06d".format(java.util.Locale.ROOT, SecureRandom().nextInt(1_000_000))
    private var socket: ServerSocket? = null; @Volatile private var wrong = 0; private val lines = java.util.concurrent.Semaphore(8)
    /** What to type into the browser of the phone; null when there is no home network. */
    var address: String? = null; private set

    fun open(): Boolean {
        val h = host ?: return false
        val s = runCatching { ServerSocket().apply { bind(InetSocketAddress(h, 0), 8) } }.getOrNull() ?: return false
        socket = s; address = "http://${h.hostAddress}:${s.localPort}"
        Thread({ while (!s.isClosed) { val c = try { s.accept() } catch (_: java.io.IOException) { break }
            // Browsers open a second line in advance and leave it silent: it must not hold up the first.
            if (lines.tryAcquire()) Thread({ try { runCatching { c.use { it.soTimeout = 15_000; serve(it) } } } finally { lines.release() } }, "handoff line").apply { isDaemon = true; start() } else runCatching { c.close() } } }, "handoff").apply { isDaemon = true; start() }
        return true
    }
    fun close() { runCatching { socket?.close() }; socket = null }

    private fun line(s: InputStream): String { val b = StringBuilder(); while (true) { val c = s.read(); if (c < 0 || c == '\n'.code) return b.toString().trimEnd('\r'); if (b.length > 4096) throw java.io.IOException(tr("too long")); b.append(c.toChar()) } }
    private fun answer(c: Socket, status: String, body: String, type: String = "text/plain") {
        val b = body.toByteArray()
        c.getOutputStream().apply { write("HTTP/1.1 $status\r\nContent-Type: $type; charset=utf-8\r\nContent-Length: ${b.size}\r\nCache-Control: no-store\r\nX-Frame-Options: DENY\r\nConnection: close\r\n\r\n".toByteArray()); write(b); flush() }
    }
    private fun serve(c: Socket) {
        val s = c.getInputStream().buffered(); val ask = line(s).split(' '); val head = HashMap<String, String>()
        while (true) { val l = line(s); if (l.isEmpty()) break; if (head.size >= 64) return; head[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':').trim() }
        // Another site that points its own name at this address is not let in.
        if (head["host"] != address?.removePrefix("http://")) return answer(c, "403 Forbidden", tr("Open the address that the television shows."))
        when {
            ask.getOrNull(0) == "GET" && ask.getOrNull(1) == "/" -> answer(c, "200 OK", PAGE, "text/html")
            // One after the other: there is one file to write to, and wrong codes are counted.
            ask.getOrNull(0) == "POST" && ask.getOrNull(1) == "/send" -> synchronized(this) {
                if (wrong >= 8) return
                // A header of its own: a form on a foreign page can't send one.
                if (!MessageDigest.isEqual(head["x-code"].orEmpty().toByteArray(), code.toByteArray())) { answer(c, "403 Forbidden", tr("That is not the code on the television.")); if (++wrong >= 8) close(); return }
                val size = head["content-length"]?.toLongOrNull() ?: return answer(c, "411 Length Required", tr("Nothing was sent."))
                if (size !in 1..MAX) return answer(c, "413 Too Large", tr("This file is too large. Unpack it and send the playlist file inside."))
                val name = head["x-name"]?.let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull() }?.substringAfterLast('/')?.take(200)
                if (name == null && size > 1_000_000) return answer(c, "413 Too Large", tr("Send a long list as a file."))
                dir.mkdirs(); val f = File(dir, "handoff.bin"); var left = size; val b = ByteArray(65536)
                f.outputStream().use { o -> while (left > 0) { val n = s.read(b, 0, minOf(b.size.toLong(), left).toInt()); if (n < 0) throw java.io.EOFException(); o.write(b, 0, n); left -= n } }
                if (name == null) { val t = f.readText(); f.delete(); link(t) } else file(Picked(name) { f.inputStream() })
                answer(c, "200 OK", tr("Sent. Look at the television."))
            }
            else -> answer(c, "404 Not Found", tr("Nothing here."))
        }
    }

    companion object {
        /** Tests stand in a network that is nobody's home. */
        internal var where: () -> Inet4Address? = ::home
        private const val MAX = 256L * 1024 * 1024
        /** This device's address at home, never one that the internet could reach. */
        fun home(): Inet4Address? = runCatching { NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && !it.isVirtual && !it.isPointToPoint }.sortedBy { if (it.name.startsWith("eth") || it.name.startsWith("wlan")) 0 else 1 }.flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress } }.getOrNull()
        private const val PAGE = """<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>Send to 1-wave</title>
<style>body{font:17px system-ui;max-width:30rem;margin:2rem auto;padding:0 1.2rem;background:#111315;color:#f2f2f3}h1{font-size:1.5rem}label{display:block;margin:1.2rem 0 .4rem;color:#b9bbc0}input,textarea,button{font:inherit;width:100%;box-sizing:border-box;padding:.8rem 1rem;border-radius:14px;border:1px solid #3a3d42;background:#1c1e21;color:inherit}button{margin-top:1.4rem;background:#f2f2f3;color:#111315;font-weight:600}p{min-height:1.5rem}</style>
<h1>Send a playlist to your TV</h1><label for="c">Code on the TV</label><input id="c" inputmode="numeric" autocomplete="off" maxlength="6"><label for="l">Playlist link</label><textarea id="l" rows="2"></textarea><label for="f">Or an exported file</label><input id="f" type="file"><button id="b">Send</button><p id="m" role="status"></p>
<script>const e=i=>document.getElementById(i);e('b').onclick=async()=>{const f=e('f').files[0],l=e('l').value.trim();if(!f&&!l){e('m').textContent='Add a link or a file first.';return}e('m').textContent='Sending…';const h={'X-Code':e('c').value.trim()};if(f)h['X-Name']=encodeURIComponent(f.name);try{const r=await fetch('/send',{method:'POST',headers:h,body:f||l});e('m').textContent=await r.text()}catch(x){e('m').textContent='The TV did not answer. Keep its import page open.'}}</script></html>"""
    }
}
