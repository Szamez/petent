package petent

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animate
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import kotlin.math.roundToInt

private val BEZ_WPISU = setOf("podpis", "urzad")

@Composable fun EkranFormularza(m: Magazyn, id: String, idz: (String) -> Unit, wroc: () -> Unit) {
    val ix = remember(id) { m.dane.indeks }; val d = remember(id) { m.dane.dokument(id, ix) }; val zakres = rememberCoroutineScope(); val ctx = LocalContext.current
    val w = remember(id) { mutableStateMapOf<String, String>().apply { try { val (wpisy, bezMiejsca) = Schowek.przenies(d, m.schowek.wczytaj(id)); putAll(wpisy)
        if (bezMiejsca >= 0) m.komunikat = "Urząd zmienił ten druk, odkąd zaczęto go wypełniać. Wpisy przeniesione do nowego wzoru, sprawdź każdą rubrykę." + if (bezMiejsca > 0) " Do wpisania od nowa: $bezMiejsca." else ""  } catch (_: Exception) { m.komunikat = "Nie udało się odczytać zaczętego formularza." } } }
    var foto by remember(id) { mutableStateOf(try { m.schowek.foto(id) } catch (_: Exception) { null }) }
    var nr by rememberSaveable(id) { mutableIntStateOf(0) }; var wybrane by rememberSaveable(id) { mutableStateOf<String?>(null) }; var lista by rememberSaveable { mutableStateOf(false) }; var gotowe by rememberSaveable { mutableStateOf(false) }
    val doWypelnienia = remember(d) { d.pola.filter { it.typ != "urzad" } }; val pole = d.pola.find { it.id == wybrane }
    // Zapis po krótkiej przerwie w pisaniu oraz przy wyjściu.
    val zapisz = { try { m.schowek.zapisz(id, Schowek.zOpisem(d, w.toMap())); m.odswiezSzkice() } catch (_: Exception) { m.komunikat = "Nie udało się zapisać wpisanych danych." } }
    LaunchedEffect(w.toMap()) { delay(600); withContext(Dispatchers.IO) { zapisz() } }
    val wyjdz = { zapisz(); wroc() }; val inny: (String) -> Unit = { zapisz(); idz(it) }
    fun skocz(o: Int) { val i = doWypelnienia.indexOfFirst { it.id == wybrane } + o; doWypelnienia.getOrNull(i)?.let { wybrane = it.id; nr = it.s } }
    m.komunikat?.let { k -> AlertDialog({ m.komunikat = null }, { TextButton({ m.komunikat = null }) { Text("Rozumiem") } }, text = { Text(k) }) }
    BackHandler { if (gotowe) gotowe = false else if (wybrane != null) wybrane = null else if (lista) lista = false else wyjdz() }

    if (gotowe) { zapisz(); return EkranGotowe(m, d, ix, w, foto, inny, { gotowe = false }) { wybrane = it.id; nr = it.s; gotowe = false; lista = false } }
    Scaffold(Modifier.imePadding(), topBar = {
        Pasek(d.nazwa, wyjdz) { IconButton({ lista = !lista; wybrane = null }) { Icon(if (lista) IkonaDokument else Icons.AutoMirrored.Filled.List, if (lista) "Pokaż formularz" else "Pokaż listę rubryk") }; TextButton({ gotowe = true }) { Text("Gotowe") } }
    }, bottomBar = {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 6.dp) {
            if (pole != null) Rubryka(d, pole, w[pole.id].orEmpty(), foto, { v -> val po = przelicz(d, w.toMap(), pole.id, v); w.keys.retainAll(po.keys); w.putAll(po) }, { b -> foto = b; m.schowek.zapiszFoto(id, b); if (b != null) w[pole.id] = "zdjęcie" else w.remove(pole.id) }, { wybrane = null }, { skocz(-1) }, { skocz(1) }, m.zNim(d).filter { wymienia("${pole.t} ${pole.o}", it) }, inny)
            else if (!lista) Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(8.dp, 6.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                IconButton({ nr-- }, enabled = nr > 0) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Poprzednia strona") }
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("Strona ${nr + 1} z ${d.strony.size}", style = MaterialTheme.typography.labelLarge); Text(if (d.pola.any { it.s == nr && it.typ != "urzad" }) "Dotknij żółtej rubryki" else "Na tej stronie nic nie wpisujesz", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                IconButton({ nr++ }, enabled = nr < d.strony.size - 1) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Następna strona") }
            }
        }
    }) { p ->
        if (lista) LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(20.dp, 8.dp, 20.dp, 32.dp)) {
            itemsIndexed(doWypelnienia, { _, x -> x.id }) { i, x ->
                val poprz = doWypelnienia.getOrNull(i - 1)
                if (x.s != poprz?.s || x.sek != poprz.sek) Surowy(x.sek.ifEmpty { t("Strona ${x.s + 1}") }, Modifier.padding(top = 18.dp, bottom = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { wybrane = x.id; nr = x.s }.padding(vertical = 10.dp)) {
                    Text(x.t, style = MaterialTheme.typography.bodyMedium); val v = w[x.id].orEmpty(); val b = blad(x, v)
                    Surowy(b?.let { t(it) } ?: opisWartosci(x, v), style = MaterialTheme.typography.bodySmall, color = if (b != null) MaterialTheme.colorScheme.error else if (v.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        } else Kartka(m, d, ix, nr, w, foto, pole, Modifier.padding(p)) { wybrane = it?.id }
    }
}

fun opisWartosci(p: Pole, w: String): String = when {
    p.typ == "podpis" -> t("Podpis długopisem po wydrukowaniu")
    w.isBlank() -> t("Puste")
    p.typ == "ptak" -> t("Zaznaczone")
    p.typ == "opcje" || p.typ == "skresl" -> w.split(",").mapNotNull { p.op.getOrNull(it.toIntOrNull() ?: -1)?.t?.let { o -> t(o) } }.joinToString(", ").ifEmpty { t("Zaznaczone") }
    p.typ == "foto" -> t(w)
    else -> ladnie(p, w)
}

/** Strona formularza: przybliżanie dwoma palcami, przesuwanie, dotknięcie rubryki. */
@Composable private fun Kartka(m: Magazyn, d: Dokument, ix: Indeks, nr: Int, w: Map<String, String>, foto: Bitmap?, wybrane: Pole?, mod: Modifier, klik: (Pole?) -> Unit) {
    val s = d.strony[nr]; var proba by remember { mutableIntStateOf(0) }; var brak by remember { mutableStateOf(false) }
    val obraz by produceState<Pair<Int, Bitmap>?>(null, nr, proba) { value = withContext(Dispatchers.IO) { try { nr to m.dane.obraz(s.plik, ix) } catch (_: Exception) { null } }; brak = value == null }
    LaunchedEffect(d.id, proba) { withContext(Dispatchers.IO) { try { m.dane.pobierzStrony(d, ix) } catch (_: Exception) { } } }
    var skala by remember(nr) { mutableFloatStateOf(1f) }; var ox by remember(nr) { mutableFloatStateOf(0f) }; var oy by remember(nr) { mutableFloatStateOf(0f) }
    BoxWithConstraints(mod.fillMaxSize().clipToBounds().background(MaterialTheme.colorScheme.surfaceVariant)) {
        val W = constraints.maxWidth.toFloat(); val okno = constraints.maxHeight.toFloat(); val H = W * s.h / s.w
        fun trzymaj() { ox = ox.coerceIn(minOf(0f, W - W * skala), 0f); oy = if (H * skala < okno) (okno - H * skala) / 2 else oy.coerceIn(okno - H * skala, 0f) }
        LaunchedEffect(nr, okno) { trzymaj() }
        // Wybrana rubryka podjeżdża na środek widocznego kawałka strony i robi się czytelna.
        LaunchedEffect(wybrane?.id, okno) {
            val p = wybrane?.takeIf { it.s == nr } ?: return@LaunchedEffect; val z0 = skala; val x0 = ox; val y0 = oy
            val z1 = maxOf(skala, (.88f / p.w).coerceIn(1.6f, 3.2f)); val x1 = (W / 2 - (p.x + p.w / 2) * W * z1).let { if (p.w * z1 > .95f) 12f - p.x * W * z1 else it }.coerceIn(W - W * z1, 0f); val y1 = (okno * .5f - (p.y + p.h / 2) * H * z1).coerceIn(minOf(0f, okno - H * z1), 0f)
            animate(0f, 1f) { t, _ -> skala = z0 + (z1 - z0) * t; ox = x0 + (x1 - x0) * t; oy = y0 + (y1 - y0) * t }
        }
        val b = obraz?.takeIf { it.first == nr }?.second
        if (b == null) Box(Modifier.fillMaxSize().padding(24.dp), Alignment.Center) {
            if (brak) Uwaga("Ten druk pobiera się przy pierwszym otwarciu. Połącz się z internetem i spróbuj jeszcze raz.", true, "Spróbuj jeszcze raz") { brak = false; proba++ } else CircularProgressIndicator()
        }
        else {
            val ib = remember(b) { b.asImageBitmap() }; val tu = remember(d, nr) { d.pola.filter { it.s == nr } }; val zolty = Color(0xFFFFCE3A); val niebieski = Color(0xFF1E3A8A); val czerwony = Color(0xFFB3261E)
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = t("Strona {0} formularza {1}. Rubryki przeczytasz i wypełnisz na liście rubryk.", "${nr + 1}", t(d.nazwa)) }
                .pointerInput(nr, okno) { detectTransformGestures { c, pan, zoom, _ -> val n = (skala * zoom).coerceIn(1f, 6f); ox = c.x - (c.x - ox) * n / skala + pan.x; oy = c.y - (c.y - oy) * n / skala + pan.y; skala = n; trzymaj() } }
                .pointerInput(nr, okno) {
                    detectTapGestures { t ->
                        val x = (t.x - ox) / (W * skala); val y = (t.y - oy) / (H * skala); val luz = 10.dp.toPx() / skala
                        klik(tu.filter { it.typ != "urzad" && x in it.x - luz / W..it.x + it.w + luz / W && y in it.y - luz / H..it.y + it.h + luz / H }.minByOrNull { p -> val dx = maxOf(p.x - x, 0f, x - p.x - p.w) * W; val dy = maxOf(p.y - y, 0f, y - p.y - p.h) * H; (dx + dy) * 1000 + p.w * p.h })
                    }
                }) {
                drawImage(ib, dstOffset = IntOffset(ox.roundToInt(), oy.roundToInt()), dstSize = IntSize((W * skala).roundToInt(), (H * skala).roundToInt()), filterQuality = FilterQuality.Medium)
                fun g(p: Pole) = Offset(ox + p.x * W * skala, oy + p.y * H * skala)
                fun r(p: Pole) = Size(p.w * W * skala, p.h * H * skala)
                tu.forEach { p ->
                    val v = w[p.id].orEmpty(); val zle = blad(p, v) != null
                    if (p.typ == "urzad") return@forEach
                    if (zle) drawRect(czerwony.copy(alpha = .18f), g(p), r(p)) else if (v.isBlank()) drawRect(zolty.copy(alpha = if (p.typ == "podpis") .14f else .30f), g(p), r(p))
                }
                drawIntoCanvas { c -> c.nativeCanvas.save(); c.nativeCanvas.translate(ox, oy); val pioro = Pioro(c.nativeCanvas, W * skala, H * skala, W * skala / s.w); tu.forEach { pioro.pole(it, w[it.id].orEmpty(), foto) }; c.nativeCanvas.restore() }
                wybrane?.takeIf { it.s == nr }?.let { drawRect(niebieski, g(it), r(it), style = Stroke(2.5.dp.toPx())) }
            }
        }
    }
}

private object KropkiWDacie : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val s = text.text; val o = buildString { s.forEachIndexed { i, c -> if (i == 2 || i == 4) append('.'); append(c) } }
        return TransformedText(AnnotatedString(o), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = if (offset <= 2) offset else if (offset <= 4) offset + 1 else offset + 2
            override fun transformedToOriginal(offset: Int) = (if (offset <= 2) offset else if (offset <= 5) offset - 1 else offset - 2).coerceIn(0, s.length)
        })
    }
}

/** Dolny panel: co to za rubryka, co przygotować i miejsce na wpis. */
@Composable fun Rubryka(d: Dokument, p: Pole, w: String, foto: Bitmap?, zmien: (String) -> Unit, zmienFoto: (Bitmap?) -> Unit, zamknij: () -> Unit, wstecz: () -> Unit, dalej: () -> Unit, inne: List<DokInfo> = emptyList(), idz: (String) -> Unit = {}) {
    var wzor by remember(p.id) { mutableStateOf(false) }
    // Przy pisaniu klawiatura zostaje otwarta i następna rubryka od razu przyjmuje tekst.
    var pisze by remember { mutableStateOf(false) }; val klawiatura = WindowInsets.ime.getBottom(LocalDensity.current) > 0; val nast = { pisze = klawiatura; dalej() }; val poprz = { pisze = klawiatura; wstecz() }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp, 10.dp, 20.dp, 10.dp)) {
        Column(Modifier.heightIn(max = 330.dp).verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
            Row { Column(Modifier.weight(1f).padding(top = 6.dp)) { if (p.sek.isNotEmpty()) Surowy(p.sek, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant); Naglowek(p.t) }; IconButton(zamknij) { Icon(Icons.Filled.Close, "Zamknij rubrykę") } }
            Text(p.o, style = MaterialTheme.typography.bodyMedium)
            if (p.p.isNotEmpty()) Text("Przygotuj: ${p.p}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            key(p.id) { Wpis(d, p, w, foto, zmien, zmienFoto, pisze, nast) }
            blad(p, w)?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
            inne.forEach { x -> OutlinedButton({ idz("dok:${x.id}") }) { Surowy(t("Otwórz {0}", t(x.skrot.ifEmpty { x.nazwa }))) } }
            if (p.wz.isNotEmpty()) { TextButton({ wzor = !wzor }, contentPadding = PaddingValues(0.dp, 4.dp)) { Text(if (wzor) "Ukryj tekst ze wzoru" else "Pokaż tekst ze wzoru") }; if (wzor) Surowy(p.wz, style = MaterialTheme.typography.bodySmall) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { TextButton(poprz) { Text("Poprzednia") }; Button(nast) { Text("Następna rubryka") } }
    }
}
@Composable private fun key(k: Any, t: @Composable () -> Unit) = androidx.compose.runtime.key(k) { t() }

@Composable private fun Wpis(d: Dokument, p: Pole, w: String, foto: Bitmap?, zmien: (String) -> Unit, zmienFoto: (Bitmap?) -> Unit, pisze: Boolean, dalej: () -> Unit) {
    when (p.typ) {
        in BEZ_WPISU -> Unit
        "ptak" -> Wybor("Zaznacz krzyżykiem", w.isNotEmpty(), Role.Checkbox) { zmien(if (w.isEmpty()) "x" else "") }
        "opcje" -> { val z = w.split(",").mapNotNull { it.toIntOrNull() }.toSet(); Column { p.op.forEachIndexed { i, o -> Wybor(o.t.ifEmpty { "Zaznacz" }, i in z, Role.Checkbox) { zmien((if (i in z) z - i else z + i).sorted().joinToString(",")) } } } }
        "skresl" -> Column { p.op.forEachIndexed { i, o -> Wybor(t(o.t).replaceFirstChar { it.uppercase() }, w == "$i", Role.RadioButton) { zmien(if (w == "$i") "" else "$i") } } }
        "foto" -> Zdjecie(d, foto, zmienFoto)
        else -> {
            val wielowiersz = p.k.isEmpty() && p.typ == "tekst" && p.h - ((p.g ?: p.y) - p.y) > .045f
            val fokus = remember { FocusRequester() }; LaunchedEffect(Unit) { if (pisze) fokus.requestFocus() }
            OutlinedTextField(w, { zmien(oczysc(p, it)) }, Modifier.fillMaxWidth().focusRequester(fokus), label = { Text(podpowiedz(p)) }, isError = blad(p, w) != null, singleLine = !wielowiersz, maxLines = if (wielowiersz) 5 else 1, visualTransformation = if (p.typ == "data") KropkiWDacie else VisualTransformation.None,
                keyboardOptions = KeyboardOptions(capitalization = if (p.typ == "email") KeyboardCapitalization.None else KeyboardCapitalization.Sentences, imeAction = if (wielowiersz) ImeAction.Default else ImeAction.Next, keyboardType = when (p.typ) { "pesel", "nip", "peselnip", "regon", "krs", "konto", "data", "rok", "kod" -> KeyboardType.Number; "kwota" -> KeyboardType.Decimal; "tel" -> KeyboardType.Phone; "email" -> KeyboardType.Email; else -> KeyboardType.Text }),
                keyboardActions = KeyboardActions(onNext = { dalej() }))
            if (p.typ == "data" && "urodz" !in p.t && w.isEmpty()) TextButton({ zmien(LocalDate.now().let { "%02d%02d%04d".format(it.dayOfMonth, it.monthValue, it.year) }) }, contentPadding = PaddingValues(0.dp, 4.dp)) { Text("Wstaw dzisiejszą datę") }
        }
    }
}
private fun podpowiedz(p: Pole) = when (p.typ) { "data" -> "Dzień, miesiąc, rok"; "kwota" -> "Kwota w złotych"; "peselnip" -> "PESEL albo NIP"; "konto" -> "26 cyfr"; else -> if (p.k.isNotEmpty() && p.typ == "tekst") "Najwyżej ${p.k.size} znaków" else "Twój wpis" }

@Composable private fun Wybor(t: String, tak: Boolean, rola: Role, klik: () -> Unit) = Row(Modifier.fillMaxWidth().toggleable(tak, role = rola) { klik() }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) { if (rola == Role.RadioButton) RadioButton(tak, null) else Checkbox(tak, null); Text(t, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium) }

// --- zdjęcie 35 x 45 mm
private const val FOTO_W = 826; private const val FOTO_H = 1062
@Composable private fun Zdjecie(d: Dokument, foto: Bitmap?, zmien: (Bitmap?) -> Unit) {
    val ctx = LocalContext.current; val zakres = rememberCoroutineScope(); var kadr by remember { mutableStateOf<Bitmap?>(null) }; var blad by remember { mutableStateOf(false) }
    val wybierz = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) zakres.launch { kadr = withContext(Dispatchers.IO) { wczytajZdjecie(ctx, u) }; blad = kadr == null } }
    val plik = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/jpeg")) { u -> if (u != null && foto != null) ctx.contentResolver.openOutputStream(u)?.use { foto.compress(Bitmap.CompressFormat.JPEG, 95, it) } }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ wybierz.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (foto == null) "Wybierz zdjęcie" else "Zmień zdjęcie") }
        if (foto != null) OutlinedButton({ zmien(null) }) { Text("Usuń") }
    }
    if (foto != null) TextButton({ plik.launch(nazwaPliku(d, "jpg").replace(".jpg", "-zdjecie.jpg")) }, contentPadding = PaddingValues(0.dp, 4.dp)) { Text("Zapisz samo zdjęcie do wniosku online") }
    if (blad) Text("Nie udało się otworzyć tego zdjęcia. Wybierz inne.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    kadr?.let { b -> Kadrowanie(b, { kadr = null }) { kadr = null; zmien(it) } }
}

fun wczytajZdjecie(ctx: android.content.Context, u: Uri): Bitmap? = try {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; ctx.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, o) }
    val probka = generateSequence(1) { it * 2 }.first { maxOf(o.outWidth, o.outHeight) / it <= 3000 }
    val b = ctx.contentResolver.openInputStream(u)!!.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = probka }) }!!
    val obrot = ctx.contentResolver.openInputStream(u)!!.use { when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)) { 3 -> 180f; 6 -> 90f; 8 -> 270f; else -> 0f } }
    if (obrot == 0f) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(obrot) }, true)
} catch (_: Exception) { null }

/** Wycina z obrazu prostokąt widoczny w ramce. z = przybliżenie, dx i dy = przesunięcie w ułamkach ramki. */
fun wytnij(b: Bitmap, z: Float, dx: Float, dy: Float): Bitmap {
    val s = maxOf(FOTO_W.toFloat() / b.width, FOTO_H.toFloat() / b.height) * z; val o = Bitmap.createBitmap(FOTO_W, FOTO_H, Bitmap.Config.ARGB_8888)
    android.graphics.Canvas(o).apply { drawColor(android.graphics.Color.WHITE); drawBitmap(b, Matrix().apply { postScale(s, s); postTranslate((FOTO_W - b.width * s) / 2 + dx * FOTO_W, (FOTO_H - b.height * s) / 2 + dy * FOTO_H) }, android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
    return o
}

@Composable private fun Kadrowanie(b: Bitmap, anuluj: () -> Unit, gotowe: (Bitmap) -> Unit) {
    var z by remember { mutableFloatStateOf(1f) }; var dx by remember { mutableFloatStateOf(0f) }; var dy by remember { mutableFloatStateOf(0f) }; val ib = remember(b) { b.asImageBitmap() }
    val baza = maxOf(FOTO_W.toFloat() / b.width, FOTO_H.toFloat() / b.height)
    fun lx() = (b.width * baza * z / FOTO_W - 1) / 2
    fun ly() = (b.height * baza * z / FOTO_H - 1) / 2
    AlertDialog(anuluj, { Button({ gotowe(wytnij(b, z, dx, dy)) }) { Text("Użyj zdjęcia") } }, dismissButton = { TextButton(anuluj) { Text("Anuluj") } }, title = { Text("Przytnij do 35 x 45 mm") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Przesuwaj i przybliżaj dwoma palcami. Twarz ma zajmować 70–80% wysokości zdjęcia.", style = MaterialTheme.typography.bodyMedium)
            Canvas(Modifier.fillMaxWidth(.8f).aspectRatio(35f / 45f).align(Alignment.CenterHorizontally).clipToBounds().background(Color.White).pointerInput(b) { detectTransformGestures { _, pan, zoom, _ -> z = (z * zoom).coerceIn(1f, 6f); dx = (dx + pan.x / size.width).coerceIn(-lx(), lx()); dy = (dy + pan.y / size.height).coerceIn(-ly(), ly()) } }) {
                val s = baza * z * size.width / FOTO_W; val sz = Size(b.width * s, b.height * s)
                drawImage(ib, dstOffset = IntOffset(((size.width - sz.width) / 2 + dx * size.width).roundToInt(), ((size.height - sz.height) / 2 + dy * size.height).roundToInt()), dstSize = IntSize(sz.width.roundToInt(), sz.height.roundToInt()))
                drawRect(Color(0xFF1E3A8A), style = Stroke(2.dp.toPx()))
            }
        }
    })
}

// --- gotowy dokument
@Composable fun EkranGotowe(m: Magazyn, d: Dokument, ix: Indeks, w: Map<String, String>, foto: Bitmap?, idz: (String) -> Unit, wroc: () -> Unit, popraw: (Pole) -> Unit) {
    val ctx = LocalContext.current; val zakres = rememberCoroutineScope(); var robi by remember { mutableStateOf(false) }; var blad by remember { mutableStateOf<String?>(null) }
    val zle = d.pola.mapNotNull { p -> blad(p, w[p.id].orEmpty())?.let { p to it } }; val ile = d.pola.count { !w[it.id].isNullOrBlank() }; val podpisy = d.pola.filter { it.typ == "podpis" }
    fun zPdf(co: (File) -> Unit) { robi = true; blad = null; zakres.launch { val f = withContext(Dispatchers.IO) { try { plikGotowy(ctx, nazwaPliku(d)).also { f -> f.outputStream().use { zapiszPdf(d, w, foto, { m.dane.obraz(it, ix) }, it) } } } catch (_: Exception) { null } }; robi = false; if (f == null) blad = "Nie udało się przygotować pliku. Sprawdź, czy w telefonie jest wolne miejsce." else co(f) } }
    val zapis = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { u -> if (u != null) zPdf { f -> try { ctx.contentResolver.openOutputStream(u)!!.use { o -> f.inputStream().use { it.copyTo(o) } }; blad = "Zapisane." } catch (_: Exception) { blad = "Nie udało się zapisać pliku w tym miejscu." } } }
    Scaffold(topBar = { Pasek("Gotowy dokument", wroc) }) { p ->
        Column(Modifier.padding(p).verticalScroll(rememberScrollState()).padding(20.dp, 4.dp, 20.dp, 32.dp), Arrangement.spacedBy(14.dp)) {
            Text(d.nazwa, style = MaterialTheme.typography.headlineSmall); Text(if (ile == 0) "Formularz jest pusty. Możesz go wydrukować i wypełnić długopisem." else "Wypełnione: ${ile(ile, "rubryka", "rubryki", "rubryk")}.", style = MaterialTheme.typography.bodyLarge)
            if (d.trybOpis.isNotEmpty()) Uwaga(d.trybOpis)
            if (zle.isNotEmpty()) Ramka(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer) { Naglowek("Popraw przed wydrukiem"); zle.take(20).forEach { (x, b) -> Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { popraw(x) }.padding(vertical = 6.dp)) { Text(x.t, style = MaterialTheme.typography.titleSmall); Text(b, style = MaterialTheme.typography.bodyMedium) } } }
            Button({ zPdf { drukuj(ctx, it, d.nazwa, d.strony.size) } }, Modifier.fillMaxWidth().heightIn(min = 54.dp), enabled = !robi) { if (robi) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else Text("Drukuj", style = MaterialTheme.typography.titleSmall) }
            OutlinedButton({ zapis.launch(nazwaPliku(d)) }, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = !robi) { Text("Zapisz PDF w telefonie") }
            OutlinedButton({ zPdf { wyslij(ctx, it, "application/pdf") } }, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = !robi) { Text("Wyślij plik") }
            blad?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
            if (d.tryb == "druk") Ramka {
                val prywatny = d.prywatny(); Naglowek(if (prywatny) "Wydruk" else "Zanim pójdziesz"); Punkty(listOfNotNull("Wydrukuj w skali 100%, na białym papierze A4", if (podpisy.isNotEmpty()) "Podpisz długopisem w ${if (podpisy.size == 1) "jednym miejscu" else "${podpisy.size} miejscach"}: ${podpisy.joinToString { t(it.t).let { x -> if (Jezyk.teraz.kod == "de") x else x.lowercase() } }}" else null, if (d.kreskuj) "Puste rubryki są już przekreślone, bo tak każe ten druk" else null) + (if (prywatny) emptyList() else d.przygotuj.map { "Zabierz: $it" }))
                if (!prywatny) Text("Nie wysyłaj tego pliku do urzędu zwykłym e-mailem. Bez podpisu elektronicznego urząd go nie rozpatrzy.", style = MaterialTheme.typography.bodyMedium)
            }
            Razem(m, d, idz)
        }
    }
}
