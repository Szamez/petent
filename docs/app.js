// Petent w przeglądarce. Te same dane, wzory i tłumaczenia co w aplikacji na Androida; wpisy zostają na urządzeniu.
import * as L from './logika.js';

const ONLINE = location.hostname.endsWith('.github.io');
const BAZA = ONLINE ? 'https://raw.githubusercontent.com/Szamez/petent/main/dane/' : new URL('../dane/', location.href).href;
// Strona nie może sama włączyć aplikacji, ale w sklepie zainstalowana ma przycisk „Otwórz”.
const MOBYWATEL = /iPhone|iPad|Macintosh/.test(navigator.userAgent) ? 'https://apps.apple.com/pl/app/mobywatel/id1339613469' : 'https://play.google.com/store/apps/details?id=pl.nask.mobywatel';
const DRUK_PO_POLSKU = 'Druk zostaje po polsku, bo taki przyjmuje urząd. Przetłumaczone są objaśnienia.';

// --- pamięć urządzenia
const P = {
  czytaj(k, d = null) { try { return JSON.parse(localStorage.getItem('petent.' + k)) ?? d; } catch { return d; } },
  /** false, gdy przeglądarka nie pozwala zapisać (tryb prywatny, brak miejsca). */
  zapisz(k, v) { try { if (v == null) localStorage.removeItem('petent.' + k); else localStorage.setItem('petent.' + k, JSON.stringify(v)); return true; } catch { return false; } },
  klucze(p) { return Object.keys(localStorage).filter(k => k.startsWith('petent.' + p)).map(k => k.slice(7 + p.length)); },
};
const zaczete = () => P.klucze('szkic.').map(id => [id, P.czytaj('szkic.' + id)?.kiedy ?? 0]).sort((a, b) => b[1] - a[1]).map(x => x[0]);
/** Sprawy i dokumenty z gwiazdką, np. „sprawa:dowod-nowy”, ostatnio dodane na początku. */
const zapisane = () => P.czytaj('zapisane', []);
const zapiszCel = (cel, ma) => { const l = zapisane().filter(x => x !== cel); P.zapisz('zapisane', ma ? [cel, ...l] : l); };
const usunSzkic = id => { P.zapisz('szkic.' + id, null); P.zapisz('foto.' + id, null); import('./formularz.js').then(m => m.zapomnij()); };

// --- dane: każdy plik sprawdzamy z sumą z indeksu i trzymamy pod nią na urządzeniu, więc działa też bez internetu
const D = {
  ix: null, sprawy: [], zmiany: [], urz: null, trwa: false,
  adres: suma => new URL('./dane/' + suma, location.href).href,
  async schowek() { try { return await caches.open('petent-dane'); } catch { return null; } },
  async plik(p, ix = D.ix) {
    const suma = ix.pliki[p]?.[0]; if (!suma) throw new Error('Brak pliku ' + p);
    const c = await D.schowek(), z = await c?.match(D.adres(suma)); if (z) return z;
    const r = await fetch(`${BAZA}${p}?${suma.slice(0, 12)}`, {credentials: 'omit'}); if (!r.ok) throw new Error(p + ' ' + r.status);
    const b = await r.arrayBuffer(), s = [...new Uint8Array(await crypto.subtle.digest('SHA-256', b))].map(x => x.toString(16).padStart(2, '0')).join('');
    if (s !== suma) throw new Error('Plik ' + p + ' jest uszkodzony');
    try { await c?.put(D.adres(suma), new Response(b)); } catch { /* brak miejsca: plik działa, tylko się nie zapisze */ }
    return new Response(b);
  },
  json: async (p, ix) => (await D.plik(p, ix)).json(),
  dokument: (id, ix) => D.json(`dokumenty/${id}.json`, ix),
  async urzedy() { return D.urz ??= (await D.json('urzedy.json')).map(L.naUrzad); },
  async przyjmij(ix) {
    if (![1, 2].includes(ix.format) || !ix.dokumenty?.length) throw new Error('Zły indeks');
    const [s, z, j] = await Promise.all([D.json('sprawy.json', ix), D.json('zmiany.json', ix), slownik(J.kod, ix)]);
    if (!s.length) throw new Error('Brak spraw'); ix.dokumenty.filter(d => L.zniknal(d)).forEach(d => usunSzkic(d.id)); ix.dokumenty = ix.dokumenty.filter(d => !L.zniknal(d));
    Object.assign(D, {ix, sprawy: s, zmiany: z, urz: null}); J = j;
    const l = zapisane(); if (l.length) P.zapisz('zapisane', [...new Set(l.map(c => c.startsWith('dok:') ? 'dok:' + (druk(c.slice(4))?.id ?? c.slice(4)) : c))]);   // gwiazdka przechodzi na następcę wycofanego druku
  },
  async start() {
    const c = await D.schowek(), z = await c?.match(D.adres('indeks'));
    if (z) try { await D.przyjmij(await z.json()); } catch { D.ix = null; }
    if (!D.ix) return D.aktualizuj();
    const sumy = new Set([...Object.values(D.ix.pliki).map(x => D.adres(x[0])), D.adres('indeks')]); for (const k of await c.keys()) if (!sumy.has(k.url)) c.delete(k);
  },
  async aktualizuj() {
    D.trwa = true;
    try {
      const r = await fetch(BAZA + 'indeks.json', {cache: 'no-cache', credentials: 'omit'}); if (!r.ok) throw new Error('indeks ' + r.status); const t = await r.text(), ix = JSON.parse(t);
      if (D.ix && Date.parse(ix.sprawdzono) <= Date.parse(D.ix.sprawdzono)) return false;
      await D.przyjmij(ix); try { await (await D.schowek())?.put(D.adres('indeks'), new Response(t)); } catch { /* jak wyżej */ } return true;
    } finally { D.trwa = false; }
  },
  dniOdSprawdzenia: () => Math.floor((Date.now() - Date.parse(D.ix.sprawdzono)) / 864e5),
};

// --- język
let J = new L.Jezyk(P.czytaj('jezyk') ?? [navigator.language.slice(0, 2)].find(x => x in L.JEZYKI) ?? 'en');
const slownik = async (kod, ix = D.ix) => new L.Jezyk(kod, kod === 'pl' ? {} : await D.json(`jezyki/${kod}.json`, ix));
const t = (s, ...nazwy) => nazwy.reduce((x, n, i) => x.replace(`{${i}}`, () => n), J.tlumacz(s));

// --- budowanie ekranu. Napisy w h() są tłumaczone; wpisy użytkownika i nazwy urzędów przechodzą przez surowy().
const surowy = s => document.createTextNode(s);
function h(tag, a, ...dzieci) {
  const [nazwa, ...klasy] = tag.split('.'), e = document.createElement(nazwa || 'div'); if (klasy.length) e.className = klasy.join(' ');
  for (const [k, v] of Object.entries(a ?? {})) {
    if (v == null || v === false) continue;
    if (k.startsWith('on')) e.addEventListener(k.slice(2), v); else if (k === 'aria-label' || k === 'placeholder') e.setAttribute(k, t(v)); else if (k in e && k !== 'list' && typeof v !== 'string') e[k] = v; else e.setAttribute(k, v === true ? '' : v);
  }
  if (nazwa === 'button') e.type = 'button';
  for (const d of dzieci.flat(9)) if (d != null && d !== false) e.append(typeof d === 'string' ? t(d) : d); return e;
}
const IKONY = {
  wstecz: 'M20 11H7.8l5.6-5.6L12 4l-8 8 8 8 1.4-1.4L7.8 13H20z', dalej: 'M8.6 16.6L13.2 12 8.6 7.4 10 6l6 6-6 6z', szukaj: 'M15.5 14h-.8l-.3-.3a6.5 6.5 0 1 0-.7.7l.3.3v.8l5 5 1.5-1.5zm-6 0a4.5 4.5 0 1 1 0-9 4.5 4.5 0 0 1 0 9z',
  info: 'M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20zm1 15h-2v-6h2zm0-8h-2V7h2z', uwaga: 'M1 21h22L12 2zm12-3h-2v-2h2zm0-4h-2v-4h2z', ok: 'M9 16.2L4.8 12l-1.4 1.4L9 19 21 7l-1.4-1.4z', zamknij: 'M19 6.4L17.6 5 12 10.6 6.4 5 5 6.4 10.6 12 5 17.6 6.4 19 12 13.4 17.6 19 19 17.6 13.4 12z',
  dokument: 'M14 2H6a2 2 0 0 0-2 2v16c0 1.1.9 2 2 2h12a2 2 0 0 0 2-2V8zm2 16H8v-2h8zm0-4H8v-2h8zm-3-5V3.5L18.5 9z', lista: 'M3 13h2v-2H3zm0 4h2v-2H3zm0-8h2V7H3zm4 4h14v-2H7zm0 4h14v-2H7zM7 7v2h14V7z', punkt: 'M12 2a7 7 0 0 0-7 7c0 5.3 7 13 7 13s7-7.700 7-13a7 7 0 0 0-7-7zm0 9.500a2.500 2.500 0 1 1 0-5 2.500 2.500 0 0 1 0 5z',
  dzwonek: 'M12 22a2 2 0 0 0 2-2h-4c0 1.100.9 2 2 2zm6-6v-5c0-3.100-1.600-5.600-4.500-6.300V4a1.500 1.500 0 0 0-3 0v.7C7.600 5.400 6 7.900 6 11v5l-2 2v1h16v-1z', odswiez: 'M17.700 6.300A8 8 0 1 0 19.700 14h-2.100A6 6 0 1 1 12 6c1.700 0 3.100.7 4.200 1.800L13 11h7V4z', plus: 'M19 13h-6v6h-2v-6H5v-2h6V5h2v6h6z', minus: 'M19 13H5v-2h14z',
  gwiazdka: 'M12 3.600l2.600 5.600 6.200.7-4.600 4.200 1.200 6.100L12 17.100l-5.400 3.100 1.200-6.100L3.200 9.900l6.200-.7z',
};
function ik(n, k = '') { const s = document.createElementNS('http://www.w3.org/2000/svg', 'svg'); s.setAttribute('viewBox', '0 0 24 24'); s.setAttribute('aria-hidden', 'true'); s.setAttribute('class', 'ik ' + k); const p = document.createElementNS('http://www.w3.org/2000/svg', 'path'); p.setAttribute('d', IKONY[n]); s.append(p); return s; }
const przyciskIk = (n, opis, klik, a) => h('button.okragly', {'aria-label': opis, onclick: klik, ...a}, ik(n));
const link = (adres, tekst, klasa = 'tekstowy') => /^(https|mailto|tel):/.test(adres) && h('a.' + klasa, {href: adres, ...(adres.startsWith('https') && {target: '_blank', rel: 'noopener noreferrer'})}, tekst);
const idz = x => { location.hash = x; };
const ramka = (...x) => h('div.ramka', null, x), naglowek = x => h('h2', null, x);
const punkty = l => h('ul.punkty', null, l.map(x => h('li', null, ik('ok'), h('span', null, surowy(L.duza(t(x)))))));
const para = (n, x) => x?.trim() && h('div', null, h('div.etykieta', null, n), h('div', null, x));
const uwaga = (x, grozna, ...akcja) => h('div.uwaga' + (grozna ? '.grozna' : ''), null, h('div', null, ik(grozna ? 'uwaga' : 'info'), h('span', null, x)), akcja);
const pasek = (tytul, ...akcje) => h('header.pasek', null, przyciskIk('wstecz', 'Wróć', wroc), h('h1', {hidden: !tytul}, tytul), !tytul && h('span.reszta'), akcje);
const strona = (...x) => h('main', null, x);
/** Pytanie z dwoma przyciskami albo sam komunikat. */
function okno(tytul, tresc, tak, akcja) {
  const o = h('dialog', null, tytul && h('h2', null, tytul), typeof tresc === 'string' ? h('p', null, tresc) : tresc, h('div.wiersz.prawo', null, akcja && h('button.tekstowy', {onclick: () => o.close()}, 'Anuluj'), h(akcja ? 'button.glowny' : 'button.tekstowy', {onclick: () => { o.close(); akcja?.(); }}, tak ?? 'Rozumiem')));
  o.addEventListener('close', () => o.remove()); document.body.append(o); o.showModal(); return o;
}
function wyborJezyka() {
  const s = h('select.jezyk', {'aria-label': 'Język', onchange: async () => { try { J = await slownik(s.value); P.zapisz('jezyk', s.value); } catch { okno(null, 'Nie udało się pobrać danych. Sprawdź połączenie z internetem.'); } rysuj(true); }}, Object.entries(L.JEZYKI).map(([k, n]) => h('option', {value: k}, surowy(n)))); s.value = J.kod; return s;
}

// --- wspólne części ekranów
/** Gwiazdka przy sprawie i dokumencie: pełna, gdy jest w zapisanych. */
function gwiazdka(cel) {
  const opis = () => t(zapisane().includes(cel) ? 'Usuń z zapisanych' : 'Dodaj do zapisanych'), stan = () => { g.classList.toggle('jest', zapisane().includes(cel)); g.setAttribute('aria-label', opis()); };
  const g = h('button.okragly.gwiazdka', {onclick: () => { zapiszCel(cel, !zapisane().includes(cel)); stan(); if (location.hash === '#zapisane') rysuj(true); }}, ik('gwiazdka')); stan(); return g;
}
const zGwiazdka = (wiersz, cel) => h('div.zGwiazdka', null, wiersz, gwiazdka(cel));
/** Przytrzymanie palcem. Safari nie zgłasza go samo, więc mierzymy czas, a kliknięcie po nim pomijamy. */
function przytrzymanie(e, akcja) {
  let czas, bylo = false; const stop = () => clearTimeout(czas), a = e.querySelector('a');
  a.classList.add('trzymany'); a.draggable = false;
  a.addEventListener('pointerdown', () => { bylo = false; czas = setTimeout(() => { bylo = true; akcja(); }, 500); });
  for (const z of ['pointerup', 'pointercancel', 'pointerleave', 'pointermove']) a.addEventListener(z, x => { if (z !== 'pointermove' || Math.hypot(x.movementX, x.movementY) > 4) stop(); });
  a.addEventListener('contextmenu', x => x.preventDefault()); a.addEventListener('click', x => { if (bylo) x.preventDefault(); }); return e;
}
function numerek(d) {
  const s = L.stan(d), zly = s === 'NIEAKTUALNY' || s === 'WYGASL', to = L.uprosc(d.skrot || '') === L.uprosc(d.nazwa), zacz = zaczete().includes(d.id);
  const st = {NIEAKTUALNY: 'Urząd zmienił wzór', WYGASL: 'Wzór już nie obowiązuje', PRZYSZLY: `Obowiązuje od ${L.dataPl(d.waznyOd)}`, AKTUALNY: zacz ? 'Zaczęty, dokończ' : ''}[s];
  return zGwiazdka(h('a.numerek' + (zly ? '.zly' : ''), {href: '#dok:' + d.id}, odcinek(d, 88, 18, 25), h('span.opis', null, h('b', null, to ? d.krotko : d.nazwa), !to && h('small', null, d.krotko), st && h('small.stan', null, st))), 'dok:' + d.id);
}
function odcinek(d, szer, maly, duzy) {
  const n = t(d.skrot || d.nazwa), zw = n.length > 8 ? maly : duzy, e = h('span.odcinek', null, surowy(n));
  // Cyrylica nie ma wąskiej czcionki numerka, więc najdłuższe słowo zmniejszamy do szerokości odcinka.
  e.style.fontSize = (/[\u0400-\u04FF]/.test(n) ? Math.min(zw, szer / (.66 * Math.max(...n.split(/[ -]/).map(x => x.length)))) : zw) + 'px'; return e;
}
function wierszSprawy(s) {
  const koszt = s.koszt ?? '', pl = koszt.split('.')[0].split(', a')[0]; let k = t(pl); if (k === pl && t(koszt) !== koszt) k = t(koszt).split('. ')[0].replace(/\.$/, ''); if (k.length > 42) k = k.slice(0, 40).replace(/ \S*$/, '') + '…';
  return zGwiazdka(h('a.ramka.wiersz', {href: '#sprawa:' + s.id}, h('span.reszta', null, h('b', null, s.nazwa), s.nieaktualna ? h('small.blad', null, 'Urząd zmienił informacje, sprawdź u źródła') : h('small', null, surowy(L.duza([t(s.online ? 'Online' : 'Bez drogi online'), /^.\p{Lu}/u.test(k) ? k : k.charAt(0).toLowerCase() + k.slice(1)].filter(Boolean).join(', ')))))), 'sprawa:' + s.id);
}
async function sprawdz() { try { await D.aktualizuj(); komunikat = 'Sprawdzone. Masz najnowsze dane, jakie przygotował Petent.'; } catch { komunikat = 'Nie udało się połączyć. Zostają dane zapisane w telefonie.'; } rysuj(true); }
let komunikat = null;
const pokazKomunikat = () => { const k = komunikat; komunikat = null; return k && uwaga(k); };
const sprawdzTeraz = () => h('button.obrys', {disabled: D.trwa, onclick: e => { e.currentTarget.disabled = true; e.currentTarget.textContent = t('Sprawdzam…'); sprawdz(); }}, D.trwa ? 'Sprawdzam…' : 'Sprawdź teraz');
const stareDane = () => { const n = D.dniOdSprawdzenia(); return n > 3 && uwaga(`Dane sprawdzono ${L.ile(n, 'dzień', 'dni', 'dni')} temu. Połącz się z internetem, żeby mieć pewność, że wzory są aktualne.`, false, sprawdzTeraz()); };
const nowe = () => { const c = P.czytaj('czytane', []); return D.zmiany.filter(z => !c.includes(z.id)); };
const szukajka = (w, zmien, podpowiedz) => { const i = h('input', {type: 'search', placeholder: podpowiedz, 'aria-label': podpowiedz, enterkeyhint: 'search', autocomplete: 'off', oninput: () => zmien(i.value)}); i.value = w; return h('label.szukajka', null, ik('szukaj'), i); };
const rozwijana = (nazwa, wybrana, opcje, zmien) => { const s = h('select', {'aria-label': nazwa, onchange: () => zmien(s.value)}, opcje.map(([k, n]) => h('option', {value: k}, n))); s.value = wybrana; return h('label.szukajka.rozwijana', null, s, ik('dalej')); };
const naTelefonie = () => navigator.standalone === false && !matchMedia('(display-mode: standalone)').matches && !P.czytaj('bezInstalacji');
const teksty = (...x) => L.doSzukania(x.join(' ') + ' ' + x.map(y => t(y)).join(' '));

// --- ekrany
const gora = (tytul, jezyk) => h('div.tytul', null, h('h1', null, tytul), jezyk && wyborJezyka(), h('a.okragly', {href: '#szukaj', 'aria-label': 'Szukaj'}, ik('szukaj')), h('a.okragly', {href: '#o', 'aria-label': 'O aplikacji'}, ik('info')));
const instalacja = () => naTelefonie() && h('div.uwaga', null, h('b', null, 'Zainstaluj Petenta na iPhonie'), h('span', null, 'W Safari dotknij przycisku udostępniania (kwadrat ze strzałką w górę), a potem „Do ekranu początkowego”. Petent będzie działał jak zwykła aplikacja, a zaczęte formularze nie znikną po kilku dniach.'), h('button.obrys', {onclick: e => { P.zapisz('bezInstalacji', true); e.currentTarget.parentNode.remove(); }}, 'Rozumiem'));
/** Druki, które często składa się razem z tym. */
const druk = id => { const d = D.ix.dokumenty.find(x => x.id === id); return d && L.stan(d) === 'WYGASL' && d.nastepca ? D.ix.dokumenty.find(x => x.id === d.nastepca) : d; };
const zNim = d => [...new Set((d.razem ?? []).map(druk))].filter(x => x && L.stan(x) === 'AKTUALNY');
const razem = d => { const r = zNim(d); return r.length > 0 && [naglowek('Może się też przydać'), r.map(numerek)]; };
/** Skąd pochodzi wzór albo opis sprawy: kto go wydał i gdzie to sprawdzić u źródła. */
const zrodlo = (tytul, wydawca, wersja, sprawdzono, plik, adres) => ramka(naglowek(tytul), wydawca && h('div', null, h('small', null, 'Źródło'), h('div', null, surowy(wydawca))), para('Wersja', wersja), para('Ostatnio porównane ze źródłem', sprawdzono && L.dataPl(sprawdzono)), !wydawca?.startsWith('Petent') && h('small', null, `${plik} ${adres}`.includes('https://www.gov.pl/') ? 'Strona gov.pl często nie wpuszcza automatu, który szuka zmian, więc te informacje mogą być starsze. Przed wizytą porównaj je ze stroną urzędu.' : 'Nowy wzór albo nowa opłata mogą pojawić się tu z opóźnieniem, zwykle do 12 godzin. Gdy sprawa jest ważna, zajrzyj też na stronę urzędu.'), plik && link(plik, 'Otwórz oryginalny druk', 'obrys'), link(adres, 'Otwórz stronę urzędu', 'obrys'));
const pamiec = {szukaj: '', sprawy: '', urzad: '', rodzaj: 'gmina'};
const grupuj = (l, klucz) => l.reduce((m, x) => m.set(klucz(x), [...(m.get(klucz(x)) ?? []), x]), new Map());
/** Kafelki po dwa w rzędzie: najpierw kategorie, a po kliknięciu ich podkategorie. */
const kafelki = l => h('div.kafelki', null, l.map(([nazwa, opis, ile, cel]) => h('a.ramka', {href: '#' + encodeURIComponent(cel).replace('%3A', ':')}, h('span.ile', null, surowy('' + ile), cel === 'zapisane' && ik('gwiazdka')), h('b', null, nazwa), opis && h('small', null, surowy(opis)))));
/** Kategoria: kafelki podkategorii, a gdy podkategoria jest wybrana albo tylko jedna, od razu lista. */
const zawezone = (cel, l, dzial, opis, wiersz) => {
  const dz = grupuj(l, dzial), [kat, wybrany] = cel.slice(cel.indexOf(':') + 1).split('|');
  return [pasek(wybrany ?? kat), strona(!wybrany && dz.size > 1 ? kafelki([...dz].map(([n, x]) => [n, x.slice(0, 3).map(y => t(opis(y))).join(', '), x.length, `${cel}|${n}`])) : (wybrany ? dz.get(wybrany) ?? [] : l).map(wiersz))];
};
const zapisaneSprawy = () => zapisane().map(c => D.sprawy.find(s => 'sprawa:' + s.id === c)).filter(Boolean), zapisaneDokumenty = () => zapisane().map(c => D.ix.dokumenty.find(d => 'dok:' + d.id === c)).filter(Boolean);
const kafelekZapisanych = () => { const l = [...zapisaneSprawy(), ...zapisaneDokumenty()]; return l.length ? [['Zapisane', l.slice(0, 3).map(x => t(x.nazwa)).join(', '), l.length, 'zapisane']] : []; };
const EKRANY = {
  zapisane: () => {
    const s = zapisaneSprawy(), d = zapisaneDokumenty(), poz = (x, cel, wiersz) => przytrzymanie(wiersz(x), () => okno('Usunąć z zapisanych?', x.nazwa, 'Usuń', () => { zapiszCel(cel, false); rysuj(true); }));
    return [pasek('Zapisane'), strona(h('small', null, s.length || d.length ? 'Przytrzymaj pozycję, żeby usunąć ją z zapisanych.' : 'Nic tu nie ma. Dotknij gwiazdki przy sprawie albo dokumencie, żeby mieć je pod ręką.'),
      s.length > 0 && [naglowek('Sprawy'), s.map(x => poz(x, 'sprawa:' + x.id, wierszSprawy))], d.length > 0 && [naglowek('Dokumenty'), d.map(x => poz(x, 'dok:' + x.id, numerek))])];
  },
  start: () => {
    const kat = grupuj(D.ix.dokumenty, d => d.kategoria), z = zaczete().map(id => D.ix.dokumenty.find(d => d.id === id)).filter(Boolean);
    return strona(gora('Dokumenty'),
      stareDane(), z.length > 0 && [naglowek('Zaczęte'), z.map(numerek)], naglowek('Wybierz rodzaj dokumentu'),
      kafelki([...kafelekZapisanych(), ...[...new Set([...Object.keys(L.KATEGORIE), ...kat.keys()])].filter(k => kat.has(k)).map(k => [k, t(L.KATEGORIE[k] ?? ''), kat.get(k).length, 'kat:' + k])]));
  },
  kat: x => zawezone('kat:' + x, D.ix.dokumenty.filter(d => d.kategoria === x.split('|')[0]), d => d.dzial || 'Najczęstsze', d => d.krotko, numerek),
  skat: x => zawezone('skat:' + x, D.sprawy.filter(s => s.kategoria === x.split('|')[0]), s => s.dzial ?? '', s => s.nazwa, wierszSprawy),
  szukaj: () => {
    const wyniki = h('div.lista'), pokaz = w => {
      pamiec.szukaj = w; if (!w.trim()) return wyniki.replaceChildren();
      const d = D.ix.dokumenty.filter(x => L.pasuje(L.temat(w), teksty(x.nazwa, x.krotko, x.kategoria, x.skrot))), s = D.sprawy.filter(x => L.pasuje(L.temat(w), teksty(x.nazwa, x.kto, x.kategoria)));
      wyniki.replaceChildren(...[!d.length && !s.length && h('p', null, surowy(t('Nic nie pasuje do „{0}”. Spróbuj innego słowa, np. nazwy formularza albo urzędu.', w))), d.length && naglowek('Dokumenty'), ...d.map(numerek), s.length && naglowek('Sprawy'), ...s.map(wierszSprawy)].filter(Boolean));
    };
    pokaz(pamiec.szukaj); const pole = szukajka(pamiec.szukaj, pokaz, 'Np. meldunek, samochód, urodzenie'); setTimeout(() => !pamiec.szukaj && pole.querySelector('input').focus()); return [pasek('Szukaj'), strona(pole, wyniki)];
  },
  dok: async id => {
    const i = D.ix.dokumenty.find(d => d.id === id); if (!i) return EKRANY.start(); const d = await D.dokument(id), s = L.stan(i), zly = s === 'NIEAKTUALNY' || s === 'WYGASL', zacz = zaczete().includes(id), sp = D.sprawy.filter(x => x.dokumenty?.includes(id));
    return [pasek('', gwiazdka('dok:' + id)), strona(
      zly && uwaga(s === 'WYGASL' ? `Ten wzór obowiązywał do ${L.dataPl(i.waznyDo)}. Urząd nie przyjmie już takiego druku. Z aplikacji zniknie ${L.dataPl(L.znika(i))}, razem z tym, co w nim wpisano.` : 'Ten wzór jest nieaktualny. Urząd go zmienił, a aplikacja nie zdążyła jeszcze przygotować nowego. Nie korzystaj z niego, bo wrócisz z niczym.', true, i.nastepca ? h('a.obrys', {href: '#dok:' + i.nastepca}, 'Przejdź do nowego wzoru') : link(d.strona, 'Pobierz aktualny ze strony urzędu', 'obrys')),
      h('div.numerek.wielki' + (zly ? '.zly' : ''), null, odcinek(i, 112, 26, 38), h('span.opis', null, L.uprosc(i.skrot || '') !== L.uprosc(d.nazwa) && h('h1.duzy', null, d.nazwa), h('span', null, d.krotko))),
      !zly && h('div.aktualny', null, ik('ok'), h('span', null, s === 'PRZYSZLY' ? `Ten wzór obowiązuje dopiero od ${L.dataPl(i.waznyOd)}.` : 'Wzór aktualny' + (i.sprawdzono ? `, sprawdzony ${L.dataPl(i.sprawdzono)}` : ''))),
      h('a.' + (zly ? 'obrys' : 'glowny'), {href: '#druk:' + id}, zly ? 'Pokaż stary wzór mimo to' : zacz ? 'Dokończ wypełnianie' : d.tryb === 'druk' || !d.tryb ? 'Otwórz i wypełnij' : 'Otwórz wzór'),
      zacz && h('button.tekstowy', {onclick: () => okno('Usunąć wpisane dane?', 'Formularz będzie znowu pusty. Tego nie da się cofnąć.', 'Usuń dane', () => { usunSzkic(id); rysuj(true); })}, 'Usuń wpisane dane'),
      J.kod !== 'pl' && uwaga(DRUK_PO_POLSKU), d.trybOpis && uwaga(d.trybOpis), d.przygotuj?.length > 0 && ramka(naglowek('Przygotuj, zanim zaczniesz'), punkty(d.przygotuj)),
      ramka(para('Kiedy', d.kiedy), para('Gdzie', d.gdzie), para('Warto wiedzieć', d.uwaga)), sp.length > 0 && [naglowek('Do jakiej sprawy'), sp.map(wierszSprawy)],
      razem(d), zrodlo('Skąd jest ten wzór', d.wydawca, d.wersja, i.sprawdzono, d.plik, d.strona))];
  },
  sprawy: () => {
    const l = h('div.lista'), ost = D.ix.dokumenty.find(d => d.id === zaczete()[0]), pokaz = () => {
      const w = pamiec.sprawy; if (!w.trim()) return l.replaceChildren(kafelki([...kafelekZapisanych(), ...[...grupuj(D.sprawy, s => s.kategoria)].map(([k, x]) => [k, [...new Set(x.map(s => s.dzial))].map(n => t(n ?? '')).join(', '), x.length, 'skat:' + k])]));
      const x = D.sprawy.filter(s => L.pasuje(L.temat(w), teksty(s.nazwa, s.kto, s.kategoria) + L.uprosc(' ' + (s.przygotuj ?? []).join(' '))));
      l.replaceChildren(...(x.length ? x.map(wierszSprawy) : [h('p', null, 'Nie ma takiej sprawy. Spróbuj innego słowa.')]));
    };
    pokaz(); return strona(gora('Petent', true), instalacja(), stareDane(), ost && [naglowek('Zaczęte'), numerek(ost)], szukajka(pamiec.sprawy, w => { pamiec.sprawy = w; pokaz(); }, 'Co chcesz załatwić?'), l);
  },
  sprawa: id => {
    const s = D.sprawy.find(x => x.id === id); if (!s) return EKRANY.sprawy(); const d = [...new Set((s.dokumenty ?? []).map(druk))].filter(x => x && L.stan(x) !== 'PRZYSZLY'), e = s.email;
    const droga = (n, tak, opis, akcja) => h('div.droga', null, h('span.znak' + (tak ? '.tak' : ''), {role: 'img', 'aria-label': tak ? 'Tak' : 'Nie'}, ik(tak ? 'ok' : 'zamknij')), h('div', null, h('b', null, n), opis, akcja)), tekst = x => x && h('p', null, x);
    let nr = 1; const etapy = [['Zanim zaczniesz', s.przed], ['Załatwianie', s.kroki], ['Co dalej', s.po]].filter(x => x[1]?.length).map(([n, l]) => { const od = nr; nr += l.length; return [n, l, od]; });
    return [pasek('', gwiazdka('sprawa:' + id)), strona(h('h1', null, s.nazwa), s.nieaktualna && uwaga('Urząd zmienił stronę z tą sprawą. Zanim pójdziesz, porównaj kwoty i terminy ze źródłem.', true, link(s.zrodlo, 'Otwórz stronę urzędu', 'obrys')), s.opis && uwaga(`Urząd zmienił opis tej sprawy na swojej stronie (zauważone ${L.dataPl(s.opis.data)}). Porównaj go z tą kartą przed wizytą.`, false, [['Nowe na stronie urzędu', s.opis.nowe], ['Zniknęło ze strony urzędu', s.opis.bylo]].map(([n, l]) => l?.length > 0 && [h('b', null, n), h('ul', null, l.map(z => h('li', null, surowy(z))))]), link(s.zrodlo, 'Otwórz stronę urzędu', 'obrys')), h('p', null, s.kto ?? ''),
      ramka(para('Koszt', s.koszt), para('Termin', s.termin), para('Ile się czeka', s.czas)), s.przygotuj?.length > 0 && ramka(naglowek('Co przygotować'), punkty(s.przygotuj)), s.kroki?.length > 0 && ramka(naglowek('Krok po kroku'), etapy.map(([n, l, od]) => [etapy.length > 1 && h('b.etap', null, n), h('ol.kroki', {start: od}, l.map(k => h('li', null, k)))])), s.problem?.length > 0 && ramka(naglowek('Gdy coś pójdzie nie tak'), punkty(s.problem)), d.length > 0 && [naglowek('Dokumenty do wypełnienia'), d.map(numerek)],
      ramka(naglowek('Jak to załatwić'), droga('Przez internet', !!s.online, tekst(s.online ? s.onlineOpis : 'Tej sprawy nie załatwisz online.'), s.online && link(s.online, 'Otwórz stronę')),
        s.mobywatel && droga('W aplikacji mObywatel', true, [h('p', null, surowy(t('Wybierz kolejno: {0}.', s.mobywatel.gdzie))), tekst(s.mobywatel.opis)], link(MOBYWATEL, 'Otwórz mObywatel')),
        e?.rodzaj === 'tak' ? droga('E-mailem', true, [h('p', null, surowy(e.adres)), tekst(e.opis)], link('mailto:' + e.adres, 'Napisz wiadomość')) : e?.rodzaj === 'opis' ? droga('E-mailem', true, tekst(e.opis)) : e?.rodzaj === 'pytania' ? droga('E-mailem', false, h('p', null, surowy(t('Tylko pytania: {0}. Wniosku tak nie złożysz.', e.adres))), link('mailto:' + e.adres, 'Zadaj pytanie')) : droga('E-mailem', false, tekst('Zwykły e-mail nie wystarczy, urząd zostawi taki wniosek bez rozpoznania.')),
        droga('Osobiście lub pocztą', !!s.gdzie, s.gdzie || s.osobiscie ? [tekst(s.gdzie), tekst(s.osobiscie)] : tekst('Tej sprawy nie załatwia się w okienku.'), s.urzad in L.RODZAJE && h('button.tekstowy', {onclick: () => { pamiec.rodzaj = s.urzad; pamiec.urzad = ''; pamiec.wPoblizu = true; idz('urzedy'); }}, 'Znajdź urząd'))),
      s.uwaga && uwaga(s.uwaga), zrodlo('Skąd są te informacje', s.wydawca, '', s.sprawdzono, '', s.zrodlo))];
  },
  urzedy: async () => {
    const wsz = await D.urzedy(), {Mapa} = await import('./mapa.js'), miejsce = h('div.miejsce'), rodzaj = rozwijana('Rodzaj urzędu', pamiec.rodzaj, Object.entries(L.RODZAJE), k => { pamiec.rodzaj = k; pokaz(); }), mapa = new Mapa({h, ik, t, surowy, link, P, L, okno, przyciskIk, kod: () => J.kod});
    const pokaz = () => {
      const w = pamiec.urzad, tego = wsz.filter(u => u.rodzaj === pamiec.rodzaj);
      const pasz = pamiec.rodzaj === 'paszporty' && h('small', null, 'Paszport wyrobisz też w terenowych punktach paszportowych. Ich adresy są na stronie urzędu wojewódzkiego.');
      if (!w.trim()) { miejsce.className = 'miejsce'; miejsce.replaceChildren(...[pasz, mapa.e].filter(Boolean)); mapa.pokaz(tego); return; }
      const x = tego.filter(u => L.pasuje(w, u.szukane)).sort((a, b) => L.uprosc(b.miasto).startsWith(L.uprosc(w.trim())) - L.uprosc(a.miasto).startsWith(L.uprosc(w.trim())));
      miejsce.className = 'lista'; miejsce.replaceChildren(...[pasz, !x.length && h('p', null, 'Nie ma tu takiego urzędu. Sprawdź pisownię albo wpisz nazwę powiatu, bo niektóre urzędy obsługują kilka gmin.'), ...x.slice(0, 60).map(u => ramka(h('b', null, surowy(u.nazwa)), h('div', null, surowy(L.adresPocztowy(u))), u.ade && h('small', null, surowy('e-Doręczenia: ' + u.ade)), mapa.przyciski(u))), x.length > 60 && h('small', null, `Pokazuję 60 z ${x.length}. Doprecyzuj miejscowość.`), h('small', null, 'Dane: Katalog Podmiotów Publicznych, dane.gov.pl. Przed wizytą zadzwoń i sprawdź godziny przyjęć.')].filter(Boolean));
    };
    if (pamiec.wPoblizu) { pamiec.wPoblizu = false; mapa.lokalizuj(); }
    pokaz(); return Object.assign(h('main.mapowy', null, h('h1', null, 'Znajdź urząd'), szukajka(pamiec.urzad, w => { pamiec.urzad = w; pokaz(); }, 'Miasto, gmina lub kod pocztowy'), rodzaj, miejsce), {koniec: () => mapa.koniec()});
  },
  powiadomienia: () => {
    const n = nowe().map(z => z.id); P.zapisz('czytane', D.zmiany.map(z => z.id)); const R = {nieaktualny: ['Nieaktualny', 'zly'], naprawiony: ['Znowu aktualny', 'dobry'], zmiana: ['Co się zmieniło', 'zmiana'], opis: ['Sprawdź przed wizytą', 'zapowiedz'], zapowiedz: ['Zapowiedź', 'zapowiedz']};
    return strona(h('div.tytul', null, h('h1', null, 'Powiadomienia'), sprawdzTeraz()), pokazKomunikat(), stareDane(), h('small', null, 'Ta wersja nie wysyła powiadomień. Zmiany zobaczysz tu po otwarciu Petenta.'),
      !D.zmiany.length && h('p', null, 'Na razie nic się nie zmieniło. Gdy urząd zmieni wzór, przeczytasz tu, co dokładnie i czy aplikacja ma już nowy.'),
      D.zmiany.map(z => h(z.cel ? 'a.ramka' : 'div.ramka', z.cel ? {href: `#${z.typ === 'sprawa' ? 'sprawa' : 'dok'}:${z.cel}`} : null, h('div.wiersz', null, h('span.plakietka.' + (R[z.rodzaj] ?? R.zapowiedz)[1], null, (R[z.rodzaj] ?? R.zapowiedz)[0]), h('small', null, L.dataPl(z.data)), n.includes(z.id) && h('small.stan', null, 'Nowe')), h('b', null, z.tytul), h('div', null, z.tresc), z.lista?.length > 0 && punkty(z.lista))));
  },
  o: () => [pasek('O aplikacji'), strona(pokazKomunikat(), h('p.haslo', null, 'Znasz to: brakuje jednego załącznika, rubryka wypełniona nie tak, proszę wrócić jutro.', surowy(' '), h('b', null, 'Urzędniczy ping-pong.')),
    h('p', null, 'Petent powstał po to, żeby już nigdy nie trzeba było niepotrzebnie wracać do urzędu i znowu stać w tych kolejkach. Sprawdź przed wyjściem z domu, co wypełnić, co zabrać i czy w ogóle trzeba tam jechać.'), uwaga('Petent to nieoficjalna aplikacja. Nie jest powiązana z żadnym urzędem i nie zastępuje porady prawnej ani podatkowej.'),
    ramka(naglowek('Język'), wyborJezyka(), h('div', null, DRUK_PO_POLSKU)),
    ramka(naglowek('Skąd wiadomo, że wzory są aktualne'), h('div', null, 'Kilka razy dziennie automat porównuje wzory i opisy spraw ze stronami urzędów. Gdy coś się zmieni, przygotowuje nową wersję i daje znać w powiadomieniach.'), h('div', null, 'Gdy urząd opublikuje nowy druk albo zmieni opłatę, w aplikacji może się to pojawić z opóźnieniem, zwykle do 12 godzin. Strony urzędów nie zawsze odpowiadają, więc czasem trwa to dłużej. Datę ostatniego porównania znajdziesz na dole każdego druku i każdej sprawy.'), h('div', null, `Ostatnie sprawdzenie: ${L.dataPl(D.ix.sprawdzono)}`), sprawdzTeraz()),
    ramka(naglowek('Twoje dane'), h('div', null, 'To, co wpisujesz, zostaje na tym urządzeniu i nigdzie nie jest wysyłane. Petent nie ma kont, reklam ani śledzenia. Kto dostanie gotowy PDF, decydujesz Ty.'), h('button.obrys', {onclick: () => okno('Usunąć wszystkie wpisane dane?', 'Znikną wszystkie zaczęte formularze i zdjęcia. Tego nie da się cofnąć.', 'Usuń wszystko', () => { zaczete().forEach(usunSzkic); P.klucze('foto.').forEach(usunSzkic); P.zapisz('adresy', null); komunikat = 'Wszystkie wpisane dane zostały usunięte z telefonu.'; rysuj(); })}, 'Usuń wszystkie wpisane dane')),
    ramka(naglowek('Mapa i lokalizacja'), h('div', null, 'Aplikacja czyta położenie telefonu tylko na ekranie mapy, żeby pokazać najbliższe urzędy. Nie zapisuje go i nikomu nie wysyła. Serwer mapy widzi, który fragment mapy oglądasz, a usługa adresowa GUGiK, o które urzędy pyta aplikacja.'), h('small', null, 'Mapa: OpenFreeMap, © OpenMapTiles, dane © autorzy OpenStreetMap. Urzędy: Katalog Podmiotów Publicznych, dane.gov.pl. Punkty adresowe: GUGiK. Miejscowości: GeoNames, CC BY 4.0.')),
    h('small', null, 'Wersja w przeglądarce. Czcionka Barlow, licencja OFL 1.1. Mapa: MapLibre, licencja BSD.'))],
  druk: async id => { const m = await import('./formularz.js'); return m.formularz(await doDruku(id)); },
  gotowe: async id => { const m = await import('./formularz.js'); return m.gotowe(await doDruku(id)); },
};

const doDruku = async (id, ix = D.ix) => ({h, ik, t, surowy, okno, przyciskIk, P, L, zNim, razem, naglowek, punkty, ramka, uwaga, wroc, kod: () => J.kod, d: await D.dokument(id, ix), plik: p => D.plik('dokumenty/' + p, ix)});

// --- nawigacja: adres po „#” to ekran, więc działa gest cofania
const ZAKLADKI = [['sprawy', 'Sprawy', 'lista'], ['start', 'Dokumenty', 'dokument'], ['urzedy', 'Urzędy', 'punkt'], ['powiadomienia', 'Powiadomienia', 'dzwonek']];
const app = document.getElementById('app'), nav = document.createElement('nav'), przewin = {}; let nr = 0, ostatni = '', glebokosc = 0, kierunek = 1, bezRuchu = false, cofam = false;
let rzad = new Map();   // ekrany leżące obok siebie: adres → {el, miejsce, gora, koniec}
function wroc() { if (glebokosc > 0) history.back(); else { cofam = true; idz('sprawy'); } }
const nrZakladki = q => ZAKLADKI.findIndex(z => z[0] === q.split(':')[0]), przesuniecie = el => new DOMMatrix(getComputedStyle(el).transform).e / (el.offsetWidth || 1);
const RUCH = {duration: 240, easing: 'cubic-bezier(.25,.46,.45,.94)', fill: 'both'}, jedz = (el, z, d) => { el.getAnimations().forEach(a => a.cancel()); return el.animate([{transform: `translateX(${z * 100}%)`}, {transform: `translateX(${d * 100}%)`}], RUCH); };
/** Zwykłe przesunięcie: nowy ekran staje obok i od razu wjeżdża. Kliknięcie w trakcie ruchu tylko zmienia miejsce, do którego jedziemy. */
function przesun(adres, el, koniec, y, st) {
  const cel = rzad.get(ostatni), okno = cel.miejsce - przesuniecie(cel.el), d = y - scrollY, miejsca = [...rzad.values()].map(x => x.miejsce), byl = rzad.get(adres); byl?.el.remove(); byl?.koniec?.();
  const nowy = {el, koniec, gora: 0, miejsce: byl?.miejsce ?? (st > 0 ? Math.max(...miejsca) + 1 : Math.min(...miejsca) - 1)}; rzad.set(adres, nowy); app.insertBefore(el, nav);
  for (const x of rzad.values()) if (x !== nowy) { x.gora += d; x.el.style.cssText = `pointer-events:none;position:absolute;left:0;right:0;top:${x.gora}px`; }
  scrollTo(0, y); let a; for (const x of rzad.values()) { const r = jedz(x.el, x.miejsce - okno, x.miejsce - nowy.miejsce); if (x === nowy) a = r; }
  a.onfinish = () => { a.cancel(); for (const [k, x] of rzad) if (x !== nowy) { x.el.remove(); x.koniec?.(); rzad.delete(k); } };
}
async function rysuj(wMiejscu = false) {
  const n = ++nr, adres = location.hash.slice(1) || 'sprawy', /* samo „#” przewija stronę na górę */ [e, ...r] = adres.split(':'), id = decodeURIComponent(r.join(':')), zak = nrZakladki(adres), zmiana = ostatni !== adres;
  for (const a of nav.children) if (zak >= 0) a.hash === '#' + adres ? a.setAttribute('aria-current', 'page') : a.removeAttribute('aria-current');   // podświetlenie od razu, także gdy ekran dopiero się wczytuje
  let x; try { x = await (EKRANY[e] ?? EKRANY.sprawy)(id); } catch (b) { console.error(b); x = strona(uwaga('Nie udało się pobrać danych. Sprawdź połączenie z internetem.', true, h('button.obrys', {onclick: () => (D.ix ? rysuj() : start())}, 'Spróbuj jeszcze raz')), D.ix && h('a.tekstowy', {href: '#sprawy'}, 'Sprawy')); }
  x = [x].flat().filter(Boolean); if (n !== nr) return x.forEach(q => q.koniec?.());
  if (zmiana) przewin[ostatni] = scrollY; const y = wMiejscu ? scrollY : przewin[adres] ?? 0, el = h('div.ekran' + (zak >= 0 ? '.zakladka' : ''), null, x), koniec = x.map(q => q.koniec).find(Boolean), poprz = nrZakladki(ostatni), st = zak >= 0 && poprz >= 0 ? Math.sign(zak - poprz) : kierunek, ile = nowe().length;
  document.documentElement.lang = J.kod; nav.setAttribute('aria-label', t('Menu główne')); nav.replaceChildren(...ZAKLADKI.map(([k, naz, i]) => h('a', {href: '#' + k, 'aria-current': k === e && 'page'}, h('span.kapsulka', null, ik(i), k === 'powiadomienia' && ile > 0 && h('span.liczba', null, surowy('' + ile))), h('span', null, naz))));
  if (wMiejscu || !zmiana || !rzad.size || bezRuchu || matchMedia('(prefers-reduced-motion: reduce)').matches) { rzad.forEach(q => q.koniec?.()); nav.getAnimations().forEach(a => a.cancel()); nav.hidden = zak < 0; app.replaceChildren(el, nav); rzad = new Map([[adres, {el, koniec, gora: 0, miejsce: 0}]]); scrollTo(0, y); }
  else {
    // Pasek zakładek stoi, a przy wejściu głębiej odjeżdża razem z ekranem.
    if (zak >= 0 && nav.hidden) { nav.hidden = false; jedz(nav, st, 0).onfinish = z => z.target.cancel(); } else if (zak >= 0 ? przesuniecie(nav) : !nav.hidden) { const a = jedz(nav, przesuniecie(nav), zak >= 0 ? 0 : -st); a.onfinish = () => { a.cancel(); nav.hidden = zak < 0; }; }
    przesun(adres, el, koniec, y, st);
  }
  bezRuchu = false; ostatni = adres; if (!wMiejscu && n > 1) { const g = [...el.querySelectorAll('h1')].find(q => q.textContent); if (g && !el.contains(document.activeElement)) { g.tabIndex = -1; g.focus({preventScroll: true}); } }
}
history.scrollRestoration = 'manual'; addEventListener('popstate', z => { const g = history.state?.g; kierunek = g != null && g < glebokosc || cofam ? -1 : 1; cofam = false; bezRuchu = !!z.hasUAVisualTransition; /* gest cofania w Safari ma własną animację */ glebokosc = g ?? glebokosc; });
addEventListener('hashchange', () => { if (history.state?.g == null) history.replaceState({g: ++glebokosc}, ''); rysuj(); });

// Klawiatura iPhone'a zasłania dół strony, więc ekran formularza dopasowujemy do widocznego kawałka.
const okienko = () => { const v = visualViewport; document.documentElement.style.setProperty('--wys', v.height + 'px'); document.documentElement.style.setProperty('--gora', v.offsetTop + 'px'); };
visualViewport.addEventListener('resize', okienko); visualViewport.addEventListener('scroll', okienko); okienko();

async function start() {
  history.replaceState({g: 0}, '');
  try { await D.start(); } catch (b) { console.error(b); }
  if (!D.ix) { nr++; return app.replaceChildren(strona(uwaga('Nie udało się pobrać danych. Sprawdź połączenie z internetem.', true, h('button.obrys', {onclick: start}, 'Spróbuj jeszcze raz')))); }
  if (J.kod !== 'pl' && !J.s.size) try { J = await slownik(J.kod); } catch { J = new L.Jezyk('pl'); }
  await rysuj();
  // Świeższe dane odświeżają ekran tylko wtedy, gdy nikt nie wypełnia formularza ani nie szuka.
  if (D.dniOdSprawdzenia() >= 0) D.aktualizuj().then(z => z && !/^#(druk|gotowe|szukaj|urzedy)/.test(location.hash) && !app.contains(document.activeElement?.closest?.('input')) && rysuj(true)).catch(() => {});
}
if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
start();
