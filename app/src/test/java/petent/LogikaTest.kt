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
    @Test fun tlumaczenia() {
        val dane = probne(tmp); val u = Jezyk("uk", dane.tlumaczenia("uk")); val e = Jezyk("en", dane.tlumaczenia("en")); val n = Jezyk("de", dane.tlumaczenia("de")); val pl = Jezyk("pl", emptyMap())
        assertEquals("Dokumenty", pl.tlumacz("Dokumenty")); assertEquals("Documents", e.tlumacz("Dokumenty")); assertEquals("Coś, czego nie ma w słowniku 12", e.tlumacz("Coś, czego nie ma w słowniku 12"))
        assertEquals("NIP ma 10 cyfr, tu jest 7.".filter { it.isDigit() }, u.tlumacz("NIP ma 10 cyfr, tu jest 7.").filter { it.isDigit() })
        assertEquals("5 November 2026", e.tlumacz("5 listopada 2026")); assertEquals("5. November 2026", n.tlumacz("5 listopada 2026")); assertTrue(u.tlumacz("Obowiązuje od 5 listopada 2026").endsWith("5 листопада 2026"))
        assertEquals("Changed wording of the field “Surname” (item 7)", e.tlumacz("Zmieniony tekst rubryki „Nazwisko” (poz. 7)")); assertTrue(e.tlumacz("Zabierz: dowód osobisty").startsWith("Take: "))
        assertTrue(e.tlumacz("PIT-37: znowu aktualny").endsWith(": up to date again")); assertEquals("a\nDocuments", e.tlumacz("a\nDokumenty"))
        // Każdy tekst dokumentów i spraw ma tłumaczenie, bez resztek znaczników.
        val T = (dane.indeks.dokumenty.map { dane.dokument(it.id) }.flatMap { d -> listOf(d.nazwa, d.krotko, d.kiedy, d.gdzie, d.uwaga, d.trybOpis) + d.przygotuj + d.pola.filter { it.typ != "urzad" }.flatMap { p -> listOf(p.t, p.o, p.p) + p.op.map { it.t } } } + dane.sprawy().flatMap { listOf(it.nazwa, it.kto, it.koszt, it.czas, it.termin, it.gdzie, it.osobiscie, it.onlineOpis, it.uwaga) + it.przygotuj }).filter { it.isNotBlank() }.distinct()
        for (j in listOf(u, e, n)) { val x = T.map { it to j.tlumacz(it) }; val zle = x.filter { (a, b) -> '#' in b && '#' !in a || '@' in b && '@' !in a || a.filter { it.isDigit() }.length > b.filter { it.isDigit() }.length }; assertTrue("${j.kod} ${zle.size} ${zle.take(5)}", zle.isEmpty()) }
        val bez = T.filter { it.length > 12 && u.tlumacz(it) == it }; assertTrue("${bez.size} ${bez.take(8)}", bez.size < 15); println("bez uk: $bez")
        assertNotNull(blad(pole("tekst"), "Шевченко")); assertNull(blad(pole("tekst"), "Shevchenko"))
    }
    @Test fun szukanie() { val d = probne(tmp); for (w in listOf("meldunek", "samochód", "urodzenie", "pojazd")) assertTrue(w, d.indeks.dokumenty.any { pasuje(temat(w), doSzukania("${it.nazwa} ${it.krotko} ${it.kategoria}")) } || d.sprawy().any { pasuje(temat(w), doSzukania("${it.nazwa} ${it.kto} ${it.kategoria}")) }) }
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
        val s = dane.sprawy(); assertTrue(s.size >= 50); s.forEach { x -> assertTrue(x.id, x.zrodlo.startsWith("https://") && x.koszt + x.gdzie + x.online != ""); assertTrue(x.id, x.dokumenty.all { it in ids }); assertTrue(x.id, x.urzad.isEmpty() || x.urzad in RODZAJE) }
        val u = dane.urzedy(); assertTrue(u.size > 6000); assertTrue(u.all { it.punkt != null && it.punkt!!.lat in 48.9..55.0 && it.punkt!!.lon in 14.0..24.3 })
    }

    /** Awaria usługi adresowej nie może zamknąć aplikacji. */
    @Test fun awariaUslugiAdresowej() = kotlinx.coroutines.runBlocking {
        val pytane = java.util.concurrent.atomic.AtomicInteger(); poOsiem((1..40).toList()) { pytane.incrementAndGet(); throw javax.net.ssl.SSLHandshakeException("x") }; assertEquals(8, pytane.get())
        val dobre = java.util.concurrent.atomic.AtomicInteger(); poOsiem((1..20).toList()) { if (it % 2 == 0) throw java.io.IOException("x"); dobre.incrementAndGet() }; assertEquals(10, dobre.get())
    }

    /** Pełna aktualizacja z podstawionego serwera, a potem uszkodzony plik: stare dane mają zostać. */
    @Test fun aktualizacja() {
        val kat = File(tmp, "proba"); val dane = probne(kat); val z = Zmiana("nowa1", "2027-01-01", "zmiana", cel = "pit-37", tytul = "PIT-37", tresc = "x")
        val zm = JSON.encodeToString(kotlinx.serialization.builtins.ListSerializer(Zmiana.serializer()), listOf(z) + dane.zmiany()).encodeToByteArray()
        val t = java.time.Instant.parse("2099-06-01T00:00:00Z"); fun indeks(data: String, suma: String) = JSON.encodeToString(Indeks.serializer(), dane.indeks.copy(sprawdzono = data, pliki = dane.indeks.pliki + ("zmiany.json" to Plik(suma, zm.size.toLong())))).encodeToByteArray()
        val dobry = indeks("2099-01-01T00:00:00+00:00", Dane.sha(zm))
        assertEquals(listOf(z), dane.aktualizuj(t) { p, _ -> if (p == "indeks.json") dobry else zm }); assertEquals("nowa1", dane.zmiany()[0].id); assertEquals("2099-01-01T00:00:00+00:00", probne(kat).indeks.sprawdzono)
        val zly = indeks("2099-02-01T00:00:00+00:00", "0".repeat(64)); assertThrows(IOException::class.java) { dane.aktualizuj(t) { p, _ -> if (p == "indeks.json") zly else zm } }
        assertEquals("2099-01-01T00:00:00+00:00", dane.indeks.sprawdzono); assertEquals("nowa1", dane.zmiany()[0].id)
        assertEquals(emptyList<Zmiana>(), dane.aktualizuj(t) { _, _ -> dobry })
    }

    /** Dane podstawione przez włamywacza albo popsute przez automat: aplikacja ma je odrzucić i dalej działać na starych. */
    @Test fun zlosliweDane() {
        val kat = File(tmp, "atak"); val dane = probne(kat); val stary = dane.indeks; val t = java.time.Instant.parse("2099-06-01T00:00:00Z")
        fun proba(data: String, zmien: Map<String, ByteArray> = emptyMap(), pliki: Map<String, Plik> = emptyMap()) {
            val ix = JSON.encodeToString(Indeks.serializer(), stary.copy(sprawdzono = data, pliki = stary.pliki + zmien.mapValues { Plik(Dane.sha(it.value), it.value.size.toLong()) } + pliki)).encodeToByteArray()
            assertThrows(Exception::class.java) { dane.aktualizuj(t) { p, _ -> if (p == "indeks.json") ix else zmien[p] ?: ByteArray(1) } }
            assertEquals(stary, dane.indeks); assertEquals(stary, probne(kat).indeks); assertTrue(dane.dokument("pit-37").pola.isNotEmpty())
        }
        val d = "2099-05-01T00:00:00Z"; val pit = File("../dane/dokumenty/pit-37.json").readText()
        proba("2199-01-01T00:00:00Z"); proba(d, mapOf("zmiany.json" to "to nie jest json".encodeToByteArray())); proba(d, mapOf("sprawy.json" to "[]".encodeToByteArray()))
        proba(d, mapOf("dokumenty/pit-37.json" to pit.replaceFirst("\"s\":0", "\"s\":99").also { assertFalse(it == pit) }.encodeToByteArray()))
        proba(d, pliki = mapOf("zmiany.json" to Plik("../../szkice/x", 10))); proba(d, pliki = mapOf("zmiany.json" to Plik("a".repeat(64), Long.MAX_VALUE)))
        assertThrows(Exception::class.java) { dane.aktualizuj(t) { _, _ -> ByteArray(2_000_000) { '['.code.toByte() } } }
        assertEquals(stary, dane.indeks)
    }
    @Test fun adresy() {
        val d = probne(tmp); listOf("https://www.gov.pl/x", "https://www.podatki.gov.pl/a?b=c", "https://www.zus.pl/", "https://www.abramow.pl").forEach { assertTrue(it, d.bezpiecznaStrona(it)) }
        listOf("https://gov.pl.oszust.com", "https://podatki-gov.pl", "https://www.gov.pl@oszust.com/", "https://oszust.com/www.gov.pl", "intent://x#Intent;end", "javascript:alert(1)", "file:///data", "https://oszust.com#.gov.pl", "https://oszust.com\\.gov.pl", "").forEach { assertFalse(it, d.bezpiecznaStrona(it)) }
        assertFalse(d.bezpiecznyMail("a@oszust.com")); assertFalse(d.bezpiecznyMail("a@www.gov.pl?bcc=b@oszust.com")); assertTrue(d.bezpiecznyMail("kancelaria@ms.gov.pl"))
        // Każdy link i e-mail z naszych własnych danych musi się otwierać.
        d.sprawy().forEach { s -> assertTrue(s.id, d.bezpiecznaStrona(s.zrodlo) && (s.online.isEmpty() || d.bezpiecznaStrona(s.online)) && (s.email?.adres.isNullOrEmpty() || d.bezpiecznyMail(s.email!!.adres))) }
        d.indeks.dokumenty.forEach { assertTrue(it.id, d.bezpiecznaStrona(d.dokument(it.id).strona)) }; assertEquals(emptyList<String>(), d.urzedy().map { it.www }.filter { it.isNotEmpty() && !d.bezpiecznaStrona(it) })
    }
    /** Urząd zmienił wzór: wpis idzie za nazwą rubryki, a nie za jej numerem. */
    @Test fun szkicPoZmianieWzoru() {
        val d = probne(tmp).dokument("pobyt-staly"); val a = pole("tekst").copy(id = "1", t = "Imię"); val b = a.copy(id = "2", t = "Nazwisko"); val c = a.copy(id = "3", t = "Miasto")
        val stary = d.copy(wersja = "1", pola = listOf(a, b, c)); val nowy = d.copy(wersja = "2", pola = listOf(b.copy(id = "1"), a.copy(id = "2"))); val x = Schowek.zOpisem(stary, mapOf("1" to "JAN", "2" to "KOWALSKI", "3" to "ŁÓDŹ"))
        assertEquals(mapOf("1" to "KOWALSKI", "2" to "JAN") to 1, Schowek.przenies(nowy, x)); assertEquals(mapOf("1" to "JAN", "2" to "KOWALSKI", "3" to "ŁÓDŹ") to -1, Schowek.przenies(stary, x)); assertEquals(emptyMap<String, String>(), Schowek.zOpisem(d, mapOf("1" to " ")))
    }

    /** Odpowiedzi skopiowane z usługi GUGiK 23.12.2026. */
    @Test fun liczenie() {
        val d = probne(tmp).dokument("faktura-vat"); var w = emptyMap<String, String>()
        fun wpisz(vararg x: Pair<String, String>) = x.forEach { (k, v) -> w = przelicz(d, w, k, v) }
        wpisz("il1" to "3 szt.", "ce1" to "19,99", "st1" to "23%", "il2" to "2,5 godz.", "ce2" to "100", "st2" to "8 %", "il3" to "1", "ce3" to "50", "st3" to "zw")
        assertEquals(listOf("59,97", "13,79", "73,76"), listOf(w["wn1"], w["kv1"], w["wb1"])); assertEquals("270,00", w["wb2"]); assertNull(w["kv3"]); assertEquals("50,00", w["wb3"])
        assertEquals(listOf("59,97", "250,00", "20,00", "50,00", null), listOf(w["sn23"], w["sn8"], w["sv8"], w["snzw"], w["sn5"])); assertEquals("393,76", w["razem"])
        wpisz("razem" to "390"); wpisz("ce1" to "20"); assertEquals("własna kwota zostaje", "390", w["razem"]); assertEquals("73,80", w["wb1"])
        wpisz("razem" to ""); wpisz("ce1" to "19,99"); assertEquals("393,76", w["razem"]); wpisz("il1" to ""); assertNull(w["wn1"])
        assertEquals("18,70", policz(Licz(listOf(listOf("zal", "st")), listOf(listOf("100"), listOf("st"))), mapOf("zal" to "100", "st" to "23")))
        for ((a, b) in listOf("1" to "jeden złoty 00/100", "0,05" to "zero złotych 05/100", "22" to "dwadzieścia dwa złote 00/100", "112,5" to "sto dwanaście złotych 50/100", "1 234,50" to "jeden tysiąc dwieście trzydzieści cztery złote 50/100", "5000" to "pięć tysięcy złotych 00/100", "2012001" to "dwa miliony dwanaście tysięcy jeden złotych 00/100")) assertEquals(b, slownie(liczba(a)!!))
    }
    @Test fun polozenia() {
        fun u(m: String, pow: String, a: String, k: String) = Urzad("us", "X", m, pow, m, a, k, "", "", "", Punkt(50.0, 21.0))
        val mielec = """{"type":"address","results":{"1":{"city":"Mielec","citypart":null,"street":"Żeromskiego","number":"26","code":"39-300","jednostka":"{Polska,podkarpackie,mielecki,Mielec}","x":"21.4393011538832","y":"50.2904751229626","accuracy":"1","id":1},"2":{"city":"Mielec","street":"Żurawskiego","number":"26","code":"39-300","jednostka":"{Polska,podkarpackie,mielecki,Mielec}","x":"21.46","y":"50.27","accuracy":"0.571429","id":2}}}"""
        val a = u("Mielec", "mielecki", "ul. Żeromskiego 26", "39-300"); assertEquals(Punkt(50.2904751229626, 21.4393011538832), Polozenia.wybierz(mielec, a)); assertNull(Polozenia.wybierz(mielec, u("Mielno", "mielecki", "x", "39-300")))
        assertNull(Polozenia.wybierz(mielec, u("Mielec", "inny", "x", "00-001"))); assertNull(Polozenia.wybierz("""{"type":"address","results":null}""", a))
        assertEquals(listOf("Warszawa, al. Jana Pawła II 13/15", "Warszawa, al. Jana Pawła II 13", "Warszawa, Jana Pawła II 13"), Polozenia.zapytania(u("Warszawa", "Warszawa", "al. Jana Pawła II 13/15", ""))); assertEquals(listOf("Kraków, Wielopole 17a", "Kraków, Wielopole 17"), Polozenia.zapytania(u("Kraków", "Kraków", "ul. Wielopole 17a", "")))
        assertEquals(emptyList<String>(), Polozenia.zapytania(u("X", "x", "", "")))
        val plik = File(tmp, "adresy.json"); var pytan = 0; val p = Polozenia(plik) { q -> pytan++; assertTrue(q, q.endsWith("address=Mielec%2C%20%C5%BBeromskiego%2026")); mielec }
        assertEquals(Punkt(50.0, 21.0), p.punkt(a)); assertTrue(p.ustal(a)); assertFalse(p.ustal(a)); assertEquals(1, pytan); p.zapisz(); assertEquals(50.2904751229626, Polozenia(plik) { error("bez sieci") }.punkt(a)!!.lat, 1e-9)
        assertThrows(IOException::class.java) { Polozenia(File(tmp, "b.json")) { throw IOException() }.ustal(a) }
        assertEquals(252.0, odleglosc(Punkt(52.2298, 21.0118), Punkt(50.0614, 19.9366)), 2.0); assertEquals("350 m w linii prostej", odlegloscPl(.352, true)); assertEquals("2,3 km w linii prostej", odlegloscPl(2.31, true)); assertEquals("około 12 km w linii prostej", odlegloscPl(12.2, false))
    }

    @Test fun schowekSzyfruje() {
        val s = Schowek(tmp, tmp) { SecretKeySpec(ByteArray(32) { 7 }, "AES") }; s.zapisz("pit-37", mapOf("1" to "44051401359", "2" to "")); assertEquals(mapOf("1" to "44051401359"), s.wczytaj("pit-37"))
        assertFalse(File(tmp, "szkice/pit-37.dane").readBytes().decodeToString().contains("44051401359")); assertEquals(listOf("pit-37"), s.zaczete()); s.usunWszystko(); assertEquals(emptyMap<String, String>(), s.wczytaj("pit-37"))
    }
}

/** Prawdziwe dane z repozytorium, te same, które trafiają do APK. */
fun probne(kat: File) = Dane(kat) { File("../dane/$it").readBytes() }
