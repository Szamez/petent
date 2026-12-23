package petent

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.Looper
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.net.URLEncoder
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class Punkt(val lat: Double, val lon: Double)
fun odleglosc(a: Punkt, b: Punkt): Double {
    val r = Math.PI / 180; val h = sin((b.lat - a.lat) * r / 2).pow(2) + cos(a.lat * r) * cos(b.lat * r) * sin((b.lon - a.lon) * r / 2).pow(2)
    return 6371.0 * 2 * asin(sqrt(h))
}
fun odlegloscPl(km: Double, dokladnie: Boolean): String = when { !dokladnie -> "około ${maxOf(1, Math.round(km))} km"; km < 1 -> "${(Math.round(km * 20) * 50).coerceAtLeast(50)} m"; else -> "%.1f km".format(java.util.Locale("pl"), km) } + " w linii prostej"

/** Dokładne punkty urzędów z państwowej usługi adresowej GUGiK. Pytamy o adres urzędu, nigdy o położenie użytkownika. */
class Polozenia(private val plik: File, private val pobierz: (String) -> String = { a -> Dane.zAdresu(a, 200_000).decodeToString() }) {
    private val ser = MapSerializer(String.serializer(), ListSerializer(Double.serializer()))
    private val znane: MutableMap<String, List<Double>> = try { JSON.decodeFromString(ser, plik.readText()).toMutableMap() } catch (_: Exception) { mutableMapOf() }
    private fun klucz(u: Urzad) = "${u.miasto}|${u.powiat}|${u.adres}|${u.kod}"
    @Synchronized fun dokladny(u: Urzad): Punkt? = znane[klucz(u)]?.takeIf { it.size == 2 }?.let { Punkt(it[0], it[1]) }
    @Synchronized fun sprawdzony(u: Urzad) = klucz(u) in znane
    /** Punkt do pokazania: dokładny, a do czasu sprawdzenia środek miejscowości. */
    fun punkt(u: Urzad): Punkt? = dokladny(u) ?: u.punkt?.takeIf { !u.zgrubnie }

    /** Zwraca true, gdy przybyło coś nowego. Brak sieci to wyjątek, a nieznany adres zapamiętujemy jako pusty. */
    fun ustal(u: Urzad): Boolean {
        if (sprawdzony(u)) return false
        val p = zapytania(u).firstNotNullOfOrNull { q -> wybierz(pobierz("https://services.gugik.gov.pl/uug/?request=GetAddress&srid=4326&address=" + URLEncoder.encode(q, "UTF-8").replace("+", "%20")), u) }
        synchronized(this) { znane[klucz(u)] = if (p == null) emptyList() else listOf(p.lat, p.lon) }
        return true
    }
    @Synchronized fun zapisz() { val t = File(plik.path + ".tmp"); t.writeText(JSON.encodeToString(ser, znane)); t.renameTo(plik) }
    @Synchronized fun usun() { znane.clear(); plik.delete() }

    companion object {
        /** Usługa zna numer „13”, a nie „13/15”, więc pytamy od najdokładniejszego zapisu do prostszego. */
        fun zapytania(u: Urzad): List<String> {
            val ul = u.adres.replace(Regex("^ul\\.? ", RegexOption.IGNORE_CASE), "").trim(); if (ul.isEmpty()) return emptyList()
            val proste = ul.replace(Regex("(\\d+ ?[A-Za-z]?)\\s*[/,-].*$"), "$1").replace(Regex("(\\d) ([A-Za-z])$"), "$1$2")
            return listOf(ul, proste, proste.replace(Regex("(\\d)[A-Za-z]$"), "$1"), proste.replace(Regex("^(al|pl|os)\\.? ", RegexOption.IGNORE_CASE), "")).distinct().map { "${u.miasto}, $it" }
        }
        /** Ta sama ulica bywa w kilku miejscowościach: miasto musi się zgadzać, a do tego kod pocztowy albo powiat. */
        fun wybierz(odp: String, u: Urzad): Punkt? {
            val w = (JSON.parseToJsonElement(odp).jsonObject["results"] as? JsonObject ?: return null).values.map { it.jsonObject }
            fun JsonObject.t(n: String) = get(n)?.jsonPrimitive?.contentOrNull.orEmpty()
            return w.filter { x -> (x.t("accuracy").toDoubleOrNull() ?: 0.0) >= .7 && uprosc(x.t("city")) == uprosc(u.miasto) && (x.t("code") == u.kod || uprosc(u.powiat) in uprosc(x.t("jednostka"))) }.maxByOrNull { it.t("accuracy").toDouble() }
                ?.let { Punkt(it.t("y").toDouble(), it.t("x").toDouble()) }?.takeIf { it.lat in 48.9..55.0 && it.lon in 14.0..24.3 }
        }
    }
}

/** Jednorazowy odczyt położenia. Wywołuje [wynik] z null, gdy lokalizacja jest wyłączona albo telefon jej nie ustalił. */
@SuppressLint("MissingPermission") fun ustalPolozenie(ctx: Context, wynik: (Punkt?) -> Unit) {
    val lm = ctx.getSystemService(LocationManager::class.java); val wlaczone = lm.getProviders(true)
    fun Location.p() = Punkt(latitude, longitude)
    val swieze = wlaczone.mapNotNull { try { lm.getLastKnownLocation(it) } catch (_: SecurityException) { null } }.filter { System.currentTimeMillis() - it.time < 600_000 }.minByOrNull { it.accuracy }
    if (swieze != null) return wynik(swieze.p())
    val zrodlo = listOf("fused", LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { it in wlaczone } ?: return wynik(null)
    val glowny = android.os.Handler(Looper.getMainLooper()); var gotowe = false
    val oddaj = { l: Location? -> if (!gotowe) { gotowe = true; wynik(l?.p()) } }
    try {
        if (Build.VERSION.SDK_INT >= 30) lm.getCurrentLocation(zrodlo, null, ctx.mainExecutor) { oddaj(it) }
        else {
            // Na starszych Androidach interfejs nie ma domyślnych metod, więc trzeba podać wszystkie.
            val s = object : LocationListener { override fun onLocationChanged(l: Location) = oddaj(l); override fun onProviderEnabled(p: String) = Unit; override fun onProviderDisabled(p: String) = oddaj(null); @Deprecated("") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) = Unit }
            @Suppress("DEPRECATION") lm.requestSingleUpdate(zrodlo, s, Looper.getMainLooper()); glowny.postDelayed({ lm.removeUpdates(s); oddaj(null) }, 30_000)
        }
    } catch (_: SecurityException) { oddaj(null) }
}
