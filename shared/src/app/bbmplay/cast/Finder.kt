package app.bbmplay.cast

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.net.*

/** A device that music can be sent to. */
data class CastDevice(val id: String, val name: String, val model: String, val host: String, val port: Int = 8009, val screen: Boolean = true, /** It speaks AirPlay, not Google Cast. */ val air: Boolean = false) {
    val group get() = model == "Google Cast Group"
    companion object {
        const val SERVICE = "_googlecast._tcp"; const val AIR = "_airplay._tcp"
        /** From what the device tells about itself. */
        fun of(instance: String, about: Map<String, String>, host: String, port: Int) = CastDevice(about["id"] ?: instance, about["fn"]?.ifBlank { null } ?: instance.substringBeforeLast('-').ifBlank { instance }, about["md"].orEmpty(), host, port,
            // The lowest bit says that it can show a picture.
            about["ca"]?.toIntOrNull()?.let { it and 1 == 1 } ?: true)
        /** The same of an AirPlay device. Null for one that takes no sound, or lets in only those it has been paired with by an older way. */
        fun air(instance: String, about: Map<String, String>, host: String, port: Int): CastDevice? { val f = about["features"]?.split(',')?.map { it.trim().removePrefix("0x").toLongOrNull(16) ?: return null } ?: return null; val can = f[0] or ((f.getOrNull(1) ?: 0) shl 32)
            // Bit 9: it plays sound. Bit 48 or 43: it gets to know a stranger without a code of its own.
            if (can shr 9 and 1 == 0L || can and (1L shl 48 or (1L shl 43)) == 0L || !Seal.there) return null; val m = about["model"].orEmpty()
            return CastDevice("air:" + (about["deviceid"] ?: instance), instance, when { m.startsWith("AudioAccessory5") -> "HomePod mini"; m.startsWith("AudioAccessory") -> "HomePod"; m.startsWith("AppleTV") -> "Apple TV"; m.startsWith("Mac") || m.startsWith("iMac") -> "Mac"; else -> m }, host, port, !m.startsWith("AudioAccessory") && !m.startsWith("AirPort"), true) }
    }
}

/** Asks the network at home which Cast and AirPlay devices are there (multicast DNS, RFC 6762). */
internal class Finder(private val found: (CastDevice) -> Unit) : Closeable {
    @Volatile private var over = false; private val open = java.util.Collections.synchronizedList(ArrayList<DatagramSocket>())
    private val all = InetSocketAddress(InetAddress.getByAddress(byteArrayOf(224.toByte(), 0, 0, 251.toByte())), 5353)
    init { Thread({ run() }, "cast-look").apply { isDaemon = true; start() } }
    private fun run() {
        val nets = runCatching { NetworkInterface.getNetworkInterfaces().toList() }.getOrDefault(emptyList()).filter { runCatching { it.isUp && !it.isLoopback && !it.isPointToPoint && it.supportsMulticast() }.getOrDefault(false) }
        // Asked from any other port than 5353 the answer comes straight back to it, which neither a phone nor a firewall stands in the way of.
        val asks = nets.flatMap { n -> n.inetAddresses.toList().filterIsInstance<Inet4Address>().mapNotNull { a -> runCatching { MulticastSocket(InetSocketAddress(a, 0)).also { it.networkInterface = n; it.timeToLive = 255; listen(it) } }.getOrNull() } }
        // Some only answer to everybody.
        val open = runCatching { MulticastSocket(null as SocketAddress?).also { s -> s.reuseAddress = true; s.bind(InetSocketAddress(5353)); s.timeToLive = 255; nets.forEach { runCatching { s.joinGroup(all, it) } }; listen(s) } }.getOrNull()
        var pause = 1000L; val qs = listOf(CastDevice.SERVICE, CastDevice.AIR).map(::question)
        while (!over) { asks.forEach { s -> runCatching { qs.forEach { q -> s.send(DatagramPacket(q, q.size, all)) } } }
            // And asked from there as well: then the answer goes to everybody, and a firewall that turns away the direct one lets it in.
            if (open != null) nets.forEach { n -> runCatching { open.networkInterface = n; qs.forEach { q -> open.send(DatagramPacket(q, q.size, all)) } } }
            try { Thread.sleep(pause) } catch (_: InterruptedException) { return }; pause = minOf(pause * 2, 10_000L) }
    }
    private fun listen(s: DatagramSocket) { open += s; if (over) { s.close(); return }
        Thread({ val b = ByteArray(9000); while (!over) { try { val p = DatagramPacket(b, b.size); s.receive(p); read(b.copyOf(p.length), p.address.hostAddress.orEmpty()).forEach(found) } catch (_: SocketException) { break } catch (_: Exception) { /* Not meant for us, or broken. */ } } }, "cast-hear").apply { isDaemon = true; start() } }
    override fun close() { over = true; synchronized(open) { open.forEach { runCatching { it.close() } } } }

    companion object {
        fun question(service: String = CastDevice.SERVICE): ByteArray { val o = ByteArrayOutputStream(); o.write(byteArrayOf(0, 0, 0, 0, 0, 1, 0, 0, 0, 0, 0, 0)); for (l in ("$service.local").split('.')) { o.write(l.length); o.write(l.toByteArray()) }; o.write(byteArrayOf(0, 0, 12, 0, 1)); return o.toByteArray() }
        /** The devices named in an answer. [sender] stands in where one doesn't say its address. */
        fun read(b: ByteArray, sender: String): List<CastDevice> { var at = 0
            fun byte() = b[at++].toInt() and 255
            fun two() = byte() shl 8 or byte()
            fun name(): List<String> { val out = ArrayList<String>(); var back = -1; var steps = 0
                while (true) { if (++steps > 128) throw IllegalArgumentException("A name in circles"); val n = byte(); if (n == 0) break; if (n and 0xC0 == 0xC0) { val to = n and 63 shl 8 or byte(); if (back < 0) back = at; at = to } else { out += String(b, at, n); at += n } }
                if (back >= 0) at = back; return out }
            if (b.size < 12) return emptyList(); at = 2; if (two() and 0x8000 == 0) return emptyList()
            val asked = two(); val told = two() + two() + two(); repeat(asked) { name(); at += 4 }
            val services = listOf(CastDevice.SERVICE, CastDevice.AIR).map { it.split('.') + "local" }; val who = LinkedHashSet<List<String>>(); val where = HashMap<List<String>, Pair<String, Int>>(); val about = HashMap<List<String>, Map<String, String>>(); val hosts = HashMap<String, String>()
            fun mine(n: List<String>) = n.size == 4 && n.drop(1).map { it.lowercase() } in services
            fun one(n: List<String>) = listOf(n[0], n[1].lowercase())
            repeat(told) { if (at + 11 > b.size) return@repeat; val n = name(); val kind = two(); at += 2; val live = two() or two() > 0; val end = two() + at
                when (kind) { 33 -> if (mine(n)) { at += 4; val port = two(); where[one(n)] = name().joinToString(".").lowercase() to port; if (live) who += listOf(one(n)) }
                    16 -> if (mine(n)) { val m = HashMap<String, String>(); while (at < end) { val k = byte(); val s = String(b, at, minOf(k, end - at)); at += k; if ('=' in s) m[s.substringBefore('=')] = s.substringAfter('=') }; about[one(n)] = m }
                    1 -> hosts[n.joinToString(".").lowercase()] = (0..3).joinToString(".") { "${b[at + it].toInt() and 255}" } }
                at = end }
            return who.mapNotNull { w -> val (host, port) = where.getValue(w); val at = hosts[host] ?: sender; if (w[1] == CastDevice.AIR.substringBefore('.')) CastDevice.air(w[0], about[w].orEmpty(), at, port) else CastDevice.of(w[0], about[w].orEmpty(), at, port) } }
    }
}
