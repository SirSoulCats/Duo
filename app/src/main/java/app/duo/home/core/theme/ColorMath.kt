package app.duo.home.core.theme

import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Цветовая математика в пространстве OKLab: из seed-цета строим
 * гармоничную пару светлой и тёмной схем (как Material You, но офлайн).
 */
internal object ColorMath {

    data class Oklab(val l: Double, val a: Double, val b: Double) {
        val chroma: Double get() = sqrt(a * a + b * b)
        val hueRad: Double get() = atan2(b, a)
    }

    fun srgbToLinear(c: Double): Double =
        if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)

    fun linearToSrgb(c: Double): Double =
        if (c <= 0.0031308) 12.92 * c else 1.055 * c.pow(1.0 / 2.4) - 0.055

    fun toOklab(r: Int, g: Int, b: Int): Oklab {
        val rl = srgbToLinear(r / 255.0)
        val gl = srgbToLinear(g / 255.0)
        val bl = srgbToLinear(b / 255.0)
        val l = cbrt(0.4122214708 * rl + 0.5363325363 * gl + 0.0514459929 * bl)
        val m = cbrt(0.2119034982 * rl + 0.6806995451 * gl + 0.1073969566 * bl)
        val s = cbrt(0.0883024619 * rl + 0.2817188376 * gl + 0.6299787005 * bl)
        return Oklab(
            0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
            1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
            0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s,
        )
    }

    fun fromOklab(lab: Oklab): IntArray {
        val l_ = lab.l + 0.3963377774 * lab.a + 0.2158037573 * lab.b
        val m_ = lab.l - 0.1055613458 * lab.a - 0.0638541728 * lab.b
        val s_ = lab.l - 0.0894841775 * lab.a - 1.2914855480 * lab.b
        val l = l_ * l_ * l_
        val m = m_ * m_ * m_
        val s = s_ * s_ * s_
        val r = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
        val g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
        val b = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
        return intArrayOf(
            linearToSrgb(r).toByte255(),
            linearToSrgb(g).toByte255(),
            linearToSrgb(b).toByte255(),
        )
    }

    private fun Double.toByte255(): Int = (this * 255.0).roundToInt().coerceIn(0, 255)

    /** Цвет из полярных координат OKLab: светлота / хроматичность / тон. */
    fun polar(l: Double, c: Double, hueRad: Double): IntArray {
        val lab = Oklab(l.coerceIn(0.0, 1.0), c * cos(hueRad), c * sin(hueRad))
        return fromOklab(lab)
    }

    fun unpack(argb: Long): IntArray {
        val v = argb.toInt()
        return intArrayOf(
            (v ushr 16) and 0xFF,
            (v ushr 8) and 0xFF,
            v and 0xFF,
        )
    }

    fun pack(rgb: IntArray): Long =
        (0xFFL shl 24) or ((rgb[0] and 0xFF).toLong() shl 16) or
            ((rgb[1] and 0xFF).toLong() shl 8) or (rgb[2] and 0xFF).toLong()

    fun argbOf(argb: Long): Int = argb.toInt()

    /** Относительная светлота для проверки контраста (WCAG-ish). */
    fun relativeLuminance(argb: Long): Double {
        val rgb = unpack(argb)
        return 0.2126 * srgbToLinear(rgb[0] / 255.0) +
            0.7152 * srgbToLinear(rgb[1] / 255.0) +
            0.0722 * srgbToLinear(rgb[2] / 255.0)
    }

    fun labOf(argb: Long): Oklab {
        val rgb = unpack(argb)
        return toOklab(rgb[0], rgb[1], rgb[2])
    }

    fun hueOf(argb: Long): Double = labOf(argb).hueRad
}
