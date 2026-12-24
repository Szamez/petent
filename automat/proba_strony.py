"""Próba wersji przeglądarkowej w Chrome z wymiarami iPhone'a: python3 automat/proba_strony.py [katalog na obrazy]"""
import functools, http.server, sys, threading, io
from pathlib import Path
from playwright.sync_api import sync_playwright
R = Path(__file__).resolve().parent.parent; K = Path(sys.argv[1] if len(sys.argv) > 1 else "/tmp/strona"); K.mkdir(exist_ok=True, parents=True)
class Cicho(http.server.SimpleHTTPRequestHandler):
    extensions_map = {**http.server.SimpleHTTPRequestHandler.extensions_map, ".mjs": "text/javascript"}
    def log_message(self, *a): pass
S = http.server.ThreadingHTTPServer(("127.0.0.1", 0), functools.partial(Cicho, directory=str(R))); threading.Thread(target=S.serve_forever, daemon=True).start(); A = f"http://127.0.0.1:{S.server_port}/docs/"
with sync_playwright() as p:
    b = p.chromium.launch(executable_path="/usr/bin/google-chrome", args=["--use-gl=swiftshader", "--enable-unsafe-swiftshader"])
    def ekran(jezyk="pl-PL", ciemny=False):
        c = b.new_context(viewport=dict(width=390, height=844), device_scale_factor=2, is_mobile=True, has_touch=True, locale=jezyk, color_scheme="dark" if ciemny else "light", accept_downloads=True, geolocation=dict(latitude=50.06, longitude=19.94), permissions=["geolocation"]); g = c.new_page()
        g.bledy = []; g.on("pageerror", lambda e: g.bledy.append(str(e))); g.on("console", lambda m: g.bledy.append(m.text) if m.type == "error" and "ERR_" not in m.text and "Failed to" not in m.text else None); return g
    def idz(g, h, co="main", obraz=None): g.goto(A+"#"+h); g.locator(co).first.wait_for(); g.wait_for_timeout(650); obraz and g.screenshot(path=K/f"{obraz}.png")
    g = ekran(); idz(g, "", obraz="glowny"); assert g.locator("a.ramka").count() > 10; idz(g, "start", obraz="dokumenty"); assert g.locator("a.ramka").count() == 12
    # Zasady: te same przypadki co w LogikaTest.kt
    assert g.evaluate("""async () => { const L = await import('./logika.js'), zle = [], r = (n, a, b) => JSON.stringify(a) === JSON.stringify(b) || zle.push([n, a, b]), pole = (typ, k = 0) => ({id: 'a', typ, k: Array.from({length: k}, (_, i) => [i*.05, .05])});
      r('pesel', [L.peselOk('44051401359'), L.peselOk('44051401358')], [true, false]); r('nip', [L.nipOk('5260001246'), L.nipOk('5260001247')], [true, false]); r('regon', [L.regonOk('012100784'), L.regonOk('012100785')], [true, false]); r('konto', [L.kontoOk('61109010140000071219812874'), L.kontoOk('61109010140000071219812875')], [true, false]); r('data', ['29022024', '29022023', '31042024'].map(L.dataOk), [true, false, false]);
      r('kod', L.oczysc(pole('kod'), '30001'), '30-001'); r('kwota', L.oczysc(pole('kwota'), '1 234.567'), '1234,56'); r('konto2', L.oczysc(pole('konto'), 'PL61 1090 1014 0000 0712 1981 2874'), '61109010140000071219812874'); r('kratki', [L.znakiDoKratek(pole('kod', 5), '30-001'), L.znakiDoKratek(pole('kod', 6), '30-001')], ['30001', '30-001']); r('tel', !!L.blad(pole('tel', 9), '+48 600 700 800'), true); r('cyr', !!L.blad(pole('tekst'), 'Шевченко'), true);
      r('stan', [L.stan({waznyDo: '2027-01-17'}, '2027-01-18'), L.stan({waznyDo: '2027-01-17'}, '2027-01-17'), L.stan({waznyOd: '2027-01-18'}, '2027-01-17')], ['WYGASL', 'AKTUALNY', 'PRZYSZLY']);
      const s = async j => new L.Jezyk(j, await (await fetch(`../dane/jezyki/${j}.json`)).json()), e = await s('en'), n = await s('de'), u = await s('uk');
      r('en', ['Dokumenty', '5 listopada 2026', 'PIT-37: znowu aktualny', 'Zmieniony tekst rubryki „Nazwisko” (poz. 7)', 'Coś, czego nie ma 12'].map(x => e.tlumacz(x)), ['Documents', '5 November 2026', 'PIT-37: up to date again', 'Changed wording of the field “Surname” (item 7)', 'Coś, czego nie ma 12']); r('de', n.tlumacz('5 listopada 2026'), '5. November 2026'); r('uk', u.tlumacz('Obowiązuje od 5 listopada 2026').endsWith('5 листопада 2026'), true);
      const d = {wersja: 'B', pola: [{id: '2', t: 'Nazwisko', typ: 'tekst'}, {id: '1', t: 'Imię', typ: 'tekst'}]}, stary = {wersja: 'A', pola: [{id: '1', t: 'Nazwisko', typ: 'tekst'}, {id: '3', t: 'Znikło', typ: 'tekst'}]}; r('szkic', L.przenies(d, L.zOpisem(stary, {1: 'Kowal', 3: 'x'})), [{2: 'Kowal'}, 1]);
      return zle.length ? JSON.stringify(zle) : 'ok'; }""") == "ok" or print("BŁĄD", g.bledy)
    for h, n in (("kat:Meldunek%20i%20dow%C3%B3d", "kategoria"), ("dok:pobyt-staly", "dokument"), ("sprawy", "sprawy"), ("sprawa:zameldowanie", "sprawa"), ("sprawa:auto-ue", "kroki"), ("dok:wzza", "zrodlo"), ("sprawa:zastrzez-pesel", "mobywatel"), ("powiadomienia", "powiadomienia"), ("o", "o")): idz(g, h, obraz=n)
    # Wypełnianie dotykiem i klawiaturą
    idz(g, "druk:pobyt-staly", ".pole", "druk"); g.locator('.pole[data-id="nazwisko"]').tap(); g.wait_for_timeout(500); g.locator(".panel input").fill("Kowalski-Żółciński"); g.keyboard.press("Enter"); g.wait_for_timeout(400); assert g.evaluate("document.activeElement.tagName") == "INPUT"
    g.keyboard.type("Jan"); g.keyboard.press("Enter"); g.wait_for_timeout(400); g.keyboard.type("44051401358"); g.wait_for_timeout(400); assert g.locator(".panel .blad").is_visible(); g.screenshot(path=K/"rubryka.png")
    g.locator(".panel input").fill("44051401359"); assert not g.locator(".panel .blad").is_visible(); g.locator(".pasek .okragly").nth(1).tap(); g.wait_for_timeout(200); g.screenshot(path=K/"lista.png")
    g.locator(".pasek a").tap(); g.locator(".glowny:not([disabled])").wait_for(); g.wait_for_timeout(200); g.screenshot(path=K/"gotowe.png")
    g.evaluate("navigator.canShare = undefined")
    with g.expect_download() as x: g.locator("main .glowny").tap()
    x.value.save_as(K/"proba.pdf"); print("plik", x.value.suggested_filename)
    idz(g, "", obraz="zaczete"); assert g.locator("a.numerek").count() == 1
    # Zdjęcie do dowodu
    from PIL import Image, ImageDraw
    i = Image.new("RGB", (1600, 1200), "#88aacc"); ImageDraw.Draw(i).ellipse((600, 200, 1000, 800), fill="#e0b090"); f = io.BytesIO(); i.save(f, "JPEG")
    idz(g, "druk:dowod", ".pole"); g.evaluate("location.hash = 'druk:dowod'"); foto = g.evaluate("fetch('../dane/dokumenty/dowod.json').then(r => r.json()).then(d => d.pola.find(p => p.typ === 'foto'))"); [(g.get_by_label("Następna strona").tap(), g.wait_for_timeout(300)) for _ in range(foto["s"])]
    g.locator(f'.pole[data-id="{foto["id"]}"]').tap(); g.locator("input[type=file]").set_input_files(dict(name="a.jpg", mimeType="image/jpeg", buffer=f.getvalue())); g.locator("dialog canvas").wait_for(); g.screenshot(path=K/"kadr.png"); g.locator("dialog .glowny").tap(); g.wait_for_timeout(600); g.screenshot(path=K/"foto.png"); assert g.evaluate("localStorage.getItem('petent.foto.dowod').length") > 5000
    # Wyszukiwarka, urzędy, mapa bez internetu
    idz(g, "szukaj", "input"); g.locator("input").fill("samochód"); g.wait_for_timeout(200); g.screenshot(path=K/"szukaj.png"); assert g.locator("main a").count() > 1
    idz(g, "urzedy", ".mapa"); g.wait_for_timeout(3000); g.get_by_text("Pokaż urzędy w pobliżu").tap(); g.locator(".karta").wait_for(timeout=20000); g.wait_for_timeout(2500); g.screenshot(path=K/"mapa.png"); g.locator("input").fill("Wieliczka"); g.wait_for_timeout(300); g.screenshot(path=K/"urzedy.png")
    # Przesunięcie ekranów: oba naraz, bez zanikania, pasek stoi, miejsce przewinięcia zostaje
    g.goto(A+"#start"); g.reload(); g.locator("nav").wait_for(); g.locator("nav a").nth(0).tap(); g.wait_for_timeout(800); g.evaluate("scrollTo(0, 500)"); g.wait_for_timeout(100); g.locator("nav a").nth(1).tap(); g.wait_for_timeout(60)
    x = g.evaluate("[[...document.querySelectorAll('.ekran')].map(m => [m.getBoundingClientRect().left, m.getBoundingClientRect().top, getComputedStyle(m).opacity]), document.querySelector('nav').getBoundingClientRect().left, document.querySelectorAll('nav').length, document.documentElement.scrollWidth]"); assert len(x[0]) == 2 and x[0][0][1] == -500 and x[0][1][1] == 0 and x[0][0][0] < 0 < x[0][1][0] and x[0][0][2] == "1" and x[1:] == [0, 1, 390], x
    g.wait_for_timeout(700); assert g.locator(".ekran").count() == 1; g.locator("nav a").nth(0).tap(); g.wait_for_timeout(700); assert g.evaluate("scrollY") == 500
    # Szybkie klikanie: żadnych skoków, na końcu ostatnia zakładka
    g.goto(A+"#start"); g.reload(); g.locator("nav").wait_for(); g.wait_for_timeout(500)
    x = g.evaluate("""async () => { const kl = [1, 2, 3, 0, 3, 1], czas = performance.now(), ruchy = [], zle = []; let i = 0, poprz = new Map();
      while (performance.now() - czas < 2500) { if (i < kl.length && performance.now() - czas > i * 90) { const a = document.querySelectorAll('nav a')[kl[i++]]; a.click(); }
        await new Promise(requestAnimationFrame); const e = [...document.querySelectorAll('.ekran')]; if (document.querySelectorAll('nav').length !== 1) zle.push('paski');
        const t = new Map(e.map(q => [q, q.getBoundingClientRect().left])); for (const [q, l] of t) if (poprz.has(q) && Math.abs(l - poprz.get(q)) > 150) ruchy.push(Math.round(l - poprz.get(q))); poprz = t; }
      return [zle, ruchy, document.querySelectorAll('.ekran').length, document.querySelector('main h1').textContent, document.querySelector('nav a[aria-current]').hash]; }"""); assert not x[0] and x[2:] == [1, "Dokumenty", "#start"], x; print("skoki przy szybkim klikaniu:", x[1])
    # Cofanie, praca bez internetu
    # Przejście ze sprawy na mapę z właściwym rodzajem urzędu i z formularza do innego druku
    for s, n in (("ekuz", "NFZ"), ("koniec-budowy", "Nadzór budowlany"), ("ubezpieczenie-rodzina", "ZUS")):
        idz(g, "sprawa:"+s); g.get_by_text("Znajdź urząd").tap(); g.locator(".mapa").wait_for(); g.wait_for_timeout(900); z = g.locator(".rozwijana select"); assert z.evaluate("s => s.selectedOptions[0].text") == n, s; g.screenshot(path=K/f"urzad-{s}.png")
    idz(g, "sprawy", ".rozwijana"); r = g.locator(".rozwijana select"); [(r.select_option(k), g.wait_for_timeout(50), g.evaluate("k => document.querySelector('.rozwijana select').value === k && document.querySelectorAll('.lista a').length > 0", k) or print("BŁĄD pusta kategoria", k)) for k in r.evaluate("s => [...s.options].map(o => o.value)")]; r.select_option("Dom i nieruchomości"); g.wait_for_timeout(300); g.screenshot(path=K/"rozwijana.png");  g.locator("input").fill("dowód"); assert not g.locator(".rozwijana").is_visible(); g.locator("input").fill("")
    # faktura liczy się sama, a własna kwota zostaje
    idz(g, "druk:faktura-vat"); g.wait_for_selector(".pole")
    def wpisz(i, v): g.evaluate("i => document.querySelector(`.pole[data-id='${i}']`).click()", i); g.locator(".panel input").fill(v); g.wait_for_timeout(40)
    def war(i): g.evaluate("i => document.querySelector(`.pole[data-id='${i}']`).click()", i); return g.locator(".panel input").input_value()
    for i, v in dict(np1="Remont łazienki", il1="3 szt.", ce1="19,99", st1="23%", np2="Transport", il2="2,5 godz.", ce2="100", st2="8 %", il3="1", ce3="50", st3="zw").items(): wpisz(i, v)
    assert [war(i) for i in ("wb1", "sn23", "sv8", "snzw", "razem")] == ["73,76", "59,97", "20,00", "50,00", "393,76"], [war(i) for i in ("wb1", "sn23", "sv8", "snzw", "razem")]
    wpisz("razem", "390"); wpisz("ce1", "20"); assert war("razem") == "390" and war("wb1") == "73,80"
    g.wait_for_timeout(400); g.screenshot(path=K/"faktura.png")
    idz(g, "dok:pit-36", obraz="razem"); g.locator("a.numerek", has_text="PIT/O").tap(); g.wait_for_timeout(700); assert g.url.endswith("#dok:pit-o")
    idz(g, "druk:wzza", ".pole"); g.evaluate("location.hash = 'druk:wzza'"); q = g.evaluate("Promise.all([import('./logika.js'), fetch('../dane/dokumenty/wzza.json').then(r => r.json())]).then(([L, d]) => d.pola.find(p => L.wymienia(p.t + ' ' + p.o, {skrot: 'AKC-US'})))"); [(g.get_by_label("Następna strona").tap(), g.wait_for_timeout(400)) for _ in range(q["s"])]
    g.locator(f'.pole[data-id="{q["id"]}"]').tap(); g.wait_for_timeout(500); g.screenshot(path=K/"inny-druk.png"); g.locator(".panel a.obrys").first.tap(); g.wait_for_timeout(700); assert g.url.endswith("#dok:akc-us")
    g.goto(A+"#start"); g.reload(); g.locator("a.ramka").first.tap(); g.wait_for_timeout(700); g.locator("a.numerek").first.tap(); g.wait_for_timeout(700); g.locator(".pasek button").tap(); g.wait_for_timeout(700); assert "kat:" in g.url; g.go_back(); g.wait_for_timeout(700); assert g.locator("nav").count() == 1
    g.context.set_offline(True); g.reload(); g.locator("a.ramka").first.wait_for(); idz(g, "druk:pobyt-staly", ".pole"); g.locator(".kartka:not(.czeka)").wait_for(); g.context.set_offline(False)
    print("błędy pl:", g.bledy)
    for j, h, n, c in (("uk-UA", "", "uk", False), ("de-DE", "dok:pit-37", "de", True), ("ru-RU", "sprawa:dowod", "ru", False), ("fr-FR", "sprawy", "en", True)): g = ekran(j, c); idz(g, h, obraz="j-"+n); assert g.evaluate("document.documentElement.lang") == n; print("błędy", n, g.bledy)
    b.close()
