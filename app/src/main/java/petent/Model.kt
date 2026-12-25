package petent

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive

val JSON = Json { ignoreUnknownKeys = true; coerceInputValues = true }

@Serializable data class Prost(val x: Float, val y: Float, val w: Float, val h: Float, val t: String = "")

/** Rubryka formularza. Położenie w ułamkach strony (0..1). */
@Serializable data class Pole(
    val id: String, val s: Int, val x: Float, val y: Float, val w: Float, val h: Float,
    val t: String, val o: String, val p: String = "", val typ: String = "tekst", val sek: String = "", val wz: String = "",
    val k: List<List<Float>> = emptyList(), val op: List<Prost> = emptyList(), val sk: Map<String, Prost> = emptyMap(),
    val g: Float? = null, val prz: Float? = null, val dol: Boolean = false, val gx: Float? = null, val yb: Float? = null, val kr: Boolean = false,
    /** male: bez zamiany na wielkie litery. licz: kwota, którą aplikacja wylicza z innych rubryk. */
    val male: Boolean = false, val licz: Licz? = null,
    /** Ile wykropkowanych linii ma to miejsce. Każdy wiersz wpisu staje wtedy na swojej linii. */
    val ln: Int = 0,
)
/** Suma iloczynów s podzielona przez sumę iloczynów p. Czynnik to liczba, id rubryki albo warunek „id=wartość” (1 lub 0). sl: kwota z tej rubryki słownie. */
@Serializable data class Licz(val s: List<List<String>> = emptyList(), val p: List<List<String>> = emptyList(), val sl: String = "")
@Serializable data class Strona(val plik: String, val w: Float, val h: Float)
@Serializable data class Dokument(
    val id: String, val nazwa: String, val krotko: String, val kategoria: String, val wersja: String, val kiedy: String, val gdzie: String,
    val tryb: String = "druk", val trybOpis: String = "", val uwaga: String = "", val przygotuj: List<String> = emptyList(), val strona: String,
    val waznyOd: String = "", val waznyDo: String = "", val nastepca: String = "", val nieaktualny: String = "", val kreskuj: Boolean = false,
    val plik: String = "", val wydawca: String = "", val razem: List<String> = emptyList(),
    val strony: List<Strona>, val pola: List<Pole>,
    /** Po czym poznać odnośnik do druku na stronie urzędu. Tylko dla druków, które sprawdza też telefon. */
    val link: String = "",
) {
    /** Wzór Petenta dla drugiej strony (klienta, szefa, najemcy), a nie dla urzędu. */
    fun prywatny() = wydawca.startsWith("Petent") && kategoria in listOf("Firma", "Praca", "Umowy", "Zakupy i długi")
}
@Serializable data class DokInfo(
    val id: String, val nazwa: String, val krotko: String, val kategoria: String, val skrot: String = "", val tryb: String = "druk", val waznyOd: String = "",
    val waznyDo: String = "", val nastepca: String = "", val nieaktualny: String = "", val sprawdzono: String = "",
    /** dzial: grupa w dużej kategorii. zSieci: obrazy stron nie siedzą w APK, telefon pobiera je przy pierwszym otwarciu. */
    val dzial: String = "", val zSieci: Boolean = false, val link: Boolean = false,
)
@Serializable data class Indeks(val format: Int = 1, val sprawdzono: String = "", val dokumenty: List<DokInfo> = emptyList(), val pliki: Map<String, Plik> = emptyMap()) {
    val zSieci: Set<String> by lazy { dokumenty.filter { it.zSieci }.map { it.id }.toSet() }
}
/** W JSON zapisane jako [suma, rozmiar]. */
@Serializable(with = PlikSer::class) data class Plik(val suma: String, val rozmiar: Long)

object PlikSer : KSerializer<Plik> {
    private val lista = ListSerializer(JsonPrimitive.serializer())
    override val descriptor = lista.descriptor
    override fun deserialize(decoder: Decoder) = lista.deserialize(decoder).let { Plik(it[0].content, it[1].content.toLong()) }
    override fun serialize(encoder: Encoder, value: Plik) = lista.serialize(encoder, listOf(JsonPrimitive(value.suma), JsonPrimitive(value.rozmiar)))
}

@Serializable data class Mail(val rodzaj: String = "", val adres: String = "", val opis: String = "")
/** Droga przez aplikację mObywatel: kolejne przyciski i uwagi. */
@Serializable data class Mobywatel(val gdzie: String = "", val opis: String = "")
@Serializable data class Sprawa(
    val id: String, val nazwa: String, val kategoria: String, val popularna: Boolean = false, val urzad: String = "", val kto: String = "",
    val przed: List<String> = emptyList(), val kroki: List<String> = emptyList(), val po: List<String> = emptyList(), val problem: List<String> = emptyList(), val przygotuj: List<String> = emptyList(), val dokumenty: List<String> = emptyList(), val koszt: String = "", val czas: String = "", val termin: String = "",
    val gdzie: String = "", val online: String = "", val onlineOpis: String = "", val osobiscie: String = "", val uwaga: String = "",
    val email: Mail? = null, val mobywatel: Mobywatel? = null, val zrodlo: String = "", val wydawca: String = "", val nieaktualna: String = "", val sprawdzono: String = "",
)
@Serializable data class Zmiana(val id: String, val data: String, val rodzaj: String, val typ: String = "dokument", val cel: String = "", val tytul: String, val tresc: String, val lista: List<String> = emptyList())

data class Urzad(val rodzaj: String, val nazwa: String, val miasto: String, val powiat: String, val gmina: String, val adres: String, val kod: String, val tel: String, val www: String, val ade: String, val punkt: Punkt? = null, val zgrubnie: Boolean = false) {
    val szukane = uprosc("$nazwa $miasto $powiat $gmina $kod")
}
val RODZAJE = linkedMapOf(
    "gmina" to "Urząd gminy lub miasta", "usc" to "Urząd stanu cywilnego", "starostwo" to "Starostwo powiatowe", "us" to "Urząd skarbowy", "zus" to "ZUS",
    "pup" to "Urząd pracy", "sad" to "Sąd rejonowy", "nfz" to "NFZ", "paszporty" to "Urząd wojewódzki", "orzekanie" to "Orzekanie o niepełnosprawności", "nadzor" to "Nadzór budowlany", "celny" to "Urząd celno-skarbowy",
)

/** Czy tekst wymienia ten druk z nazwy, np. „PIT/O”. */
fun wymienia(tekst: String, d: DokInfo) = Regex("(?<![\\w/-])${Regex.escape(d.skrot.ifEmpty { d.nazwa })}(?![\\w/-])").containsMatchIn(tekst)

/** Do wyszukiwania: małe litery, bez polskich znaków. */
fun uprosc(s: String): String = buildString(s.length) {
    for (c in s.lowercase()) append(when (c) { 'ą' -> 'a'; 'ć' -> 'c'; 'ę' -> 'e'; 'ł' -> 'l'; 'ń' -> 'n'; 'ó' -> 'o'; 'ś' -> 's'; 'ż', 'ź' -> 'z'; else -> c })
}
/** Urzędy piszą „pojazd”, a ludzie szukają „samochód”. */
fun doSzukania(s: String) = uprosc(s).let { if ("pojazd" in it || "auto" in it) "$it samochod" else it }
/** Bez końcówki, żeby „urodzenie” trafiało w „akt urodzenia”. */
fun temat(w: String) = w.split(" ").joinToString(" ") { if (it.length >= 6 && it.all(Char::isLetter)) it.dropLast(2) else it }
fun pasuje(szukane: String, w: String) = uprosc(szukane).split(" ").filter { it.isNotBlank() }.all { it in w }
