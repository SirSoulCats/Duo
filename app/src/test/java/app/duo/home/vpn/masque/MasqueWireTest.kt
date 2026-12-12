package app.duo.home.vpn.masque

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.cert.CertificateFactory
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Тесты проводных форматов MASQUE: HPACK (кодировщик/декодер/Huffman),
 * DATAGRAM-капсулы RFC 9297 и клиентский сертификат. Только байты в памяти —
 * без сети, сокетов и блокирующих операций.
 */
class MasqueWireTest {

    private fun h2(): MinimalH2 = MinimalH2(
        ByteArrayInputStream(ByteArray(0)),
        ByteArrayOutputStream(),
    ) { }

    // ---------------------------------------------------------------- HPACK

    @Test
    fun decodeHeaders_matchesRfc7541ReferenceBlock() {
        // Блок, собранный эталонной библиотекой hpack (индексированные поля +
        // Huffman-значения): :status 200, server cloudflare, cf-ray, content-type.
        val hex = "8876872507b649681d85408524ab583f5f867c6cca22063f5f901d75d0620d263d4c1c892a56426c28e9"
        val block = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val headers = h2().decodeHeaders(block, 0, block.size)
        assertEquals(
            listOf(
                ":status" to "200",
                "server" to "cloudflare",
                "cf-ray" to "9a3f2c1b",
                "content-type" to "application/octet-stream",
            ),
            headers,
        )
    }

    @Test
    fun encodeHeaders_roundtripsThroughOwnDecoder() {
        val src = listOf(
            ":method" to "CONNECT",
            ":authority" to "cloudflareaccess.com:443",
            "user-agent" to "",
            "cf-connect-proto" to "cf-connect-ip",
            "pq-enabled" to "false",
        )
        val block = h2().encodeHeaders(src)
        assertEquals(src, h2().decodeHeaders(block, 0, block.size))
    }

    @Test
    fun huffmanTable_isPrefixFree() {
        fun bitsOf(s: Int): String =
            Integer.toBinaryString(HuffmanTable.codes[s]).padStart(HuffmanTable.lens[s], '0')
        val leaves = HashMap<String, Int>()
        for (s in 0..255) {
            val bits = bitsOf(s)
            assertEquals("ширина кода $s", HuffmanTable.lens[s], bits.length)
            assertTrue("дубль кода $s", leaves.put(bits, s) == null)
        }
        // ни один полный код не может быть префиксом другого кода
        for (s in 0..255) {
            val bits = bitsOf(s)
            for (k in 1 until HuffmanTable.lens[s]) {
                val leaf = leaves[bits.substring(0, k)]
                assertTrue("код $s: префикс равен коду $leaf", leaf == null)
            }
        }
    }

    @Test
    fun huffman_rfcVectorThroughHeaderDecode() {
        // RFC 7541 Appendix B / C.3.1: Huffman-вектор «www.example.com» (12 байт)
        val vector = byteArrayOf(
            0xF1.toByte(), 0xE3.toByte(), 0xC2.toByte(), 0xE5.toByte(), 0xF2.toByte(),
            0x3A.toByte(), 0x6B.toByte(), 0xA0.toByte(), 0xAB.toByte(), 0x90.toByte(),
            0xF4.toByte(), 0xFF.toByte(),
        )
        // Literal Without Indexing: имя «x-t» открытым текстом, значение — вектор (Huffman)
        val block = byteArrayOf(
            0x00,
            0x03, 'x'.code.toByte(), '-'.code.toByte(), 't'.code.toByte(),
            (0x80 or vector.size).toByte(),
        ) + vector
        val headers = h2().decodeHeaders(block, 0, block.size)
        assertEquals(listOf("x-t" to "www.example.com"), headers)
    }

    // -------------------------------------------------------------- капсулы

    @Test
    fun capsules_assembleAcrossFeedBoundaries() {
        // [00][05][abcde] + [05][03][xyz] (типа≠0 — пропускается) + хвост [00][02][pq]
        val stream = byteArrayOf(
            0x00, 0x05, 'a'.code.toByte(), 'b'.code.toByte(), 'c'.code.toByte(),
            'd'.code.toByte(), 'e'.code.toByte(),
            0x05, 0x03, 'x'.code.toByte(), 'y'.code.toByte(), 'z'.code.toByte(),
            0x00, 0x02, 'p'.code.toByte(), 'q'.code.toByte(),
        )
        val parser = MinimalH2.CapsuleParser()
        val out = ArrayList<ByteArray>()
        // кусками по 3 байта — капсула собирается через несколько feed()
        var i = 0
        while (i < stream.size) {
            val n = minOf(3, stream.size - i)
            out += parser.feed(stream, i, n)
            i += n
        }
        assertEquals(2, out.size)
        assertArrayEquals(byteArrayOf('a'.code.toByte(), 'b'.code.toByte(), 'c'.code.toByte(),
            'd'.code.toByte(), 'e'.code.toByte()), out[0])
        assertArrayEquals(byteArrayOf('p'.code.toByte(), 'q'.code.toByte()), out[1])
    }

    @Test
    fun capsule_encodeRoundtripsThroughParser() {
        val h2 = h2()
        val cases = listOf(0, 63, 64, 16383, 16384, 1200)
        for (size in cases) {
            val pkt = ByteArray(size) { (it and 0xFF).toByte() }
            val capsule = h2.encodeCapsule(pkt)
            assertEquals("varint-байт для $size", 0x00, capsule[0].toInt() and 0xFF)
            val parser = MinimalH2.CapsuleParser()
            val got = parser.feed(capsule, 0, capsule.size)
            assertEquals("капсула $size", 1, got.size)
            assertArrayEquals("payload $size", pkt, got[0])
        }
    }

    @Test
    fun connectRequest_hasExactWireHeaders() {
        val out = ByteArrayOutputStream()
        val h2 = MinimalH2(ByteArrayInputStream(ByteArray(0)), out) { }
        h2.sendConnect()
        val frame = out.toByteArray()
        // HEADERS (0x01), флаг END_HEADERS (0x04), поток 1
        assertEquals(0x01, frame[3].toInt() and 0xFF)
        assertEquals(0x04, frame[4].toInt() and 0xFF)
        val streamId = ((frame[5].toInt() and 0x7F) shl 24) or
            ((frame[6].toInt() and 0xFF) shl 16) or
            ((frame[7].toInt() and 0xFF) shl 8) or (frame[8].toInt() and 0xFF)
        assertEquals(1, streamId)
        val payload = frame.copyOfRange(9, frame.size)
        val headers = h2.decodeHeaders(payload, 0, payload.size)
        assertEquals(
            listOf(
                ":method" to "CONNECT",
                ":authority" to "cloudflareaccess.com:443",
                "user-agent" to "",
                "cf-connect-proto" to "cf-connect-ip",
                "pq-enabled" to "false",
            ),
            headers,
        )
    }

    // ----------------------------------------------------------- сертификат

    @Test
    fun selfSignedCert_parsesAsX509WithEnrolledSpki() {
        val kp = MasqueCert.generateKeyPair()
        val der = MasqueCert.buildSelfSigned(kp.private, kp.public)
        val cert = CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(der)) as java.security.cert.X509Certificate

        assertEquals(BigInteger.ONE, cert.serialNumber)
        assertArrayEquals("SPKI должен совпадать с энролленным ключом",
            kp.public.encoded, cert.publicKey.encoded)
        // валидность ~24 часа (UTC)
        val notBefore = cert.notBefore.time
        val notAfter = cert.notAfter.time
        val spanH = (notAfter - notBefore) / 3_600_000.0
        assertTrue("окно валидности ~24ч, сейчас $spanH", spanH in 23.5..24.5)
        // сертификат «свежий»: notBefore не в будущем (кроме минутного запаса)
        val now = Calendar.getInstance(TimeZone.getTimeZone("UTC")).timeInMillis
        assertTrue("notBefore в прошлом/настоящем", notBefore <= now + 60_000)
        assertNotNull(cert.publicKey)
    }
}
