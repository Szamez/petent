package petent

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch


val IkonaDokument: ImageVector = ImageVector.Builder("Dokument", 24.dp, 24.dp, 24f, 24f).path(fill = SolidColor(Color.Black)) {
    moveTo(6f, 2f); horizontalLineTo(14f); lineTo(20f, 8f); verticalLineTo(20f); curveTo(20f, 21.1f, 19.1f, 22f, 18f, 22f); horizontalLineTo(6f); curveTo(4.9f, 22f, 4f, 21.1f, 4f, 20f); verticalLineTo(4f); curveTo(4f, 2.9f, 4.9f, 2f, 6f, 2f); close()
    moveTo(13f, 3.5f); verticalLineTo(9f); horizontalLineTo(18.5f); close(); moveTo(8f, 12f); verticalLineTo(14f); horizontalLineTo(16f); verticalLineTo(12f); close(); moveTo(8f, 16f); verticalLineTo(18f); horizontalLineTo(13f); verticalLineTo(16f); close()
}.build()

/** Kolejność i krótki opis rodzajów dokumentów w menu głównym. */
val KATEGORIE = linkedMapOf(
    "Podatki" to "PIT-y, ulgi, kupno auta, darowizny",
    "Meldunek i dowód" to "Zameldowanie, dowód, wyjazd, cudzoziemcy",
    "Auto" to "Rejestracja, kolizja, auto z zagranicy, prawo jazdy",
    "Zdrowie i ubezpieczenie" to "Ubezpieczenie zdrowotne, lekarz, EKUZ",
    "ZUS i świadczenia" to "Zasiłki, emerytura, renta, rehabilitacja",
    "Praca" to "Umowa o pracę, wypowiedzenie, urlop",
    "Firma" to "Faktury, CEIDG, VAT, ZUS, zlecenie",
    "Umowy" to "Sprzedaż auta, najem, pożyczka, pełnomocnictwo",
    "Zakupy i długi" to "Reklamacja, zwrot, wezwanie do zapłaty",
    "Urząd" to "Podanie, odwołanie, skarga, odpis aktu",
    "Sąd i zaświadczenia" to "Pozew, alimenty, rozwód, spadek, niekaralność",
    "Dom i budowa" to "Pozwolenie, zgłoszenie robót, koniec budowy",
)
fun ile(n: Int, a: String, b: String, c: String) = "$n " + if (n == 1) a else if (n % 10 in 2..4 && n % 100 !in 12..14) b else c

// --- wspólne klocki
@Composable fun Naglowek(t: String, m: Modifier = Modifier) = Text(t, m.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Pasek(t: String, wroc: () -> Unit, akcje: @Composable () -> Unit = {}) = TopAppBar({ Text(t, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge) }, navigationIcon = { IconButton(wroc) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wróć") } }, actions = { akcje() }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background))
@Composable fun Ramka(kolor: Color = MaterialTheme.colorScheme.surfaceContainerLow, naKolorze: Color = MaterialTheme.colorScheme.onSurface, klik: (() -> Unit)? = null, m: Modifier = Modifier, tresc: @Composable ColumnScope.() -> Unit) =
    Surface(m.fillMaxWidth().then(if (klik != null) Modifier.clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = klik) else Modifier), MaterialTheme.shapes.medium, kolor, naKolorze) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp), content = tresc) }
@Composable fun Uwaga(t: String, grozne: Boolean = false, akcja: String? = null, klik: () -> Unit = {}) {
    val z = LocalZnaki.current; val na = if (grozne) MaterialTheme.colorScheme.onErrorContainer else z.uwaga
    Ramka(if (grozne) MaterialTheme.colorScheme.errorContainer else z.uwagaTlo, na) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Icon(if (grozne) Icons.Filled.Warning else Icons.Filled.Info, null, Modifier.size(22.dp)); Text(t, style = MaterialTheme.typography.bodyMedium) }
        if (akcja != null) OutlinedButton(klik, border = BorderStroke(1.dp, na), colors = ButtonDefaults.outlinedButtonColors(contentColor = na)) { Text(akcja) }
    }
}
@Composable fun Punkty(l: List<String>) = Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { l.forEach { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Icon(Icons.Filled.Check, null, Modifier.padding(top = 2.dp).size(18.dp), MaterialTheme.colorScheme.primary); Surowy(t(it).replaceFirstChar { c -> c.uppercase() }, style = MaterialTheme.typography.bodyMedium) } } }
@Composable fun Kroki(l: List<String>, od: Int = 0) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { l.forEachIndexed { i, k -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Surowy("${od + i + 1}.", Modifier.width(22.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall); Text(k, style = MaterialTheme.typography.bodyMedium) } } }
/** Skąd pochodzi wzór albo opis sprawy: kto go wydał i gdzie to sprawdzić u źródła. */
@Composable fun Zrodlo(tytul: String, wydawca: String, wersja: String, sprawdzono: String, plik: String, adres: String) {
    val www = strona()
    Ramka {
        Naglowek(tytul); if (wydawca.isNotEmpty()) Column { Text("Źródło", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Surowy(wydawca, style = MaterialTheme.typography.bodyMedium) }
        Para("Wersja", wersja); if (sprawdzono.isNotEmpty()) Para("Ostatnio porównane ze źródłem", dataPl(sprawdzono))
        if (plik.isNotEmpty()) OutlinedButton({ www(plik) }, Modifier.fillMaxWidth()) { Text("Otwórz oryginalny druk") }
        OutlinedButton({ www(adres) }, Modifier.fillMaxWidth()) { Text("Otwórz stronę urzędu") }
    }
}
@Composable fun Para(etykieta: String, t: String) { if (t.isNotBlank()) Column { Text(etykieta, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(t, style = MaterialTheme.typography.bodyMedium) } }
@Composable fun strona(): (String) -> Unit { val c = LocalContext.current; return { if ((c.applicationContext as Aplikacja).dane.bezpiecznaStrona(it)) otworz(c, Intent(Intent.ACTION_VIEW, Uri.parse(it))) else nieznany(c) } }
fun mail(c: android.content.Context, adres: String) = if ((c.applicationContext as Aplikacja).dane.bezpiecznyMail(adres)) otworz(c, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$adres"))) else nieznany(c)
/** Otwiera zainstalowaną aplikację mObywatel, a gdy jej nie ma, jej stronę w Google Play. */
fun mobywatel(c: android.content.Context) = otworz(c, c.packageManager.getLaunchIntentForPackage(MOBYWATEL) ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$MOBYWATEL")))
private const val MOBYWATEL = "pl.nask.mobywatel"
private fun nieznany(c: android.content.Context) = android.widget.Toast.makeText(c, t("Petent nie zna tego adresu, więc go nie otworzy. Wejdź na stronę urzędu samodzielnie."), android.widget.Toast.LENGTH_LONG).show()
@Composable fun Szukajka(w: String, zmien: (String) -> Unit, podpowiedz: String, m: Modifier = Modifier) = OutlinedTextField(w, zmien, m.fillMaxWidth(), placeholder = { Text(podpowiedz, maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, shape = MaterialTheme.shapes.medium,
    leadingIcon = { Icon(Icons.Filled.Search, null) }, trailingIcon = if (w.isEmpty()) null else ({ IconButton({ zmien("") }) { Icon(Icons.Filled.Close, "Wyczyść") } }), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search))

/** Lista rozwijana na całą szerokość: na telefonie widać wszystkie możliwości naraz, bez przesuwania w bok. */
@Composable fun Rozwijana(nazwa: String, wybrana: String, opcje: List<Pair<String, String>>, zmien: (String) -> Unit) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    var otwarta by remember { mutableStateOf(false) }; val szer = maxWidth; var dol by remember { mutableStateOf(0f) }; val skupienie = LocalFocusManager.current; val klawiatura = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val pod = with(LocalDensity.current) { (LocalWindowInfo.current.containerSize.height - dol - WindowInsets.navigationBars.getBottom(this)).toDp() } - 56.dp     // miejsce pod polem; 48 dp to margines, którego pilnuje DropdownMenu
    Surface({ skupienie.clearFocus(); otwarta = true }, Modifier.fillMaxWidth().onGloballyPositioned { dol = it.boundsInWindow().bottom }.semantics { role = Role.DropdownList; contentDescription = t(nazwa) + ": " + t(opcje.first { it.first == wybrana }.second) }, shape = MaterialTheme.shapes.medium, color = Color.Transparent, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)) {
        Row(Modifier.heightIn(56.dp).padding(16.dp, 8.dp, 12.dp, 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Text(opcje.first { it.first == wybrana }.second, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall); Icon(Icons.Filled.KeyboardArrowDown, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    // z otwartą klawiaturą lista ustawiłaby się na górze ekranu i zakryła pole
    ListaWyboru(otwarta && !klawiatura, { otwarta = false }, wybrana, opcje, Modifier.width(szer).heightIn(max = if (pod >= 400.dp) pod else Dp.Unspecified), { Text(it, style = MaterialTheme.typography.bodyLarge) }, zmien)
}

/** Okno wyboru z ramką i jaśniejszym tłem, żeby nie zlewało się z ekranem pod spodem, i z linią między pozycjami. */
@Composable private fun ListaWyboru(otwarta: Boolean, zamknij: () -> Unit, wybrana: String, opcje: List<Pair<String, String>>, m: Modifier = Modifier, napis: @Composable (String) -> Unit, zmien: (String) -> Unit) = MaterialTheme.colorScheme.let { kol ->
    DropdownMenu(otwarta, zamknij, m, DpOffset(0.dp, 6.dp), shape = MaterialTheme.shapes.medium, containerColor = kol.surfaceContainerHighest, shadowElevation = 12.dp, border = BorderStroke(1.5.dp, kol.outline)) {
        opcje.forEachIndexed { i, (k, n) ->
            if (i > 0) HorizontalDivider(color = kol.outline.copy(alpha = .45f))
            DropdownMenuItem({ napis(n) }, { zamknij(); zmien(k) }, Modifier.background(if (k == wybrana) kol.primaryContainer else Color.Transparent).semantics { selected = k == wybrana }, contentPadding = PaddingValues(16.dp, 0.dp),
                colors = if (k == wybrana) MenuDefaults.itemColors(textColor = kol.onPrimaryContainer, trailingIconColor = kol.onPrimaryContainer) else MenuDefaults.itemColors(), trailingIcon = if (k == wybrana) ({ Icon(Icons.Filled.Check, null) }) else null)
        }
    }
}

private const val DRUK_PO_POLSKU = "Druk zostaje po polsku, bo taki przyjmuje urząd. Przetłumaczone są objaśnienia."
/** Przycisk z językiem i lista do wyboru. Nazwy są w swoich językach, żeby każdy znalazł swoją. */
@Composable fun WyborJezyka(krotko: Boolean) {
    var otwarty by remember { mutableStateOf(false) }; val app = LocalContext.current.applicationContext; val kod = Jezyk.teraz.kod
    Box {
        OutlinedButton({ otwarty = true }, Modifier.semantics { contentDescription = t("Język") + ": " + JEZYKI[kod] }, contentPadding = PaddingValues(if (krotko) 12.dp else 20.dp, 8.dp)) { Surowy(if (krotko) kod.uppercase() else JEZYKI.getValue(kod), style = MaterialTheme.typography.titleSmall) }
        ListaWyboru(otwarty, { otwarty = false }, kod, JEZYKI.toList(), napis = { Surowy(it, style = MaterialTheme.typography.bodyLarge) }) { k -> app.getSharedPreferences("petent", 0).edit().putString("jezyk", k).apply(); (app as Aplikacja).jezyk(k) }
    }
}

/** Cyrylica nie ma wąskiej czcionki numerka, więc najdłuższe słowo zmniejszamy do szerokości odcinka. */
private fun rozmiar(s: String, szer: Int, zwykly: Int) = if (s.none { it in '\u0400'..'\u04FF' }) zwykly else minOf(zwykly, (szer / (.66f * s.split(' ', '-').maxOf { it.length })).toInt())
/** Dokument jako numerek z kolejki: na odcinku skrót, za perforacją nazwa i stan. */
@Composable fun Numerek(d: DokInfo, zaczety: Boolean = false, klik: () -> Unit) {
    val z = LocalZnaki.current; val s = d.stan(); val sk = t(d.skrot.ifEmpty { d.nazwa }); val zly = s == Stan.NIEAKTUALNY || s == Stan.WYGASL; val linia = MaterialTheme.colorScheme.outlineVariant
    Surface(Modifier.fillMaxWidth().clip(NumerekKsztalt(104.dp)).clickable(role = Role.Button, onClick = klik), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.height(IntrinsicSize.Min).heightIn(min = 76.dp)) {
            Box(Modifier.width(104.dp).fillMaxHeight().background(if (zly) MaterialTheme.colorScheme.errorContainer else z.numerek).padding(8.dp), Alignment.Center) {
                Text(sk, color = if (zly) MaterialTheme.colorScheme.onErrorContainer else z.naNumerku, fontFamily = Numerkowy, fontSize = rozmiar(sk, 88, if (sk.length > 8) 18 else 25).sp, lineHeight = 1.08.em, textAlign = TextAlign.Center)
            }
            Column(Modifier.weight(1f).drawBehind { drawLine(linia, Offset(0f, 10.dp.toPx()), Offset(0f, size.height - 10.dp.toPx()), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))) }.padding(16.dp, 12.dp), Arrangement.spacedBy(2.dp, Alignment.CenterVertically)) {
                Text(if (uprosc(d.skrot) == uprosc(d.nazwa)) d.krotko else d.nazwa, style = MaterialTheme.typography.titleSmall)
                if (uprosc(d.skrot) != uprosc(d.nazwa)) Text(d.krotko, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val stan = when (s) { Stan.NIEAKTUALNY -> "Urząd zmienił wzór"; Stan.WYGASL -> "Wzór już nie obowiązuje"; Stan.PRZYSZLY -> "Obowiązuje od ${dataPl(d.waznyOd)}"; Stan.AKTUALNY -> if (zaczety) "Zaczęty, dokończ" else "" }
                if (stan.isNotEmpty()) Text(stan, style = MaterialTheme.typography.labelMedium, color = if (zly) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable private fun StareDane(m: Magazyn) {
    val dni = m.wersja.let { m.dane.dniOdSprawdzenia() }; val zakres = rememberCoroutineScope()
    if (dni > 3) Uwaga(if (dni > 900) "Te dane nie były jeszcze sprawdzane w sieci." else "Dane sprawdzono ${ile(dni.toInt(), "dzień", "dni", "dni")} temu. Połącz się z internetem, żeby mieć pewność, że wzory są aktualne.", akcja = if (m.trwa) "Sprawdzam…" else "Sprawdź teraz") { zakres.launch { m.aktualizuj(true) } }
}

@Composable private fun Gora(tytul: String, jezyk: Boolean, idz: (String) -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) { Text(tytul, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium); if (jezyk) WyborJezyka(true); IconButton({ idz("szukaj:") }) { Icon(Icons.Filled.Search, "Szukaj") }; IconButton({ idz("o:") }) { Icon(Icons.Filled.Info, "O aplikacji") } }

// --- zakładka Dokumenty
@Composable fun EkranGlowny(m: Magazyn, idz: (String) -> Unit) = LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
    item { Gora("Dokumenty", false, idz) }
    item { StareDane(m) }
    val szkice = m.szkice.mapNotNull { s -> m.dokumenty.find { it.id == s } }
    if (szkice.isNotEmpty()) { item { Naglowek("Zaczęte") }; items(szkice, { "s" + it.id }) { Numerek(it, true) { idz("dok:${it.id}") } } }
    item { Naglowek("Wybierz rodzaj dokumentu", Modifier.padding(top = if (szkice.isEmpty()) 4.dp else 14.dp)) }
    val kat = m.dokumenty.groupBy { it.kategoria }
    items((KATEGORIE.keys + kat.keys).distinct().filter { it in kat }) { k ->
        Ramka(klik = { idz("kat:$k") }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Text(k, style = MaterialTheme.typography.titleLarge); Text(KATEGORIE[k].orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text("${kat.getValue(k).size}", fontFamily = Numerkowy, fontSize = 24.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 8.dp)); Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable fun EkranKategorii(m: Magazyn, k: String, idz: (String) -> Unit, wroc: () -> Unit) = Scaffold(topBar = { Pasek(k, wroc) }) { p ->
    var dzial by rememberSaveable { mutableStateOf(WSZYSTKO) }
    LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val dok = m.dokumenty.filter { it.kategoria == k }; val dzialy = dok.map { it.dzial }.distinct()
        if (dzialy.size > 1) item { Rozwijana("Dział", dzial, (listOf(WSZYSTKO) + dzialy.map { it.ifEmpty { NAJCZESTSZE } }).distinct().map { it to it }) { dzial = it } }
        dok.groupBy { it.dzial.ifEmpty { NAJCZESTSZE } }.filterKeys { dzial == WSZYSTKO || it == dzial }.forEach { (n, l) ->
            if (dzialy.size > 1) item(key = "n$n") { Naglowek(n, Modifier.padding(top = 8.dp)) }
            items(l, { it.id }) { Numerek(it, it.id in m.szkice) { idz("dok:${it.id}") } }
        }
    }
}
private const val WSZYSTKO = "Wszystkie działy"; private const val NAJCZESTSZE = "Najczęstsze"

@Composable fun EkranSzukania(m: Magazyn, idz: (String) -> Unit, wroc: () -> Unit) {
    var w by rememberSaveable { mutableStateOf("") }; val fokus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (w.isEmpty()) fokus.requestFocus() }
    Scaffold(topBar = { Pasek("Szukaj", wroc) }) { p ->
        Column(Modifier.padding(p).padding(horizontal = 20.dp)) {
            Szukajka(w, { w = it }, "Np. meldunek, samochód, urodzenie", Modifier.focusRequester(fokus))
            val d = m.dokumenty.filter { pasuje(temat(w), doSzukania("${it.nazwa} ${it.krotko} ${it.kategoria} ${it.skrot} ${t(it.nazwa)} ${t(it.krotko)} ${t(it.kategoria)}")) }; val s = m.sprawy.filter { pasuje(temat(w), doSzukania("${it.nazwa} ${it.kto} ${it.kategoria} ${t(it.nazwa)} ${t(it.kto)} ${t(it.kategoria)}")) }
            LazyColumn(contentPadding = PaddingValues(0.dp, 16.dp, 0.dp, 32.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (w.isBlank()) return@LazyColumn
                if (d.isEmpty() && s.isEmpty()) item { Surowy(t("Nic nie pasuje do „{0}”. Spróbuj innego słowa, np. nazwy formularza albo urzędu.", w), style = MaterialTheme.typography.bodyMedium) }
                if (d.isNotEmpty()) { item { Naglowek("Dokumenty") }; items(d, { "d" + it.id }) { Numerek(it, it.id in m.szkice) { idz("dok:${it.id}") } } }
                if (s.isNotEmpty()) { item { Naglowek("Sprawy", Modifier.padding(top = 8.dp)) }; items(s, { "s" + it.id }) { WierszSprawy(it) { idz("sprawa:${it.id}") } } }
            }
        }
    }
}

// --- jeden dokument
/** Druki, które często składa się razem z tym. */
@Composable fun ColumnScope.Razem(m: Magazyn, d: Dokument, idz: (String) -> Unit) { val r = m.zNim(d); if (r.isNotEmpty()) { Naglowek("Może się też przydać"); r.forEach { Numerek(it, it.id in m.szkice) { idz("dok:${it.id}") } } } }
@Composable fun EkranDokumentu(m: Magazyn, id: String, idz: (String) -> Unit, wroc: () -> Unit) {
    val info = m.dokumenty.find { it.id == id } ?: return wroc(); val d = remember(m.wersja, id) { m.dane.dokument(id) }; val www = strona(); val z = LocalZnaki.current; val s = info.stan()
    val sprawdzono = maxOf(info.sprawdzono, m.dane.druki?.stan(id)?.sprawdzono.orEmpty())
    var usun by remember { mutableStateOf(false) }; val zaczety = id in m.szkice
    if (usun) AlertDialog({ usun = false }, { TextButton({ m.schowek.usun(id); m.odswiezSzkice(); usun = false }) { Text("Usuń dane") } }, dismissButton = { TextButton({ usun = false }) { Text("Zostaw") } }, title = { Text("Usunąć wpisane dane?") }, text = { Text("Formularz będzie znowu pusty. Tego nie da się cofnąć.") })
    Scaffold(topBar = { Pasek("", wroc) }) { p ->
        Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(20.dp, 0.dp, 20.dp, 32.dp), Arrangement.spacedBy(14.dp)) {
            val zly = s == Stan.NIEAKTUALNY || s == Stan.WYGASL
            if (zly) {
                Uwaga(if (s == Stan.WYGASL) "Ten wzór obowiązywał do ${dataPl(info.waznyDo)}. Urząd nie przyjmie już takiego druku. Z aplikacji zniknie ${dataPl(info.znika().toString())}, razem z tym, co w nim wpisano." else "Ten wzór jest nieaktualny. Urząd go zmienił, a aplikacja nie zdążyła jeszcze przygotować nowego. Nie korzystaj z niego, bo wrócisz z niczym.", true,
                    if (info.nastepca.isNotEmpty()) "Przejdź do nowego wzoru" else "Pobierz aktualny ze strony urzędu") { if (info.nastepca.isNotEmpty()) idz("dok:${info.nastepca}") else www(d.strona) }
            }
            m.dane.druki?.stan(id)?.takeIf { it.opis.isNotEmpty() && it.baza == d.plik }?.let { x -> Uwaga((listOf(t(x.opis)) + x.lista.map { "• " + t(it) }).joinToString("\n"), x.dokument == null, if (x.dokument == null) "Pobierz aktualny ze strony urzędu" else null) { www(d.strona) } }
            Surface(Modifier.fillMaxWidth(), NumerekKsztalt(132.dp, 9.dp), if (zly) MaterialTheme.colorScheme.errorContainer else z.numerek, if (zly) MaterialTheme.colorScheme.onErrorContainer else z.naNumerku) {
                Row(Modifier.height(IntrinsicSize.Min).heightIn(min = 124.dp)) {
                    Box(Modifier.width(132.dp).fillMaxHeight().padding(10.dp), Alignment.Center) { val sk = t(info.skrot.ifEmpty { d.nazwa }); Text(sk, fontFamily = Numerkowy, fontSize = rozmiar(sk, 112, if (sk.length > 8) 26 else 38).sp, lineHeight = 1.08.em, textAlign = TextAlign.Center) }
                    val kreska = if (zly) MaterialTheme.colorScheme.onErrorContainer else z.naNumerku
                    Column(Modifier.weight(1f).drawBehind { drawLine(kreska.copy(alpha = .55f), Offset(0f, 14.dp.toPx()), Offset(0f, size.height - 14.dp.toPx()), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))) }.padding(18.dp, 14.dp).fillMaxHeight(), Arrangement.spacedBy(4.dp, Alignment.CenterVertically)) {
                        if (uprosc(info.skrot) != uprosc(d.nazwa)) Text(d.nazwa, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge); Text(d.krotko, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (!zly) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = CircleShape, color = z.dobrzeTlo) { Icon(if (s == Stan.PRZYSZLY) Icons.Filled.DateRange else Icons.Filled.Check, null, Modifier.padding(4.dp).size(16.dp), z.dobrze) }
                Text(if (s == Stan.PRZYSZLY) "Ten wzór obowiązuje dopiero od ${dataPl(info.waznyOd)}." else "Wzór aktualny" + if (sprawdzono.isNotEmpty()) ", sprawdzony ${dataPl(sprawdzono)}" else "", style = MaterialTheme.typography.labelMedium)
            }
            Button({ idz("druk:$id") }, Modifier.fillMaxWidth().heightIn(min = 54.dp), colors = if (zly) ButtonDefaults.outlinedButtonColors() else ButtonDefaults.buttonColors(), border = if (zly) ButtonDefaults.outlinedButtonBorder(true) else null) {
                Text(when { zly -> "Pokaż stary wzór mimo to"; zaczety -> "Dokończ wypełnianie"; d.tryb == "druk" -> "Otwórz i wypełnij"; else -> "Otwórz wzór" }, style = MaterialTheme.typography.titleSmall)
            }
            if (zaczety) TextButton({ usun = true }) { Text("Usuń wpisane dane") }
            if (Jezyk.teraz.kod != "pl") Uwaga(DRUK_PO_POLSKU)
            if (d.trybOpis.isNotEmpty()) Uwaga(d.trybOpis)
            if (d.przygotuj.isNotEmpty()) Ramka { Naglowek("Przygotuj, zanim zaczniesz"); Punkty(d.przygotuj) }
            Ramka { Para("Kiedy", d.kiedy); Para("Gdzie", d.gdzie); if (d.uwaga.isNotEmpty()) Para("Warto wiedzieć", d.uwaga) }
            val sp = m.sprawy.filter { id in it.dokumenty }
            if (sp.isNotEmpty()) { Naglowek("Do jakiej sprawy"); sp.forEach { WierszSprawy(it) { idz("sprawa:${it.id}") } } }
            Razem(m, d, idz)
            Zrodlo("Skąd jest ten wzór", d.wydawca, d.wersja, sprawdzono, d.plik, d.strona)
        }
    }
}

// --- sprawy
/** Początek opisu kosztu do listy spraw. */
private fun krotkiKoszt(k: String): String { val pl = k.substringBefore('.').substringBefore(", a"); val x = t(pl); return if (x == pl && t(k) != k) t(k).substringBefore(". ").removeSuffix(".") else x }
@Composable fun WierszSprawy(s: Sprawa, klik: () -> Unit) = Ramka(klik = klik) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(s.nazwa, style = MaterialTheme.typography.titleSmall)
            Text(if (s.nieaktualna.isNotEmpty()) "Urząd zmienił informacje, sprawdź u źródła" else listOf(t(if (s.online.isNotEmpty()) "Online" else "Bez drogi online"), krotkiKoszt(s.koszt).let { if (it.length > 42) it.take(40).substringBeforeLast(' ') + "…" else it }.let { k -> if (k.getOrNull(1)?.isUpperCase() == true) k else k.replaceFirstChar { it.lowercase() } }).filter { it.isNotEmpty() }.joinToString(", ") { it }.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.bodySmall, color = if (s.nieaktualna.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable fun EkranSpraw(m: Magazyn, idz: (String) -> Unit) {
    var w by rememberSaveable { mutableStateOf("") }; var k by rememberSaveable { mutableStateOf("Popularne") }; val sprawy = remember(m.wersja) { m.sprawy }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Gora("Petent", true, idz) }
        item { StareDane(m) }
        m.szkice.firstNotNullOfOrNull { s -> m.dokumenty.find { it.id == s } }?.let { d -> item { Naglowek("Zaczęte") }; item { Numerek(d, true) { idz("dok:${d.id}") } } }
        item { Szukajka(w, { w = it }, "Co chcesz załatwić?") }
        if (w.isBlank()) item { Rozwijana("Rodzaj sprawy", k, (listOf("Popularne") + sprawy.map { it.kategoria }.distinct()).map { it to it }) { k = it } }
        val l = if (w.isBlank()) sprawy.filter { if (k == "Popularne") it.popularna else it.kategoria == k } else sprawy.filter { pasuje(temat(w), doSzukania("${it.nazwa} ${it.kto} ${it.kategoria} ${it.przygotuj} ${t(it.nazwa)} ${t(it.kto)} ${t(it.kategoria)}")) }
        if (l.isEmpty()) item { Text("Nie ma takiej sprawy. Spróbuj innego słowa.", style = MaterialTheme.typography.bodyMedium) }
        items(l, { it.id }) { WierszSprawy(it) { idz("sprawa:${it.id}") } }
    }
}

@Composable private fun Droga(nazwa: String, tak: Boolean, opis: String, akcja: String? = null, klik: () -> Unit = {}) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    val z = LocalZnaki.current
    Surface(shape = CircleShape, color = if (tak) z.dobrzeTlo else MaterialTheme.colorScheme.surfaceVariant) { Icon(if (tak) Icons.Filled.Check else Icons.Filled.Close, if (tak) "Tak" else "Nie", Modifier.padding(5.dp).size(18.dp), if (tak) z.dobrze else MaterialTheme.colorScheme.onSurfaceVariant) }
    Column(Modifier.weight(1f)) { Text(nazwa, style = MaterialTheme.typography.titleSmall); if (opis.isNotEmpty()) SelectionContainer { Text(opis, style = MaterialTheme.typography.bodyMedium) }; if (akcja != null) TextButton(klik, contentPadding = PaddingValues(0.dp, 8.dp)) { Text(akcja) } }
}

@Composable fun EkranSprawy(m: Magazyn, id: String, idz: (String) -> Unit, urzad: (String) -> Unit, wroc: () -> Unit) {
    val s = m.sprawy.find { it.id == id } ?: return wroc(); val www = strona(); val c = LocalContext.current
    Scaffold(topBar = { Pasek("", wroc) }) { p ->
        Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(20.dp, 0.dp, 20.dp, 32.dp), Arrangement.spacedBy(14.dp)) {
            Text(s.nazwa, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
            if (s.nieaktualna.isNotEmpty()) Uwaga("Urząd zmienił stronę z tą sprawą. Zanim pójdziesz, porównaj kwoty i terminy ze źródłem.", true, "Otwórz stronę urzędu") { www(s.zrodlo) }
            Text(s.kto, style = MaterialTheme.typography.bodyLarge)
            Ramka { Para("Koszt", s.koszt); Para("Termin", s.termin); Para("Ile się czeka", s.czas) }
            if (s.przygotuj.isNotEmpty()) Ramka { Naglowek("Co przygotować"); Punkty(s.przygotuj) }
            if (s.kroki.isNotEmpty()) Ramka {
                Naglowek("Krok po kroku"); var nr = 0; val etapy = listOf("Zanim zaczniesz" to s.przed, "Załatwianie" to s.kroki, "Co dalej" to s.po).filter { it.second.isNotEmpty() }
                etapy.forEach { (n, l) -> if (etapy.size > 1) Text(n, Modifier.padding(top = 4.dp), MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall); Kroki(l, nr); nr += l.size }
            }
            if (s.problem.isNotEmpty()) Ramka { Naglowek("Gdy coś pójdzie nie tak"); Punkty(s.problem) }
            val d = s.dokumenty.mapNotNull(m::druk).distinct().filter { it.stan() != Stan.PRZYSZLY }
            if (d.isNotEmpty()) { Naglowek("Dokumenty do wypełnienia"); d.forEach { Numerek(it, it.id in m.szkice) { idz("dok:${it.id}") } } }
            Ramka {
                Naglowek("Jak to załatwić")
                Droga("Przez internet", s.online.isNotEmpty(), if (s.online.isEmpty()) "Tej sprawy nie załatwisz online." else s.onlineOpis, if (s.online.isNotEmpty()) "Otwórz stronę" else null) { www(s.online) }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                s.mobywatel?.let { x ->
                    Droga("W aplikacji mObywatel", true, t("Wybierz kolejno: {0}.", x.gdzie) + "\n" + t(x.opis), "Otwórz mObywatel") { mobywatel(c) }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                val e = s.email
                when (e?.rodzaj) {
                    "tak" -> Droga("E-mailem", true, "${e.adres}\n${e.opis}", "Napisz wiadomość") { mail(c, e.adres) }
                    "opis" -> Droga("E-mailem", true, e.opis)
                    "pytania" -> Droga("E-mailem", false, t("Tylko pytania: {0}. Wniosku tak nie złożysz.", e.adres), "Zadaj pytanie") { mail(c, e.adres) }
                    else -> Droga("E-mailem", false, "Zwykły e-mail nie wystarczy, urząd zostawi taki wniosek bez rozpoznania.")
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Droga("Osobiście lub pocztą", s.gdzie.isNotEmpty(), listOf(s.gdzie, s.osobiscie).filter { it.isNotEmpty() }.joinToString("\n").ifEmpty { "Tej sprawy nie załatwia się w okienku." }, if (s.urzad in RODZAJE) "Znajdź urząd" else null) { urzad(s.urzad) }
            }
            if (s.uwaga.isNotEmpty()) Uwaga(s.uwaga)
            Zrodlo("Skąd są te informacje", s.wydawca, "", s.sprawdzono, "", s.zrodlo)
        }
    }
}

// --- urzędy
@Composable fun EkranUrzedow(m: Magazyn, rodzaj: String, wPoblizu: Boolean = false, zuzyte: () -> Unit = {}, zmien: (String) -> Unit) {
    val odRazu = remember { wPoblizu }; var w by rememberSaveable { mutableStateOf("") }; LaunchedEffect(Unit) { if (odRazu) w = ""; zuzyte() }; val c = LocalContext.current; val www = strona(); val wszystkie by produceState<List<Urzad>?>(null, m.wersja) { value = m.urzedy() }
    val tego = remember(wszystkie, rodzaj) { wszystkie?.filter { it.rodzaj == rodzaj } }
    Column(Modifier.fillMaxSize().padding(20.dp, 12.dp, 20.dp, 0.dp), Arrangement.spacedBy(10.dp)) {
        Text("Znajdź urząd", Modifier.padding(vertical = 7.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        Szukajka(w, { w = it }, "Miasto, gmina lub kod pocztowy")
        Rozwijana("Rodzaj urzędu", rodzaj, RODZAJE.toList(), zmien)
        if (rodzaj == "paszporty") Text("Paszport wyrobisz też w terenowych punktach paszportowych. Ich adresy są na stronie urzędu wojewódzkiego.", style = MaterialTheme.typography.bodySmall)
        if (tego == null) CircularProgressIndicator() else if (w.isBlank()) MapaUrzedow(m, tego, odRazu, Modifier.weight(1f).padding(bottom = 12.dp)) else LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val x = tego.filter { pasuje(w, it.szukane) }.sortedBy { if (uprosc(it.miasto).startsWith(uprosc(w.trim()))) 0 else 1 }
            if (x.isEmpty()) item { Text("Nie ma tu takiego urzędu. Sprawdź pisownię albo wpisz nazwę powiatu, bo niektóre urzędy obsługują kilka gmin.", style = MaterialTheme.typography.bodyMedium) }
            items(x.take(60)) { u ->
                Ramka {
                    Surowy(u.nazwa, style = MaterialTheme.typography.titleSmall)
                    SelectionContainer { Column { Surowy(adresPocztowy(u), style = MaterialTheme.typography.bodyMedium); if (u.ade.isNotEmpty()) Text("e-Doręczenia: ${u.ade}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }
                    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ prowadz(c, u) }) { Text("Google Maps") }
                        if (u.tel.length >= 7) OutlinedButton({ otworz(c, Intent(Intent.ACTION_DIAL, Uri.parse("tel:${u.tel}"))) }) { Text("Zadzwoń") }
                        if (u.www.isNotEmpty()) OutlinedButton({ www(u.www) }) { Text("Strona") }
                    }
                }
            }
            if (x.size > 60) item { Text("Pokazuję 60 z ${x.size}. Doprecyzuj miejscowość.", style = MaterialTheme.typography.bodySmall) }
            item { Text("Dane: Katalog Podmiotów Publicznych, dane.gov.pl. Przed wizytą zadzwoń i sprawdź godziny przyjęć.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

// --- powiadomienia
@Composable fun EkranPowiadomien(m: Magazyn, idz: (String) -> Unit) {
    val c = LocalContext.current; val zm = remember(m.wersja) { m.zmiany }; val byly = remember { m.przeczytane }; LaunchedEffect(m.wersja) { m.przeczytano() }
    var zgoda by remember { mutableStateOf(Build.VERSION.SDK_INT < 33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED) }
    val pros = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { zgoda = it }; val zakres = rememberCoroutineScope(); val z = LocalZnaki.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Row(verticalAlignment = Alignment.CenterVertically) { Text("Powiadomienia", Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.headlineMedium); IconButton({ zakres.launch { m.aktualizuj(true) } }, enabled = !m.trwa) { if (m.trwa) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.Refresh, "Sprawdź teraz") } } }
        m.komunikat?.let { k -> item { Uwaga(k, akcja = "Zamknij") { m.komunikat = null } } }
        item { StareDane(m) }
        if (!zgoda) item { Uwaga("Petent może dać znać od razu, gdy urząd zmieni wzór.", akcja = "Włącz powiadomienia") { pros.launch(Manifest.permission.POST_NOTIFICATIONS) } }
        if (zm.isEmpty()) item { Text("Na razie nic się nie zmieniło. Gdy urząd zmieni wzór, przeczytasz tu, co dokładnie i czy aplikacja ma już nowy.", style = MaterialTheme.typography.bodyMedium) }
        items(zm, { it.id }) { x ->
            val (nazwa, kolor, na) = when (x.rodzaj) { "nieaktualny" -> Triple("Nieaktualny", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer); "naprawiony" -> Triple("Znowu aktualny", z.dobrzeTlo, z.dobrze); "zmiana" -> Triple("Co się zmieniło", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer); else -> Triple("Zapowiedź", z.uwagaTlo, z.uwaga) }
            Ramka(klik = if (x.cel.isEmpty()) null else ({ idz(if (x.typ == "sprawa") "sprawa:${x.cel}" else "dok:${x.cel}") })) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) { Surface(shape = MaterialTheme.shapes.small, color = kolor, contentColor = na) { Text(nazwa, Modifier.padding(8.dp, 4.dp), style = MaterialTheme.typography.labelMedium) }; Text(dataPl(x.data), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); if (x.id !in byly) Text("Nowe", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary) }
                Text(x.tytul, style = MaterialTheme.typography.titleSmall); Text(x.tresc, style = MaterialTheme.typography.bodyMedium); if (x.lista.isNotEmpty()) Punkty(x.lista)
            }
        }
    }
}

// --- o aplikacji
@Composable fun EkranOAplikacji(m: Magazyn, wroc: () -> Unit) {
    val zakres = rememberCoroutineScope(); var usun by remember { mutableStateOf(false) }
    if (usun) AlertDialog({ usun = false }, { TextButton({ m.schowek.usunWszystko(); m.polozenia.usun(); m.odswiezSzkice(); usun = false; m.komunikat = "Wszystkie wpisane dane zostały usunięte z telefonu." }) { Text("Usuń wszystko") } }, dismissButton = { TextButton({ usun = false }) { Text("Zostaw") } }, title = { Text("Usunąć wszystkie wpisane dane?") }, text = { Text("Znikną wszystkie zaczęte formularze i zdjęcia. Tego nie da się cofnąć.") })
    Scaffold(topBar = { Pasek("O aplikacji", wroc) }) { p ->
        Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(20.dp, 4.dp, 20.dp, 32.dp), Arrangement.spacedBy(16.dp)) {
            m.komunikat?.let { k -> Uwaga(k, akcja = "Zamknij") { m.komunikat = null } }
            androidx.compose.material3.Text(buildAnnotatedString { append(t("Znasz to: brakuje jednego załącznika, rubryka wypełniona nie tak, proszę wrócić jutro.") + " "); withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(t("Urzędniczy ping-pong.")) } }, style = MaterialTheme.typography.headlineSmall)
            Text("Petent powstał po to, żeby już nigdy nie trzeba było niepotrzebnie wracać do urzędu i znowu stać w tych kolejkach. Sprawdź przed wyjściem z domu, co wypełnić, co zabrać i czy w ogóle trzeba tam jechać.", style = MaterialTheme.typography.bodyLarge)
            Uwaga("Petent to nieoficjalna aplikacja. Nie jest powiązana z żadnym urzędem i nie zastępuje porady prawnej ani podatkowej.")
            Ramka { Naglowek("Język"); WyborJezyka(false); Text(DRUK_PO_POLSKU, style = MaterialTheme.typography.bodyMedium) }
            Ramka {
                Naglowek("Skąd wiadomo, że wzory są aktualne"); Text("Dwa razy dziennie automat porównuje wzory i opisy spraw ze stronami urzędów. Gdy coś się zmieni, przygotowuje nową wersję i daje znać w powiadomieniach.", style = MaterialTheme.typography.bodyMedium)
                Text("Ostatnie sprawdzenie: ${m.wersja.let { dataPl(m.dane.indeks.sprawdzono) }}", style = MaterialTheme.typography.bodyMedium); OutlinedButton({ zakres.launch { m.aktualizuj(true) } }, enabled = !m.trwa) { Text(if (m.trwa) "Sprawdzam…" else "Sprawdź teraz") }
            }
            Ramka { Naglowek("Twoje dane"); Text("To, co wpisujesz, zostaje w tym telefonie i jest zaszyfrowane. Aplikacja nie ma kont, reklam ani śledzenia i nigdzie tego nie wysyła. Kto dostanie gotowy PDF, decydujesz Ty.", style = MaterialTheme.typography.bodyMedium); OutlinedButton({ usun = true }) { Text("Usuń wszystkie wpisane dane") } }
            Ramka { Naglowek("Mapa i lokalizacja"); Text("Aplikacja czyta położenie telefonu tylko na ekranie mapy, żeby pokazać najbliższe urzędy. Nie zapisuje go i nikomu nie wysyła. Serwer mapy widzi, który fragment mapy oglądasz, a usługa adresowa GUGiK, o które urzędy pyta aplikacja.", style = MaterialTheme.typography.bodyMedium); Text("Mapa: OpenFreeMap, © OpenMapTiles, dane © autorzy OpenStreetMap. Urzędy: Katalog Podmiotów Publicznych, dane.gov.pl. Punkty adresowe: GUGiK. Miejscowości: GeoNames, CC BY 4.0.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text("Wersja ${BuildConfig.VERSION_NAME}. Czcionka Barlow, licencja OFL 1.1.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
