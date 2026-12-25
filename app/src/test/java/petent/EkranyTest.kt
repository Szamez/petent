package petent

import android.graphics.Bitmap
import android.graphics.Canvas
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import javax.crypto.spec.SecretKeySpec

/** Obrazy ekranów i wypełnionych stron do obejrzenia (./gradlew recordPaparazziDebug). */
class EkranyTest {
    @get:Rule val p = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false), theme = "android:Theme.Material.Light.NoActionBar")
    private val tmp = Files.createTempDirectory("petent").toFile()
    private fun magazyn(szkice: Boolean = false) = Schowek(tmp, tmp) { SecretKeySpec(ByteArray(32) { 7 }, "AES") }.let { s -> if (szkice) s.zapisz("pobyt-staly", mapOf("nazwisko" to "Kowalski", "imię imiona" to "Jan", "numer pesel" to "44051401358")); Magazyn(probne(tmp), s, Polozenia(File(tmp, "adresy.json")) { "{}" }) }
    private fun ekran(n: String, start: List<String> = emptyList(), z: Zakladka = Zakladka.SPRAWY, ciemny: Boolean = false, szkice: Boolean = false) {
        if (ciemny) p.unsafeUpdateConfig(DeviceConfig.PIXEL_5.copy(softButtons = false, nightMode = NightMode.NIGHT))
        val m = magazyn(szkice); p.snapshot(n) { Z { MotywPetent(ciemny) { Petent(m, start = start, poczatkowa = z, sprawdzaj = false) } } }
    }
    @Test fun glowny() = ekran("glowny")
    private fun wJezyku(j: String, co: () -> Unit) { Jezyk.ustaw(probne(tmp), j); try { co() } finally { Jezyk.ustaw(probne(tmp), "pl") } }
    @Test fun ukrGlowny() = wJezyku("uk") { ekran("uk-glowny") }
    @Test fun ukrDokument() = wJezyku("uk") { ekran("uk-dokument", listOf("dok:pobyt-staly")) }
    @Test fun ukrSprawa() = wJezyku("uk") { ekran("uk-sprawa", listOf("sprawa:zameldowanie")) }
    @Test fun rosSprawy() = wJezyku("ru") { ekran("ru-sprawy", z = Zakladka.SPRAWY) }
    @Test fun niemKategoria() = wJezyku("de") { ekran("de-kategoria", listOf("kat:Meldunek i dowód")) }
    @Test fun niemRubryka() = wJezyku("de") { val m = magazyn(true); val d = m.dane.dokument("pit-37"); p.snapshot("de-rubryka") { MotywPetent(false) { androidx.compose.material3.Surface { Rubryka(d, d.pola.first { it.id == "52" }, "12345,6", null, {}, {}, {}, {}, {}) } } } }
    @Test fun angOAplikacji() = wJezyku("en") { ekran("en-o-aplikacji", listOf("o:")) }
    @Test fun glownyCiemny() = ekran("glowny-ciemny", ciemny = true, szkice = true)
    @Test fun kategoria() = ekran("kategoria", listOf("kat:Meldunek i dowód"))
    @Test fun dokument() = ekran("dokument", listOf("dok:pit-37"))
    @Test fun dokumentOnline() = ekran("dokument-online", listOf("dok:ceidg-1"))
    @Test fun formularz() = ekran("formularz", listOf("druk:pobyt-staly"), szkice = true)
    @Test fun dokumenty() = ekran("dokumenty", z = Zakladka.DOKUMENTY, szkice = true)
    @Test fun sprawa() = ekran("sprawa", listOf("sprawa:zameldowanie"))
    @Test fun mobywatel() = ekran("mobywatel", listOf("sprawa:zastrzez-pesel"))
    @Test fun urzedy() = ekran("urzedy", z = Zakladka.URZEDY)
    @Test fun kartaUrzedu() = p.snapshot("karta-urzedu") { Z { MotywPetent(false) { KartaUrzedu(Urzad("us", "Urząd Skarbowy Kraków-Stare Miasto", "Kraków", "Kraków", "Kraków", "ul. Krowoderskich Zuchów 2", "31-272", "122618200", "https://www.gov.pl", ""), "2,3 km w linii prostej", 0, 10, {}, {}, {}) } } }
    @Test fun powiadomienia() = ekran("powiadomienia", z = Zakladka.POWIADOMIENIA)
    @Test fun oAplikacji() = ekran("o-aplikacji", listOf("o:"))
    @Test fun gotowe() { val m = magazyn(true); val d = m.dane.dokument("pobyt-staly"); p.snapshot("gotowe") { Z { MotywPetent(false) { EkranGotowe(m, d, m.dane.indeks, m.schowek.wczytaj("pobyt-staly"), null, {}, {}) {} } } } }
    @Test fun rubrykaInnyDruk() { val m = magazyn(); val d = m.dane.dokument("wzza"); val x = d.pola.first { q -> m.zNim(d).any { wymienia("${q.t} ${q.o}", it) } }; p.snapshot("rubryka-inny-druk") { MotywPetent(false) { androidx.compose.material3.Surface { Rubryka(d, x, "", null, {}, {}, {}, {}, {}, m.zNim(d)) } } } }
    @Test fun rubryka() { val m = magazyn(true); val d = m.dane.dokument("pit-37"); p.snapshot("rubryka") { MotywPetent(false) { androidx.compose.material3.Surface { Rubryka(d, d.pola.first { it.id == "52" }, "12345,6", null, {}, {}, {}, {}, {}) } } } }

    @Test fun kadrMaDobryRozmiar() { val b = wytnij(Bitmap.createBitmap(3000, 2000, Bitmap.Config.ARGB_8888), 1f, 0f, 0f); assertEquals(826, b.width); assertEquals(1062, b.height) }

    /** Wzorcowe wypełnienie rubryk (z druków dociąganych z sieci co dwunasty), żeby obejrzeć, czy tekst trafia we właściwe miejsca. */
    @Test fun wypelnione() {
        val foto = Bitmap.createBitmap(826, 1062, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF88AACC.toInt()) }; val d = probne(tmp); val kat = File("build/strony").apply { deleteRecursively(); mkdirs() }
        d.indeks.dokumenty.filterIndexed { i, it -> !it.zSieci || i % 12 == 0 }.map { d.dokument(it.id) }.forEach { x ->
            x.strony.forEachIndexed { i, s ->
                if (x.pola.none { it.s == i }) return@forEachIndexed
                val W = 1100; val H = (W * s.h / s.w).toInt(); val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val c = Canvas(b)
                val tlo = d.obraz(s.plik); c.drawBitmap(tlo, null, android.graphics.Rect(0, 0, W, H), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)); val pioro = Pioro(c, W.toFloat(), H.toFloat(), W / s.w)
                x.pola.filter { it.s == i }.forEach { pioro.pole(it, przyklad(it), foto) }
                FileOutputStream(File(kat, "${x.id}-${i + 1}.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; tlo.recycle(); b.recycle(); if (i == 0) System.gc()
            }
        }
    }
    private fun przyklad(p: Pole) = when (p.typ) {
        "pesel", "peselnip" -> "44051401359"; "nip" -> "5260001246"; "regon" -> "012100784"; "krs" -> "0000123456"; "konto" -> "61109010140000071219812874"; "data" -> "07031988"; "rok" -> "2026"; "kwota" -> "12345,67"; "liczba" -> "12"; "kod" -> "30-001"; "tel" -> "600700800"
        "email" -> "jan.kowalski@example.com"; "ptak" -> "x"; "opcje", "skresl" -> "0"; "foto" -> "x"; "podpis", "urzad" -> ""
        else -> { val t = p.t.lowercase(); val s = when { "nazwisk" in t && "imi" in t -> "Jan Kowalski-Żółciński"; "nazwisk" in t -> "Kowalski-Żółciński"; "imi" in t -> "Jan Paweł"; "ulica" in t -> "Świętokrzyska"; "numer" in t || "nr " in t -> "12A"; "miejscow" in t -> "Kraków"; "wojew" in t -> "Małopolskie"; "kraj" in t || "państw" in t -> "Polska"; else -> "Przykładowy wpis użytkownika" }; if (p.k.isNotEmpty()) s.take(p.k.size) else s }
    }
}

/** Rejestr wyników, którego w obrazach testowych nie dostarcza aktywność. */
@androidx.compose.runtime.Composable private fun Z(t: @androidx.compose.runtime.Composable () -> Unit) = androidx.compose.runtime.CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides object : androidx.activity.result.ActivityResultRegistryOwner {
    override val activityResultRegistry = object : androidx.activity.result.ActivityResultRegistry() { override fun <I, O> onLaunch(requestCode: Int, contract: androidx.activity.result.contract.ActivityResultContract<I, O>, input: I, options: androidx.core.app.ActivityOptionsCompat?) = Unit }
}, content = t)
