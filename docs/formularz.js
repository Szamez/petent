// Ekran wypełniania i gotowy dokument.
import {Pioro, blad, oczysc, ladnie, przenies, zOpisem, pdf, nazwaPliku, ile, duza, przelicz, prywatny} from './logika.js';

const BEZ_WPISU = ['podpis', 'urzad'], BEZ_KRESKI = ['podpis', 'urzad', 'foto', 'ptak', 'opcje', 'skresl'], CYFROWE = ['pesel', 'nip', 'peselnip', 'regon', 'krs', 'konto', 'data', 'rok', 'kod'];
let zywe = null;   // wpisy otwartego formularza, gdyby przeglądarka nie pozwoliła ich zapisać

const obrazek = adres => new Promise((ok, zle) => { const i = new Image(); i.onload = () => ok(i); i.onerror = zle; i.src = adres; });
async function zPliku(blob) { const u = URL.createObjectURL(blob); try { const i = await obrazek(u); await i.decode?.(); return i; } finally { setTimeout(() => URL.revokeObjectURL(u), 1000); } }

async function wczytaj(k) {
  const {d, P} = k; if (zywe?.id === d.id && zywe.wersja === d.wersja) return zywe;
  let w = {}, uwaga = null; const x = P.czytaj('szkic.' + d.id);
  if (x) { const [n, bez] = przenies(d, x.w); w = n; if (bez >= 0) uwaga = 'Urząd zmienił ten druk, odkąd zaczęto go wypełniać. Wpisy przeniesione do nowego wzoru, sprawdź każdą rubrykę.' + (bez > 0 ? ` Do wpisania od nowa: ${bez}.` : ''); }
  const f = P.czytaj('foto.' + d.id); let foto = null; if (f) try { foto = await obrazek(f); } catch { /* uszkodzone zdjęcie: wybierze się nowe */ }
  return zywe = {id: d.id, wersja: d.wersja, w, foto, uwaga};
}

/** Strona wzoru z wpisami. szer: szerokość płótna w pikselach. */
function rysujStrone(c, d, nr, tlo, w, foto, szer, kreskuj) {
  const s = d.strony[nr], W = szer, H = Math.round(szer * s.h / s.w); if (c.width !== W || c.height !== H) { c.width = W; c.height = H; }
  const x = c.getContext('2d', {alpha: false}); x.fillStyle = '#fff'; x.fillRect(0, 0, W, H); x.imageSmoothingQuality = 'high'; x.drawImage(tlo, 0, 0, W, H);
  const p = new Pioro(x, W, H, W / s.w); d.pola.filter(q => q.s === nr).forEach(q => { const v = w[q.id] ?? ''; if (kreskuj && !v.trim() && !BEZ_KRESKI.includes(q.typ)) p.przekresl(q); else p.pole(q, v, foto); });
}

export async function formularz(k) {
  const {h, t, surowy, okno, przyciskIk, P, d, naglowek} = k, S = await wczytaj(k), {w} = S, pola = d.pola.filter(p => p.typ !== 'urzad'); let nr = 0, zoom = 1, wybrane = null, lista = false, tlo = null, zyje = true, ostrzezono = false;
  if (S.uwaga) { okno(null, S.uwaga); S.uwaga = null; }
  const zapisz = () => {
    const x = zOpisem(d, w), ok = P.zapisz('szkic.' + d.id, x && {w: x, kiedy: Date.now()}); if (!ok && !ostrzezono) { ostrzezono = true; okno(null, 'Nie udało się zapisać wpisów na tym urządzeniu. Zapisz gotowy PDF, zanim zamkniesz stronę.'); }
  };
  const plotno = h('canvas', {'aria-hidden': 'true'}), kartka = h('div.kartka', null, plotno), okienko = h('div.okienko', null, kartka), panel = h('div.panel'), lst = h('div.rubryki'), srodek = h('div.srodek', null, okienko, lst);
  const przelacz = h('button.okragly', {onclick: () => { lista = !lista; wybierz(null); }});
  const e = h('div.formularz', null, h('header.pasek', null, przyciskIk('wstecz', 'Wróć', k.wroc), h('h1', null, d.nazwa), przelacz, h('a.tekstowy', {href: '#gotowe:' + d.id}, 'Gotowe')), srodek, panel);

  const rysuj = () => { if (tlo && !lista) rysujStrone(plotno, d, nr, tlo, w, S.foto, 2000); };
  function stanPola(b, p) { const v = w[p.id] ?? ''; b.className = 'pole ' + (blad(p, v) ? 'zle' : v.trim() ? 'pelne' : p.typ === 'podpis' ? 'podpis' : 'puste') + (p === wybrane ? ' wybrane' : ''); }
  async function pokazStrone(n) {
    nr = n; tlo = null; kartka.classList.add('czeka'); kartka.style.aspectRatio = `${d.strony[n].w} / ${d.strony[n].h}`; kartka.querySelectorAll('.pole').forEach(b => b.remove());
    kartka.append(...pola.filter(p => p.s === n).map(p => { const b = h('button.pole', {'aria-label': p.t, onclick: () => wybierz(p)}); b.dataset.id = p.id; Object.assign(b.style, {left: p.x * 100 + '%', top: p.y * 100 + '%', width: p.w * 100 + '%', height: p.h * 100 + '%'}); stanPola(b, p); return b; }));
    try { const i = await zPliku(await (await k.plik(d.strony[n].plik)).blob()); if (!zyje || nr !== n) return; tlo = i; kartka.classList.remove('czeka'); rysuj(); }
    catch { if (zyje && nr === n) okno(null, 'Nie udało się pobrać danych. Sprawdź połączenie z internetem.', 'Spróbuj jeszcze raz', () => pokazStrone(n)); }
  }
  /** Zmienia powiększenie tak, żeby punkt strony (fx, fy) został pod punktem okna (ox, oy). */
  function przybliz(z, fx, fy, ox, oy) { zoom = Math.min(6, Math.max(1, z)); kartka.style.width = zoom * 100 + '%'; const r = kartka.getBoundingClientRect(); okienko.scrollLeft = fx * r.width - ox + kartka.offsetLeft; okienko.scrollTop = fy * r.height - oy + kartka.offsetTop; }
  function doPola(p) {
    const z1 = Math.max(zoom, Math.min(3.2, Math.max(1.6, .88 / p.w))), z0 = zoom, k0 = kartka.getBoundingClientRect(), o = okienko.getBoundingClientRect(), W = o.width, H = o.height;
    const fx = p.w * z1 > .95 ? p.x + (W / 2 - 12) / (W * z1) : p.x + p.w / 2, fy = p.y + p.h / 2, ox0 = k0.left - o.left + fx * k0.width, oy0 = k0.top - o.top + fy * k0.height;
    if (matchMedia('(prefers-reduced-motion: reduce)').matches) return przybliz(z1, fx, fy, W / 2, H / 2);
    const s = performance.now(), krok = c => { if (!zyje || wybrane !== p) return; const u = Math.min(1, (c - s) / 220), q = 1 - (1 - u) ** 3; przybliz(z0 + (z1 - z0) * q, fx, fy, ox0 + (W / 2 - ox0) * q, oy0 + (H / 2 - oy0) * q); if (u < 1) requestAnimationFrame(krok); }; requestAnimationFrame(krok);
  }
  // Dwa palce powiększają stronę, jeden przesuwa ją zwykłym przewijaniem.
  let szczypta = null; const dwa = (z, o) => { const [a, b] = z; return {r: Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY), x: (a.clientX + b.clientX) / 2 - o.left, y: (a.clientY + b.clientY) / 2 - o.top}; };
  okienko.addEventListener('touchstart', z => { if (z.touches.length !== 2) return; const o = okienko.getBoundingClientRect(), g = dwa(z.touches, o), r = kartka.getBoundingClientRect(); szczypta = {r: g.r, zoom, fx: (g.x + o.left - r.left) / r.width, fy: (g.y + o.top - r.top) / r.height}; }, {passive: true});
  okienko.addEventListener('touchmove', z => { if (!szczypta || z.touches.length !== 2) return; z.preventDefault(); const g = dwa(z.touches, okienko.getBoundingClientRect()); przybliz(szczypta.zoom * g.r / szczypta.r, szczypta.fx, szczypta.fy, g.x, g.y); }, {passive: false});
  okienko.addEventListener('touchend', () => { szczypta = null; }); okienko.addEventListener('gesturestart', z => z.preventDefault());
  okienko.addEventListener('wheel', z => { if (!z.ctrlKey) return; z.preventDefault(); const o = okienko.getBoundingClientRect(), r = kartka.getBoundingClientRect(); przybliz(zoom * Math.exp(-z.deltaY / 200), (z.clientX - r.left) / r.width, (z.clientY - r.top) / r.height, z.clientX - o.left, z.clientY - o.top); }, {passive: false});

  const opis = p => { const v = w[p.id] ?? ''; return p.typ === 'podpis' ? t('Podpis długopisem po wydrukowaniu') : !v.trim() ? t('Puste') : p.typ === 'ptak' ? t('Zaznaczone') : p.typ === 'foto' ? t('zdjęcie') : p.typ === 'opcje' || p.typ === 'skresl' ? v.split(',').map(i => t(p.op[i]?.t ?? '')).filter(Boolean).join(', ') || t('Zaznaczone') : ladnie(p, v); };
  function pokazListe() {
    lst.replaceChildren(...pola.flatMap((p, i) => { const q = pola[i - 1], b = blad(p, w[p.id]); return [(p.s !== q?.s || (p.sek ?? '') !== (q.sek ?? '')) && h('h2', null, surowy(p.sek || t(`Strona ${p.s + 1}`))), h('button.wpis', {onclick: () => wybierz(p)}, h('span', null, p.t), h('small' + (b ? '.blad' : w[p.id]?.trim() ? '.stan' : ''), null, b ? b : surowy(opis(p))))].filter(Boolean); }));
  }
  function wybierz(p, pisze) {
    const byla = lista, inna = p && p.s !== nr; wybrane = p; if (p) lista = false;
    e.classList.toggle('zLista', lista); przelacz.replaceChildren(k.ik(lista ? 'dokument' : 'lista')); przelacz.setAttribute('aria-label', t(lista ? 'Pokaż formularz' : 'Pokaż listę rubryk'));
    if (lista) pokazListe(); if (inna) pokazStrone(p.s); else if (byla !== lista) rysuj();
    kartka.querySelectorAll('.pole').forEach(b => stanPola(b, pola.find(x => x.id === b.dataset.id)));
    panel.replaceChildren(...(p ? rubryka(p) : lista ? [] : dolnyPasek())); panel.scrollTop = 0; if (p && pisze) panel.querySelector('input[type=text],input[type=email],input[type=tel],textarea')?.focus({preventScroll: true}); if (p) doPola(p);
  }
  const dolnyPasek = () => [h('div.strony', null, przyciskIk('wstecz', 'Poprzednia strona', () => { pokazStrone(nr - 1); wybierz(null); }, {disabled: nr === 0}), h('div', {role: 'status'}, h('b', null, `Strona ${nr + 1} z ${d.strony.length}`), h('small', null, pola.some(p => p.s === nr) ? 'Dotknij żółtej rubryki' : 'Na tej stronie nic nie wpisujesz')), przyciskIk('dalej', 'Następna strona', () => { pokazStrone(nr + 1); wybierz(null); }, {disabled: nr === d.strony.length - 1}))];
  function rubryka(p) {
    const skok = o => { const q = pola[pola.indexOf(p) + o], pisze = panel.contains(document.activeElement) && /INPUT|TEXTAREA/.test(document.activeElement.tagName) && document.activeElement.type !== 'checkbox' && document.activeElement.type !== 'radio'; if (q) wybierz(q, pisze); };
    const err = h('p.blad', {role: 'alert'}), zmien = v => { przelicz(d, w, p.id, v); zapisz(); rysuj(); kartka.querySelectorAll('.pole').forEach(b => stanPola(b, pola.find(x => x.id === b.dataset.id))); bl(); }, bl = () => { const b = blad(p, w[p.id]); err.textContent = b ? t(b) : ''; err.hidden = !b; }; bl();
    // Przyciski nie zabierają fokusu, więc klawiatura zostaje otwarta przy przejściu do następnej rubryki.
    const bezFokusu = z => z.preventDefault();
    return [h('div.tresc', null, h('div.wiersz.gora', null, h('div.reszta', null, p.sek && h('small', null, surowy(p.sek)), naglowek(p.t)), przyciskIk('zamknij', 'Zamknij rubrykę', () => wybierz(null))), h('p', null, p.o), p.p && h('small.stan', null, `Przygotuj: ${p.p}`), wpis(p, zmien, () => skok(1)), err, k.zNim(d).filter(x => k.L.wymienia(`${p.t} ${p.o}`, x)).map(x => h('a.obrys', {href: '#dok:' + x.id}, surowy(t('Otwórz {0}', t(x.skrot || x.nazwa))))), p.wz && h('details', null, h('summary', null, 'Pokaż tekst ze wzoru'), h('small', {lang: 'pl'}, surowy(p.wz)))),
      h('div.wiersz.miedzy', null, h('button.tekstowy', {onpointerdown: bezFokusu, onclick: () => skok(-1), disabled: pola[0] === p}, 'Poprzednia'), h('button.glowny', {onpointerdown: bezFokusu, onclick: () => skok(1), disabled: pola.at(-1) === p}, 'Następna rubryka'))];
  }
  function wpis(p, zmien, dalej) {
    const v = w[p.id] ?? '', wybor = (tekst, typ, tak, klik) => { const i = h('input', {type: typ, name: 'wybor', onclick: () => klik(i)}); i.checked = tak; return h('label.wybor', null, i, h('span', null, surowy(duza(t(tekst))))); };
    if (BEZ_WPISU.includes(p.typ)) return null;
    if (p.typ === 'ptak') return wybor('Zaznacz krzyżykiem', 'checkbox', !!v, i => zmien(i.checked ? 'x' : ''));
    if (p.typ === 'opcje') return p.op.map((o, n) => wybor(o.t || 'Zaznacz', 'checkbox', v.split(',').includes('' + n), i => { const z = new Set((w[p.id] ?? '').split(',').filter(Boolean)); z[i.checked ? 'add' : 'delete']('' + n); zmien([...z].sort((a, b) => a - b).join(',')); }));
    if (p.typ === 'skresl') return p.op.map((o, n) => wybor(o.t, 'radio', v === '' + n, i => { if (w[p.id] === '' + n) { i.checked = false; zmien(''); } else zmien('' + n); }));
    if (p.typ === 'foto') return zdjecie(k, S, b => { S.foto = b; const ok = P.zapisz('foto.' + d.id, b ? b.toDataURL('image/jpeg', .92) : null); zmien(b ? 'zdjęcie' : ''); if (!ok) okno(null, 'Nie udało się zapisać wpisów na tym urządzeniu. Zapisz gotowy PDF, zanim zamkniesz stronę.'); wybierz(p); });
    const wiele = !p.k?.length && p.typ === 'tekst' && p.h - ((p.g ?? p.y) - p.y) > .045, naEkran = x => p.typ === 'data' ? [x.slice(0, 2), x.slice(2, 4), x.slice(4)].filter(Boolean).join('.') : x;
    const n = {data: 'Dzień, miesiąc, rok', kwota: 'Kwota w złotych', peselnip: 'PESEL albo NIP', konto: '26 cyfr'}[p.typ] ?? (p.k?.length && p.typ === 'tekst' ? `Najwyżej ${p.k.length} znaków` : 'Twój wpis');
    const i = h(wiele ? 'textarea' : 'input', {...(wiele ? {rows: '3'} : {type: p.typ === 'email' ? 'email' : p.typ === 'tel' ? 'tel' : 'text', enterkeyhint: 'next'}), inputmode: CYFROWE.includes(p.typ) ? 'numeric' : p.typ === 'kwota' ? 'decimal' : null, autocapitalize: p.typ === 'email' ? 'none' : 'sentences', autocomplete: 'off', autocorrect: 'off', spellcheck: 'false',
      oninput: () => {
        const x = oczysc(p, i.value), nowy = naEkran(x);
        if (nowy !== i.value) { const zn = p.typ === 'data' || p.typ === 'kod' ? i.value.slice(0, i.selectionStart).replace(/\D/g, '').length : -1, koniec = i.selectionStart >= i.value.length; let poz = Math.min(i.selectionStart, nowy.length); i.value = nowy; if (koniec) poz = nowy.length; else if (zn >= 0) for (poz = 0; poz < nowy.length && nowy.slice(0, poz).replace(/\D/g, '').length < zn;) poz++; if (p.typ !== 'email') i.setSelectionRange(poz, poz); }
        zmien(x); if (dz) dz.hidden = !!x;
      }, onkeydown: z => { if (z.key === 'Enter' && !wiele) { z.preventDefault(); dalej(); } }});
    i.value = naEkran(v); const dz = p.typ === 'data' && !p.t.includes('urodz') && h('button.tekstowy', {onclick: () => { const x = new Date(), y = [x.getDate(), x.getMonth() + 1].map(q => String(q).padStart(2, '0')).join('') + x.getFullYear(); i.value = naEkran(y); zmien(y); dz.hidden = true; }}, 'Wstaw dzisiejszą datę'); if (dz) dz.hidden = !!v;
    return [h('label.wpisywanie', null, h('span', null, n), i), dz];
  }
  e.koniec = () => { zyje = false; }; wybierz(null); pokazStrone(0); if (zywe.doPola) { const p = zywe.doPola; zywe.doPola = null; setTimeout(() => wybierz(pola.find(x => x.id === p))); }
  return e;
}

// --- zdjęcie 35 x 45 mm
const FW = 826, FH = 1062;
function zdjecie(k, S, zmien) {
  const {h, okno} = k, plik = h('input', {type: 'file', accept: 'image/*', hidden: true, onchange: async () => { const f = plik.files[0]; if (!f) return; try { kadruj(k, await zPliku(f), zmien); } catch { okno(null, 'Nie udało się otworzyć tego zdjęcia. Wybierz inne.'); } }});
  return [h('div.wiersz', null, plik, h('button.glowny', {onclick: () => plik.click()}, S.foto ? 'Zmień zdjęcie' : 'Wybierz zdjęcie'), S.foto && h('button.obrys', {onclick: () => zmien(null)}, 'Usuń')),
    S.foto && h('button.tekstowy', {onclick: () => { const c = document.createElement('canvas'); c.width = FW; c.height = FH; c.getContext('2d').drawImage(S.foto, 0, 0, FW, FH); c.toBlob(b => oddaj(b, nazwaPliku(k.d, 'jpg').replace('.jpg', '-zdjecie.jpg')), 'image/jpeg', .95); }}, 'Zapisz samo zdjęcie do wniosku online')];
}
function kadruj(k, b, gotowe) {
  const {h} = k, c = h('canvas.kadr', {width: FW, height: FH}), x = c.getContext('2d'), baza = Math.max(FW / b.naturalWidth, FH / b.naturalHeight), pal = new Map(); let z = 1, dx = 0, dy = 0;
  const rysuj = () => { const s = baza * z, W = b.naturalWidth * s, H = b.naturalHeight * s, lx = (W - FW) / 2, ly = (H - FH) / 2; dx = Math.min(lx, Math.max(-lx, dx)); dy = Math.min(ly, Math.max(-ly, dy)); x.fillStyle = '#fff'; x.fillRect(0, 0, FW, FH); x.imageSmoothingQuality = 'high'; x.drawImage(b, (FW - W) / 2 + dx, (FH - H) / 2 + dy, W, H); }; rysuj();
  const r = () => { const [p, q] = [...pal.values()]; return q ? Math.hypot(p.x - q.x, p.y - q.y) : 0; };
  c.addEventListener('pointerdown', e => { c.setPointerCapture(e.pointerId); pal.set(e.pointerId, {x: e.clientX, y: e.clientY}); });
  c.addEventListener('pointermove', e => { const p = pal.get(e.pointerId); if (!p) return; const sk = FW / c.clientWidth, r0 = r(); dx += (e.clientX - p.x) * sk / pal.size; dy += (e.clientY - p.y) * sk / pal.size; p.x = e.clientX; p.y = e.clientY; if (r0) { const m = Math.min(6, Math.max(1, z * r() / r0)) / z; z *= m; dx *= m; dy *= m; } rysuj(); });
  for (const n of ['pointerup', 'pointercancel']) c.addEventListener(n, e => pal.delete(e.pointerId));
  const suwak = h('input', {type: 'range', min: '1', max: '6', step: '0.02', 'aria-label': 'Przytnij do 35 x 45 mm', oninput: () => { const m = suwak.value / z; z *= m; dx *= m; dy *= m; rysuj(); }}); suwak.value = 1;
  k.okno('Przytnij do 35 x 45 mm', h('div.kadrowanie', null, h('p', null, 'Przesuwaj i przybliżaj dwoma palcami. Twarz ma zajmować 70–80% wysokości zdjęcia.'), c, suwak), 'Użyj zdjęcia', () => gotowe(c));
}

/** Arkusz udostępniania (Pliki, Drukuj, Wiadomości), a gdy przeglądarka go nie ma, zwykłe pobranie. */
async function oddaj(blob, nazwa) {
  const f = new File([blob], nazwa, {type: blob.type});
  if (navigator.canShare?.({files: [f]}) && matchMedia('(pointer: coarse)').matches) try { return await navigator.share({files: [f]}); } catch (e) { if (e.name === 'AbortError') return; }
  const a = document.createElement('a'); a.href = URL.createObjectURL(blob); a.download = nazwa; document.body.append(a); a.click(); a.remove(); setTimeout(() => URL.revokeObjectURL(a.href), 60000);
}

export async function gotowe(k) {
  const {h, t, surowy, d, naglowek, punkty, ramka, uwaga} = k, S = await wczytaj(k), {w} = S, n = Object.keys(w).length, zle = d.pola.map(p => [p, blad(p, w[p.id])]).filter(x => x[1]), podpisy = d.pola.filter(p => p.typ === 'podpis'); let plik = null, zyje = true;
  // PDF powstaje od razu, bo iPhone otwiera udostępnianie tylko bezpośrednio po dotknięciu przycisku.
  const guzik = h('button.glowny', {disabled: true, onclick: () => oddaj(plik, nazwaPliku(d))}, 'Przygotowuję PDF…'), bl = h('p.blad', {role: 'alert', hidden: true}, 'Nie udało się przygotować pliku. Sprawdź, czy w telefonie jest wolne miejsce.');
  (async () => {
    const c = document.createElement('canvas'), str = [];
    for (let i = 0; i < d.strony.length && zyje; i++) {
      rysujStrone(c, d, i, await zPliku(await (await k.plik(d.strony[i].plik)).blob()), w, S.foto, 2000, d.kreskuj);
      const b = await new Promise(r => c.toBlob(r, 'image/jpeg', .85)); str.push({jpg: new Uint8Array(await b.arrayBuffer()), px: c.width, py: c.height, w: d.strony[i].w, h: d.strony[i].h});
    }
    c.width = c.height = 0; plik = pdf(str); guzik.textContent = t('Zapisz, wydrukuj lub wyślij PDF'); guzik.disabled = false;
  })().catch(e => { console.error(e); guzik.hidden = true; bl.hidden = false; });
  const e = h('main', null, h('h1', null, d.nazwa), h('p', null, n === 0 ? 'Formularz jest pusty. Możesz go wydrukować i wypełnić długopisem.' : `Wypełnione: ${ile(n, 'rubryka', 'rubryki', 'rubryk')}.`), d.trybOpis && uwaga(d.trybOpis),
    zle.length > 0 && h('div.ramka.zla', null, naglowek('Popraw przed wydrukiem'), zle.slice(0, 20).map(([p, b]) => h('button.wpis', {onclick: () => { S.doPola = p.id; k.wroc(); }}, h('b', null, p.t), h('span', null, b)))), guzik, bl,
    (!d.tryb || d.tryb === 'druk') && ramka(naglowek(prywatny(d) ? 'Wydruk' : 'Zanim pójdziesz'), punkty(['Wydrukuj w skali 100%, na białym papierze A4', podpisy.length > 0 && `Podpisz długopisem w ${podpisy.length === 1 ? 'jednym miejscu' : podpisy.length + ' miejscach'}: ${podpisy.map(p => { const x = t(p.t); return k.kod() === 'de' ? x : x.toLowerCase(); }).join(', ')}`, d.kreskuj && 'Puste rubryki są już przekreślone, bo tak każe ten druk', ...(prywatny(d) ? [] : d.przygotuj ?? []).map(x => `Zabierz: ${x}`)].filter(Boolean)), !prywatny(d) && h('p', null, 'Nie wysyłaj tego pliku do urzędu zwykłym e-mailem. Bez podpisu elektronicznego urząd go nie rozpatrzy.')), k.razem(d));
  e.koniec = () => { zyje = false; }; return [h('header.pasek', null, k.przyciskIk('wstecz', 'Wróć', k.wroc), h('h1', null, 'Gotowy dokument')), e];
}
export const zapomnij = () => { zywe = null; };
