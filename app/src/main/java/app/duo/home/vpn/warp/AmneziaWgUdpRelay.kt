package app.duo.home.vpn.warp

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress

/**
 * AmneziaWG-ретрансляция для WARP-эндпоинтов: перед WireGuard-initiation в ТОТ ЖЕ
 * защищённый сокет уходят 4 мусорных UDP-пакета (`Jc=4`, 64..128 байт) — они маскируют
 * сигнатуру DPI, иначе «чистый» initiation отсекается провайдерским фильтром.
 *
 * Всё чистое (байты + отправка в уже protect()-нутый сокет), генерация покрыта unit-тестами.
 */
object AmneziaWgUdpRelay {

    /** Jc — количество мусорных пакетов перед initiation (по умолчанию 4). */
    const val JUNK_COUNT = 4

    const val WG_INITIATION_SIZE = 148
    const val WG_RESPONSE_SIZE = 92
    const val WG_TYPE_INITIATION = 1
    const val WG_TYPE_RESPONSE = 2

    private const val DEFAULT_SEED = 0x0A_17_A1_1A_5EEDL

    /**
     * 4 мусорных UDP-пакета размером 64..128 байт (случайное содержимое).
     * [seed] фиксирует результат — в тестах пакеты детерминированы.
     */
    fun buildAmneziaJunkPackets(seed: Long = DEFAULT_SEED): List<ByteArray> {
        val rnd = java.util.Random(seed)
        return List(JUNK_COUNT) {
            val size = 64 + rnd.nextInt(65) // 64..128 включительно
            ByteArray(size) { rnd.nextInt(256).toByte() }
        }
    }

    /**
     * Структурно валидный WireGuard initiation: 148 байт, type=1 (little-endian),
     * reserved нулевой, остальные поля — «шифрованная» случайность (сканеру нужен формат,
     * а не валидная криптография — сервер либо ответит, либо промолчит).
     */
    fun buildWgInitiation(seed: Long = DEFAULT_SEED): ByteArray {
        val rnd = java.util.Random(seed)
        val msg = ByteArray(WG_INITIATION_SIZE)
        msg[0] = WG_TYPE_INITIATION.toByte() // type = 1 LE, bytes 1..3 уже нули
        // bytes 4..7 — reserved, остаются нулями
        for (i in 8 until WG_INITIATION_SIZE) {
            msg[i] = rnd.nextInt(256).toByte()
        }
        return msg
    }

    /** Ответ сервера: ровно 92 байта и type=2 (handshake response). */
    fun isValidWgResponse(bytes: ByteArray): Boolean =
        bytes.size == WG_RESPONSE_SIZE && (bytes[0].toInt() and 0xFF) == WG_TYPE_RESPONSE

    /**
     * Отправка в защищённый сокет: сначала [JUNK_COUNT] мусорных пакетов (Jc),
     * затем сам initiation — всё в один и тот же [sock] к одной цели [target].
     */
    fun sendWithJunk(sock: DatagramSocket, target: InetSocketAddress, initiation: ByteArray) {
        for (junk in buildAmneziaJunkPackets()) {
            runCatching { sock.send(DatagramPacket(junk, junk.size, target)) }
        }
        sock.send(DatagramPacket(initiation, initiation.size, target))
    }
}
