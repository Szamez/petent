package petent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.time.LocalDate
import javax.crypto.spec.SecretKeySpec

class LogikaTest {
    private val tmp = java.nio.file.Files.createTempDirectory("petent").toFile()
    private fun pole(typ: String, k: Int = 0) = Pole("a", 0, 0f, 0f, .5f, .1f, "T", "O", typ = typ, k = List(k) { listOf(it * .05f, .05f) })

    @Test fun numery() {
        assertTrue(peselOk("44051401359")); assertFalse(peselOk("44051401358")); assertTrue(nipOk("5260001246")); assertFalse(nipOk("5260001247"))
        assertTrue(regonOk("012100784")); assertFalse(regonOk("012100785")); assertTrue(kontoOk("61109010140000071219812874")); assertFalse(kontoOk("61109010140000071219812875"))
        assertTrue(dataOk("29022024")); assertFalse(dataOk("29022023")); assertFalse(dataOk("31042024"))
    }
    @Test fun wpisywanie() {
        assertEquals("30-001", oczysc(pole("kod"), "30001")); assertEquals("1234,56", oczysc(pole("kwota"), "1 234.567")); assertEquals("61109010140000071219812874", oczysc(pole("konto"), "PL61 1090 1014 0000 0712 1981 2874"))
        assertEquals("30001", znakiDoKratek(pole("kod", 5), "30-001")); assertEquals("30-001", znakiDoKratek(pole("kod", 6), "30-001"))
        assertNull(blad(pole("pesel"), "")); assertNotNull(blad(pole("pesel"), "123")); assertNotNull(blad(pole("tel", 9), "+48 600 700 800"))
    }
    @Test fun stany() {
        val d = DokInfo("a", "A", "k", "x"); assertEquals(Stan.AKTUALNY, d.stan()); assertEquals(Stan.NIEAKTUALNY, d.copy(nieaktualny = "2026-12-01").stan())
        val t = LocalDate.of(2027, 1, 18); assertEquals(Stan.WYGASL, d.copy(waznyDo = "2027-01-17").stan(t)); assertEquals(Stan.AKTUALNY, d.copy(waznyDo = "2027-01-17").stan(t.minusDays(1)))
        assertEquals(Stan.PRZYSZLY, d.copy(waznyOd = "2027-01-18").stan(t.minusDays(1))); assertEquals(Stan.AKTUALNY, d.copy(waznyOd = "2027-01-18").stan(t))
    }
    @Test fun wszystkieDaneDajaSieOdczytac() {
        val dane = probne(tmp); assertTrue(dane.indeks.dokumenty.size >= 30); val ids = dane.indeks.dokumenty.map { it.id }.toSet()
        dane.indeks.dokumenty.forEach { i ->
            val d = dane.dokument(i.id); assertEquals(d.pola.size, d.pola.map { it.id }.toSet().size); d.strony.forEach { assertTrue(it.plik, dane.indeks.pliki.containsKey("dokumenty/${it.plik}")) }
            d.pola.forEach { p -> assertTrue("${d.id} ${p.id}", p.s in d.strony.indices && p.t.isNotBlank() && p.o.isNotBlank()); if (p.typ == "opcje" || p.typ == "skresl") assertTrue("${d.id} ${p.id}", p.op.isNotEmpty()) }
        }
        val s = dane.sprawy(); assertTrue(s.size >= 50); s.forEach { x -> assertTrue(x.id, x.zrodlo.startsWith("https://") && x.koszt + x.gdzie + x.online != ""); assertTrue(x.id, x.dokumenty.all { it in ids }); assertTrue(x.id, x.urzad.isEmpty() || x.urzad in RODZAJE || x.urzad == "nfz") }
        assertTrue(dane.urzedy().size > 6000)
    }

    /** Pełna aktualizacja z podstawionego serwera, a potem uszkodzony plik: stare dane mają zostać. */
    @Test fun aktualizacja() {
        val kat = File(tmp, "proba"); val dane = probne(kat); val z = Zmiana("nowa1", "2027-01-01", "zmiana", cel = "pit-37", tytul = "PIT-37", tresc = "x")
        val zm = JSON.encodeToString(kotlinx.serialization.builtins.ListSerializer(Zmiana.serializer()), listOf(z) + dane.zmiany()).encodeToByteArray()
        fun indeks(data: String, suma: String) = JSON.encodeToString(Indeks.serializer(), dane.indeks.copy(sprawdzono = data, pliki = dane.indeks.pliki + ("zmiany.json" to Plik(suma, zm.size.toLong())))).encodeToByteArray()
        val dobry = indeks("2099-01-01T00:00:00+00:00", Dane.sha(zm))
        assertEquals(listOf(z), dane.aktualizuj { p, _ -> if (p == "indeks.json") dobry else zm }); assertEquals("nowa1", dane.zmiany()[0].id); assertEquals("2099-01-01T00:00:00+00:00", probne(kat).indeks.sprawdzono)
        val zly = indeks("2099-02-01T00:00:00+00:00", "0".repeat(64)); assertThrows(IOException::class.java) { dane.aktualizuj { p, _ -> if (p == "indeks.json") zly else zm } }
        assertEquals("2099-01-01T00:00:00+00:00", dane.indeks.sprawdzono); assertEquals("nowa1", dane.zmiany()[0].id)
        assertEquals(emptyList<Zmiana>(), dane.aktualizuj { _, _ -> dobry })
    }

    @Test fun schowekSzyfruje() {
        val s = Schowek(tmp, tmp) { SecretKeySpec(ByteArray(32) { 7 }, "AES") }; s.zapisz("pit-37", mapOf("1" to "44051401359", "2" to "")); assertEquals(mapOf("1" to "44051401359"), s.wczytaj("pit-37"))
        assertFalse(File(tmp, "szkice/pit-37.dane").readBytes().decodeToString().contains("44051401359")); assertEquals(listOf("pit-37"), s.zaczete()); s.usunWszystko(); assertEquals(emptyMap<String, String>(), s.wczytaj("pit-37"))
    }
}

/** Prawdziwe dane z repozytorium, te same, które trafiają do APK. */
fun probne(kat: File) = Dane(kat) { File("../dane/$it").readBytes() }
