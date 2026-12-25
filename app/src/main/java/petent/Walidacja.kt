package petent

import java.time.LocalDate
import java.time.format.DateTimeParseException

private fun cyfry(s: String) = s.filter { it.isDigit() }
private fun wagi(c: String, w: IntArray) = w.indices.sumOf { c[it].digitToInt() * w[it] }

fun peselOk(s: String): Boolean = s.length == 11 && s.all { it.isDigit() } && (10 - wagi(s, intArrayOf(1, 3, 7, 9, 1, 3, 7, 9, 1, 3)) % 10) % 10 == s[10].digitToInt()
fun nipOk(s: String): Boolean = s.length == 10 && s.all { it.isDigit() } && wagi(s, intArrayOf(6, 5, 7, 2, 3, 4, 5, 6, 7)) % 11 == s[9].digitToInt()
fun regonOk(s: String): Boolean = s.all { it.isDigit() } && when (s.length) {
    9 -> wagi(s, intArrayOf(8, 9, 2, 3, 4, 5, 6, 7)) % 11 % 10 == s[8].digitToInt()
    14 -> regonOk(s.take(9)) && wagi(s, intArrayOf(2, 4, 8, 5, 0, 9, 7, 3, 6, 1, 2, 4, 8)) % 11 % 10 == s[13].digitToInt()
    else -> false
}
fun kontoOk(s: String): Boolean = s.length == 26 && s.all { it.isDigit() } && (s.drop(2) + "2521" + s.take(2)).fold(0) { r, c -> (r * 10 + c.digitToInt()) % 97 } == 1
fun dataOk(s: String): Boolean = s.length == 8 && try { LocalDate.of(s.substring(4).toInt(), s.substring(2, 4).toInt(), s.take(2).toInt()); s.substring(4).toInt() in 1900..2100 } catch (_: Exception) { false }

/** Co wolno wpisać w rubrykę danego typu. Reszta jest usuwana w trakcie pisania. */
fun oczysc(p: Pole, s: String): String {
    val max = if (p.k.isNotEmpty()) p.k.size else 2000
    return when (p.typ) {
        "pesel", "nip", "peselnip", "krs", "regon", "konto", "rok" -> cyfry(s.removePrefix("PL")).take(when (p.typ) { "pesel", "peselnip" -> 11; "nip", "krs" -> 10; "regon" -> 14; "konto" -> 26; else -> 4 })
        "data" -> cyfry(s).take(8)
        "kwota" -> s.replace('.', ',').filter { it.isDigit() || it == ',' || it == '-' }.let { val i = it.indexOf(','); if (i < 0) it else it.take(i + 1) + it.drop(i + 1).filter { c -> c.isDigit() }.take(2) }.take(15)
        "liczba" -> s.filter { it.isDigit() || it == ',' || it == '/' || it == '-' }.take(max.coerceAtMost(12))
        "kod" -> cyfry(s).take(5).let { if (it.length > 2) it.take(2) + "-" + it.drop(2) else it }
        "tel" -> s.filter { it.isDigit() || it in "+ -" }.take(20)
        else -> s.take(max)
    }
}

/** Komunikat o błędzie albo null. Puste rubryki są w porządku. */
fun blad(p: Pole, w: String): String? {
    if (w.isBlank()) return null
    if (w.any { it in '\u0400'..'\u04FF' }) return "Wpisz to literami łacińskimi, tak jak w paszporcie."
    if (p.k.isNotEmpty() && znakiDoKratek(p, w).length > p.k.size) return "Kratek jest ${p.k.size}, a wpis jest dłuższy. Skróć go."
    return when (p.typ) {
        "pesel" -> if (peselOk(w)) null else if (w.length < 11) "PESEL ma 11 cyfr, tu jest ${w.length}." else "Ten PESEL ma błąd w którejś cyfrze."
        "nip" -> if (nipOk(w)) null else if (w.length < 10) "NIP ma 10 cyfr, tu jest ${w.length}." else "Ten NIP ma błąd w którejś cyfrze."
        "peselnip" -> if (peselOk(w) || nipOk(w)) null else if (w.length < 10) "Wpisz 11 cyfr PESEL albo 10 cyfr NIP." else "Ten numer ma błąd w którejś cyfrze."
        "regon" -> if (regonOk(w)) null else "REGON ma 9 albo 14 cyfr. Sprawdź numer."
        "krs" -> if (w.length == 10) null else "Numer KRS ma 10 cyfr, razem z zerami na początku."
        "konto" -> if (kontoOk(w)) null else if (w.length < 26) "Numer konta ma 26 cyfr, tu jest ${w.length}." else "Ten numer konta ma błąd w którejś cyfrze."
        "data" -> if (dataOk(w)) null else "Wpisz datę jako dzień, miesiąc, rok, np. 07 03 1988."
        "kod" -> if (Regex("\\d{2}-\\d{3}").matches(w)) null else "Kod pocztowy ma 5 cyfr."
        "rok" -> if (w.length == 4) null else "Rok ma 4 cyfry."
        "email" -> if (p.k.isEmpty() && "@" !in w && w.none { it.isDigit() }) "W adresie e-mail brakuje znaku @." else null
        else -> null
    }
}

/** Tekst rozkładany po jednym znaku w kratce. */
fun znakiDoKratek(p: Pole, w: String): String = when (p.typ) {
    "kod" -> if (p.k.size >= 6) w else cyfry(w)
    "kwota" -> (w.substringBefore(',') + w.substringAfter(',', "").padEnd(2, '0')).padStart(p.k.size)      // kratki na złote i grosze, od prawej
    "tekst", "tel" -> if (p.typ == "tel") w.filter { it.isDigit() || it == '+' } else w.uppercase()
    else -> w
}

fun ladnie(p: Pole, w: String): String = if (p.typ == "data" && w.length == 8) "${w.take(2)}.${w.substring(2, 4)}.${w.drop(4)}" else if (p.typ == "konto") w.take(2) + " " + w.drop(2).chunked(4).joinToString(" ") else w
fun dataPl(iso: String): String = try { val d = LocalDate.parse(iso.take(10)); "${d.dayOfMonth} ${MIES[d.monthValue - 1]} ${d.year}" } catch (_: DateTimeParseException) { iso }
val MIES = listOf("stycznia", "lutego", "marca", "kwietnia", "maja", "czerwca", "lipca", "sierpnia", "września", "października", "listopada", "grudnia")
