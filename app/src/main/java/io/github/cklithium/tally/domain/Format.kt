package io.github.cklithium.tally.domain

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Parse what a person types into a number field: "1,5", "1.5", " 150 ". Null when it is not a number. */
fun parseDecimal(text: String): Double? {
    val t = text.trim().replace(',', '.')
    if (t.isEmpty() || t.count { it == '.' } > 1) return null
    return t.toDoubleOrNull()?.takeIf { it.isFinite() }
}

/** Grouped integer, e.g. 2,300. */
fun formatInt(n: Int): String = String.format(Locale.UK, "%,d", n)

fun formatKcal(kcal: Double): String = formatInt(MacroMath.roundKcal(kcal))

fun formatGrams(g: Double): String = "${MacroMath.roundGrams(g)}"

/** Up to [decimals] decimals with trailing zeros removed: 1.50 -> "1.5", 2.0 -> "2". */
fun formatNumber(x: Double, decimals: Int = 1): String {
    val factor = Math.pow(10.0, decimals.toDouble())
    val r = (x * factor).roundToInt() / factor
    return if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString().trimEnd('0').trimEnd('.')
}

/** "1", "½", "¾", "1¼", "2.2": quarters as fractions, anything else as a decimal. */
fun formatQuarters(p: Double): String {
    val whole = p.toInt()
    val frac = p - whole
    val sign = when {
        abs(frac) < 1e-9 -> ""
        abs(frac - 0.25) < 1e-9 -> "¼"
        abs(frac - 0.5) < 1e-9 -> "½"
        abs(frac - 0.75) < 1e-9 -> "¾"
        else -> return formatNumber(p, 2)
    }
    return if (whole == 0 && sign.isNotEmpty()) sign else "$whole$sign"
}

/** "1 portion", "½ portion", "¾ portion", "1½ portions", "2.2 portions". */
fun formatPortions(p: Double): String {
    val text = formatQuarters(p)
    return if (p > 0 && p <= 1.0) "$text portion" else "$text portions"
}

/** "1 of 3 portions", "¾ of 3 portions": an amount of a batch recipe. */
fun formatPortionsOf(p: Double, of: Int): String = "${formatQuarters(p)} of $of ${if (of == 1) "portion" else "portions"}"

/** "+1.2" / "−0.8" / "0". */
fun formatSigned(x: Double, decimals: Int = 1): String {
    val s = formatNumber(abs(x), decimals)
    return when {
        s == "0" -> "0"
        x > 0 -> "+$s"
        else -> "−$s"
    }
}
