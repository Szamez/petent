package petent

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

val JEZYKI = linkedMapOf("pl" to "Polski", "en" to "English", "de" to "Deutsch", "uk" to "Українська", "ru" to "Русский")

/** Wybrany język i jego słownik: tekst polski (liczby jako „#”, daty jako „@”) na tłumaczenie. */
class Jezyk(val kod: String, private val slownik: Map<String, String>) {
    private val pamiec = ConcurrentHashMap<String, String>()
    /** Tłumaczenie, a gdy go brakuje, tekst polski. */
    fun tlumacz(s: String): String = if (slownik.isEmpty() || s.isBlank()) s else pamiec[s] ?: (calosc(s) ?: ZDANIA.split(s).takeIf { it.size > 1 }?.joinToString(" ") { calosc(it) ?: it } ?: s).also { if (pamiec.size > 5000) pamiec.clear(); pamiec[s] = it }

    private fun calosc(s: String): String? {
        if ('\n' in s) return s.split("\n").joinToString("\n") { tlumacz(it) }
        wzor(s)?.let { return it }
        CYTAT.find(s)?.let { m -> wzor(s.replaceRange(m.groups[1]!!.range, "{0}"))?.let { return it.replace("{0}", tlumacz(m.groupValues[1])) } }
        val i = s.indexOf(": "); if (i > 0) { val a = tlumacz(s.take(i)); val b = tlumacz(s.drop(i + 2)); if (a != s.take(i) || b != s.drop(i + 2)) return "$a: $b" }
        return null
    }
    private fun wzor(s: String): String? {
        slownik[s]?.let { return it }
        val daty = DATA.findAll(s).map { data(it) }.toList(); if (daty.isNotEmpty()) { if (daty.size == 1 && DATA.matches(s)) return daty[0]; liczby(DATA.replace(s, "@"))?.let { t -> val d = daty.iterator(); return Regex("@").replace(t) { if (d.hasNext()) d.next() else "" } } }
        return liczby(s)
    }
    private fun liczby(s: String): String? {
        val k = LICZBA.replace(s, "#"); val t = slownik[k] ?: (if (k.endsWith(".")) slownik[k.dropLast(1)]?.plus(".") else slownik["$k."]?.removeSuffix(".")) ?: return null
        val l = LICZBA.findAll(s).map { it.value }.iterator(); return Regex("#").replace(t) { if (l.hasNext()) l.next() else "" }
    }
    private fun data(m: MatchResult): String = try { LocalDate.of(m.groupValues[3].toInt(), MIES.indexOf(m.groupValues[2]) + 1, m.groupValues[1].toInt()).format(DateTimeFormatter.ofPattern(if (kod == "de") "d. MMMM yyyy" else "d MMMM yyyy", Locale.forLanguageTag(kod))) } catch (_: java.time.DateTimeException) { m.value }

    companion object {
        private val ZDANIA = Regex("(?<=[.!?…”]) (?=[A-ZĄĆĘŁŃÓŚŹŻ„])"); private val LICZBA = Regex("(?<!\\{)\\d+(?:[.,]\\d+)*"); private val DATA = Regex("(\\d{1,2}) (${MIES.joinToString("|")}) (\\d{4})"); private val CYTAT = Regex("„(.+)”")
        var teraz by mutableStateOf(Jezyk("pl", emptyMap())); private set
        fun ustaw(dane: Dane, kod: String) { teraz = try { Jezyk(kod, if (kod == "pl") emptyMap() else dane.tlumaczenia(kod)) } catch (_: Exception) { Jezyk("pl", emptyMap()) } }
        /** Wybór użytkownika, a przed pierwszym wyborem język telefonu. Kto ma telefon w innym języku, zaczyna po angielsku. */
        fun zapisany(pref: android.content.SharedPreferences) = pref.getString("jezyk", null) ?: Locale.getDefault().language.takeIf { it in JEZYKI } ?: "en"
    }
}

/** Tekst w wybranym języku. [nazwy] zastępują {0}, {1}… i same nie są tłumaczone. */
fun t(s: String, vararg nazwy: String): String = nazwy.foldIndexed(Jezyk.teraz.tlumacz(s)) { i, x, n -> x.replace("{$i}", n) }

// Zwykłe Text i Icon z Material 3, tylko przetłumaczone. Wpisy użytkownika i nazwy urzędów pokazuje [Surowy].
@Composable fun Text(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, fontSize: TextUnit = TextUnit.Unspecified, fontFamily: FontFamily? = null, lineHeight: TextUnit = TextUnit.Unspecified, textAlign: TextAlign? = null, overflow: TextOverflow = TextOverflow.Clip, softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE, style: TextStyle = LocalTextStyle.current) =
    androidx.compose.material3.Text(t(text), modifier, color = color, fontSize = fontSize, fontFamily = fontFamily, lineHeight = lineHeight, textAlign = textAlign, overflow = overflow, softWrap = softWrap, maxLines = maxLines, style = style)
@Composable fun Surowy(text: String, modifier: Modifier = Modifier, color: Color = Color.Unspecified, style: TextStyle = LocalTextStyle.current) = androidx.compose.material3.Text(text, modifier, color = color, style = style)
@Composable fun Icon(imageVector: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) = androidx.compose.material3.Icon(imageVector, contentDescription?.let { t(it) }, modifier, tint)
