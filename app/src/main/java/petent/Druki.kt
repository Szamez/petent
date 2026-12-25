package petent

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Strona druku w odcieniach szarości: 0 to biały papier, 255 czarny druk. */
class Szara(val w: Int, val h: Int, val a: ByteArray) {
    fun p(x: Int, y: Int) = a[y * w + x].toInt() and 255
    fun mniejsza(nw: Int): Szara {
        if (nw >= w) return this
        val nh = (h.toLong() * nw / w).toInt(); val o = ByteArray(nw * nh)
        for (y in 0 until nh) { val y0 = y * h / nh; val y1 = max(y0 + 1, (y + 1) * h / nh)
            for (x in 0 until nw) { val x0 = x * w / nw; val x1 = max(x0 + 1, (x + 1) * w / nw); var s = 0; for (j in y0 until y1) for (i in x0 until x1) s += p(i, j); o[y * nw + x] = (s / ((y1 - y0) * (x1 - x0))).toByte() } }
        return Szara(nw, nh, o)
    }
    /** Lekkie rozmycie: ten sam napis z innego programu bywa przesunięty o ułamek piksela. */
    fun rozmyta(): Szara {
        val t = IntArray(w * h); val o = ByteArray(w * h)
        for (y in 0 until h) for (x in 0 until w) t[y * w + x] = p(max(0, x - 1), y) + p(x, y) + p(min(w - 1, x + 1), y)
        for (y in 0 until h) { val g = max(0, y - 1) * w; val d = min(h - 1, y + 1) * w; for (x in 0 until w) o[y * w + x] = ((t[g + x] + t[y * w + x] + t[d + x]) / 9).toByte() }
        return Szara(w, h, o)
    }
    /** Same napisy: bez ramek i szarych teł, bo te są wszędzie podobne i mylą dopasowanie. */
    fun napisy(): Szara {
        val o = a.copyOf(); val lin = w / 18; val pion = w / 26
        fun czysc(n: Int, m: Int, ile: Int, idx: (Int, Int) -> Int) { for (i in 0 until n) { var od = -1; for (j in 0..m) { val c = j < m && (a[idx(i, j)].toInt() and 255) > 24; if (c) { if (od < 0) od = j } else if (od >= 0) { if (j - od > ile) for (k in od until j) o[idx(i, k)] = 0; od = -1 } } } }
        czysc(h, w, lin) { y, x -> y * w + x }; czysc(w, h, pion) { x, y -> y * w + x }
        return Szara(w, h, o)
    }
}

/**
 * Przenosi rubryki ze starego druku na nowy. Całe wiersze szukają swojego miejsca po napisach, w tej samej kolejności co na starym druku,
 * a potem każda rubryka sprawdza swoją okolicę. Nie zgaduje: rubryka, której napis się nie zgadza, zostaje zgłoszona jako nieprzeniesiona.
 */
object Dopasowanie {
    private const val MALA = 480
    private class Okno(val x: Int, val y: Int, val w: Int, val h: Int)
    private class Miejsce(val s: Int, val y: Int, val r: Float)
    private class Wiersz(val s: Int, val pola: List<Pole>) { val y = pola.minOf { it.y }; val dol = pola.maxOf { it.y + min(it.h, .07f) }; var m: Miejsce? = null }

    private fun okno(z: Szara, x0: Float, y0: Float, x1: Float, y1: Float): Okno { val x = (x0.coerceIn(0f, 1f) * z.w).toInt(); val y = (y0.coerceIn(0f, 1f) * z.h).toInt(); return Okno(x, y, max(1, (x1.coerceIn(0f, 1f) * z.w).toInt() - x), max(1, (y1.coerceIn(0f, 1f) * z.h).toInt() - y)) }
    private fun Pole.okolica(z: Szara) = okno(z, x - .012f, y - .012f, x + w + if (w < .05f) .16f else .004f, y + min(h, .1f) + .004f)
    private fun druk(a: Szara, c: Okno): Long { var s = 0L; for (y in c.y until c.y + c.h) { var i = y * a.w + c.x; repeat(c.w) { s += a.a[i++].toInt() and 255 } }; return s }
    /** Różnica względem ilości druku: 0 to to samo, 1 to nic wspólnego. Powyżej [limit] nie liczy do końca. */
    private fun roznica(a: Szara, b: Szara, c: Okno, ile: Long, dx: Int, dy: Int, limit: Float): Float {
        if (c.x + dx < 0 || c.y + dy < 0 || c.x + dx + c.w > b.w || c.y + dy + c.h > b.h) return 1f
        var r = 0L; var s = 0L
        for (y in c.y until c.y + c.h) { var i = y * a.w + c.x; var j = (y + dy) * b.w + c.x + dx; repeat(c.w) { val p = a.a[i++].toInt() and 255; val q = b.a[j++].toInt() and 255; r += abs(p - q); s += q }; if (r > limit * (2 * ile + r)) return 1f }
        return if (s + ile == 0L) 1f else r.toFloat() / (s + ile)
    }

    fun przenies(pola: List<Pole>, stare: List<Szara>, nowe: List<Szara>): Pair<List<Pole>, List<Pole>> {
        val sn = stare.map { it.napisy().rozmyta() }; val nn = nowe.map { it.napisy().rozmyta() }; val sm = sn.map { it.mniejsza(MALA).rozmyta() }; val nm = nn.map { it.mniejsza(MALA).rozmyta() }
        val wiersze = stare.indices.flatMap { s -> val l = mutableListOf<MutableList<Pole>>(); for (p in pola.filter { it.s == s }.sortedBy { it.y }) if (l.isNotEmpty() && p.y - l.last()[0].y < .004f) l.last() += p else l += mutableListOf(p); l.map { Wiersz(s, it) } }
        ustaw(wiersze, wiersze.map { w -> miejsca(w, sm, nm) }, sm, nm)
        val out = mutableMapOf<String, Pole>()
        for (w in wiersze) { val m = w.m ?: continue; for (p in w.pola) rubryka(p, w, m, stare[w.s], nowe[m.s], sn[w.s], nn[m.s], sm[w.s].h, nm[m.s].h)?.let { out[p.id] = it } }
        return pola.mapNotNull { out[it.id] } to pola.filter { it.id !in out }
    }

    /** Kilka najlepszych miejsc wiersza na wszystkich nowych stronach. */
    private fun miejsca(w: Wiersz, sm: List<Szara>, nm: List<Szara>): List<Miejsce> {
        val a = sm[w.s]; val c = okno(a, 0f, w.y - .012f, 1f, w.dol + .004f); val ile = druk(a, c); if (ile < 1500) return emptyList(); val l = mutableListOf<Miejsce>()
        for (s in nm.indices) {
            val y0 = nm[s].h - c.h; if (y0 < 0) continue
            // Najpierw co druga linia, bo obraz jest rozmyty; dokładnie tylko obok trafień.
            val blisko = (0..y0 step 2).filter { roznica(a, nm[s], c, ile, 0, it - c.y, .85f) < 1f }.flatMap { listOf(it - 1, it, it + 1) }.filter { it in 0..y0 }.toSet()
            for (y in blisko) { var r = 1f; for (dx in listOf(0, -1, 1, -2, 2)) r = min(r, roznica(a, nm[s], c, ile, dx, y - c.y, r)); if (r < .7f) l += Miejsce(s, y - c.y, r) }
        }
        return l.filter { x -> l.none { it.s == x.s && abs(it.y - x.y) <= 2 && (it.r < x.r || it.r == x.r && it.y < x.y) } }.sortedBy { it.r }.take(14)
    }
    /** Wybiera miejsca wierszy tak, żeby zachować kolejność. Pominięcie wiersza kosztuje tyle, co słabe dopasowanie. */
    private fun ustaw(w: List<Wiersz>, c: List<List<Miejsce>>, sm: List<Szara>, nm: List<Szara>) {
        fun suma(l: List<Szara>) = l.runningFold(0) { a, b -> a + b.h }
        val so = suma(sm); val no = suma(nm); val skok = .62f
        val koszt = c.map { FloatArray(it.size) }; val skad = c.map { Array<Pair<Int, Int>?>(it.size) { null } }; var naj = w.size * skok; var kon: Pair<Int, Int>? = null
        for (i in w.indices) for ((k, m) in c[i].withIndex()) {
            val gora = so[w[i].s] + w[i].y * sm[w[i].s].h; val t = no[m.s] + w[i].y * sm[w[i].s].h + m.y; var b = i * skok + min(.15f, abs(t - gora) / 3000f); var z: Pair<Int, Int>? = null
            for (j in max(0, i - 25) until i) for ((q, x) in c[j].withIndex()) {
                val g0 = so[w[j].s] + w[j].y * sm[w[j].s].h; val t0 = no[x.s] + w[j].y * sm[w[j].s].h + x.y; if ((gora - g0) * .4f - 1 > t - t0) continue
                val v = koszt[j][q] + (i - j - 1) * skok + min(.15f, abs((t - t0) - (gora - g0)) / 600f); if (v < b) { b = v; z = j to q }
            }
            koszt[i][k] = b + m.r; skad[i][k] = z; val v = koszt[i][k] + (w.size - 1 - i) * skok; if (v < naj) { naj = v; kon = i to k }
        }
        while (kon != null) { val (i, k) = kon!!; w[i].m = c[i][k]; kon = skad[i][k] }
    }
    private fun rubryka(p: Pole, w: Wiersz, m: Miejsce, stara: Szara, nowa: Szara, sn: Szara, nn: Szara, hs: Int, hn: Int): Pole? {
        val k = sn.w.toFloat() / MALA; val oy = (m.y * k).toInt(); val z = k.toInt() + 1; val c = p.okolica(sn); val ile = druk(sn, c); var r = 1f; var bx = 0; var by = oy
        // Pusta kratka w tabeli: liczy się cały wiersz, a z niej samej tylko położenie ramek.
        val pusta = ile < 4000; val d = if (pusta) okno(sn, 0f, w.y - .012f, 1f, w.dol + .004f) else c; val a = sn; val b = nn; val dr = if (pusta) druk(a, d) else ile
        for (dy in oy - z..oy + z) for (dx in -3..3) { val v = roznica(a, b, d, dr, dx, dy, r); if (v < r) { r = v; bx = dx; by = dy } }
        // Kolumna przesunięta w bok.
        if (r > .3f && !pusta) for (dy in oy - z..oy + z) for (dx in -a.w / 16..a.w / 16) { val v = roznica(a, b, d, dr, dx, dy, r); if (v < r - .02f) { r = v; bx = dx; by = dy } }
        if (p.op.isNotEmpty()) {
            // Każdy kwadracik szukany osobno, bo urząd zmienia odstępy między nimi.
            if (r > .65f) return null
            val op = p.op.map { o ->
                val q = okno(sn, o.x - .004f, o.y - .003f, o.x + max(o.w, .012f) + .09f, o.y + max(o.h, .009f) + .003f); val iq = druk(sn, q); var t = 1f; var ox = 0; var oy2 = 0; val zas = a.w / 80
                for (dy in by - zas..by + zas) for (dx in bx - zas..bx + zas) { val v = roznica(sn, nn, q, iq, dx, dy, t); if (v < t) { t = v; ox = dx; oy2 = dy } }
                if (t > .35f) return null
                o.o(ox.toFloat() / a.w) { y -> (y * a.h + oy2) / b.h }
            }
            return p.przesun(m.s, bx.toFloat() / a.w).wPionie(p, a.h, b.h, by).copy(op = op)
        }
        if (r > (if (p.sk.isEmpty()) .42f else .3f) && !(m.r < .3f && r < .85f && abs(bx) <= 3)) return null
        val n = p.przesun(m.s, bx.toFloat() / a.w).wPionie(p, a.h, b.h, by)
        return if (p.k.isEmpty() && p.sk.isEmpty()) n.copy(w = prawa(p, n, stara, nowa)) else n
    }
    /** Prawa krawędź rubryki idzie za ramką, gdy urząd zmienił szerokość kolumny. */
    private fun prawa(p: Pole, n: Pole, s: Szara, b: Szara): Float {
        fun kreska(z: Szara, x: Int, y0: Int, y1: Int): Boolean { if (x !in 0 until z.w || y1 - y0 < 12) return false; for (y in max(0, y0)..min(z.h - 1, y1)) if (z.p(x, y) < 90 && z.p(min(z.w - 1, x + 1), y) < 90) return false; return true }
        val y0 = (p.y * s.h).toInt() + 5; val y1 = ((p.y + min(p.h, .06f)) * s.h).toInt() - 5; val x = ((p.x + p.w) * s.w).toInt(); val byla = (0..6).flatMap { listOf(it, -it) }.firstOrNull { kreska(s, x + it, y0, y1) } ?: return p.w
        val q0 = (n.y * b.h).toInt() + 5; val q1 = q0 + (y1 - y0); val cel = ((n.x + p.w) * b.w).toInt() + byla; val o = (0..b.w / 6).firstNotNullOfOrNull { i -> listOf(i, -i).firstOrNull { cel + it > (n.x + p.w * .3f) * b.w && kreska(b, cel + it, q0, q1) } } ?: 0
        return if (abs(o) <= 2) p.w else p.w + o.toFloat() / b.w
    }
    private fun Prost.o(dx: Float, dy: (Float) -> Float) = copy(x = x + dx, y = dy(y))
    private fun Pole.przesun(n: Int, dx: Float) = copy(s = n, x = x + dx, k = k.map { listOf(it[0] + dx) + it.drop(1) }, op = op.map { it.o(dx) { y -> y } }, sk = sk.mapValues { it.value.o(dx) { y -> y } }, gx = gx?.plus(dx), prz = prz?.plus(dx))
    private fun Pole.wPionie(p: Pole, hs: Int, hn: Int, dy: Int): Pole { val f = { y: Float -> (y * hs + dy) / hn }; return copy(y = f(p.y), h = p.h * hs / hn, op = op.map { it.o(0f, f) }, sk = sk.mapValues { it.value.o(0f, f) }, g = g?.let(f), yb = yb?.let(f)) }
}

/** Odnośnik do druku na stronie urzędu. Te same zasady co w automat/sprawdz.py, funkcja link_wzoru. */
fun linkWzoru(html: String, strona: String, wzorzec: String, dzis: LocalDate = LocalDate.now()): String? {
    fun tekst(s: String) = s.replace(Regex("<(script|style).*?</\\1>", RegexOption.DOT_MATCHES_ALL), " ").replace(Regex("<[^>]+>"), " ").replace("&nbsp;", " ").replace("&amp;", "&").replace("&oacute;", "ó").replace(Regex("&#x?[0-9a-fA-F]+;|&\\w+;"), " ").replace(Regex("\\s+"), " ").trim()
    val szukaj = Regex(wzorzec, setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)); val L = mutableListOf<Pair<String, String>>()
    for (m in Regex("<a\\b[^>]*href=\"([^\"]+)\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL).findAll(html)) {
        val u = try { URL(URL(strona), m.groupValues[1].replace("&amp;", "&")).toString().substringBefore("?t=") } catch (_: Exception) { continue }
        if (!Regex("attachment/|\\.pdf|\\.docx").containsMatchIn(u)) continue
        var t = tekst(m.groupValues[2]); if (".{0,2" in wzorzec) t = tekst(html.substring(max(0, m.range.first - 900), m.range.first)).takeLast(250) + " " + t
        if (szukaj.containsMatchIn("$t $u")) L += u to t
    }
    val bez = L.filter { ".docx" !in it.second }.ifEmpty { L }; val rok = (if (dzis.monthValue >= 10) dzis.year else dzis.year - 1).toString()
    return bez.filter { rok in it.second }.ifEmpty { bez }.maxByOrNull { Regex("\\((\\d{1,2})\\)").find(it.second)?.groupValues?.get(1)?.toInt() ?: 0 }?.first
}

/** Co telefon wie o druku z gov.pl. [baza]: plik, z którego zrobił druk automat. Gdy automat pójdzie dalej, wersja z telefonu przestaje być potrzebna. */
@Serializable data class ZTelefonu(val baza: String, val sprawdzono: String = "", val url: String = "", val opis: String = "", val lista: List<String> = emptyList(), val dokument: Dokument? = null)
@Serializable data class SpisDrukow(val kiedy: Long = 0, val druki: Map<String, ZTelefonu> = emptyMap(), val zmiany: List<Zmiana> = emptyList())

/**
 * Druki z gov.pl sprawdza sam telefon, bo gov.pl potrafi nie odpowiadać serwerom spoza Polski.
 * Nowy PDF od razu zastępuje strony, a rubryki idą za obrazem druku. To, czego nie da się dopasować, zgłaszamy wprost.
 */
class Druki(private val katalog: File, private val siec: (String, Int) -> ByteArray = ::zGov, private val strony: (File) -> List<Pair<Bitmap, Strona>> = ::zPdf) {
    private val plik = File(katalog, "spis.json")
    @Volatile var spis: SpisDrukow = try { JSON.decodeFromString(plik.readText()) } catch (_: Exception) { SpisDrukow() }; private set

    fun podmien(d: Dokument): Dokument = spis.druki[d.id]?.takeIf { it.baza == d.plik }?.dokument?.takeIf { x -> x.strony.all { !it.plik.startsWith(ZNAK) || File(katalog, it.plik).exists() } } ?: d
    fun obraz(p: String): ByteArray? = if (p.startsWith(ZNAK) && Regex("[\\w-]+\\.png").matches(p)) File(katalog, p).readBytes() else null
    fun stan(id: String): ZTelefonu? = spis.druki[id]
    fun dawno() = System.currentTimeMillis() - spis.kiedy !in 0..12 * 3_600_000L

    /** Zwraca nowe komunikaty. Brak odpowiedzi z gov.pl niczego nie zmienia. */
    @Synchronized fun sprawdz(dane: Dane, dzis: LocalDate = LocalDate.now()): List<Zmiana> {
        val html = mutableMapOf<String, String?>(); val nowe = mutableListOf<Zmiana>(); var druki = spis.druki
        for (id in dane.indeks.dokumenty.filter { it.link }.map { it.id }) try {
            val d = dane.zAutomatu(id); if (d.link.isEmpty()) continue
            val byl = druki[id]?.takeIf { it.baza == d.plik }
            val h = html.getOrPut(d.strona) { try { siec(d.strona, 6_000_000).decodeToString() } catch (_: IOException) { null } } ?: continue
            val u = linkWzoru(h, d.strona, d.link, dzis) ?: continue; val znany = byl?.url?.ifEmpty { null } ?: d.plik
            if (u == znany) { druki = druki + (id to (byl ?: ZTelefonu(d.plik)).copy(sprawdzono = dzis.toString())); continue }
            val b = siec(u, 25_000_000); val (dok, z) = podmiana(dane, d, b, dzis)
            druki = druki + (id to ZTelefonu(d.plik, dzis.toString(), u, z.tresc, z.lista, dok)); nowe += z
        } catch (_: IOException) { } catch (_: IllegalArgumentException) { } catch (_: SecurityException) { }
        zapisz(SpisDrukow(System.currentTimeMillis(), druki.filter { (id, x) -> dane.indeks.dokumenty.any { it.id == id } && x.baza == dane.zAutomatu(id).plik }, (nowe + spis.zmiany).take(60)))
        return nowe
    }

    private fun podmiana(dane: Dane, d: Dokument, b: ByteArray, dzis: LocalDate): Pair<Dokument?, Zmiana> {
        val suma = Dane.sha(b)
        val kto = Zmiana("tel-${suma.take(12)}-${d.id}", dzis.toString(), "zmiana", "dokument", d.id, "${d.nazwa}: nowy druk", "")
        if (b.size < 5 || b.copyOf(4).decodeToString() != "%PDF") {
            val opis = "Urząd wymienił ten druk na plik, którego telefon nie umie pokazać. Tu widzisz jeszcze poprzedni. Pobierz nowy ze strony urzędu."
            return null to kto.copy(tresc = opis)
        }
        katalog.mkdirs(); val f = File.createTempFile("druk", ".pdf", katalog)
        try {
            f.writeBytes(b); val nowe = strony(f); require(nowe.isNotEmpty())
            val pola = Dopasowanie.przenies(d.pola, d.strony.map { szara(dane.obraz(it.plik)) }, nowe.map { szara(it.first) })
            val st = nowe.mapIndexed { i, (bm, s) -> val n = "$ZNAK${d.id}-$i-${suma.take(8)}.png"; File(katalog, n).outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }; s.copy(plik = n) }
            val zgub = pola.second.filter { it.typ != "urzad" }.map { it.t }.distinct(); val data = dataPl(dzis.toString())
            val opis = if (zgub.isEmpty()) "Urząd wymienił ten druk. Telefon pobrał nowy $data, a wszystkie rubryki są na swoich miejscach. Mogła dojść nowa rubryka bez objaśnienia, a numery w objaśnieniach mogą być jeszcze stare."
                else "Urząd wymienił ten druk. Telefon pobrał nowy $data. Tylu rubryk nie udało się przenieść: ${zgub.size}. Dopisz je długopisem na wydruku. Numery w objaśnieniach mogą być jeszcze stare."
            return d.copy(strony = st, pola = pola.first) to kto.copy(tresc = opis, lista = zgub)
        } finally { f.delete() }
    }

    private fun zapisz(s: SpisDrukow) {
        katalog.mkdirs(); val t = File(katalog, "spis.tmp"); t.writeText(JSON.encodeToString(s)); if (!t.renameTo(plik)) throw IOException("Brak miejsca w telefonie")
        spis = s; val potrzebne = s.druki.values.flatMap { it.dokument?.strony?.map { x -> x.plik }.orEmpty() }.toSet() + plik.name; katalog.listFiles()?.filter { it.name !in potrzebne }?.forEach { it.delete() }
    }

    companion object {
        const val ZNAK = "telefon-"
        private fun gov(u: URL) = u.protocol == "https" && u.userInfo == null && (u.host == "gov.pl" || u.host.endsWith(".gov.pl"))
        /** Tylko https i tylko gov.pl, także po przekierowaniu. */
        fun zGov(adres: String, max: Int): ByteArray {
            var u = URL(adres)
            repeat(4) {
                if (!gov(u)) throw IOException("To nie jest strona gov.pl")
                val c = u.openConnection() as HttpURLConnection; c.connectTimeout = 20_000; c.readTimeout = 40_000; c.instanceFollowRedirects = false
                try {
                    if (c.responseCode in 301..308) { u = URL(u, c.getHeaderField("Location") ?: throw IOException("Złe przekierowanie")); return@repeat }
                    if (c.responseCode != 200) throw IOException("gov.pl odpowiedział ${c.responseCode}")
                    val o = java.io.ByteArrayOutputStream(); val b = ByteArray(16384)
                    c.inputStream.use { while (true) { val r = it.read(b); if (r < 0) break; o.write(b, 0, r); if (o.size() > max) throw IOException("Za duża odpowiedź") } }
                    return o.toByteArray()
                } finally { c.disconnect() }
            }
            throw IOException("Za dużo przekierowań")
        }
        fun zPdf(f: File): List<Pair<Bitmap, Strona>> = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY).use { pd ->
            PdfRenderer(pd).use { r ->
                require(r.pageCount in 1..40)
                (0 until r.pageCount).map { i -> r.openPage(i).use { p ->
                    val w = 1440; val h = (w.toLong() * p.height / p.width).toInt().coerceIn(400, 4000); val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.eraseColor(Color.WHITE)
                    p.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT); b to Strona("", p.width.toFloat(), p.height.toFloat())
                } }
            }
        }
        fun szara(b: Bitmap): Szara {
            val w = 1440; val h = (w.toLong() * b.height / b.width).toInt(); val m = if (b.width == w) b else Bitmap.createScaledBitmap(b, w, h, true); val o = ByteArray(m.width * m.height); val r = IntArray(m.width)
            for (y in 0 until m.height) { m.getPixels(r, 0, m.width, 0, y, m.width, 1); for (x in 0 until m.width) { val c = r[x]; o[y * m.width + x] = (255 - (Color.red(c) * 3 + Color.green(c) * 6 + Color.blue(c)) / 10).toByte() } }
            return Szara(m.width, m.height, o)
        }
    }
}
