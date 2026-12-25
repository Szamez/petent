package petent

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Dane aplikacji: komplet z APK plus nowsze pliki z sieci. Każdy plik leży pod swoją sumą SHA-256,
 * a nowy indeks zapisujemy na końcu, więc przerwane pobieranie niczego nie psuje.
 */
class Dane(private val katalog: File, private val siec: (String, Long) -> ByteArray = ::zSieci, val druki: Druki? = null, private val zAssets: (String) -> ByteArray) {
    constructor(ctx: Context) : this(File(ctx.filesDir, "dane"), druki = Druki(File(ctx.filesDir, "druki")), zAssets = { p -> ctx.assets.open("dane/$p").use { it.readBytes() } })
    private val plikIndeksu = File(katalog, "indeks.json")
    private val OBRAZ = Regex("dokumenty/(.+)-\\d+-[0-9a-f]{8}\\.webp")
    private val wbudowany: Indeks by lazy { JSON.decodeFromString(zAssets("indeks.json").decodeToString()) }
    @Volatile var indeks: Indeks = wczytajIndeks(); private set
    // Stare pliki usuwamy dopiero przy starcie, bo otwarty formularz może jeszcze z nich korzystać.
    init { val potrzebne = indeks.pliki.values.map { it.suma }.toSet() + plikIndeksu.name; katalog.listFiles()?.filter { it.name !in potrzebne }?.forEach { it.delete() } }

    private fun wczytajIndeks(): Indeks = try {
        val z = JSON.decodeFromString<Indeks>(plikIndeksu.readText())
        // Po aktualizacji APK wbudowane dane mogą być nowsze niż pobrane.
        if (chwila(z.sprawdzono) >= chwila(wbudowany.sprawdzono) && z.pliki.all { (p, x) -> mam(p, x) || doPobrania(p, z) }) z else wbudowany
    } catch (_: Exception) { wbudowany }

    private fun bajty(p: String, ix: Indeks = indeks): ByteArray {
        val x = ix.pliki[p] ?: throw IOException("Brak pliku $p"); val f = File(katalog, x.suma)
        return if (f.exists()) f.readBytes() else if (mam(p, x)) zAssets(p) else pobierz(p, x, siec)
    }
    /** Pobiera i sprawdza plik; do katalogu trafia dopiero cały i z dobrą sumą. */
    private fun pobierz(p: String, x: Plik, skad: (String, Long) -> ByteArray): ByteArray {
        val b = skad(p, x.rozmiar); if (sha(b) != x.suma) throw IOException("Plik $p jest uszkodzony")
        katalog.mkdirs(); File.createTempFile(x.suma, ".tmp", katalog).apply { writeBytes(b); if (!renameTo(File(katalog, x.suma))) { delete(); throw IOException("Brak miejsca w telefonie") } }
        return b
    }
    private fun mam(p: String, x: Plik) = File(katalog, x.suma).exists() || wbudowany.pliki[p]?.suma == x.suma && !doPobrania(p, wbudowany)
    /** Obraz rzadszego druku, który czeka w sieci, aż ktoś ten druk otworzy. */
    private fun doPobrania(p: String, ix: Indeks) = OBRAZ.matchEntire(p)?.let { it.groupValues[1] in ix.zSieci } ?: false
    /** Ściąga wszystkie strony naraz, żeby zaczęty druk dało się skończyć bez internetu. */
    fun pobierzStrony(d: Dokument, ix: Indeks) = d.strony.forEach { if (!it.plik.startsWith(Druki.ZNAK)) bajty("dokumenty/${it.plik}", ix) }
    fun zAutomatu(id: String, ix: Indeks = indeks): Dokument = JSON.decodeFromString(bajty("dokumenty/$id.json", ix).decodeToString())
    fun dokument(id: String, ix: Indeks = indeks): Dokument = zAutomatu(id, ix).let { druki?.podmien(it) ?: it }
    fun sprawy(ix: Indeks = indeks): List<Sprawa> = JSON.decodeFromString(bajty("sprawy.json", ix).decodeToString())
    fun tlumaczenia(kod: String, ix: Indeks = indeks): Map<String, String> = JSON.decodeFromString(bajty("jezyki/$kod.json", ix).decodeToString())
    fun zmiany(ix: Indeks = indeks): List<Zmiana> = (druki?.spis?.zmiany.orEmpty() + zAutomatuZmiany(ix)).sortedByDescending { it.data }
    private fun zAutomatuZmiany(ix: Indeks): List<Zmiana> = JSON.decodeFromString(bajty("zmiany.json", ix).decodeToString())
    fun urzedy(ix: Indeks = indeks): List<Urzad> = JSON.decodeFromString<JsonArray>(bajty("urzedy.json", ix).decodeToString()).map { w -> w.jsonArray.map { it.jsonPrimitive.content }.let { Urzad(it[0], it[1], it[2], it[3], it[4], it[5], it[6], it[7], it[8], it[9], if (it.size > 11) Punkt(it[10].toDouble(), it[11].toDouble()) else null, it.size > 12) } }
    fun obraz(plik: String, ix: Indeks = indeks): Bitmap = (druki?.obraz(plik) ?: bajty("dokumenty/$plik", ix)).let { BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }) } ?: throw IOException("Uszkodzony obraz $plik")

    /** Ile pełnych dni minęło od ostatniego sprawdzenia źródeł przez automat. */
    fun dniOdSprawdzenia(teraz: Instant = Instant.now()): Long = try { ChronoUnit.DAYS.between(chwila(indeks.sprawdzono), teraz) } catch (_: Exception) { 999 }

    /** Strony spoza gov.pl otwieramy tylko wtedy, gdy były już w podpisanym APK. Podmienione dane nie wyślą więc nikogo na fałszywą stronę. */
    private val znaneAdresy: Set<String> by lazy { (urzedy(wbudowany).map { it.www } + sprawy(wbudowany).flatMap { listOf(it.zrodlo, it.online, "https://" + it.email?.adres?.substringAfter('@')) }).mapNotNull(::host).toSet() }
    fun bezpiecznaStrona(adres: String): Boolean = host(adres)?.let { it == "gov.pl" || it.endsWith(".gov.pl") || it in znaneAdresy } ?: false
    fun bezpiecznyMail(adres: String): Boolean = Regex("[A-Za-z0-9._-]+@[A-Za-z0-9.-]+").matches(adres) && bezpiecznaStrona("https://" + adres.substringAfter('@'))

    /** Czy nowe dane da się odczytać w całości. Bez tego jeden zły plik zamykałby aplikację przy każdym starcie. */
    private fun sprawdz(ix: Indeks) {
        require(ix.dokumenty.isNotEmpty() && ix.dokumenty.map { it.id }.toSet().size == ix.dokumenty.size) { "Zły indeks" }
        for (i in ix.dokumenty) {
            i.stan(); val d = zAutomatu(i.id, ix); require(d.id == i.id && d.strony.isNotEmpty() && d.pola.map { it.id }.toSet().size == d.pola.size) { "Zły dokument ${i.id}" }
            for (s in d.strony) require("dokumenty/${s.plik}" in ix.pliki && s.w in 100f..3000f && s.h in 100f..3000f) { "Zła strona ${s.plik}" }
            for (p in d.pola) require(p.s in d.strony.indices && p.k.all { it.size >= 2 }) { "Zła rubryka ${p.id}" }
        }
        require(sprawy(ix).isNotEmpty() && urzedy(ix).isNotEmpty()) { "Brak spraw albo urzędów" }; zmiany(ix)
        for (j in JEZYKI.keys - "pl") if ("jezyki/$j.json" in ix.pliki) tlumaczenia(j, ix)
    }

    /** Pobiera nowsze dane. Zwraca nowe komunikaty; wyjątek oznacza, że zostają dotychczasowe dane. */
    @Synchronized fun aktualizuj(teraz: Instant = Instant.now(), pobierz: (String, Long) -> ByteArray = siec): List<Zmiana> {
        val surowy = pobierz("indeks.json", 2_000_000); val nowy = JSON.decodeFromString<Indeks>(surowy.decodeToString())
        if (nowy.format !in 1..2) throw IOException("Te dane wymagają nowszej wersji aplikacji")
        val kiedy = chwila(nowy.sprawdzono); if (kiedy <= chwila(indeks.sprawdzono)) return emptyList()
        // Data z przyszłości zablokowałaby wszystkie następne aktualizacje.
        if (kiedy > teraz.plus(2, ChronoUnit.DAYS)) throw IOException("Zła data danych")
        if (nowy.pliki.size > 9000 || nowy.pliki.values.any { it.rozmiar !in 1..20_000_000L } || nowy.pliki.values.sumOf { it.rozmiar } > 900_000_000L) throw IOException("Za duże dane")
        katalog.mkdirs(); val znane = zmiany().map { it.id }.toSet()
        for ((p, x) in nowy.pliki) {
            require(Regex("[0-9a-f]{64}").matches(x.suma)) { "Zła suma" }
            if (mam(p, x) || doPobrania(p, nowy)) continue
            pobierz(p, x, pobierz)
        }
        sprawdz(nowy)
        File(katalog, "indeks.tmp").apply { writeBytes(surowy); if (!renameTo(plikIndeksu)) throw IOException("Brak miejsca w telefonie") }
        indeks = nowy
        return zmiany().filter { it.id !in znane }
    }

    companion object {
        private fun host(adres: String): String? = try { java.net.URI(adres.trim()).takeIf { (it.scheme == "https" || it.scheme == "http") && it.userInfo == null }?.host?.lowercase() } catch (_: Exception) { null }
        val ADRESY = listOf("https://raw.githubusercontent.com/Szamez/petent/main/dane/", "https://szamez.github.io/petent/dane/")
        fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        fun zSieci(p: String, max: Long): ByteArray {
            var blad: IOException? = null
            for (a in ADRESY) try { return zAdresu(a + p, max) } catch (e: IOException) { blad = e }
            throw blad!!
        }
        fun zAdresu(adres: String, max: Long): ByteArray {
            val c = URL(adres).openConnection() as HttpURLConnection
            c.connectTimeout = 15_000; c.readTimeout = 30_000; c.instanceFollowRedirects = false; c.setRequestProperty("Cache-Control", "no-cache")
            try {
                if (c.responseCode != 200) throw IOException("Serwer odpowiedział ${c.responseCode}")
                val b = c.inputStream.use { it.readNBytesCompat(max + 1) }
                if (b.size > max) throw IOException("Za duża odpowiedź")
                return b
            } finally { c.disconnect() }
        }
        private fun java.io.InputStream.readNBytesCompat(n: Long): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(16384); while (o.size() < n) { val r = read(b, 0, minOf(b.size.toLong(), n - o.size()).toInt()); if (r < 0) break; o.write(b, 0, r) }; return o.toByteArray() }
    }
}

/** Instant.parse nie rozumie przesunięcia +00:00 na starszych Androidach (sprawdzone na 8.0). */
fun chwila(s: String): Instant = java.time.OffsetDateTime.parse(s).toInstant()

/** Czy tego wzoru można dziś używać. */
enum class Stan { AKTUALNY, NIEAKTUALNY, PRZYSZLY, WYGASL }
fun DokInfo.stan(dzis: LocalDate = LocalDate.now()): Stan = when {
    nieaktualny.isNotEmpty() -> Stan.NIEAKTUALNY
    waznyDo.isNotEmpty() && dzis > LocalDate.parse(waznyDo) -> Stan.WYGASL
    waznyOd.isNotEmpty() && dzis < LocalDate.parse(waznyOd) -> Stan.PRZYSZLY
    else -> Stan.AKTUALNY
}
/** Stary wzór widać jeszcze miesiąc po ostatnim dniu ważności, z ostrzeżeniem. Potem znika sam. */
fun DokInfo.znika(): LocalDate? = waznyDo.takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it).plusMonths(1) }
fun DokInfo.zniknal(dzis: LocalDate = LocalDate.now()) = znika()?.let { dzis > it } ?: false
