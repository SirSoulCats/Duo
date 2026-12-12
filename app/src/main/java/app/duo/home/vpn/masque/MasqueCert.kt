package app.duo.home.vpn.masque

import java.io.ByteArrayInputStream
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.spec.ECGenParameterSpec
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Клиентский сертификат для mTLS-рукопожатия с MASQUE-эндпоинтом Cloudflare.
 *
 * По протоколу (usque, Xray warp.go): самоподписанный X.509 на 24 часа поверх
 * P-256 (secp256r1) ключа, энролленного в API регистрации через
 * `key_type=secp256r1`. Сервер не проверяет subject/issuer/даты — он сопоставляет
 * публичный ключ сертификата с записённым при энролле. Форма DER проверена
 * прототипом (cryptography/openssl). Имена: issuer=subject=CN (пустой DN
 * отвергает desktop-JDK, который гоняет юнит-тесты).
 *
 * Валидность [buildSelfSigned] дополнительно проверяется парсером
 * [CertificateFactory] — битый DER не уйдёт в TLS-хендшейк.
 */
internal object MasqueCert {

    /** Генерация новой P-256 ключевой пары (её публичную часть энроллим в Cloudflare). */
    fun generateKeyPair(): KeyPair {
        val gen = KeyPairGenerator.getInstance("EC")
        gen.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        return gen.generateKeyPair()
    }

    /**
     * Самоподписанный сертификат (DER) на 24 часа для [privateKey]/[publicKey].
     * Структура: TBSCertificate { serial=1, alg=ecdsa-with-SHA256 без параметров,
     * пустые issuer/subject, validity=now..now+24h, SPKI }.
     */
    fun buildSelfSigned(
        privateKey: java.security.PrivateKey,
        publicKey: java.security.PublicKey,
    ): ByteArray {
        val spki = publicKey.encoded // SubjectPublicKeyInfo (X509EncodedKeySpec)
        val now = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.US)
        val notBefore = now.timeInMillis
        now.add(Calendar.HOUR_OF_DAY, 24)
        val notAfter = now.timeInMillis

        // ecdsa-with-SHA256 = 1.2.840.10045.4.3.2, параметры отсутствуют (RFC 5758 §3.2)
        val alg = byteArrayOf(
            0x30, 0x0A, 0x06, 0x08, 0x2A.toByte(), 0x86.toByte(), 0x48, 0xCE.toByte(),
            0x3D, 0x04, 0x03, 0x02,
        )
        // issuer = subject = CN: сервер сопоставляет ключ, а не имена; но пустой DN
        // отвергает desktop-JDK CertificateFactory («Empty issuer DN not allowed»),
        // поэтому минимум — атрибут CN.
        val name = derNameCn("warp")
        val tbs = derSeq(
            byteArrayOf(0x02, 0x01, 0x01) + // serialNumber = 1 (положительный)
                alg +
                name + // issuer
                derSeq(derUtcTime(notBefore) + derUtcTime(notAfter)) +
                name + // subject
                spki,
        )
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(privateKey)
        signer.update(tbs)
        val sig = signer.sign()
        val cert = derSeq(tbs + alg + derBitString(sig))

        // Самопроверка: битый DER = немедленное исключение, а не сбой хендшейка
        CertificateFactory.getInstance("X.509")
            .generateCertificate(ByteArrayInputStream(cert))
        return cert
    }

    /** SPKI-DER публичного ключа (то, что уходит в `key` при энролле). */
    fun spkiOf(publicKey: java.security.PublicKey): ByteArray = publicKey.encoded

    // ------------------------------------------------------------- DER-хелперы

    private fun derLen(n: Int): ByteArray = when {
        n < 0x80 -> byteArrayOf(n.toByte())
        n < 0x100 -> byteArrayOf(0x81.toByte(), n.toByte())
        else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
    }

    private fun derSeq(content: ByteArray): ByteArray =
        byteArrayOf(0x30) + derLen(content.size) + content

    /** Name ::= SEQUENCE { SET { SEQUENCE { OID 2.5.4.3 (CN), UTF8String } } }. */
    private fun derNameCn(cn: String): ByteArray {
        val cnOid = byteArrayOf(0x06, 0x03, 0x55, 0x04, 0x03) // 2.5.4.3
        val cnBytes = cn.toByteArray(Charsets.UTF_8)
        val atv = derSeq(cnOid + byteArrayOf(0x0C, cnBytes.size.toByte()) + cnBytes)
        val rdn = byteArrayOf(0x31) + derLen(atv.size) + atv // SET
        return derSeq(rdn)
    }

    /** UTCTime в формате yyMMddHHmmssZ (UTC) — RFC 5280 для лет до 2050. */
    private fun derUtcTime(millis: Long): ByteArray {
        val fmt = SimpleDateFormat("yyMMddHHmmss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        val s = fmt.format(Date(millis)).toByteArray(Charsets.US_ASCII)
        return byteArrayOf(0x17) + derLen(s.size) + s
    }

    private fun derBitString(content: ByteArray): ByteArray =
        byteArrayOf(0x03) + derLen(content.size + 1) + 0x00.toByte() + content
}
