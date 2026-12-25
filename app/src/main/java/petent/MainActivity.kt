package petent

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOutQuad
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var otworz by mutableStateOf<String?>(null)
    override fun onCreate(s: Bundle?) {
        super.onCreate(s); enableEdgeToEdge(); if (android.os.Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false) /* PESEL nie pokaże się na liście ostatnich aplikacji */; if (s == null) otworz = intent.getStringExtra("ekran")
        setContent { MotywPetent { Petent(remember { (application as Aplikacja).let { Magazyn(it.dane, it.schowek, it.polozenia, it.getSharedPreferences("petent", 0)) } }, otworz) { otworz = null } } }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); otworz = i.getStringExtra("ekran") }
}

/** Dane widoczne na ekranach. [wersja] rośnie po każdej aktualizacji i odświeża listy. */
class Magazyn(val dane: Dane, val schowek: Schowek, val polozenia: Polozenia, private val pref: android.content.SharedPreferences? = null) {
    var wersja by mutableIntStateOf(0); private set
    var trwa by mutableStateOf(false); private set
    var komunikat by mutableStateOf<String?>(null)
    var szkice by mutableStateOf(schowek.zaczete()); private set
    var przeczytane by mutableStateOf(pref?.getStringSet("czytane", null) ?: emptySet<String>()); private set
    val dokumenty get() = wersja.let { dane.indeks.dokumenty.filterNot { it.zniknal() } }
    init { dane.indeks.dokumenty.filter { it.zniknal() && it.id in szkice }.forEach { schowek.usun(it.id) }; szkice = schowek.zaczete() }
    /** Druk, a gdy przestał obowiązywać, jego następca. */
    fun druk(id: String): DokInfo? = dane.indeks.dokumenty.find { it.id == id }?.let { d -> if (d.stan() == Stan.WYGASL && d.nastepca.isNotEmpty()) dokumenty.find { it.id == d.nastepca } else d }
    private var spr: Pair<Int, List<Sprawa>>? = null; private var zm: Pair<Int, List<Zmiana>>? = null; private var urz: List<Urzad>? = null
    val sprawy: List<Sprawa> get() = spr?.takeIf { it.first == wersja }?.second ?: dane.sprawy().also { spr = wersja to it }
    /** Aktualne druki, które często składa się razem z tym. */
    fun zNim(d: Dokument) = d.razem.mapNotNull(::druk).distinct().filter { it.stan() == Stan.AKTUALNY }
    val zmiany: List<Zmiana> get() = zm?.takeIf { it.first == wersja }?.second ?: dane.zmiany().also { zm = wersja to it }
    val nowe get() = zmiany.count { it.id !in przeczytane }
    suspend fun urzedy(): List<Urzad> = urz ?: withContext(Dispatchers.Default) { dane.urzedy() }.also { urz = it }
    fun odswiezSzkice() { szkice = schowek.zaczete() }
    fun przeczytano() { val z = zmiany.map { it.id }.toSet(); if (z != przeczytane) { przeczytane = z; pref?.edit()?.putStringSet("czytane", z)?.apply() } }

    suspend fun aktualizuj(recznie: Boolean) {
        if (trwa) return
        trwa = true
        val blad = withContext(Dispatchers.IO) { try { dane.aktualizuj(); null } catch (e: Exception) { e } }
        if (blad == null) { urz = null; wersja++; Jezyk.ustaw(dane, Jezyk.teraz.kod) }
        dane.druki?.let { d -> if (recznie || d.dawno()) withContext(Dispatchers.IO) { try { d.sprawdz(dane) } catch (_: Exception) { } }; wersja++ }
        trwa = false
        if (recznie) komunikat = if (blad == null) "Sprawdzone. Masz najnowsze dane, jakie przygotował Petent." else "Nie udało się połączyć. Zostają dane zapisane w telefonie."
    }
}

enum class Zakladka(val nazwa: String, val ikona: ImageVector) { SPRAWY("Sprawy", Icons.AutoMirrored.Filled.List), DOKUMENTY("Dokumenty", IkonaDokument), URZEDY("Urzędy", Icons.Filled.LocationOn), POWIADOMIENIA("Powiadomienia", Icons.Filled.Notifications) }

/** Własny, prosty stos ekranów: „dok:pit-37”, „sprawa:dowod”. */
@Composable fun Petent(m: Magazyn, otworz: String? = null, start: List<String> = emptyList(), poczatkowa: Zakladka = Zakladka.SPRAWY, sprawdzaj: Boolean = true, otwarto: () -> Unit = {}) {
    var zakladka by rememberSaveable { mutableStateOf(poczatkowa) }
    var stos by rememberSaveable(stateSaver = listSaver<List<String>, String>({ it }, { it })) { mutableStateOf(start) }
    var rodzajUrzedu by rememberSaveable { mutableStateOf("gmina") }; var wPoblizu by remember { mutableStateOf(false) }
    val pamiec = rememberSaveableStateHolder(); var ruch by remember { mutableIntStateOf(1) }
    LaunchedEffect(Unit) { if (sprawdzaj) m.aktualizuj(false) }
    LaunchedEffect(otworz) { if (otworz == "powiadomienia") { ruch = 1; zakladka = Zakladka.POWIADOMIENIA; stos = emptyList(); otwarto() } }
    val idz: (String) -> Unit = { if (stos.lastOrNull() != it) { ruch = 1; stos = stos + it } }
    val wroc = { if (stos.isNotEmpty()) { ruch = -1; pamiec.removeState(stos.last()); stos = stos.dropLast(1) } }
    BackHandler(stos.isNotEmpty() || zakladka != Zakladka.SPRAWY) { if (stos.isNotEmpty()) wroc() else zakladka = Zakladka.SPRAWY }
    // focusTarget: na Androidzie 8 pierwszy skupiałby się sam na wyszukiwarce i otwierał klawiaturę
    Przejscie(stos.lastOrNull(), { _, _ -> ruch }, Modifier.focusTarget().fillMaxSize().background(MaterialTheme.colorScheme.background)) { e -> if (e != null) { pamiec.SaveableStateProvider(e) {
        val id = e.substringAfter(':')
        when (e.substringBefore(':')) {
            "kat" -> EkranKategorii(m, id, idz, wroc)
            "dok" -> EkranDokumentu(m, id, idz, wroc)
            "druk" -> EkranFormularza(m, id, idz, wroc)
            "sprawa" -> EkranSprawy(m, id, idz, { ruch = 1; rodzajUrzedu = it; wPoblizu = true; stos = emptyList(); zakladka = Zakladka.URZEDY }, wroc)
            "szukaj" -> EkranSzukania(m, idz, wroc)
            else -> EkranOAplikacji(m, wroc)
        }
    } } else Scaffold(bottomBar = {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            Zakladka.entries.forEach { z ->
                NavigationBarItem(z == zakladka, { zakladka = z }, { BadgedBox({ if (z == Zakladka.POWIADOMIENIA && m.nowe > 0) Badge { Surowy("${m.nowe}") } }) { Icon(z.ikona, null) } }, label = { Text(z.nazwa, style = MaterialTheme.typography.labelSmall, fontSize = 12.sp, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Visible) })
            }
        }
    }) { p ->
        Przejscie(zakladka, { stara, nowa -> if (nowa < stara) -1 else 1 }, Modifier.fillMaxSize().padding(p).clipToBounds()) { z ->
            pamiec.SaveableStateProvider(z.name) {
                when (z) {
                    Zakladka.DOKUMENTY -> EkranGlowny(m, idz)
                    Zakladka.SPRAWY -> EkranSpraw(m, idz)
                    Zakladka.URZEDY -> EkranUrzedow(m, rodzajUrzedu, wPoblizu, { wPoblizu = false }) { rodzajUrzedu = it }
                    Zakladka.POWIADOMIENIA -> EkranPowiadomien(m, idz)
                }
            }
        }
    } }
}

/**
 * Zwykłe przesunięcie: ekrany leżą obok siebie w rzędzie, a [cel] wjeżdża w okno od razu po kliknięciu.
 * Kliknięcie w trakcie ruchu tylko zmienia miejsce, do którego jedziemy, więc nic nie czeka i nie przeskakuje.
 */
@Composable private fun <T> Przejscie(cel: T, kierunek: (T, T) -> Int, mod: Modifier, tresc: @Composable (T) -> Unit) {
    var rzad by remember { mutableStateOf(mapOf(cel to 0)) }; var ostatni by remember { mutableStateOf(cel) }; val okno = remember { Animatable(0f) }
    LaunchedEffect(cel) {
        if (cel !in rzad) rzad = rzad + (cel to if (kierunek(ostatni, cel) > 0) rzad.values.max() + 1 else rzad.values.min() - 1)
        ostatni = cel; val miejsce = rzad.getValue(cel)
        if (okno.value != miejsce.toFloat()) { withFrameNanos { }; okno.animateTo(miejsce.toFloat(), tween(240, easing = EaseOutQuad)) }   // najpierw klatka na złożenie nowego ekranu
        rzad = mapOf(cel to miejsce)
    }
    Box(mod) {
        rzad.forEach { (x, miejsce) ->
            key(x) {
                // Odjeżdżający ekran nie przyjmuje dotknięć, żeby podwójne kliknięcie nie otworzyło dwóch ekranów.
                Box(Modifier.fillMaxSize().graphicsLayer { translationX = (miejsce - okno.value) * size.width }.pointerInput(x == cel) { if (x != cel) awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } } }) { tresc(x) }
            }
        }
    }
}
