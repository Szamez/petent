package petent

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.RectF
import android.net.Uri
import android.provider.Settings
import android.view.Gravity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import kotlin.math.abs

fun adresPocztowy(u: Urzad) = listOf(u.adres, "${u.kod} ${u.miasto}".trim()).filter { it.isNotBlank() }.joinToString(", ")
fun prowadz(c: android.content.Context, u: Urzad) = otworz(c, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=" + Uri.encode(adresPocztowy(u)))))

/** Po osiem naraz. Błąd łapiemy przy każdym zapytaniu, bo jeden nieobsłużony przerywa wszystkie i zamyka aplikację. Gdy cała ósemka zawiedzie, serwer nie działa i nie pytamy dalej. */
suspend fun <T> poOsiem(l: List<T>, zapytaj: (T) -> Unit) = withContext(Dispatchers.IO) {
    for (cz in l.chunked(8)) if (cz.map { async { try { zapytaj(it); true } catch (_: Exception) { false } } }.awaitAll().none { it }) break
}
/** Dokładne punkty z usługi adresowej. Bez sieci zostają środki miejscowości. */
private suspend fun dokladnie(m: Magazyn, l: List<Urzad>) {
    poOsiem(l) { m.polozenia.ustal(it) }
    withContext(Dispatchers.IO) { try { m.polozenia.zapisz() } catch (_: java.io.IOException) { } }
}
/** Użytkownik na środku, a wokół tyle mapy, żeby zmieściły się podane punkty. */
fun kadrWokol(ja: Punkt, punkty: List<Punkt>): LatLngBounds {
    val dLat = maxOf(.004, punkty.maxOfOrNull { abs(it.lat - ja.lat) } ?: 0.0); val dLon = maxOf(.006, punkty.maxOfOrNull { abs(it.lon - ja.lon) } ?: 0.0)
    return LatLngBounds.from(ja.lat + dLat, ja.lon + dLon, ja.lat - dLat, ja.lon - dLon)
}

/** Mapa urzędów jednego rodzaju. Położenie użytkownika czytamy dopiero po jego kliknięciu i nigdzie go nie zapisujemy. */
@Composable fun MapaUrzedow(m: Magazyn, urzedy: List<Urzad>, odRazu: Boolean, mod: Modifier = Modifier) {
    val c = LocalContext.current; val www = strona(); val podglad = LocalInspectionMode.current
    var ja by remember { mutableStateOf<Punkt?>(null) }; var szuka by remember { mutableStateOf(false) }; var brak by remember { mutableStateOf<String?>(null) }; var bladMapy by remember { mutableStateOf(false) }; var proba by remember { mutableIntStateOf(0) }
    var wybrane by remember(urzedy) { mutableStateOf<List<Urzad>>(emptyList()) }; var nr by remember(urzedy) { mutableIntStateOf(0) }
    var dokladnosc by remember { mutableIntStateOf(0) }; var widok by remember { mutableStateOf<Pair<Punkt, Punkt>?>(null) }; var mapa by remember { mutableStateOf<MapLibreMap?>(null) }; var kadr by remember { mutableStateOf<Pair<LatLngBounds, Int>?>(null) }; var razy by remember { mutableIntStateOf(0) }; var przesunieta by remember { mutableStateOf(false) }

    fun lokalizuj() { szuka = true; brak = null; ustalPolozenie(c) { p -> szuka = false; ja = p; razy++; if (p == null) brak = "Telefon nie podał położenia. Włącz lokalizację i spróbuj jeszcze raz." } }
    fun zgoda() = c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val pros = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { if (zgoda()) lokalizuj() else brak = "Bez zgody na lokalizację mapa działa dalej: przesuń ją sam albo wpisz miejscowość u góry." }
    fun wPoblizu() = if (zgoda()) lokalizuj() else pros.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    LaunchedEffect(Unit) { if (!podglad && (odRazu || zgoda())) wPoblizu() }

    // Najbliższe urzędy: od razu to, co już wiemy, a po chwili to samo z dokładnymi adresami.
    LaunchedEffect(ja, razy, urzedy) {
        val p = ja ?: return@LaunchedEffect; przesunieta = false
        fun najblizsze(ile: Int) = urzedy.mapNotNull { u -> (m.polozenia.punkt(u) ?: u.punkt)?.let { u to odleglosc(p, it) } }.sortedBy { it.second }.take(ile).map { it.first }
        suspend fun pokaz() { wybrane = withContext(Dispatchers.Default) { najblizsze(10) }.filter { m.polozenia.punkt(it) != null }; nr = 0; if (!przesunieta) kadr = kadrWokol(p, wybrane.take(4).mapNotNull { m.polozenia.punkt(it) }) to (kadr?.second ?: 0) + 1 }
        pokaz(); val pierwszy = wybrane.firstOrNull()
        val nowe = withContext(Dispatchers.Default) { najblizsze(25) }.filterNot { m.polozenia.sprawdzony(it) }; if (nowe.isEmpty()) return@LaunchedEffect
        dokladnie(m, nowe); dokladnosc++; if (nr == 0 && wybrane.firstOrNull() == pierwszy) pokaz()
    }
    // Osobno, bo położenie bywa znane, zanim mapa zdąży się utworzyć.
    LaunchedEffect(mapa, kadr) { val mp = mapa ?: return@LaunchedEffect; val k = kadr ?: return@LaunchedEffect; delay(80); mp.animateCamera(CameraUpdateFactory.newLatLngBounds(k.first, (mp.height / 8).toInt()), 500) }   // karta pod mapą zmienia jej wysokość
    // Przesunięta mapa: dokładne punkty dla tego, co właśnie widać.
    LaunchedEffect(widok, urzedy) {
        val (a, b) = widok ?: return@LaunchedEffect; delay(700)
        val widoczne = urzedy.filter { u -> !m.polozenia.sprawdzony(u) && u.punkt?.let { it.lat in a.lat..b.lat && it.lon in a.lon..b.lon } == true }.take(40); if (widoczne.isEmpty()) return@LaunchedEffect
        dokladnie(m, widoczne); dokladnosc++
    }
    val wybrany = wybrane.getOrNull(nr)
    LaunchedEffect(wybrany) { if (wybrany != null && nr > 0) m.polozenia.punkt(wybrany)?.let { mapa?.animateCamera(CameraUpdateFactory.newLatLng(LatLng(it.lat, it.lon))) } }

    Column(mod, Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().weight(1f).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceVariant)) {
            // Mapa startuje dopiero po wjeździe ekranu, bo jej tworzenie zacinałoby przesunięcie.
            val poWjezdzie by produceState(false) { delay(300); value = true }
            if (!podglad && poWjezdzie) key(proba) { Plotno(m, urzedy, dokladnosc, ja, wybrany, { mapa = it }, { a, b -> widok = a to b }, { przesunieta = true }, { bladMapy = it }) { wybrane = it; nr = 0 } }
            if (bladMapy) Surface(Modifier.align(Alignment.TopStart).padding(10.dp).padding(end = 60.dp), MaterialTheme.shapes.medium) { Column(Modifier.padding(14.dp, 10.dp)) { Text("Brak internetu, więc widać same punkty urzędów.", style = MaterialTheme.typography.bodySmall); TextButton({ bladMapy = false; proba++ }) { Text("Wczytaj mapę ponownie") } } }
            Column(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                FilledTonalIconButton({ mapa?.animateCamera(CameraUpdateFactory.zoomIn()) }) { Icon(Icons.Filled.Add, "Przybliż mapę") }
                FilledTonalIconButton({ mapa?.animateCamera(CameraUpdateFactory.zoomOut()) }) { Text("−", Modifier.semantics { contentDescription = t("Oddal mapę") }, style = MaterialTheme.typography.titleLarge) }
                if (ja != null) FilledTonalIconButton({ lokalizuj() }) { Icon(Icons.Filled.LocationOn, "Moja lokalizacja") }
            }
            if (ja == null) Column(Modifier.align(Alignment.BottomCenter).padding(16.dp, 16.dp, 16.dp, 34.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                brak?.let { Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) { Column(Modifier.padding(14.dp, 12.dp)) { Text(it, style = MaterialTheme.typography.bodyMedium); if (zgoda()) TextButton({ otworz(c, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }) { Text("Ustawienia lokalizacji") } } } }
                Button({ wPoblizu() }, Modifier.heightIn(min = 52.dp), enabled = !szuka) { if (szuka) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.LocationOn, null, Modifier.size(20.dp)); Text(if (szuka) "Ustalam położenie…" else "Pokaż urzędy w pobliżu", Modifier.padding(start = 10.dp)) }
            }
        }
        if (wybrany != null) KartaUrzedu(wybrany, ja?.let { a -> m.polozenia.punkt(wybrany)?.let { odlegloscPl(odleglosc(a, it), dokladnosc >= 0 && m.polozenia.dokladny(wybrany) != null) } }, nr, wybrane.size, { nr = (nr + 1) % wybrane.size }, { wybrane = emptyList() }, www)
    }
}

@Composable fun KartaUrzedu(u: Urzad, daleko: String?, nr: Int, ile: Int, nastepny: () -> Unit, zamknij: () -> Unit, www: (String) -> Unit) {
    val c = LocalContext.current
    Ramka(MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) { Surowy(u.nazwa, style = MaterialTheme.typography.titleMedium); Surowy(adresPocztowy(u), style = MaterialTheme.typography.bodyMedium); if (daleko != null) Text(daleko, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (ile > 1) TextButton(nastepny, contentPadding = PaddingValues(6.dp, 0.dp)) { Text("${nr + 1} z $ile"); Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Następny urząd") }
            IconButton(zamknij) { Icon(Icons.Filled.Close, "Zamknij") }
        }
        Button({ prowadz(c, u) }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Prowadź w Google Maps") }
        if (u.tel.length >= 7 || u.www.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            if (u.tel.length >= 7) OutlinedButton({ otworz(c, Intent(Intent.ACTION_DIAL, Uri.parse("tel:${u.tel}"))) }) { Text("Zadzwoń") }
            if (u.www.isNotEmpty()) OutlinedButton({ www(u.www) }) { Text("Strona") }
        }
    }
}

private const val STYL = "https://tiles.openfreemap.org/styles/"
private const val GRANAT = 0xFF1E3A8A.toInt(); private const val ZOLTY = 0xFFFFCE3A.toInt(); private const val BIALY = -1

@Composable private fun Plotno(m: Magazyn, urzedy: List<Urzad>, dokladnosc: Int, ja: Punkt?, wybrany: Urzad?, gotowa: (MapLibreMap?) -> Unit, przesunieto: (Punkt, Punkt) -> Unit, palcem: () -> Unit, blad: (Boolean) -> Unit, klik: (List<Urzad>) -> Unit) {
    val ctx = LocalContext.current; val ciemno = isSystemInDarkTheme(); val cykl = LocalLifecycleOwner.current.lifecycle; val gestosc = ctx.resources.displayMetrics.density
    var styl by remember { mutableStateOf<Style?>(null) }; var bezTla by remember { mutableStateOf(false) }; var mapa by remember { mutableStateOf<MapLibreMap?>(null) }
    val lista by rememberUpdatedState(urzedy); val naKlik by rememberUpdatedState(klik)
    val widok = remember {
        MapLibre.getInstance(ctx.applicationContext)
        // TextureView, bo zwykła powierzchnia mapy nie przycina się do zaokrąglonych rogów i miga przy zmianie zakładki.
        MapView(ctx, MapLibreMapOptions.createFromAttributes(ctx).textureMode(true).camera(CameraPosition.Builder().target(LatLng(52.0, 19.3)).zoom(4.9).build()).minZoomPreference(4.0).rotateGesturesEnabled(false).tiltGesturesEnabled(false).compassEnabled(false).logoEnabled(false).attributionGravity(Gravity.BOTTOM or Gravity.START).attributionMargins(IntArray(4) { (8 * gestosc).toInt() })).apply { onCreate(null) }
    }
    DisposableEffect(cykl) {
        val o = LifecycleEventObserver { _, e -> when (e) { Lifecycle.Event.ON_START -> widok.onStart(); Lifecycle.Event.ON_RESUME -> widok.onResume(); Lifecycle.Event.ON_PAUSE -> widok.onPause(); Lifecycle.Event.ON_STOP -> widok.onStop(); else -> Unit } }
        cykl.addObserver(o)
        onDispose { cykl.removeObserver(o); if (cykl.currentState.isAtLeast(Lifecycle.State.RESUMED)) widok.onPause(); if (cykl.currentState.isAtLeast(Lifecycle.State.STARTED)) widok.onStop(); styl = null; gotowa(null); widok.onDestroy() }
    }
    LaunchedEffect(Unit) {
        widok.addOnDidFailLoadingMapListener { bezTla = true; blad(true) }
        widok.getMapAsync { mp ->
            mapa = mp; gotowa(mp)
            mp.addOnCameraMoveStartedListener { if (it == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) palcem() }
            mp.addOnCameraIdleListener { if (mp.cameraPosition.zoom >= 8.5) mp.projection.visibleRegion.latLngBounds.let { przesunieto(Punkt(it.latitudeSouth, it.longitudeWest), Punkt(it.latitudeNorth, it.longitudeEast)) } }
            mp.addOnMapClickListener { gdzie ->
                val p = mp.projection.toScreenLocation(gdzie); val r = 22 * gestosc; val okno = RectF(p.x - r, p.y - r, p.x + r, p.y + r)
                val urz = mp.queryRenderedFeatures(okno, "urzedy").mapNotNull { f -> f.getNumberProperty("i")?.toInt() }.distinct().mapNotNull { lista.getOrNull(it) }
                if (urz.isNotEmpty()) naKlik(urz) else if (mp.queryRenderedFeatures(okno, "grupy").isNotEmpty()) mp.animateCamera(CameraUpdateFactory.newLatLngZoom(gdzie, mp.cameraPosition.zoom + 2)) else naKlik(emptyList())
                true
            }
        }
    }
    // Bez internetu nie ma tła, ale punkty urzędów i użytkownika nadal widać.
    val kod = Jezyk.teraz.kod
    LaunchedEffect(mapa, ciemno, bezTla, kod) {
        val mp = mapa ?: return@LaunchedEffect; styl = null
        mp.setStyle(if (bezTla) Style.Builder().fromJson("""{"version":8,"sources":{},"layers":[{"id":"tlo","type":"background","paint":{"background-color":"${if (ciemno) "#232c2f" else "#dee5e3"}"}}]}""") else Style.Builder().fromUri(STYL + if (ciemno) "dark" else "liberty")) { s ->
            s.addSource(GeoJsonSource("urzedy", FeatureCollection.fromFeatures(emptyList()), GeoJsonOptions().withCluster(true).withClusterRadius(38).withClusterMaxZoom(10)))
            s.addSource(GeoJsonSource("wybrany", FeatureCollection.fromFeatures(emptyList()))); s.addSource(GeoJsonSource("ja", FeatureCollection.fromFeatures(emptyList())))
            fun kolo(id: String, zr: String, wypelnienie: Int, obwod: Int, r: Float, gr: Float) = CircleLayer(id, zr).withProperties(PropertyFactory.circleColor(wypelnienie), PropertyFactory.circleRadius(r), PropertyFactory.circleStrokeColor(obwod), PropertyFactory.circleStrokeWidth(gr))
            s.addLayer(kolo("grupy", "urzedy", GRANAT, BIALY, 17f, 2f).withFilter(Expression.has("point_count")))
            if (!bezTla) s.addLayer(SymbolLayer("ile", "urzedy").withProperties(PropertyFactory.textField(Expression.toString(Expression.get("point_count_abbreviated"))), PropertyFactory.textFont(arrayOf("Noto Sans Regular")), PropertyFactory.textSize(13f), PropertyFactory.textColor(BIALY), PropertyFactory.textAllowOverlap(true), PropertyFactory.textIgnorePlacement(true)).withFilter(Expression.has("point_count")))
            s.addLayer(kolo("urzedy", "urzedy", GRANAT, ZOLTY, 9f, 3f).withFilter(Expression.not(Expression.has("point_count"))))
            s.addLayer(kolo("wybrany", "wybrany", ZOLTY, GRANAT, 12f, 4f)); s.addLayer(kolo("ja", "ja", 0xFF1A73E8.toInt(), BIALY, 8f, 3f))
            // Styl mapy ma nazwy po angielsku; bierzemy nazwę w języku aplikacji, a gdy jej brak, miejscową.
            s.layers.filterIsInstance<SymbolLayer>().filter { "name_en" in it.textField.expression?.toString().orEmpty() }.forEach { it.setProperties(PropertyFactory.textField(Expression.coalesce(Expression.get("name:$kod"), Expression.get("name:latin"), Expression.get("name")))) }
            styl = s
        }
    }
    fun Punkt.f() = Feature.fromGeometry(Point.fromLngLat(lon, lat))
    fun zrodlo(s: Style, n: String) = if (s.isFullyLoaded) s.getSourceAs<GeoJsonSource>(n) else null
    LaunchedEffect(styl, urzedy, dokladnosc) {
        val s = styl ?: return@LaunchedEffect
        val f = withContext(Dispatchers.Default) { urzedy.mapIndexedNotNull { i, u -> m.polozenia.punkt(u)?.f()?.apply { addNumberProperty("i", i) } } }
        zrodlo(s, "urzedy")?.setGeoJson(FeatureCollection.fromFeatures(f))
    }
    LaunchedEffect(styl, wybrany, dokladnosc) { styl?.let { s -> zrodlo(s, "wybrany")?.setGeoJson(FeatureCollection.fromFeatures(listOfNotNull(wybrany?.let { m.polozenia.punkt(it)?.f() }))) } }
    LaunchedEffect(styl, ja) { styl?.let { s -> zrodlo(s, "ja")?.setGeoJson(FeatureCollection.fromFeatures(listOfNotNull(ja?.f()))) } }
    AndroidView({ widok }, Modifier.fillMaxSize().semantics { contentDescription = t("Mapa urzędów. Najbliższe urzędy przejrzysz przyciskiem Następny urząd pod mapą.") })
}
