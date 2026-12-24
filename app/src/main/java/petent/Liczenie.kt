package petent

import java.math.BigDecimal
import java.math.RoundingMode

private val LICZBA = Regex("-?\\d+(,\\d+)?")
/** Pierwsza liczba z wpisu: „2 szt.” to 2, „1 200,50” to 1200,50. */
fun liczba(w: String): BigDecimal? = LICZBA.find(w.replace(Regex("(?<=\\d)[ \u00a0](?=\\d{3}(\\D|$))"), "").replace('.', ','))?.value?.replace(',', '.')?.toBigDecimal()

fun policz(l: Licz, w: Map<String, String>): String {
    if (l.sl.isNotEmpty()) return liczba(w[l.sl].orEmpty())?.let(::slownie).orEmpty()
    fun czynnik(z: String): BigDecimal = when {
        z.all { it.isDigit() } -> z.toBigDecimal()
        '=' in z -> if (w[z.substringBefore('=')].orEmpty().lowercase().filter { it.isLetterOrDigit() } == z.substringAfter('=')) BigDecimal.ONE else BigDecimal.ZERO
        else -> liczba(w[z].orEmpty()) ?: BigDecimal.ZERO
    }
    fun suma(t: List<List<String>>) = t.fold(BigDecimal.ZERO) { a, i -> a + i.fold(BigDecimal.ONE) { b, z -> b * czynnik(z) } }
    val dzielnik = if (l.p.isEmpty()) BigDecimal.ONE else suma(l.p)
    if (dzielnik.signum() == 0) return ""
    return suma(l.s).divide(dzielnik, 2, RoundingMode.HALF_UP).let { if (it.signum() == 0) "" else it.toPlainString().replace('.', ',') }
}

/** Wpisy po zmianie jednej rubryki. Wyliczenia odświeżamy tylko tam, gdzie człowiek nie wpisał własnej kwoty. */
fun przelicz(d: Dokument, przed: Map<String, String>, id: String, wpis: String): Map<String, String> {
    val po = przed.toMutableMap(); if (wpis.isEmpty()) po.remove(id) else po[id] = wpis
    d.pola.forEach { p -> val l = p.licz ?: return@forEach; val bylo = przed[p.id].orEmpty()
        if (p.id != id && (bylo.isEmpty() || bylo == policz(l, przed))) policz(l, po).let { if (it.isEmpty()) po.remove(p.id) else po[p.id] = it } }
    return po
}

private val JEDN = " jeden dwa trzy cztery pięć sześć siedem osiem dziewięć dziesięć jedenaście dwanaście trzynaście czternaście piętnaście szesnaście siedemnaście osiemnaście dziewiętnaście".split(" ")
private val DZIES = "  dwadzieścia trzydzieści czterdzieści pięćdziesiąt sześćdziesiąt siedemdziesiąt osiemdziesiąt dziewięćdziesiąt".split(" ")
private val SETKI = " sto dwieście trzysta czterysta pięćset sześćset siedemset osiemset dziewięćset".split(" ")
private fun odmiana(n: Int, a: String, b: String, c: String) = if (n == 1) a else if (n % 10 in 2..4 && n % 100 !in 12..14) b else c
private fun trojka(n: Int) = listOf(SETKI[n / 100], if (n % 100 < 20) JEDN[n % 100] else DZIES[n % 100 / 10], if (n % 100 < 20) "" else JEDN[n % 10]).filter { it.isNotEmpty() }.joinToString(" ")

/** 1234,50 -> „jeden tysiąc dwieście trzydzieści cztery złote 50/100”. */
fun slownie(k: BigDecimal): String {
    val g = k.abs().setScale(2, RoundingMode.HALF_UP).movePointRight(2).toBigInteger().toLong(); val zl = g / 100; if (zl > 999_999_999) return ""
    val (m, t, j) = listOf((zl / 1_000_000).toInt(), (zl / 1000 % 1000).toInt(), (zl % 1000).toInt())
    val s = listOf(if (m > 0) trojka(m) + " " + odmiana(m, "milion", "miliony", "milionów") else "", if (t > 0) trojka(t) + " " + odmiana(t, "tysiąc", "tysiące", "tysięcy") else "", trojka(j)).filter { it.isNotEmpty() }.joinToString(" ").ifEmpty { "zero" }
    return (if (k.signum() < 0) "minus " else "") + s + " " + odmiana(zl.toInt(), "złoty", "złote", "złotych") + " %02d/100".format(g % 100)
}
