package app.bbmplay.cast

import java.io.Closeable
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.nio.ByteBuffer

/**
 * The sound on its way to an AirPlay speaker: small packets, each with the place in time at which it is to be heard. The speaker
 * asks for this device's time and gets a beat every second that says which moment belongs to which sound. That never changes
 * during a visit: after a pause the sound goes on at the place where the time is by then.
 *
 * [send], [flush] and [jump] belong to one thread.
 */
internal class AirSound(private val line: AirLine) : Closeable {
    companion object { const val RATE = 44_100; /** In one packet. */ const val FRAMES = 352; const val SIZE = FRAMES * 4
        /** How long a sound is on its way before it is heard, in frames: one and a half seconds, in which whatever the Wi-Fi loses is sent once more. */
        const val AHEAD = 66_150; private const val KEPT = 1024
        /** Where the speaker asks for the time: always the same door, so that a firewall can be told about it. */ const val DOOR = 6002 }
    private val clock = try { DatagramSocket(DOOR, line.here) } catch (_: IOException) { DatagramSocket(0, line.here) }; private val control = DatagramSocket(0, line.here); private val out = DatagramSocket(0, line.here)
    private val random = java.security.SecureRandom(); private val born = System.nanoTime(); private val base = random.nextInt(1 shl 30).toLong()
    /** Seconds since 1900, as clocks on the network count, going on evenly even when somebody sets this device's own clock. */
    private val wall = System.currentTimeMillis() + 2_208_988_800_000L
    private fun time(nano: Long): Long { val n = wall % 1000 * 1_000_000 + nano - born; return wall / 1000 + n / 1_000_000_000 shl 32 or (n % 1_000_000_000 shl 32) / 1_000_000_000 }
    private val seal = Seal(line.key); private val kept = arrayOfNulls<ByteArray>(KEPT)
    /** The number of the next packet, and the place of its first frame. */
    @Volatile var number = random.nextInt(1 shl 16); private set; @Volatile var head = base; private set
    private var fresh = true; @Volatile private var flowing = false; @Volatile private var shut = false; /** Whether the speaker has asked for the time. */ @Volatile private var asked = false
    /** The frame that is heard now. */
    val heard get() = base + ((System.nanoTime() - born) / 1e9 * RATE).toLong() - AHEAD
    /** How long the next packet still has time, in nanoseconds. */
    val spare get() = born + ((head - base) * 1e9 / RATE).toLong() - System.nanoTime()

    fun open() {
        // The speaker asks for the time before it says yes.
        loop("air-clock", clock) { p -> if (p.length >= 32 && p.data[1].toInt() and 127 == 0x52) { asked = true; val t = time(System.nanoTime()); val b = ByteBuffer.allocate(32); b.put(0x80.toByte()).put(0xD3.toByte()).putShort(7).putInt(0).put(p.data, 24, 8).putLong(t).putLong(time(System.nanoTime())); clock.send(DatagramPacket(b.array(), 32, p.socketAddress)) } }
        loop("air-again", control) { p -> if (p.length >= 8 && p.data[1].toInt() and 127 == 0x55) { val b = ByteBuffer.wrap(p.data); val from = b.getShort(4).toInt() and 0xFFFF; val n = b.getShort(6).toInt() and 0xFFFF
            for (i in 0 until minOf(n, KEPT)) { val x = from + i and 0xFFFF; val old = synchronized(kept) { kept[x % KEPT] } ?: continue; if ((old[2].toInt() and 255 shl 8 or (old[3].toInt() and 255)) != x) continue
                control.send(DatagramPacket(byteArrayOf(0x80.toByte(), 0xD6.toByte(), old[2], old[3]) + old, old.size + 4, p.socketAddress)) } } }
        try { line.begin(clock.localPort, control.localPort) } catch (e: java.net.SocketTimeoutException) { if (asked) throw e
            throw Refused("${line.name} can't reach this device: a firewall is in the way. Let UDP port ${clock.localPort} in from your home network, then try again in half a minute") }
        Thread({ var n = 0; while (!shut) { runCatching { if (n++ % 10 == 0) knock(); if (flowing) beat(false) }; try { Thread.sleep(1000) } catch (_: InterruptedException) { break } } }, "air-beat").apply { isDaemon = true; start() } }
    private fun loop(name: String, s: DatagramSocket, f: (DatagramPacket) -> Unit) = Thread({ val p = DatagramPacket(ByteArray(2048), 2048); while (!shut) try { p.length = 2048; s.receive(p); if (p.address == line.there) f(p) } catch (_: IOException) { if (s.isClosed) break } }, name).apply { isDaemon = true; start() }
    /** A firewall lets in only what answers something. So this device speaks first, to the door from which the speaker will ask for the time. */
    private fun knock() { if (line.clock > 0) clock.send(DatagramPacket(ByteArray(1), 1, line.there, line.clock)) }
    /** Which sound belongs to this moment. */
    private fun beat(first: Boolean) { val t = System.nanoTime(); val now = base + ((t - born) / 1e9 * RATE).toLong(); val b = ByteBuffer.allocate(20); b.put((if (first) 0x90 else 0x80).toByte()).put(0xD4.toByte()).putShort(7).putInt((now - AHEAD).toInt()).putLong(time(t)).putInt(now.toInt()); control.send(DatagramPacket(b.array(), 20, line.there, line.control)) }

    /** Goes to where the time is by now. */
    fun jump() { head = base + ((System.nanoTime() - born) / 1e9 * RATE).toLong(); fresh = true }
    /** One packet of [SIZE] bytes, little end first. */
    fun send(b: ByteArray) {
        if (fresh) { flowing = true; beat(true) }
        val h = ByteBuffer.allocate(12).put(0x80.toByte()).put((if (fresh) 0xE0 else 0x60).toByte()).putShort(number.toShort()).putInt(head.toInt()).putInt(line.session.toInt()).array(); fresh = false
        for (i in 0 until SIZE step 2) { val x = b[i]; b[i] = b[i + 1]; b[i + 1] = x }
        val n = Seal.nonce(seal.next).copyOfRange(4, 12); val p = h + seal.close(b, 0, SIZE, h.copyOfRange(4, 12)) + n
        synchronized(kept) { kept[number % KEPT] = p }; number = number + 1 and 0xFFFF; head += FRAMES
        out.send(DatagramPacket(p, p.size, line.there, line.sound)) }
    /** Silence at once: what is on its way is not heard any more. */
    fun flush() { flowing = false; line.flush(number, head) }
    override fun close() { shut = true; clock.close(); control.close(); out.close() }
}
