// Zasady wspólne z aplikacją na Androida (Walidacja.kt, Jezyk.kt, Rysuj.kt, Polozenie.kt). Zmiana tam wymaga zmiany tutaj.
export const MIES = ['stycznia', 'lutego', 'marca', 'kwietnia', 'maja', 'czerwca', 'lipca', 'sierpnia', 'września', 'października', 'listopada', 'grudnia'];
export const JEZYKI = {pl: 'Polski', en: 'English', de: 'Deutsch', uk: 'Українська', ru: 'Русский'};
export const KATEGORIE = {'Podatki': 'PIT-y, ulgi, kupno auta, darowizny', 'Meldunek i dowód': 'Zameldowanie, dowód, wyjazd, cudzoziemcy', 'Auto': 'Rejestracja, kolizja, auto z zagranicy, prawo jazdy', 'Zdrowie i ubezpieczenie': 'Ubezpieczenie zdrowotne, lekarz, EKUZ', 'ZUS i świadczenia': 'Zasiłki, emerytura, renta, rehabilitacja', 'Rodzina i dzieci': 'Zasiłki na dziecko, alimenty z funduszu, opieka', 'Rolnicy i KRUS': 'Emerytura, zasiłek, składki, pomocnik przy zbiorach', 'Praca': 'Umowa o pracę, wypowiedzenie, urlop', 'Firma': 'Faktury, CEIDG, VAT, ZUS, zlecenie', 'Umowy': 'Sprzedaż auta, najem, pożyczka, pełnomocnictwo', 'Zakupy i długi': 'Reklamacja, zwrot, wezwanie do zapłaty', 'Urząd': 'Podanie, odwołanie, skarga, odpis aktu', 'Sąd i zaświadczenia': 'Pozew, alimenty, rozwód, spadek, niekaralność', 'Dom i budowa': 'Pozwolenie, zgłoszenie robót, koniec budowy'};
export const RODZAJE = {gmina: 'Urząd gminy lub miasta', usc: 'Urząd stanu cywilnego', starostwo: 'Starostwo powiatowe', us: 'Urząd skarbowy', zus: 'ZUS', pup: 'Urząd pracy', sad: 'Sąd rejonowy', nfz: 'NFZ', paszporty: 'Urząd wojewódzki', orzekanie: 'Orzekanie o niepełnosprawności', nadzor: 'Nadzór budowlany', celny: 'Urząd celno-skarbowy'};
/** Wzór Petenta dla drugiej strony (klienta, szefa, najemcy), a nie dla urzędu. */
export const prywatny = d => (d.wydawca ?? '').startsWith('Petent') && ['Firma', 'Praca', 'Umowy', 'Zakupy i długi'].includes(d.kategoria);
/** Czy tekst wymienia ten druk z nazwy, np. „PIT/O”. */
export const wymienia = (tekst, d) => new RegExp(`(?<![\\p{L}\\d/-])${(d.skrot || d.nazwa).replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}(?![\\p{L}\\d/-])`, 'u').test(tekst);

// --- tekst
const OGONKI = {ą: 'a', ć: 'c', ę: 'e', ł: 'l', ń: 'n', ó: 'o', ś: 's', ż: 'z', ź: 'z'};
export const uprosc = s => s.toLowerCase().replace(/[ąćęłńóśżź]/g, c => OGONKI[c]);
/** Urzędy piszą „pojazd”, a ludzie szukają „samochód”. */
export const doSzukania = s => { const x = uprosc(s); return /pojazd|auto/.test(x) ? x + ' samochod' : x; };
/** Bez końcówki, żeby „urodzenie” trafiało w „akt urodzenia”. */
export const temat = w => w.split(' ').map(x => /^\p{L}{6,}$/u.test(x) ? x.slice(0, -2) : x).join(' ');
export const pasuje = (szukane, w) => uprosc(szukane).split(' ').filter(Boolean).every(x => w.includes(x));
export const duza = s => s.charAt(0).toUpperCase() + s.slice(1);
export const ile = (n, a, b, c) => n + ' ' + (n === 1 ? a : n % 10 >= 2 && n % 10 <= 4 && !(n % 100 >= 12 && n % 100 <= 14) ? b : c);
export const dataPl = iso => { const m = /^(\d{4})-(\d\d)-(\d\d)/.exec(iso); return m ? `${+m[3]} ${MIES[m[2] - 1]} ${m[1]}` : iso; };
export const nazwaPliku = (d, r = 'pdf') => uprosc(d.nazwa).replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '') + '.' + r;
export const dzis = (d = new Date()) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
// Stary wzór widać jeszcze miesiąc po ostatnim dniu ważności, potem znika sam.
export const znika = d => { if (!d.waznyDo) return ''; const [r, m, dz] = d.waznyDo.split('-').map(Number), x = new Date(Date.UTC(r, m, Math.min(dz, new Date(Date.UTC(r, m + 1, 0)).getUTCDate()))); return x.toISOString().slice(0, 10); };
export const zniknal = (d, dz = dzis()) => !!d.waznyDo && dz > znika(d);
export const stan = (d, dz = dzis()) => d.nieaktualny ? 'NIEAKTUALNY' : d.waznyDo && dz > d.waznyDo ? 'WYGASL' : d.waznyOd && dz < d.waznyOd ? 'PRZYSZLY' : 'AKTUALNY';

// --- języki: tekst polski (liczby jako „#”, daty jako „@”) na tłumaczenie, a gdy go brakuje, tekst polski
const ZDANIA = /([.!?…”]) (?=[A-ZĄĆĘŁŃÓŚŹŻ„])/g, LICZBA = /(\{)?\d+(?:[.,]\d+)*/g, DATA = new RegExp(`(\\d{1,2}) (${MIES.join('|')}) (\\d{4})`, 'g');
const naLiczby = (s, f) => s.replace(LICZBA, (x, klamra) => klamra ? x : f(x));
export class Jezyk {
  constructor(kod, slownik = {}) { this.kod = kod; this.s = new Map(Object.entries(slownik)); this.pamiec = new Map(); }
  tlumacz(s) {
    if (!this.s.size || !s.trim()) return s;
    let w = this.pamiec.get(s); if (w !== undefined) return w;
    w = this.calosc(s);
    if (w == null) { const z = s.replace(ZDANIA, '$1\u0000').split('\u0000'); w = z.length > 1 ? z.map(x => this.calosc(x) ?? x).join(' ') : s; }
    this.pamiec.set(s, w); return w;
  }
  calosc(s) {
    if (s.includes('\n')) return s.split('\n').map(x => this.tlumacz(x)).join('\n');
    const w = this.wzor(s); if (w != null) return w;
    const c = /„(.+)”/.exec(s); if (c) { const x = this.wzor(s.replace(c[1], () => '{0}')); if (x != null) return x.replace('{0}', () => this.tlumacz(c[1])); }
    const i = s.indexOf(': '); if (i > 0) { const a = s.slice(0, i), b = s.slice(i + 2), ta = this.tlumacz(a), tb = this.tlumacz(b); if (ta !== a || tb !== b) return ta + ': ' + tb; }
    return null;
  }
  wzor(s) {
    if (this.s.has(s)) return this.s.get(s);
    const daty = []; const z = s.replace(DATA, (_, d, m, r) => { daty.push(new Date(+r, MIES.indexOf(m), +d, 12).toLocaleDateString(this.kod === 'en' ? 'en-GB' : this.kod, {day: 'numeric', month: 'long', year: 'numeric'}).replace(/ [рг]\.$/, '')); return '@'; });
    if (daty.length) { if (z === '@') return daty[0]; const t = this.liczby(z); if (t != null) return t.replace(/@/g, () => daty.shift() ?? ''); }
    return this.liczby(s);
  }
  liczby(s) {
    const l = []; const k = naLiczby(s, x => { l.push(x); return '#'; });
    const t = this.s.get(k) ?? (k.endsWith('.') ? (this.s.has(k.slice(0, -1)) ? this.s.get(k.slice(0, -1)) + '.' : null) : this.s.get(k + '.')?.replace(/\.$/, '') ?? null);
    return t == null ? null : t.replace(/#/g, () => l.shift() ?? '');
  }
}

// --- sprawdzanie wpisów
const cyfry = s => s.replace(/\D/g, ''), wagi = (c, w) => w.reduce((a, x, i) => a + c[i] * x, 0), same = (s, n) => s.length === n && /^\d+$/.test(s);
export const peselOk = s => same(s, 11) && (10 - wagi(s, [1, 3, 7, 9, 1, 3, 7, 9, 1, 3]) % 10) % 10 === +s[10];
export const nipOk = s => same(s, 10) && wagi(s, [6, 5, 7, 2, 3, 4, 5, 6, 7]) % 11 === +s[9];
export const regonOk = s => same(s, 9) ? wagi(s, [8, 9, 2, 3, 4, 5, 6, 7]) % 11 % 10 === +s[8] : same(s, 14) && regonOk(s.slice(0, 9)) && wagi(s, [2, 4, 8, 5, 0, 9, 7, 3, 6, 1, 2, 4, 8]) % 11 % 10 === +s[13];
export const kontoOk = s => same(s, 26) && [...s.slice(2) + '2521' + s.slice(0, 2)].reduce((r, c) => (r * 10 + +c) % 97, 0) === 1;
export const dataOk = s => { if (!same(s, 8)) return false; const d = +s.slice(0, 2), m = +s.slice(2, 4), r = +s.slice(4), x = new Date(r, m - 1, d); return r >= 1900 && r <= 2100 && x.getMonth() === m - 1 && x.getDate() === d; };
const DLUGOSC = {pesel: 11, peselnip: 11, nip: 10, krs: 10, regon: 14, konto: 26, rok: 4};
/** Co wolno wpisać w rubrykę danego typu. Reszta znika w trakcie pisania. */
export function oczysc(p, s) {
  const max = p.k?.length || 2000;
  switch (p.typ) {
    case 'pesel': case 'nip': case 'peselnip': case 'krs': case 'regon': case 'konto': case 'rok': return cyfry(s).slice(0, DLUGOSC[p.typ]);
    case 'data': return cyfry(s).slice(0, 8);
    case 'kwota': { const x = s.replace(/\./g, ',').replace(/[^\d,-]/g, ''), i = x.indexOf(','); return (i < 0 ? x : x.slice(0, i + 1) + cyfry(x.slice(i + 1)).slice(0, 2)).slice(0, 15); }
    case 'liczba': return s.replace(/[^\d,/-]/g, '').slice(0, Math.min(max, 12));
    case 'kod': { const x = cyfry(s).slice(0, 5); return x.length > 2 ? x.slice(0, 2) + '-' + x.slice(2) : x; }
    case 'tel': return s.replace(/[^\d+ -]/g, '').slice(0, 20);
    default: return s.slice(0, max);
  }
}
export function blad(p, w = '') {
  if (!w.trim()) return null;
  if (/[\u0400-\u04FF]/.test(w)) return 'Wpisz to literami łacińskimi, tak jak w paszporcie.';
  if (p.k?.length && znakiDoKratek(p, w).length > p.k.length) return `Kratek jest ${p.k.length}, a wpis jest dłuższy. Skróć go.`;
  switch (p.typ) {
    case 'pesel': return peselOk(w) ? null : w.length < 11 ? `PESEL ma 11 cyfr, tu jest ${w.length}.` : 'Ten PESEL ma błąd w którejś cyfrze.';
    case 'nip': return nipOk(w) ? null : w.length < 10 ? `NIP ma 10 cyfr, tu jest ${w.length}.` : 'Ten NIP ma błąd w którejś cyfrze.';
    case 'peselnip': return peselOk(w) || nipOk(w) ? null : w.length < 10 ? 'Wpisz 11 cyfr PESEL albo 10 cyfr NIP.' : 'Ten numer ma błąd w którejś cyfrze.';
    case 'regon': return regonOk(w) ? null : 'REGON ma 9 albo 14 cyfr. Sprawdź numer.';
    case 'krs': return w.length === 10 ? null : 'Numer KRS ma 10 cyfr, razem z zerami na początku.';
    case 'konto': return kontoOk(w) ? null : w.length < 26 ? `Numer konta ma 26 cyfr, tu jest ${w.length}.` : 'Ten numer konta ma błąd w którejś cyfrze.';
    case 'data': return dataOk(w) ? null : 'Wpisz datę jako dzień, miesiąc, rok, np. 07 03 1988.';
    case 'kod': return /^\d{2}-\d{3}$/.test(w) ? null : 'Kod pocztowy ma 5 cyfr.';
    case 'rok': return w.length === 4 ? null : 'Rok ma 4 cyfry.';
    case 'email': return !p.k?.length && !w.includes('@') && !/\d/.test(w) ? 'W adresie e-mail brakuje znaku @.' : null;
    default: return null;
  }
}
export const znakiDoKratek = (p, w) => p.typ === 'kwota' ? (([z, g = '']) => (z + g.padEnd(2, '0')).padStart(p.k.length))(w.split(',')) : p.typ === 'kod' ? (p.k.length >= 6 ? w : cyfry(w)) : p.typ === 'tel' ? w.replace(/[^\d+]/g, '') : p.typ === 'tekst' ? w.toUpperCase() : w;
export const ladnie = (p, w) => p.typ === 'data' && w.length === 8 ? `${w.slice(0, 2)}.${w.slice(2, 4)}.${w.slice(4)}` : p.typ === 'konto' ? w.slice(0, 2) + ' ' + (w.slice(2).match(/.{1,4}/g) ?? []).join(' ') : w;

// --- wyliczenia: to samo co Liczenie.kt
export const liczba = w => { const m = (w ?? '').replace(/(\d)[ \u00a0](?=\d{3}(\D|$))/g, '$1').replace(/\./g, ',').match(/-?\d+(,\d+)?/); return m ? +m[0].replace(',', '.') : null; };
const dwa = x => { const g = Math.round(Math.abs(x) * 100 + 1e-6) / 100; return g ? (x < 0 ? '-' : '') + g.toFixed(2).replace('.', ',') : ''; };
export function policz(l, w) {
  if (l.sl) { const k = liczba(w[l.sl]); return k === null ? '' : slownie(k); }
  const czynnik = z => { if (/^\d+$/.test(z)) return +z; const [k, x] = z.split('='); return x === undefined ? liczba(w[k]) ?? 0 : +((w[k] ?? '').toLowerCase().replace(/[^\p{L}\d]/gu, '') === x); };
  const suma = t => t.reduce((a, i) => a + i.reduce((b, z) => b * czynnik(z), 1), 0), d = l.p?.length ? suma(l.p) : 1;
  return d ? dwa(suma(l.s) / d) : '';
}
/** Zmienia wpis i odświeża wyliczenia tam, gdzie człowiek nie wpisał własnej kwoty. */
export function przelicz(d, w, id, wpis) {
  const przed = {...w}; if (wpis.trim()) w[id] = wpis; else delete w[id];
  for (const p of d.pola) if (p.licz && p.id !== id && (!przed[p.id] || przed[p.id] === policz(p.licz, przed))) { const x = policz(p.licz, w); if (x) w[p.id] = x; else delete w[p.id]; }
}
const JEDN = ' jeden dwa trzy cztery pięć sześć siedem osiem dziewięć dziesięć jedenaście dwanaście trzynaście czternaście piętnaście szesnaście siedemnaście osiemnaście dziewiętnaście'.split(' ');
const DZIES = '  dwadzieścia trzydzieści czterdzieści pięćdziesiąt sześćdziesiąt siedemdziesiąt osiemdziesiąt dziewięćdziesiąt'.split(' '), SETKI = ' sto dwieście trzysta czterysta pięćset sześćset siedemset osiemset dziewięćset'.split(' ');
const odmiana = (n, a, b, c) => n === 1 ? a : n % 10 >= 2 && n % 10 <= 4 && !(n % 100 >= 12 && n % 100 <= 14) ? b : c;
const trojka = n => [SETKI[Math.floor(n / 100)], n % 100 < 20 ? JEDN[n % 100] : DZIES[Math.floor(n % 100 / 10)], n % 100 < 20 ? '' : JEDN[n % 10]].filter(Boolean).join(' ');
export function slownie(k) {
  const g = Math.round(Math.abs(k) * 100 + 1e-6), zl = Math.floor(g / 100); if (zl > 999999999) return '';
  const m = Math.floor(zl / 1e6), t = Math.floor(zl / 1000) % 1000, s = [m && trojka(m) + ' ' + odmiana(m, 'milion', 'miliony', 'milionów'), t && trojka(t) + ' ' + odmiana(t, 'tysiąc', 'tysiące', 'tysięcy'), trojka(zl % 1000)].filter(Boolean).join(' ') || 'zero';
  return `${k < 0 ? 'minus ' : ''}${s} ${odmiana(zl, 'złoty', 'złote', 'złotych')} ${String(g % 100).padStart(2, '0')}/100`;
}

// --- szkice: do wpisów dopisujemy wzór i nazwy rubryk, żeby po zmianie druku nie trafiły w inne miejsce
const podpis = p => `${p.sek ?? ''}|${p.t}|${p.typ}`;
export function zOpisem(d, w) {
  const n = Object.fromEntries(Object.entries(w).filter(([, v]) => v.trim())); if (!Object.keys(n).length) return null;
  return {'#wzor': d.wersja, ...n, ...Object.fromEntries(d.pola.filter(p => p.id in n).map(p => ['#' + p.id, podpis(p)]))};
}
/** [wpisy, ile nie ma dokąd przenieść] albo -1, gdy wzór jest ten sam. */
export function przenies(d, x) {
  const w = Object.entries(x).filter(([k]) => !k.startsWith('#')); if ((x['#wzor'] ?? d.wersja) === d.wersja) return [Object.fromEntries(w), -1];
  const n = {}; let ok = 0;
  for (const [id, v] of w) { const l = d.pola.filter(p => podpis(p) === x['#' + id]), p = l.find(q => q.id === id) ?? (l.length === 1 ? l[0] : null); if (p) { n[p.id] = v; ok++; } }
  return [n, w.length - ok];
}

// --- położenie urzędów (GUGiK). Pytamy o adres urzędu, nigdy o położenie użytkownika.
export function odleglosc(a, b) { const r = Math.PI / 180, h = Math.sin((b.lat - a.lat) * r / 2) ** 2 + Math.cos(a.lat * r) * Math.cos(b.lat * r) * Math.sin((b.lon - a.lon) * r / 2) ** 2; return 12742 * Math.asin(Math.sqrt(h)); }
export const odlegloscPl = (km, dokladnie) => (!dokladnie ? `około ${Math.max(1, Math.round(km))} km` : km < 1 ? `${Math.max(50, Math.round(km * 20) * 50)} m` : `${km.toFixed(1).replace('.', ',')} km`) + ' w linii prostej';
export const naUrzad = w => ({rodzaj: w[0], nazwa: w[1], miasto: w[2], powiat: w[3], gmina: w[4], adres: w[5], kod: w[6], tel: w[7], www: w[8], ade: w[9], punkt: w.length > 11 ? {lat: +w[10], lon: +w[11]} : null, zgrubnie: w.length > 12, szukane: uprosc(`${w[1]} ${w[2]} ${w[3]} ${w[4]} ${w[6]}`)});
export const adresPocztowy = u => [u.adres, `${u.kod} ${u.miasto}`.trim()].filter(Boolean).join(', ');
export function zapytania(u) {
  const ul = u.adres.replace(/^ul\.? /i, '').trim(); if (!ul) return [];
  const p = ul.replace(/(\d+ ?[A-Za-z]?)\s*[/,-].*$/, '$1').replace(/(\d) ([A-Za-z])$/, '$1$2');
  return [...new Set([ul, p, p.replace(/(\d)[A-Za-z]$/, '$1'), p.replace(/^(al|pl|os)\.? /i, '')])].map(x => `${u.miasto}, ${x}`);
}
export function wybierz(odp, u) {
  const w = Object.values(odp?.results ?? {}).filter(x => +x.accuracy >= .7 && uprosc(x.city ?? '') === uprosc(u.miasto) && (x.code === u.kod || uprosc(x.jednostka ?? '').includes(uprosc(u.powiat)))).sort((a, b) => b.accuracy - a.accuracy)[0];
  const p = w && {lat: +w.y, lon: +w.x}; return p && p.lat > 48.9 && p.lat < 55 && p.lon > 14 && p.lon < 24.3 ? p : null;
}

// --- rysowanie wpisów na stronie, tak samo na ekranie i w PDF. W, H: rozmiar płótna, pt: jeden punkt drukarski.
export class Pioro {
  constructor(c, W, H, pt) { Object.assign(this, {c, W, H, pt}); c.fillStyle = c.strokeStyle = '#14308f'; c.lineWidth = 1.3 * pt; c.lineCap = 'round'; c.textBaseline = 'alphabetic'; }
  rozmiar(r) { this.r = r; this.c.font = `${r}px Helvetica, Arial, sans-serif`; }
  szer(s) { return this.c.measureText(s).width; }
  linia(x1, y1, x2, y2) { this.c.beginPath(); this.c.moveTo(x1, y1); this.c.lineTo(x2, y2); this.c.stroke(); }
  prost(o) { return {l: o.x * this.W, t: o.y * this.H, w: o.w * this.W, h: o.h * this.H}; }
  skresl(o) { const r = this.prost(o), y = r.t + r.h / 2; this.linia(r.l, y, r.l + r.w, y); }
  krzyzyk(o) { const r = this.prost(o), a = Math.min(r.w, r.h) * .34, x = r.l + r.w / 2, y = r.t + r.h / 2; this.linia(x - a, y - a, x + a, y + a); this.linia(x - a, y + a, x + a, y - a); }
  przekresl(p) { const y = (p.y + p.h * .62) * this.H; this.linia((p.x + .01) * this.W, y, (p.x + p.w - .01) * this.W, y); }
  pole(p, w = '', foto) {
    const r = this.prost(p), {H, W, pt} = this;
    if (p.typ === 'foto') { if (foto) { const s = Math.min(r.w / foto.width, r.h / foto.height), a = foto.width * s, b = foto.height * s; this.c.drawImage(foto, r.l + (r.w - a) / 2, r.t + (r.h - b) / 2, a, b); } }
    else if (!w.trim()) return;
    else if (p.typ === 'ptak') this.krzyzyk(p);
    else if (p.typ === 'opcje') w.split(',').forEach(i => p.op[i] && this.krzyzyk(p.op[i]));
    else if (p.typ === 'skresl') p.op.forEach((o, i) => i !== +w && this.skresl(o));
    else if (p.k?.length) this.kratki(p, w, r);
    else if (p.typ === 'kwota') this.kwota(p, w, r);
    else {
      const d = r.t + r.h; r.t = (p.g ?? p.y) * H; r.h = d - r.t; if (p.gx != null) { const e = r.l + r.w; r.l = p.gx * W; r.w = e - r.l; } if (p.kr) r.t -= 2.6 * pt;
      const s = p.typ === 'email' || p.male ? w : ladnie(p, w).toUpperCase(); if (!(p.ln > 1 && this.naLiniach(s, r, p.ln))) this.dowolny(s, r);
    }
    if (p.typ === 'peselnip') { const o = p.sk?.[w.length === 10 ? 'pesel' : 'nip']; if (o) this.skresl(o); }
  }
  kratki(p, w, r) {
    const {c, W, pt} = this, szer = Math.min(...p.k.map(k => k[1])) * W; this.rozmiar(Math.min(szer * 1.05, r.h * (p.dol ? .5 : .78), 13 * pt));
    const y = p.dol ? r.t + r.h - 2.6 * pt : r.t + r.h / 2 + .34 * this.r;
    [...znakiDoKratek(p, w)].slice(0, p.k.length).forEach((z, i) => c.fillText(z, (p.k[i][0] + p.k[i][1] / 2) * W - this.szer(z) / 2, y));
  }
  kwota(p, w, r) {
    const {c, W, H, pt} = this, [a, b = ''] = w.split(','), zl = a.replace(/\B(?=(\d{3})+(?!\d))/g, ' '), gr = b.padEnd(2, '0').slice(0, 2), dol = r.t + r.h;
    this.rozmiar(Math.min((dol - (p.g ?? p.y) * H) * .8, 9.5 * pt)); const prawo = p.prz != null ? p.prz * W - pt : r.l + r.w - 11 * pt;
    while (this.szer(zl) > prawo - r.l - 2 * pt && this.r > 5 * pt) this.rozmiar(this.r * .95);
    const y = p.yb != null ? p.yb * H - .4 * pt : dol - 3.2 * pt, s = p.prz != null || (gr === '00' && !p.male) ? zl : `${zl},${gr}`;
    c.fillText(s, prawo - this.szer(s), y); if (p.prz != null) c.fillText(gr, p.prz * W + 3 * pt, y);
  }
  wiersze(s, szer) {
    const l = [];
    for (const akapit of s.split('\n')) {
      let w = '';
      for (let x of akapit.split(' ')) {
        if (w && this.szer(w + ' ' + x) <= szer) { w += ' ' + x; continue; }
        if (w) l.push(w);
        while (x.length > 1 && this.szer(x) > szer) { let n = x.length - 1; while (n > 1 && this.szer(x.slice(0, n)) > szer) n--; l.push(x.slice(0, n)); x = x.slice(n); this.lamane = true; }
        w = x;
      }
      l.push(w);
    }
    return l;
  }
  naLiniach(s, r, ln) {                       // wiersz po wierszu na wykropkowanych liniach
    const {c, pt} = this, odstep = r.h / ln, m = 2.2 * pt;
    for (let roz = Math.min(odstep * .82, 10.5 * pt); roz > 6 * pt; roz *= .94) {
      this.lamane = false; this.rozmiar(roz); const l = this.wiersze(s, Math.max(1, r.w - 2 * m));
      if (l.length <= ln && !this.lamane) { l.forEach((x, i) => c.fillText(x, r.l + m, r.t + odstep * (i + 1))); return true; }
    }
    return false;
  }
  dowolny(s, r) {
    const {c, pt} = this, m = 2.2 * pt, szer = Math.max(1, r.w - 2 * m); let roz = Math.max(5 * pt, Math.min(r.h * .82, 10.5 * pt)), l;
    for (;;) { this.lamane = false; this.rozmiar(roz); l = this.wiersze(s, szer); if ((l.length * 1.17 * roz <= r.h + .6 * pt && !this.lamane) || roz <= 4.5 * pt) break; roz *= .94; }
    const wys = l.length * 1.17 * roz, y = l.length > 1 || r.h > 34 * pt ? r.t + (r.h > 34 * pt ? m : 0) : r.t + (r.h - wys) / 2;
    c.save(); c.beginPath(); c.rect(r.l, r.t - pt, r.w, r.h + 2 * pt); c.clip(); l.forEach((x, i) => c.fillText(x, r.l + m, y + (.927 + 1.17 * i) * roz)); c.restore();
  }
}

/** PDF ze stron zapisanych jako JPEG: [{jpg: Uint8Array, px, py, w, h}], w i h w punktach. */
export function pdf(strony) {
  const kod = new TextEncoder(), cz = []; let poz = 0; const adr = [];
  const pisz = x => { const b = typeof x === 'string' ? kod.encode(x) : x; cz.push(b); poz += b.length; }, ob = (n, ...x) => { adr[n] = poz; pisz(`${n} 0 obj\n`); x.forEach(pisz); pisz('\nendobj\n'); };
  pisz('%PDF-1.4\n%\u00e2\u00e3\n'); ob(1, '<</Type/Catalog/Pages 2 0 R>>'); ob(2, `<</Type/Pages/Count ${strony.length}/Kids[${strony.map((_, i) => 3 + i * 3 + ' 0 R').join(' ')}]>>`);
  strony.forEach((s, i) => {
    const n = 3 + i * 3, t = `q ${s.w} 0 0 ${s.h} 0 0 cm /I Do Q`;
    ob(n, `<</Type/Page/Parent 2 0 R/MediaBox[0 0 ${s.w} ${s.h}]/Resources<</XObject<</I ${n + 2} 0 R>>>>/Contents ${n + 1} 0 R>>`); ob(n + 1, `<</Length ${t.length}>>stream\n${t}\nendstream`);
    ob(n + 2, `<</Type/XObject/Subtype/Image/Width ${s.px}/Height ${s.py}/ColorSpace/DeviceRGB/BitsPerComponent 8/Filter/DCTDecode/Length ${s.jpg.length}>>stream\n`, s.jpg, '\nendstream');
  });
  const x = poz; pisz(`xref\n0 ${adr.length}\n0000000000 65535 f \n` + adr.slice(1).map(a => String(a).padStart(10, '0') + ' 00000 n \n').join('') + `trailer<</Size ${adr.length}/Root 1 0 R>>\nstartxref\n${x}\n%%EOF`);
  return new Blob(cz, {type: 'application/pdf'});
}
