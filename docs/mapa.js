// Mapa urzędów w pobliżu. Położenie użytkownika czytamy dopiero po jego dotknięciu, nigdzie go nie zapisujemy ani nie wysyłamy.
const STYL = 'https://tiles.openfreemap.org/styles/', GRANAT = '#1E3A8A', ZOLTY = '#FFCE3A';
const kolekcja = l => ({type: 'FeatureCollection', features: l}), punktG = (p, i) => ({type: 'Feature', properties: {i}, geometry: {type: 'Point', coordinates: [p.lon, p.lat]}});

const NIE_PODAL = 'Telefon nie podał położenia. Włącz lokalizację i spróbuj jeszcze raz.', BEZ_ZGODY = 'Bez zgody na lokalizację mapa działa dalej: przesuń ją sam albo wpisz miejscowość u góry.';
export class Mapa {
  constructor(k) {
    Object.assign(this, k); this.znane = this.P.czytaj('adresy', {}); this.urzedy = []; this.wybrane = []; this.nr = 0; this.ja = null; this.zyje = true; const {h, ik, przyciskIk} = this;
    this.plotno = h('div.plotno', {role: 'region', 'aria-label': 'Mapa urzędów. Najbliższe urzędy przejrzysz przyciskiem Następny urząd pod mapą.'}); this.karta = h('div'); this.info = h('div.infoMapy', {role: 'status'});
    this.gdzie = h('button.glowny', {onclick: () => this.lokalizuj()}, ik('punkt'), h('span', null, 'Pokaż urzędy w pobliżu')); this.wroc = przyciskIk('punkt', 'Moja lokalizacja', () => this.lokalizuj(), {hidden: true});
    // Po powrocie z ustawień, w których użytkownik włączył lokalizację, próbujemy sami.
    this.powrot = () => { if (!document.hidden && this.ponow && !this.ja) this.lokalizuj(); }; document.addEventListener('visibilitychange', this.powrot);
    this.e = h('div.calaMapa', null, h('div.mapa', null, this.plotno, h('div.guziki', null, przyciskIk('plus', 'Przybliż mapę', () => this.m?.zoomIn()), przyciskIk('minus', 'Oddal mapę', () => this.m?.zoomOut()), this.wroc), h('div.doluMapy', null, this.info, this.gdzie)), this.karta);
  }
  klucz(u) { return `${u.miasto}|${u.powiat}|${u.adres}|${u.kod}`; }
  dokladny(u) { const x = this.znane[this.klucz(u)]; return x?.length === 2 ? {lat: x[0], lon: x[1]} : null; }
  punkt(u) { return this.dokladny(u) ?? (u.zgrubnie ? null : u.punkt); }
  /** Dokładne punkty z GUGiK, po pięć naraz. Bez sieci zostają środki miejscowości. */
  async ustal(l) {
    const brak = l.filter(u => !(this.klucz(u) in this.znane));
    const jeden = async u => {
      let p = null;
      for (const q of this.L.zapytania(u)) { const r = await fetch('https://services.gugik.gov.pl/uug/?request=GetAddress&srid=4326&address=' + encodeURIComponent(q), {credentials: 'omit', signal: AbortSignal.timeout(8000)}); if (!r.ok) throw new Error(r.status); p = this.L.wybierz(await r.json(), u); if (p) break; }
      this.znane[this.klucz(u)] = p ? [p.lat, p.lon] : [];
    };
    try { for (let i = 0; i < brak.length && this.zyje; i += 5) await Promise.all(brak.slice(i, i + 5).map(jeden)); } catch { /* brak sieci albo usługi */ }
    if (brak.length) { this.P.zapisz('adresy', this.znane); this.dane(); }
  }
  async pokaz(urzedy) {
    this.urzedy = urzedy; this.wybierz([]); if (this.m) { this.m.resize(); this.dane(); if (this.ja) this.najblizsze(); return; }
    if (this.robi) return; this.robi = true; await new Promise(ok => setTimeout(ok, 300)); if (!this.zyje) return;   // po wjeździe ekranu, bo ładowanie mapy zacinałoby przesunięcie
    if (!document.querySelector('link[href="mapa/maplibre-gl.css"]')) await new Promise(ok => { const l = this.h('link', {rel: 'stylesheet', href: 'mapa/maplibre-gl.css', onload: ok, onerror: ok}); document.head.append(l); });
    try { this.ml = await import('./mapa/maplibre-gl.mjs'); if (!this.zyje) return; this.utworz(); if (this.ja) this.najblizsze(); } catch (e) { console.error(e); this.robi = false; this.napis('Nie udało się pobrać danych. Sprawdź połączenie z internetem.', ['Wczytaj mapę ponownie', () => { this.napis(); this.pokaz(this.urzedy); }]); }
  }
  utworz(bezTla = false) {
    const ciemno = matchMedia('(prefers-color-scheme: dark)').matches; this.m?.remove(); this.gotowa = false;
    const m = this.m = new this.ml.Map({container: this.plotno, style: bezTla ? {version: 8, sources: {}, layers: [{id: 'tlo', type: 'background', paint: {'background-color': ciemno ? '#232c2f' : '#dee5e3'}}]} : STYL + (ciemno ? 'dark' : 'liberty'), center: [19.3, 52], zoom: 4.6, minZoom: 4, attributionControl: {compact: true}, dragRotate: false, pitchWithRotate: false, touchPitch: false, locale: {'AttributionControl.ToggleAttribution': '© OpenStreetMap'}});
    m.touchZoomRotate.disableRotation(); if (this.ja) m.jumpTo({center: [this.ja.lon, this.ja.lat], zoom: 12});
    m.on('error', e => { console.warn(e.error?.message); if (!this.gotowa && !bezTla) { this.utworz(true); this.napis('Brak internetu, więc widać same punkty urzędów.', ['Wczytaj mapę ponownie', () => { this.napis(); this.utworz(); }]); } });
    m.on('style.load', () => {
      if (m !== this.m) return; const kod = this.kod(), krop = (id, source, c, o, r, s, filter) => m.addLayer({id, type: 'circle', source, ...(filter && {filter}), paint: {'circle-color': c, 'circle-stroke-color': o, 'circle-radius': r, 'circle-stroke-width': s}});
      // Styl ma nazwy po angielsku; bierzemy nazwę w języku aplikacji, a gdy jej brak, miejscową.
      for (const l of m.getStyle().layers) if (JSON.stringify(l.layout?.['text-field'] ?? '').includes('name_en')) m.setLayoutProperty(l.id, 'text-field', ['coalesce', ['get', 'name:' + kod], ['get', 'name:latin'], ['get', 'name']]);
      m.addSource('urzedy', {type: 'geojson', data: kolekcja([]), cluster: true, clusterRadius: 38, clusterMaxZoom: 10}); for (const s of ['wybrany', 'ja']) m.addSource(s, {type: 'geojson', data: kolekcja([])});
      krop('grupy', 'urzedy', GRANAT, '#fff', 17, 2, ['has', 'point_count']); if (!bezTla) m.addLayer({id: 'ile', type: 'symbol', source: 'urzedy', filter: ['has', 'point_count'], layout: {'text-field': ['to-string', ['get', 'point_count_abbreviated']], 'text-font': ['Noto Sans Regular'], 'text-size': 13, 'text-allow-overlap': true, 'text-ignore-placement': true}, paint: {'text-color': '#fff'}});
      krop('urzedy', 'urzedy', GRANAT, ZOLTY, 9, 3, ['!', ['has', 'point_count']]); krop('wybrany', 'wybrany', ZOLTY, GRANAT, 12, 4); krop('ja', 'ja', '#1A73E8', '#fff', 8, 3); this.gotowa = true; this.dane();
    });
    m.on('click', e => {
      const r = 22, {x, y} = e.point, okno = [[x - r, y - r], [x + r, y + r]]; if (!this.gotowa) return; const f = [...new Set(m.queryRenderedFeatures(okno, {layers: ['urzedy']}).map(q => q.properties.i))].map(i => this.urzedy[i]).filter(Boolean);
      if (f.length) this.wybierz(f); else if (m.queryRenderedFeatures(okno, {layers: ['grupy']}).length) m.easeTo({center: e.lngLat, zoom: m.getZoom() + 2}); else this.wybierz([]);
    });
    m.on('movestart', e => { if (e.originalEvent) this.przesunieta = true; });
    m.on('moveend', () => { clearTimeout(this.czeka); if (m.getZoom() >= 8.5) this.czeka = setTimeout(() => { const b = m.getBounds(); this.ustal(this.urzedy.filter(u => u.punkt && !(this.klucz(u) in this.znane) && b.contains([u.punkt.lon, u.punkt.lat])).slice(0, 40)); }, 700); });
  }
  dane() {
    if (!this.gotowa) return; const zr = (n, l) => this.m.getSource(n)?.setData(kolekcja(l)), w = this.wybrane[this.nr], p = w && this.punkt(w);
    zr('urzedy', this.urzedy.flatMap((u, i) => { const q = this.punkt(u); return q ? [punktG(q, i)] : []; })); zr('wybrany', p ? [punktG(p)] : []); zr('ja', this.ja ? [punktG(this.ja)] : []);
  }
  napis(x, akcja) { this.info.replaceChildren(...(x ? [this.h('div.uwaga', null, this.h('span', null, x), akcja && this.h('button.obrys', {onclick: akcja[1]}, akcja[0]))] : [])); }
  lokalizuj() {
    const g = this.gdzie, n = g.lastChild; g.disabled = true; n.textContent = this.t('Ustalam położenie…'); this.napis(); this.ponow = false; const koniec = () => { g.disabled = false; n.textContent = this.t('Pokaż urzędy w pobliżu'); };
    if (!navigator.geolocation) { koniec(); return this.napis(NIE_PODAL); }
    navigator.geolocation.getCurrentPosition(p => { koniec(); if (!this.zyje) return; this.ja = {lat: p.coords.latitude, lon: p.coords.longitude}; g.hidden = true; this.wroc.hidden = false; this.najblizsze(); },
      e => { koniec(); this.napis(e.code === 1 ? BEZ_ZGODY : NIE_PODAL); this.ponow = true; }, {enableHighAccuracy: true, timeout: 20000, maximumAge: 600000});
  }
  async najblizsze() {
    if (!this.m) return; const {odleglosc} = this.L, rodzaj = this.urzedy, blisko = n => rodzaj.map(u => [u, this.punkt(u) ?? u.punkt]).filter(x => x[1]).map(([u, p]) => [u, odleglosc(this.ja, p)]).sort((a, b) => a[1] - b[1]).slice(0, n).map(x => x[0]);
    // Od razu to, co już wiemy, a po chwili to samo z dokładnymi adresami.
    const pokaz = () => {
      this.wybierz(blisko(10).filter(u => this.punkt(u))); if (this.przesunieta) return;
      // Użytkownik na środku, a wokół tyle mapy, żeby zmieściły się cztery najbliższe.
      const p = this.wybrane.slice(0, 4).map(u => this.punkt(u)), {lat, lon} = this.ja, y = Math.max(.004, ...p.map(q => Math.abs(q.lat - lat))), x = Math.max(.006, ...p.map(q => Math.abs(q.lon - lon)));
      setTimeout(() => { if (!this.m) return; this.m.resize(); this.m.fitBounds([[lon - x, lat - y], [lon + x, lat + y]], {padding: this.plotno.clientHeight / 8, duration: 500}); }, 50);
    };
    this.przesunieta = false;
    pokaz(); const pierwszy = this.wybrane[0]; await this.ustal(blisko(25)); if (this.zyje && rodzaj === this.urzedy && this.wybrane[0] === pierwszy && this.nr === 0) pokaz();
  }
  wybierz(l, nr = 0) {
    this.wybrane = l; this.nr = nr; const {h, t, surowy, przyciskIk, L} = this, u = l[nr]; this.dane(); if (!u) { this.karta.replaceChildren(); this.m && requestAnimationFrame(() => this.m?.resize()); return; }
    const p = this.punkt(u), km = this.ja && p && L.odlegloscPl(L.odleglosc(this.ja, p), !!this.dokladny(u)); if (nr > 0 && p) this.m?.easeTo({center: [p.lon, p.lat]});
    this.karta.replaceChildren(h('div.ramka.karta', null, h('div.wiersz.gora', null, h('div.reszta', null, h('h2', null, surowy(u.nazwa)), h('div', null, surowy(L.adresPocztowy(u))), km && h('small', null, km)), l.length > 1 && h('button.tekstowy', {'aria-label': 'Następny urząd', onclick: () => this.wybierz(l, (nr + 1) % l.length)}, `${nr + 1} z ${l.length}`, this.ik('dalej')), przyciskIk('zamknij', 'Zamknij', () => this.wybierz([]))), this.przyciski(u, true)));
    requestAnimationFrame(() => this.m?.resize());
  }
  przyciski(u, duzy) {
    const {h, link, L} = this, g = link('https://www.google.com/maps/dir/?api=1&destination=' + encodeURIComponent(L.adresPocztowy(u)), duzy ? 'Prowadź w Google Maps' : 'Google Maps', duzy ? 'glowny' : 'obrys');
    return [duzy && g, h('div.wiersz.zawijany', null, !duzy && g, u.tel.length >= 7 && link('tel:' + u.tel.replace(/[^\d+]/g, ''), 'Zadzwoń', 'obrys'), u.www && link(u.www.replace(/^http:/, 'https:'), 'Strona', 'obrys'))];
  }
  koniec() { document.removeEventListener('visibilitychange', this.powrot); this.zyje = this.gotowa = false; clearTimeout(this.czeka); this.m?.remove(); this.m = null; }
}
