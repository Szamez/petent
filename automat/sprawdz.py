"""Automat Petenta: sprawdza źródła, przebudowuje dokumenty po zmianie wzoru i dopisuje komunikaty dla aplikacji.
Użycie: sprawdz.py [--start] [--tylko id,id]   (PODMIANA="id=plik.pdf;..." podstawia wzór w testach)"""
import re, sys, os, json, html, time, functools, shutil, zipfile, hashlib, tempfile, subprocess, urllib.parse, datetime as dt
from pathlib import Path
import pypdf, pdfplumber
import buduj as B, ksiazeczka, jezyki
D = B.D; UA = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0 Safari/537.36 PetentBot (+https://github.com/Szamez/petent)"
TERAZ = dt.datetime.now(dt.timezone.utc).replace(microsecond=0); DZIS = TERAZ.date().isoformat()
ELI = "https://api.sejm.gov.pl/eli/acts"
js = lambda p, dom=None: json.loads(p.read_text()) if p.exists() else dom
def zapisz(p, o): p.parent.mkdir(parents=True, exist_ok=True); p.write_text(json.dumps(o, ensure_ascii=False, separators=(",", ":"), sort_keys=False))

class Blad(Exception): pass
_strony, _milczy = {}, {}
def pobierz(u, prob=4):
    if u in _strony: return _strony[u]
    s = urllib.parse.urlsplit(u).netloc
    if _milczy.get(s, 0) >= 3: raise Blad(f"serwer {s} nie odpowiada")      # bez tego przerwa techniczna gov.pl zajmowała całą godzinę
    for i in range(prob):
        r = subprocess.run(["curl", "-sL", "--fail", "--proto", "=https", "--connect-timeout", "25", "-m", "90", "--max-filesize", "60000000", "--compressed", "-A", UA, urllib.parse.quote(u, safe=":/?&=%#+,;()~!$'*@")], capture_output=True)
        if r.returncode == 0 and r.stdout and b"Incapsula" not in r.stdout[:3000] and not (s == "www.podatki.gov.pl" and "/media/" in u and r.stdout[:1] == b"<"): _strony[u] = r.stdout; _milczy[s] = 0; return r.stdout
        time.sleep(4+8*i)
    _milczy[s] = _milczy.get(s, 0)+(r.returncode != 22)             # 22: serwer działa, tylko nie ma takiej strony
    raise Blad(f"nie udało się pobrać {u}")

def tekst(b):
    t = re.sub(r"<(script|style|nav|footer|header)\b.*?</\1>", " ", b.decode("utf-8", "replace"), flags=re.S | re.I)
    return re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", t))).replace("\u200b", "")

def link_wzoru(h):
    """Aktualny plik ze strony urzędu. Gdy jest kilka wersji, bierzemy najnowszą dla roku, który się teraz rozlicza."""
    s = pobierz(h["strona"]).decode("utf-8", "replace"); L = []
    for m in re.finditer(r'<a\b[^>]*href="([^"]+)"[^>]*>(.*?)</a>', s, re.S):
        u = urllib.parse.urljoin(h["strona"], html.unescape(m[1])).split("?t=")[0]; t = tekst(m[2].encode()).strip()
        if not re.search(r"attachment/|\.pdf|\.docx", u): continue
        if ".{0,2" in h["link"]: t = tekst(s[max(0, m.start()-900):m.start()].encode())[-250:]+" "+t
        if re.search(h["link"], f"{t} {u}", re.I | re.S): L.append((u, t))
    if not L: raise Blad(f"na stronie {h['strona']} nie ma już odnośnika do wzoru")
    L = [x for x in L if ".docx" not in x[1]] or L
    rok = str(TERAZ.year if TERAZ.month >= 10 else TERAZ.year-1); w = lambda x: int((re.search(r"\((\d{1,2})\)", x[1]) or [0, 0])[1])
    return max([x for x in L if rok in x[1]] or L, key=w)      # przy równych wersjach zostaje pierwszy odnośnik

DOCX = {}
def na_pdf(b, cel):
    if b[:4] == b"%PDF": cel.write_bytes(b); return
    if b[:2] == b"PK":
        z = cel.with_suffix(".docx"); z.write_bytes(b); DOCX[str(cel)] = hashlib.sha256(zipfile.ZipFile(z).read("word/document.xml")).hexdigest()   # układ po konwersji zależy od wersji LibreOffice
        subprocess.run(["soffice", "--headless", "--convert-to", "pdf", "--outdir", str(cel.parent), str(z)], check=True, capture_output=True, timeout=180); return
    raise Blad("pobrany plik nie jest ani PDF, ani DOCX")

def wytnij(b, cel, kotwica=None, zakres=None, ksiaz=False, ile=2):
    """Strony z załącznika do rozporządzenia: podany zakres albo strona z kotwicą i następna."""
    z = cel.with_name("akt.pdf"); z.write_bytes(b); r = pypdf.PdfReader(z)
    if zakres: s = list(range(zakres[0]-1, zakres[1]))
    else:
        k = re.sub(r"\W", "", kotwica).lower(); s = [i for i, p in enumerate(r.pages) if k in re.sub(r"\W", "", p.extract_text() or "").lower()][:1]
        if not s: return False
        s = list(range(s[0], min(s[0]+ile, len(r.pages))))
    w = pypdf.PdfWriter()
    for i in s: w.add_page(r.pages[i])
    w.write(cel)
    if ksiaz: q = cel.with_name("bok.pdf"); shutil.move(cel, q); ksiazeczka.rozloz(q, cel)
    return True

def nowszy_akt(h, st):
    """Najnowsze rozporządzenie o pasującym tytule, ogłoszone po tym, z którego mamy wzór."""
    o = json.loads(pobierz(f"{ELI}/search?publisher=DU&limit=40&sortBy=ELI&sortDir=desc&title={urllib.parse.quote(h['akt'])}"))
    return [(f"{a['year']}/{a['pos']}", a.get("entryIntoForce") or a["promulgation"], a["title"]) for a in o.get("items", []) if a["announcementDate"] > "2024-11-20" and f"{a['year']}/{a['pos']}" not in st["akty"]]

def obroc(pdf, h):
    """Druk ułożony na boku stawiamy prosto, żeby dało się go czytać i wypełniać."""
    bok = {}
    if "obrot" not in h:
        with pdfplumber.open(str(pdf)) as d:
            for i, p in enumerate(d.pages):
                z = [c["matrix"][1] for c in p.chars if c["text"].strip()]; b = [x for x in z if abs(x) > .1]
                if len(b) > .7*len(z) > 40: bok[i] = 90 if sum(x > 0 for x in b) > len(b)/2 else 270
        if not bok: return
    w = pypdf.PdfWriter(clone_from=str(pdf))
    for i, p in enumerate(w.pages):
        if k := int(h.get("obrot", bok.get(i, 0))): p.rotate(k); p.transfer_rotation_to_content()
    w.write(str(pdf))

def wzor(id_, h, st, kat):
    """Zwraca (plik, opis źródła). Pusty plik oznacza „bez zmian w źródle”."""
    cel = kat/"wzor.pdf"
    for x in filter(None, os.environ.get("PODMIANA", "").split(";")):
        if x.split("=")[0] == id_: shutil.copy(x.split("=")[1], cel); return cel, st.get("url", "")
    if h["sposob"] == "wlasny": import wlasne; wlasne.rysuj(B.naglowek((B.T/"dokumenty"/f"{id_}.txt").read_text())[1], cel); return cel, ""
    if h.get("wzor") == "reczny": shutil.copy(B.T/"wzory"/f"{id_}.pdf", cel); return cel, ""
    if "link" in h:
        u, opis = link_wzoru(h); na_pdf(pobierz(u), cel); st["opis"] = opis; return cel, u
    baza, _, ogon = h["wzor"].partition("#"); ksiaz = "@ksiazeczka" in ogon; ile = (lambda z: int(z[-1])-int(z[0])+1)(ogon.split("@")[0].split("-"))
    if "--start" in sys.argv: st["akty"] = [a for a, *_ in nowszy_akt(h, dict(akty=[]))]; st.pop("czeka", None); st.pop("url", None)
    for akt, wchodzi, tytul in nowszy_akt(h, st):
        st["akty"].append(akt); q = kat/"nowy.pdf"
        if wytnij(pobierz(f"{ELI}/DU/{akt}/text.pdf"), q, h["kotwica"], None, ksiaz, ile): st["czeka"] = dict(akt=akt, od=wchodzi, tytul=tytul); break
        if h.get("ostrzegaj"): st["przejrzyj"] = akt      # druk jest w Dzienniku Ustaw obrazem, więc zmianę trzeba obejrzeć
    c = st.get("czeka")
    if c and c["od"] <= DZIS and not h.get("nastepca"):
        wytnij(pobierz(f"{ELI}/DU/{c['akt']}/text.pdf"), cel, h["kotwica"], None, ksiaz, ile); obroc(cel, h); return cel, f"{ELI}/DU/{c['akt']}/text.pdf"
    if st.get("url", "").startswith(ELI) and st["url"] != baza: return None, st["url"]
    a, b = map(int, re.match(r"(\d+)(?:-(\d+))?", ogon+"").group(1, 2)) if "-" in ogon.split("@")[0] else (int(ogon.split("@")[0]),)*2
    wytnij(pobierz(baza), cel, None, (a, b), ksiaz); obroc(cel, h); return cel, baza

def odcisk(pdf):
    """Zmienia się tylko wtedy, gdy zmienia się treść albo układ, a nie sam plik."""
    if str(pdf) in DOCX: return DOCX[str(pdf)]
    m = hashlib.sha256()
    with pdfplumber.open(pdf) as d:
        for p in d.pages: m.update("".join(f"{c['text']}{round(c['x0'])},{round(c['top'])};" for c in p.chars if c["text"].strip()).encode()); m.update(str((len(p.rects), len(p.lines))).encode())
    m.update(json.dumps(sorted((q["s"], q["t"], round(q["x"], 2), round(q["y"], 2)) for q in B.PL.widgety(str(pdf))), ensure_ascii=False).encode())
    return m.hexdigest()

def roznice(a, b):
    """Co zmienił urząd, w zdaniach dla człowieka. Rubryki parujemy po treści, bo numery przesuwają się po każdej zmianie."""
    def k(d):
        n, o = {}, {}
        for p in d["pola"]: x = re.sub(r"[\d\W]+", " ", p["t"].lower()).strip(); n[x] = n.get(x, 0)+1; o[f"{x}#{n[x]}"] = p
        return o
    A, N = k(a), k(b); num = lambda p: re.fullmatch(r"\d+", p["id"]); n = lambda p: f"„{p['t']}”"+(f" (poz. {p['id']})" if num(p) else ""); tr = lambda p: re.sub(r"[\d\W]+", " ", p.get("wz", "")).strip(); out = []
    if a["wersja"] != b["wersja"]: out.append(f"Nowa wersja: {b['wersja']}")
    if len(a["strony"]) != len(b["strony"]): out.append(f"Liczba stron: było {len(a['strony'])}, jest {len(b['strony'])}")
    out += [f"Nowa rubryka {n(p)}" for x, p in N.items() if x not in A]+[f"Usunięta rubryka {n(p)}" for x, p in A.items() if x not in N]
    out += [f"Zmieniony tekst rubryki {n(p)}" for x, p in N.items() if x in A and tr(p) != tr(A[x])]
    prze = sum(1 for x, p in N.items() if x in A and num(p) and p["id"] != A[x]["id"])
    if prze: out.append(f"Nowe numery ma tyle rubryk: {prze}")
    return (out[:12]+[f"Pozostałe zmiany: {len(out)-12}"] if len(out) > 13 else out) or ["Zmienił się układ lub drobny tekst na druku, rubryki są te same"]

def wersja_z_pdf(pdf, stara, opis=""):
    if m := re.search(r"((?:PIT|PCC|SD)[-/ ]?\w+) \((\d+)\) (za [^|]*?\d{4}(?: r\.)?(?: i (?:za )?\d{4}(?: r\.)?)?)", opis): return f"{m[1]}({m[2]}), {m[3]}"
    t = "".join(p.extract_text() or "" for p in pypdf.PdfReader(pdf).pages[:2]); m = re.match(r"((?:PIT|PCC|SD|CEIDG)[-/][\w/]+)\s?\((\d+)\)", stara)
    n = m and re.search(re.escape(m[1]).replace(r"\-", r"\s?-\s?")+r"\s*\(?(\d{1,2})\)", t); return f"{m[1]}({n[1]})" if n and n[1] != m[2] else stara

def komunikat(zm, rodzaj, typ, id_, tytul, tresc, lista=()):
    if "--start" in sys.argv: return                 # pierwsze wczytanie to nie zmiana u urzędu
    zm.insert(0, dict(id=hashlib.sha256(f"{DZIS}{rodzaj}{id_}{tresc}".encode()).hexdigest()[:12], data=DZIS, rodzaj=rodzaj, typ=typ, cel=id_, tytul=tytul, tresc=tresc, lista=list(lista)))

def sprawdz_dokument(id_, stan, zm, start):
    txt = B.T/"dokumenty"/f"{id_}.txt"; h, _ = B.naglowek(txt.read_text()); plik = D/"dokumenty"/f"{id_}.json"; stary = js(plik)
    if h["sposob"] == "wlasny" and not start: return False      # wzór Petenta nie ma urzędowego pierwowzoru, więc nie ma go z czym porównać; data „sprawdzono” zostaje z dnia ułożenia
    st = stan.setdefault("dokumenty", {}).setdefault(id_, dict(akty=[])); tresc_h = hashlib.sha256(txt.read_bytes()+(B.T/"slownik.txt").read_bytes()).hexdigest()
    with tempfile.TemporaryDirectory() as k:
        k = Path(k); pdf, u = wzor(id_, h, st, k); c = st.get("czeka")
        if c and not st.get("zapowiedziany") == c["akt"] and c["od"] > DZIS and not h.get("nastepca"):
            st["zapowiedziany"] = c["akt"]; komunikat(zm, "zapowiedz", "dokument", id_, f"{h['nazwa']}: będzie nowy wzór", f"Nowy wzór obowiązuje od {c['od']} (Dz.U. {c['akt'].replace('/', ' poz. ')}). Do tego dnia używaj obecnego.")
        if (akt := st.pop("przejrzyj", None)) and not start:
            komunikat(zm, "zapowiedz", "dokument", id_, f"{h['nazwa']}: nowe przepisy o tym druku", f"Ogłoszono nowe rozporządzenie (Dz.U. {akt.replace('/', ' poz. ')}). Zanim użyjesz druku, sprawdź na zus.pl, czy wzór się nie zmienił.")
        if pdf is None: st["sprawdzono"] = DZIS; return False
        o = odcisk(pdf); zmiana = not start and st.get("odcisk") not in (None, o)
        if not start and not zmiana and stary and st.get("meta") and st.get("tresc") == tresc_h and not stary.get("nieaktualny"): st.update(sprawdzono=DZIS, odcisk=o, url=u); return False
        if zmiana and st.get("probowano") == o and st.get("tresc_probowana") == tresc_h: st["sprawdzono"] = DZIS; return False
        try:
            nowy, meta = B.dokument(id_, pdf, k/"img", st.get("meta") if zmiana else None)
            if zmiana: nowy["wersja"] = st["wersja"] = wersja_z_pdf(pdf, stary["wersja"], st.get("opis", ""))
            elif st.get("wersja"): nowy["wersja"] = st["wersja"]
            if zmiana and len(nowy["pola"]) < len(stary["pola"])*.5: raise AssertionError("po zmianie zniknęła ponad połowa rubryk")
        except (AssertionError, ValueError, KeyError, subprocess.SubprocessError) as e:
            if start or not stary: raise
            print("NIE DA SIĘ PRZEBUDOWAĆ", id_, e); st.update(probowano=o, tresc_probowana=tresc_h)
            if not stary.get("nieaktualny"):
                komunikat(zm, "nieaktualny", "dokument", id_, f"{h['nazwa']}: urząd zmienił wzór", "Nowy wzór różni się tak bardzo, że trzeba go przygotować od nowa. Do tego czasu nie korzystaj z tego dokumentu w aplikacji, tylko pobierz aktualny ze strony urzędu.")
                stary["nieaktualny"] = DZIS; zapisz(plik, stary)
            return True
        for p in (D/"dokumenty").glob(f"{id_}-*.webp"):
            if re.fullmatch(re.escape(id_)+r"-\d+-[0-9a-f]{8}\.webp", p.name): p.unlink()
        for p in (k/"img").iterdir(): shutil.copy(p, D/"dokumenty"/p.name)
        zapisz(plik, nowy)
        if zmiana:
            komunikat(zm, "zmiana", "dokument", id_, f"{h['nazwa']}: co zmienił urząd", "Na stronie urzędu pojawił się nowy wzór.", roznice(stary, nowy))
        if zmiana or (stary and stary.get("nieaktualny")):
            komunikat(zm, "naprawiony", "dokument", id_, f"{h['nazwa']}: znowu aktualny", "Aplikacja ma już nowy wzór. Rubryki są klikalne i opisane. Jeśli zacząłeś wypełniać stary, sprawdź wpisane dane.")
        st.update(odcisk=o, url=u, tresc=tresc_h, sprawdzono=DZIS)
        if not st.get("meta") or not zmiana: st["meta"] = meta          # numery w tresc/ odnoszą się do wzoru, na którym je pisano; st.pop("probowano", None); return zmiana

# --- sprawy urzędowe
def sprawy():
    G = dict(l.split(" | ", 1) for l in (B.T/"problemy.txt").read_text().splitlines() if l and l[0] != "#"); out, p = [], None      # wspólne „co, gdy odmówią”: @kpa, @zus…
    for l in (B.T/"sprawy.txt").read_text().splitlines():
        if l.startswith("@"): a = [x.strip() for x in l[1:].split("|")]; p = dict(id=a[0], nazwa=a[1], kategoria=a[2], popularna=a[3] == "1", urzad="" if a[4] == "-" else a[4]); out.append(p)
        elif ":" in l and l[0] != "#":
            k, v = l.split(":", 1); v = v.strip(); k = re.sub(r"-(\w)", lambda m: m[1].upper(), k.strip())
            if k in ("przygotuj", "dokumenty", "kroki", "przed", "po", "problem"): p[k] = [x.strip() for x in re.sub(r"(?<!\w)@([\w-]+)", lambda m: G[m[1]], v).split(";") if x.strip()]
            elif k == "email": a = [x.strip() for x in v.split("|")]+["", ""]; p["email"] = dict(rodzaj=a[0], adres=a[1], opis=a[2])
            elif k == "mobywatel": a = v.split("|"); p[k] = dict(gdzie=" › ".join(x.strip() for x in ("Usługi > "+a[0]).split(">")), opis=a[1].strip())   # ścieżka w aplikacji mObywatel
            elif k == "online" and v == "nie": pass
            else: p[k] = v
    for p in out:
        if not p["zrodlo"].startswith("http"): p["zrodlo"] = "https://www.gov.pl/web/gov/"+p["zrodlo"]
    return out

LICZBY = r"\d[\d ]*(?:,\d+)? (?:zł|dni|miesi\w+|EUR|procent)|\d+%"
def liczby(p):
    """Kwoty i terminy z karty, które muszą dosłownie być na stronie źródłowej."""
    t = " ".join(str(p.get(k, "")) for k in ("koszt", "czas", "termin")); return sorted({re.sub(r"\s", "", re.sub(r"miesi\w+", "miesi", x)) for x in re.findall(LICZBY, t)})

@functools.cache
def tresc_zrodla(u):
    """Tekst strony albo PDF-a. Kodeks ma kilkaset stron i jest źródłem wielu spraw, więc czytamy go raz."""
    b = pobierz(u)
    if b[:4] != b"%PDF": return tekst(b)
    with tempfile.NamedTemporaryFile(suffix=".pdf") as f: f.write(b); f.flush(); return " ".join(q.extract_text() or "" for q in pypdf.PdfReader(f.name).pages)

def podmiany(nowela, karta):
    """Liczby z karty, które nowela podmienia wprost: „wyrazy „1000 zł” zastępuje się wyrazami „3000 zł””."""
    # shortcut: nie widzi przepisów pisanych od nowa („otrzymuje brzmienie”), wtedy zostaje wpis NOWELA w dzienniku automatu
    sam = lambda s: re.sub(r"\s", "", re.sub(r"miesi\w+", "miesi", s)); ma = {sam(x) for x in re.findall(LICZBY, karta)}
    return [f"{x[0].strip()} → {x[1].strip()}" for x in re.findall(r"„([^„”]{1,80})”\s+zastępuje\s+się\s+wyraz\w+\s+„([^„”]{1,80})”", nowela) if ma & {sam(y) for y in re.findall(LICZBY, x[0])}]

def nowele(p, st):
    """Tekst jednolity ustawy sam się nie zmienia, więc osobno pytamy Dziennik Ustaw o ustawy, które go zmieniły."""
    m = re.match(re.escape(ELI)+r"/DU/\d+/\d+", p["zrodlo"])
    if not m: return []
    r = json.loads(pobierz(m[0]))["references"]; S = sorted({x["id"] for k in ("Nowelizacje po tekście jednolitym", "Akty zmieniające") for x in r.get(k, [])}); znane = st.get("nowele"); st["nowele"] = S; out = []
    for i in S if znane is not None else []:
        if i in znane: continue
        print("NOWELA", p["id"], i); out += podmiany(tresc_zrodla(f"{ELI}/{i}/text.pdf"), " ".join(str(v) for v in p.values()))
    return out

def sprawdz_sprawe(p, stan, zm, start):
    st = stan.setdefault("sprawy", {}).setdefault(p["id"], {}); t = tresc_zrodla(p["zrodlo"]); N = nowele(p, st)
    z = re.sub(r"\s", "", re.sub(r"miesi\w+", "miesi", t)); L = liczby(p); jest = [x for x in L if x in z]; o = hashlib.sha256(z.encode()).hexdigest(); karta = hashlib.sha256(json.dumps(p, sort_keys=True).encode()).hexdigest(); wyn = False
    if start or st.get("karta") != karta: st.update(jest=jest, karta=karta); st.pop("nieaktualna", None); st.pop("nowela", None)
    elif N and not st.get("nieaktualna"):
        st["nieaktualna"] = DZIS; st["nowela"] = 1; wyn = True; komunikat(zm, "nieaktualny", "sprawa", p["id"], f"{p['nazwa']}: zmieniło się prawo", "Nowa ustawa zmienia liczby, które podaje ta karta. Zanim pójdziesz, sprawdź stronę urzędu.", N)
    elif (brak := [x for x in st["jest"] if x not in z]) and not st.get("nieaktualna"):
        st["nieaktualna"] = DZIS; wyn = True; komunikat(zm, "nieaktualny", "sprawa", p["id"], f"{p['nazwa']}: urząd zmienił informacje", "Na stronie urzędu nie ma już liczb, które podaje ta karta. Zanim pójdziesz, sprawdź stronę urzędu.", [re.sub(r"(\d)([a-zA-Zł])", r"\1 \2", x).replace("miesi", "mies.") for x in brak])
    elif st.get("nieaktualna") and not st.get("nowela") and all(x in z for x in st["jest"]):
        st.pop("nieaktualna"); wyn = True; komunikat(zm, "naprawiony", "sprawa", p["id"], f"{p['nazwa']}: znowu aktualna", "Kwoty i terminy na karcie znowu zgadzają się ze stroną urzędu.")
    st.update(odcisk=o, sprawdzono=DZIS); return wyn, [x for x in L if x not in jest]

def wydawca(u, strona):
    """Kto wydał druk i skąd go mamy, w słowach dla człowieka."""
    if m := re.match(ELI+r"/DU/(\d+)/(\d+)/", u): return f"Dziennik Ustaw {m[1]}, poz. {m[2]}"
    for k, n in (("powroty.gov.pl", "Powroty, serwis rządowy (powroty.gov.pl)"), ("cudzoziemcy.gov.pl", "Urząd do Spraw Cudzoziemców (mos.cudzoziemcy.gov.pl)"), ("puesc.gov.pl", "Krajowa Administracja Skarbowa (puesc.gov.pl)"), ("nfz.gov.pl", "Narodowy Fundusz Zdrowia (nfz.gov.pl)"), ("gov.pl/krajowy-rejestr-karny", "Krajowy Rejestr Karny (gov.pl)"), ("zus.pl", "Zakład Ubezpieczeń Społecznych (zus.pl)"), ("podatki.gov.pl", "Ministerstwo Finansów (podatki.gov.pl)"), ("biznes.gov.pl", "Serwis dla przedsiębiorców (biznes.gov.pl)"), ("gov.pl/web/finanse", "Ministerstwo Finansów (gov.pl)"), ("gov.pl/web/gunb", "Główny Urząd Nadzoru Budowlanego (gov.pl)"), ("gov.pl/web/sprawiedliwosc", "Ministerstwo Sprawiedliwości (gov.pl)")):
        if k in strona: return n
    return "Portal Rzeczypospolitej Polskiej (gov.pl)"

# Kolejność działów w kategorii: najpierw codzienne druki (bez działu), potem działy od najczęściej potrzebnych.
DZIALY = ["", "Zasiłki", "Emerytury", "Renty", "Wypłata i zmiana danych", "Orzeczenia i wypadki", "Dodatki i legitymacje", "Rehabilitacja", "Pomoc państwa", "Podatek od świadczeń", "Konto i pełnomocnictwa", "Długi wobec ZUS", "Praca za granicą",
    "Umowy, spadki i darowizny", "PIT: załączniki", "PIT: inne zeznania i wnioski", "Gmina: nieruchomości, grunty i lasy", "Pełnomocnictwa", "VAT i akcyza", "PIT: dla płatnika i pracodawcy", "Interpretacje i oświadczenia", "Gmina: pojazdy i opłaty",
    "Rejestracja i licznik", "Cudzoziemcy", "Obywatelstwo polskie", "Karta Polaka i repatriacja", "Dane z rejestrów", "Rodzina, spadek i ochrona", "Koszty i pomoc prawna", "Długi i komornik", "Rejestr zastawów",
    "Prawo budowlane", "Plan miejscowy i warunki zabudowy", "Księgi wieczyste", "Mapy i geodezja", "Dopłaty do mieszkania", "ZUS: składki i ulgi", "ZUS: pracownicy", "Zezwolenia i wpisy", "REGON", "PFRON", "Rolnictwo", "KRS: stowarzyszenia i fundacje", "Fundacja rodzinna",
    "Wypadki", "Zaległa pensja z funduszu", "PPK i emerytura", "Wybory", "Zbiórki publiczne", "Emerytury i renty z zagranicy"]

def indeks(stan):
    dok = []
    for f in (D/"dokumenty").glob("*.json"):                        # skąd jest druk: adres pliku zapisuje automat przy pobieraniu
        d = js(f); u = stan["dokumenty"].get(d["id"], {}).get("url", ""); n = d | dict(plik=u, wydawca=B.WLASNY if d.get("wydawca") == B.WLASNY else wydawca(u, d["strona"]))
        if "www.gov.pl/attachment/" in u and (lk := B.naglowek((B.T/"dokumenty"/f"{d['id']}.txt").read_text())[0].get("link")): n["link"] = lk      # ten druk sprawdza też telefon
        if n != d: zapisz(f, n)
    for f in sorted((D/"dokumenty").glob("*.json")):
        d = js(f); dok.append({k: d.get(k, "") for k in ("id", "nazwa", "krotko", "kategoria", "skrot", "tryb", "waznyOd", "waznyDo", "nastepca", "nieaktualny")} | ({"dzial": d["dzial"]} if d.get("dzial") else {}) | ({"zSieci": True} if d.get("zSieci") else {}) | ({"link": True} if d.get("link") else {}) | dict(sprawdzono=stan["dokumenty"].get(d["id"], {}).get("sprawdzono", "")))
    dok.sort(key=lambda d: DZIALY.index(n) if (n := d.get("dzial", "")) in DZIALY else len(DZIALY)-1.5)
    pliki = {str(p.relative_to(D)): [hashlib.sha256(p.read_bytes()).hexdigest(), p.stat().st_size] for p in sorted(D.rglob("*")) if p.is_file() and p.name not in ("indeks.json", "stan.json")}
    zapisz(D/"indeks.json", dict(format=2, sprawdzono=TERAZ.isoformat(), dokumenty=dok, pliki=pliki))

def main():
    start = "--start" in sys.argv; tylko = sys.argv[sys.argv.index("--tylko")+1].split(",") if "--tylko" in sys.argv else None
    stan = js(D/"stan.json", {}); zm = js(D/"zmiany.json", []); kopia = Path(tempfile.mkdtemp())/"dane"
    if D.exists(): shutil.copytree(D, kopia)
    bledy, zmiany, wszystkie = [], 0, 0
    for id_ in sorted(p.stem for p in (B.T/"dokumenty").glob("*.txt")):
        if tylko and id_ not in tylko: continue
        wszystkie += 1
        try: zmiany += bool(sprawdz_dokument(id_, stan, zm, start))
        except Blad as e: bledy.append(f"{id_}: {e}")
        except Exception as e:
            if not start: raise
            print("BŁĄD", id_, type(e).__name__, e)
    S = sprawy(); ids = {p.stem for p in (D/"dokumenty").glob("*.json")}
    for p in S:
        assert all(d in ids for d in p.get("dokumenty", [])), f"sprawa {p['id']} wskazuje nieznany dokument"
        if tylko and p["id"] not in tylko: continue
        wszystkie += 1
        try:
            w, brak = sprawdz_sprawe(p, stan, zm, start); zmiany += w
            if brak and start: print("nie ma dosłownie w źródle:", p["id"], brak)
        except Blad as e: bledy.append(f"{p['id']}: {e}")
    for p in S: p["nieaktualna"] = stan["sprawy"].get(p["id"], {}).get("nieaktualna", ""); p["sprawdzono"] = stan["sprawy"].get(p["id"], {}).get("sprawdzono", ""); p["wydawca"] = wydawca(p["zrodlo"], p["zrodlo"])
    if not tylko and not start and zmiany > .2*wszystkie:
        shutil.rmtree(D); shutil.copytree(kopia, D); sys.exit(f"STOP: naraz zmieniło się {zmiany} z {wszystkie} źródeł. Nic nie opublikowano, trzeba sprawdzić ręcznie.")
    zapisz(D/"sprawy.json", S); zapisz(D/"zmiany.json", zm[:200]); zapisz(D/"stan.json", stan); b = jezyki.zbuduj(); indeks(stan)
    if b: print("bez tłumaczenia (aplikacja pokaże po polsku):", len(b))
    print(f"sprawdzono {wszystkie}, zmian {zmiany}, niepobranych {len(bledy)}"); print("\n".join(bledy))
    if len(bledy) > .9*wszystkie: sys.exit("Prawie żadne źródło nie odpowiada.")      # jedna milcząca strona nie wstrzymuje reszty, data przy druku i tak zostaje stara

if __name__ == "__main__": main()
