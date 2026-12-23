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
class Dane(private val katalog: File, private val zAssets: (String) -> ByteArray) {
    constructor(ctx: Context) : this(File(ctx.filesDir, "dane"), { p -> ctx.assets.open("dane/$p").use { it.readBytes() } })
    private val plikIndeksu = File(katalog, "indeks.json")
    private val wbudowany: Indeks by lazy { JSON.decodeFromString(zAssets("indeks.json").decodeToString()) }
    @Volatile var indeks: Indeks = wczytajIndeks(); private set

    private fun wczytajIndeks(): Indeks = try {
        val z = JSON.decodeFromString<Indeks>(plikIndeksu.readText())
        // Po aktualizacji APK wbudowane dane mogą być nowsze niż pobrane.
        if (Instant.parse(z.sprawdzono) >= Instant.parse(wbudowany.sprawdzono)) z else wbudowany
    } catch (_: Exception) { wbudowany }

    private fun bajty(p: String): ByteArray {
        val suma = indeks.pliki[p]?.suma ?: throw IOException("Brak pliku $p")
        val f = File(katalog, suma)
        return if (f.exists()) f.readBytes() else zAssets(p)
    }
    fun dokument(id: String): Dokument = JSON.decodeFromString(bajty("dokumenty/$id.json").decodeToString())
    fun sprawy(): List<Sprawa> = JSON.decodeFromString(bajty("sprawy.json").decodeToString())
    fun zmiany(): List<Zmiana> = JSON.decodeFromString(bajty("zmiany.json").decodeToString())
    fun urzedy(): List<Urzad> = JSON.decodeFromString<JsonArray>(bajty("urzedy.json").decodeToString()).map { w -> w.jsonArray.map { it.jsonPrimitive.content }.let { Urzad(it[0], it[1], it[2], it[3], it[4], it[5], it[6], it[7], it[8], it[9]) } }
    fun obraz(plik: String): Bitmap = bajty("dokumenty/$plik").let { BitmapFactory.decodeByteArray(it, 0, it.size, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }) } ?: throw IOException("Uszkodzony obraz $plik")

    /** Ile pełnych dni minęło od ostatniego sprawdzenia źródeł przez automat. */
    fun dniOdSprawdzenia(teraz: Instant = Instant.now()): Long = try { ChronoUnit.DAYS.between(Instant.parse(indeks.sprawdzono), teraz) } catch (_: Exception) { 999 }

    /** Pobiera nowsze dane. Zwraca nowe komunikaty; wyjątek oznacza, że zostają dotychczasowe dane. */
    @Synchronized fun aktualizuj(pobierz: (String, Long) -> ByteArray = ::zSieci): List<Zmiana> {
        val surowy = pobierz("indeks.json", 2_000_000); val nowy = JSON.decodeFromString<Indeks>(surowy.decodeToString())
        if (nowy.format != 1) throw IOException("Te dane wymagają nowszej wersji aplikacji")
        if (Instant.parse(nowy.sprawdzono) <= Instant.parse(indeks.sprawdzono)) return emptyList()
        katalog.mkdirs(); val znane = zmiany().map { it.id }.toSet()
        for ((p, x) in nowy.pliki) {
            require(Regex("[0-9a-f]{64}").matches(x.suma)) { "Zła suma" }
            if (wbudowany.pliki[p]?.suma == x.suma || File(katalog, x.suma).exists()) continue
            val b = pobierz(p, x.rozmiar)
            if (sha(b) != x.suma) throw IOException("Plik $p jest uszkodzony")
            File(katalog, x.suma + ".tmp").apply { writeBytes(b); if (!renameTo(File(katalog, x.suma))) throw IOException("Brak miejsca w telefonie") }
        }
        File(katalog, "indeks.tmp").apply { writeBytes(surowy); if (!renameTo(plikIndeksu)) throw IOException("Brak miejsca w telefonie") }
        indeks = nowy
        val potrzebne = nowy.pliki.values.map { it.suma }.toSet() + plikIndeksu.name
        katalog.listFiles()?.filter { it.name !in potrzebne }?.forEach { it.delete() }
        return zmiany().filter { it.id !in znane }
    }

    companion object {
        val ADRESY = listOf("https://raw.githubusercontent.com/Szamez/petent/main/dane/", "https://szamez.github.io/petent/dane/")
        fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
        fun zSieci(p: String, max: Long): ByteArray {
            var blad: IOException? = null
            for (a in ADRESY) try {
                val c = URL(a + p).openConnection() as HttpURLConnection
                c.connectTimeout = 15_000; c.readTimeout = 30_000; c.setRequestProperty("Cache-Control", "no-cache")
                try {
                    if (c.responseCode != 200) throw IOException("Serwer odpowiedział ${c.responseCode}")
                    val b = c.inputStream.use { it.readNBytesCompat(max + 1) }
                    if (b.size > max) throw IOException("Za duży plik $p")
                    return b
                } finally { c.disconnect() }
            } catch (e: IOException) { blad = e }
            throw blad!!
        }
        private fun java.io.InputStream.readNBytesCompat(n: Long): ByteArray { val o = java.io.ByteArrayOutputStream(); val b = ByteArray(16384); while (o.size() < n) { val r = read(b, 0, minOf(b.size.toLong(), n - o.size()).toInt()); if (r < 0) break; o.write(b, 0, r) }; return o.toByteArray() }
    }
}

/** Czy tego wzoru można dziś używać. */
enum class Stan { AKTUALNY, NIEAKTUALNY, PRZYSZLY, WYGASL }
fun DokInfo.stan(dzis: LocalDate = LocalDate.now()): Stan = when {
    nieaktualny.isNotEmpty() -> Stan.NIEAKTUALNY
    waznyDo.isNotEmpty() && dzis > LocalDate.parse(waznyDo) -> Stan.WYGASL
    waznyOd.isNotEmpty() && dzis < LocalDate.parse(waznyOd) -> Stan.PRZYSZLY
    else -> Stan.AKTUALNY
}
