"""Składa dane aplikacji: wzór PDF + opisy z tresc/ -> dane/dokumenty/<id>.json i obrazy stron. Bez udziału człowieka."""
import re, sys, json, io, hashlib, functools
from pathlib import Path
import pypdfium2 as P
from PIL import Image
import komorki, pola as PL
R = Path(__file__).resolve().parent.parent; T = R/"tresc"; D = R/"dane"
WLASNY = "Petent, na podstawie przepisów podanych niżej"
SZER = 2000                                       # szerokość strony w pikselach, ok. 240 dpi dla A4

def naglowek(tekst):
    h, _, reszta = tekst.partition("\n==")
    return dict(re.split(r":\s*", l, maxsplit=1) for l in h.splitlines() if ":" in l), reszta.strip().splitlines()

@functools.cache
def slownik():
    out, dz = {}, None
    for l in (T/"slownik.txt").read_text().splitlines():
        if not l.strip() or l[0] == "#": continue
        if l[0] == "[": dz = out.setdefault(l.strip("[]"), []); continue
        c = [x.strip() for x in re.split(r" \|(?= |$)", l)] + ["", "", ""]
        dz.append((re.compile(c[0], re.I), c[1], c[2], c[3]))
    return out

CZYTELNE = r"[^\W\d_]{3}|\b[A-Z]{2}-\d{4}\b"
OBCY = r"(?i)\b(the|and|your|from|der|und|oder|les|des|vous|votre|din|sau)\b|[А-Яа-я가-힣ăţş]|\.{4}"
def obok_tematu(m, t):
    """Słowo ze słownika pada mimochodem w długim zdaniu („Na podstawie ustawy o… niewypłacalności pracodawcy”), więc nie mówi, co wpisać."""
    t = t.split("\n")[0]; return m.end() < len(t.rstrip(" .:;,)*0123456789"))-2 and not re.search(OBCY, t) and (m.start() > 60 or bool(re.match(r"(?i)\W*(na podstawie|zgodnie z|w związku|w przypadku|oświadczam|wnoszę)", t)))
def szukaj(dz, t):
    b = re.sub(r"^\W*(\d+(\.\d+)*[.)]?|[a-zA-Z]\))\s+", "", t or "")      # „16. Poczta” to dla słownika „Poczta”
    for r, o, p, y in slownik()[dz] if t else []:
        m = r.search(t) or r.search(b)
        if m and not (dz == "etykieta" and not re.match("Podaj daty|Placówka|Dopisz|Kwota na rękę|Data w|Jedenaście|Dwadzieścia|Napisz", o) and obok_tematu(m, m.string)): return o, p, y

SKROT = r"\s*(\(art\.|\(po zaokr|\(zgodne z|\(należy|\(zaznacz|\(z kwadrat|\(skreśl|\(niepotrzebne|\(dzień|\(wymień|\(uzupełn|\(w przypadku|\(jeśli|\(Możesz|Odlicz(?:enie|enia|ysz) (?:podatnika|nie)|W poz\.|Wpisz|Jeśli|Kwota (?:z|nie|ni)|Od (?:sumy|kwoty)|Suma (?:kwot|wyk)|Należy|, o któr|Tę poz|Poz\.|– wykazan|Podatnik -|Różnicę|\d\.\s[a-zż]).*"
def krotko(t, n=80):
    t = re.sub(r"^\d+\.\s+(?=\w)|^[-–]\s*|\s+\d{1,2}\)", "", t).strip(); k = re.sub(SKROT, "", t).strip(" ,:;–-*") or t
    if len(k) > n: k = k[:n].rsplit(" ", 1)[0]+"…"
    return re.sub(r"\bpesel\b", "PESEL", re.sub(r"\s+", " ", re.sub(r"\.{3,}|(\. ){2,}|…{2,}|^[\d\s),]+(?=[A-ZĄĆĘŁŃÓŚŹŻ])", " ", k[:1].upper()+k[1:])).strip())

def opisz(q, sposob):
    """Tytuł, opis prostym językiem, co przygotować i typ rubryki. Pole „w” to dosłowny tekst ze wzoru."""
    t, w, k = q.get("t", ""), q.get("wiersz", ""), q.get("kol", "")
    op = q.get("op"); ptak = q.get("ptak") or q.get("maly"); typ = "opcje" if op else "tekst" if t.startswith("Płeć") else "ptak" if ptak else "kwota" if q.get("kw") or (w and not t and sposob == "num" and k) else "tekst"
    if q.get("urzad"): return dict(t=krotko(t) or "Wypełnia urząd", o="Wypełnia urząd. Nic tu nie wpisuj.", p="", typ="urzad")
    if sposob == "num" and w and not t:
        k = re.sub(r"\(?część tę wypełniają|składający będący|płatnikami\)", " ", k).strip(); ty = krotko(w); kk = krotko(k, 60); W, K = szukaj("wiersz", w), szukaj("kolumna", kk)
        o = " ".join(x for x in ((W or [""])[0], (K or [""])[0]) if x)
        return dict(t=f"{ty} – {kk if re.match('[IVX]', kk) else kk[:1].lower()+kk[1:]}" if kk else ty, o=o or "Zastosuj się do treści wiersza z formularza, którą widzisz niżej.", p=(W or ["", ""])[1] or (K or ["", ""])[1], typ=typ)
    ty = krotko(t or k); nazwa = q.get("nazwa")
    if nazwa and not (re.search(CZYTELNE, ty) or szukaj("etykieta", ty) or szukaj("kwadrat", ty)): ty = nazwa      # „1.”, „/” albo nic: rubrykę nazywa część druku i kolejny numer
    if t.startswith("Płeć"): ptak = None
    if ptak and q.get("pytanie"): return dict(t=f"{ty.capitalize()}: {krotko(q['pytanie'], 90)}", o=f"Zaznacz, jeśli Twoja odpowiedź brzmi „{ty.lower()}”. Pytanie: {q['pytanie']}.", p="", typ="ptak")
    if ptak:
        s = szukaj("etykieta", t) if re.search("zgod|nie posiad", t, re.I) else szukaj("kwadrat", ty); pyt = q.get("pyt", "") or q.get("sek", "")
        return dict(t=ty, o=s[0] if s else ("Zaznacz, jeśli to właściwa odpowiedź na pytanie: "+krotko(pyt, 140)+"." if re.fullmatch("tak|nie", ty, re.I) and pyt else "Zaznacz, jeśli to dotyczy Ciebie. Jeśli nie, zostaw puste."), p="", typ="ptak")
    if q.get("pod") and t == q["pod"]: return dict(t=krotko(re.sub(r"^(Jeśli|Jeżeli) TAK, ", "", t)), o=t.rstrip(".")+". Jeśli to Cię nie dotyczy, zostaw puste.", p="", typ="tekst")
    s = szukaj("etykieta", t if re.search(CZYTELNE, t) else ty) or (szukaj("kolumna", k) if not t else None)
    if s: return dict(t=ty, o=s[0], p=s[1], typ=typ if op or (typ == "kwota" and not s[2]) else s[2] or "tekst")
    return dict(t=ty, o="Zaznacz właściwą odpowiedź." if op else "Wpisz dane, o które prosi rubryka. Pełny tekst ze wzoru jest niżej.", p="", typ=typ)

URZEDOWE = r"(?i)adnotacj[ei]|wypełnia ?(wyłącznie |właściw\w+ )?(organ|urząd|sąd|pracownik|konsul|marszał|kancelari|komornik)|potwierdzenie przyjęcia wniosku"      # część druku, której się nie wypełnia
URZEDOWA = r"(?i)^\W*(\d+\.? )?(numer systemowy|pieczęć organu|sygn(atura|\.) akt \(?wypełnia sąd|adnotacja o wpł|data wpływu|miejsce na notatki sądu|uiszczono opłatę|numer dz\. ?kw|uwagi urzędu)|osoby (przyjmującej|prowadzącej sprawę)|\(?wypełnia (sąd|organ|urząd|komornik)"
def zakres(sel, ids):
    out = []
    for s in sel.split(","):
        s = s.strip()
        if s.endswith(":*"): out += [i for i in ids if i.startswith(s[:-1])]
        elif re.fullmatch(r"(\d+:|[A-Z]?/)?\d+-(\d+:|[A-Z]?/)?\d+", s) :
            a, b = s.split("-")
            if a not in ids or b not in ids: raise ValueError(f"brak rubryki {s}")
            out += ids[ids.index(a):ids.index(b)+1]
        elif s in ids: out.append(s)
        else: raise ValueError(f"brak rubryki {s}")
    return out

def prostokat(pg, txt, ktory=1):
    """Położenie tekstu na stronie (do przekreślania „niepotrzebne skreślić”)."""
    zn = [c for c in pg.chars if c["text"].strip()]; s = "".join(c["text"] for c in zn); q = re.sub(r"\s", "", txt); i = -1
    for _ in range(ktory):
        i = s.find(q, i+1)
        if i < 0: raise ValueError(f"nie ma na stronie tekstu „{txt}”")
    z = zn[i:i+len(q)]; W, H = float(pg.width), float(pg.height); a = min(c["x0"] for c in z); g = min(c["top"] for c in z); g2 = max(c["bottom"] for c in z)
    return dict(x=round(a/W, 4), y=round(g/H, 4), w=round((max(c["x1"] for c in z)-a)/W, 4), h=round((g2-g)/H, 4))

def rubryki(pdf, h, linie, wzorzec=None):
    """wzorzec: opis poprzedniego wzoru. Gdy urząd zmieni druk, ręczne objaśnienia przenosimy po treści rubryki, nigdy po samym numerze."""
    sposob = h["sposob"]; lt = h.get("linie", ""); marg = 19 if "ksiazeczka" in h.get("wzor", "") else 0; strony = PL.otworz(pdf, marg); obr = None
    if sposob == "widg":
        F = PL.widgety(pdf)
        for q in F: q["id"] = q["t"].lower()
        licz = {}
        for q in F:
            licz[q["id"]] = n = licz.get(q["id"], 0)+1
            if n > 1: q["id"] += f"#{n}"
    else:
        obr = None if lt == "zus" else komorki.wszystko(pdf, lt, marg)
        F = PL.grzebienie(pdf) if lt == "zus" else PL.numerowane(obr) if sposob == "num" else PL.zwykle(pdf, obr, "etykiety" in lt, marg, h.get("zsieci") == "1")
    if h.get("zsieci") == "1" and sposob == "num":             # tabele, w których wiersze nie mają numerów pozycji
        jasne = lambda q: any(abs(c["x"]-q["x"]) < .003 and abs(c["y"]-q["y"]) < .003 and c["tlo"] > 250 and not c["t"] for c in obr[q["s"]][1]); na = lambda q: any(z["s"] == q["s"] and z["x"] < q["x"]+q["w"]/2 < z["x"]+z["w"] and z["y"] < q["y"]+q["h"]/2 < z["y"]+z["h"] for z in F)
        F += [dict(q, id="t"+q["id"], t=q["tab"]) for q in PL.zwykle(pdf, obr, False, marg, True) if q.get("tab") and jasne(q) and not na(q)]
    if h.get("zsieci") == "1" and sposob == "zw": F += PL.podpisy(pdf, F, marg)
    if h.get("zsieci") == "1" and sposob == "num":
        PL.kwadraty_num(pdf, F); n = []
        for q in F:                               # „43. ☐ Dla podatku…  44. ☐ …”: każdy kwadrat to osobna zgoda, a za etykietą bywa miejsce na wpis
            if not q.get("op") or q.get("t") or q.get("wiersz") or q.get("kol") or any(re.fullmatch(r"(\d\.)?\s*(tak|nie)", o["t"].strip().lower()) for o in q["op"]): n.append(q); continue
            for i, o in enumerate(q["op"]):
                t = PL.czysc(re.sub(r"^\d+\.\s*|\s*\d+\)|[.…]{2,}|\s+\d+\.?$", " ", o["t"])).strip(" .…"); n.append(dict(id=f"{q['id']}.{i+1}", s=q["s"], sek=q.get("sek", ""), maly=1, t=t or "Kwadrat do zaznaczenia", **{z: o[z] for z in "xywh"}))
                if re.search(r"[.…]{4}", o["t"]):
                    pg = strony[q["s"]]; W, H = float(pg.width), float(pg.height); k = [c for c in pg.chars if c["text"] in ".…" and abs((c["top"]+c["bottom"])/2/H-o["y"]-o["h"]/2)*H < 8 and c["x0"]/W > o["x"]+.05]
                    if k: x = min(c["x0"] for c in k)/W; n.append(dict(id=f"{q['id']}.{i+1}w", s=q["s"], sek=q.get("sek", ""), t=t, x=x, y=max(c["bottom"] for c in k)/H-.0131, w=max(c["x1"] for c in k)/W-x, h=.0131, kropki=1))
        F = n
    prz = PL.przypisy(pdf) if sposob == "num" else {}
    if sposob == "num":                           # nagłówek kolumny ma sens tylko w tabeli, czyli gdy w wierszu jest więcej rubryk
        for q in F:
            if q.get("kol") and not any(z is not q and z["s"] == q["s"] and abs(z["y"]-q["y"]) < .006 for z in F): q["kol"] = ""
    if sposob == "zw":
        nr = {}
        for q in F:
            if not re.search(CZYTELNE, krotko(q.get("t", ""))): c = q.get("tab") or krotko(q.get("sek", ""), 60) or f"Strona {q['s']+1}"; nr[c] = nr.get(c, 0)+1; q["nazwa"] = f"{c}: {q['t']}" if q.get("maly") and re.fullmatch(r"\w{1,2}", q.get("t", "")) else c if q.get("tab") and (nr[c] == 1 or ", wiersz " in c) else f"{c}, {'wiersz' if q.get('tab') else 'rubryka'} {nr[c]}"
    out = []
    for q in F:
        if h.get("zsieci") == "1" and sposob == "zw" and lt != "zus" and (re.search(URZEDOWE, q.get("sek", "")) or re.search(URZEDOWA, q.get("t", ""))): q["urzad"] = True
        if h.get("zsieci") == "1" and sposob == "num" and not q.get("t") and not q.get("wiersz") and not q.get("kol"): q["t"] = f"{krotko(q.get('sek', '') or 'Część bez nazwy', 60)}, poz. {q['id'].split('/')[-1]}"
        p = dict(id=q["id"], s=q["s"], **{k: round(float(q[k]), 4) for k in "xywh"}, **opisz(q, sposob))
        if p["typ"] == "foto" and q["h"]*float(strony[q["s"]].height) < 60: p.update(typ="tekst", p="", o="Wpisz dane, o które prosi rubryka. Pełny tekst ze wzoru jest niżej.")      # za nisko na zdjęcie
        wz = " ".join(x for x in (q.get("t", ""), q.get("wiersz", ""), f"Kolumna: {q['kol']}." if q.get("kol") else "") if x)
        wz += "".join(f"\n{n}) {prz[n]}" for n in q.get("odn", []) if n in prz)
        if sposob == "widg": wz = ""
        if len(wz) > len(p["t"])+3: p["wz"] = wz
        p["sek"] = q.get("sek", "")
        if "k" in q and sposob == "num": p["dol"] = True
        if "k" in q: p["k"] = [[round(float(a), 4), round(float(b), 4)] for a, b in q["k"]]
        if "op" in q: p["op"] = [{z: (round(float(o[z]), 4) if z != "t" else re.sub(r"^\d\.\s*", "", o[z])) for z in ("x", "y", "w", "h", "t")} for o in q["op"]]
        if "op" in p: p["op"] = [o for i, o in enumerate(p["op"]) if not any(abs(o["x"]-n["x"]) < .006 and abs(o["y"]-n["y"]) < .006 for n in p["op"][:i])]     # kwadrat narysowany na druku podwójnie
        if q.get("gr"): p["typ"] = "kwota"
        elif p["typ"] == "kwota" and "k" in p: p["typ"] = "liczba"
        if "k" not in p and "op" not in p and p["typ"] not in ("ptak", "urzad"):   # gdzie w ramce kończy się drukowana etykieta
            pg = strony[q["s"]]; W, H = float(pg.width), float(pg.height)
            et = [c["bottom"]/H for c in pg.chars if c["text"] not in " ,.…_" and q["x"]*W-1 < c["x0"] < (q["x"]+q["w"])*W and q["y"]*H-1 < c["top"] and c["bottom"] < (q["y"]+q["h"])*H+1 and not (p["typ"] == "kwota" and c["x0"]/W > q["x"]+q["w"]*.4)]
            if et and (q["y"]+q["h"]-max(et))*H > 8: p["g"] = round(max(et), 4)
            elif et and p["typ"] != "kwota":      # brak miejsca pod etykietą: piszemy za nią, w tym samym wierszu
                pr = max(c["x1"]/W for c in pg.chars if c["text"] not in " ,.…_" and q["x"]*W-1 < c["x0"] < (q["x"]+q["w"])*W and q["y"]*H-1 < c["top"] and c["bottom"] < (q["y"]+q["h"])*H+1)
                if (q["x"]+q["w"]-pr)*W > 30: p["gx"] = round(pr+.004, 4)
        if q.get("kropki"): p["kr"] = True
        if q.get("ln"): p["ln"] = q["ln"]
        if p["typ"] == "opcje" and not p.get("op"): p["typ"] = "ptak" if q["w"] < .04 else "tekst"
        if p["typ"] == "kwota" and "k" not in p:
            pg = strony[q["s"]]; W, H = float(pg.width), float(pg.height)
            pr = [c for c in pg.chars if c["text"] == "," and q["x"]*W < c["x0"] < (q["x"]+q["w"])*W and q["y"]*H < c["top"] and c["bottom"] < (q["y"]+q["h"])*H+3]
            if pr and (pr[-1]["x0"]/W-q["x"])/q["w"] > .5: p["prz"] = round(pr[-1]["x0"]/W, 4)
            zl = [c["top"]/H for c in pg.chars if c["text"] == "ł" and q["x"]*W < c["x0"] < (q["x"]+q["w"])*W and q["y"]*H < c["top"] and c["bottom"] < (q["y"]+q["h"])*H+3]
            if pr and zl and "prz" in p: p["yb"] = round(zl[-1], 4)      # wydrukowane „zł, gr” zostaje pod kwotą
        if p["typ"] == "peselnip":
            pg = strony[q["s"]]; s = "".join(c["text"] for c in pg.chars if c["text"].strip())
            naz = [(c["x0"], c["top"]) for c in pg.chars]
            for klucz, txt in (("nip", "NIP"), ("pesel", "numerPESEL")):
                for n in range(1, 9):
                    try: r = prostokat(pg, txt, n)
                    except ValueError: break
                    if q["x"]-.005 <= r["x"] and r["x"]+r["w"] <= q["x"]+q["w"]+.01 and q["y"]-.005 <= r["y"] <= q["y"]+q["h"]: p.setdefault("sk", {})[klucz] = r; break
        out.append(p)
    if h.get("kwadraty"):                         # luźne kwadraty poza numerowanymi rubrykami (KW-WPIS)
        for s, pg in enumerate(strony):
            W, H = float(pg.width), float(pg.height); C = [p for p in out if p["s"] == s]
            for n, q in enumerate(z for z in PL.bez_ramek(pg, None, C, W, H) if z.get("maly")):
                et = " ".join(w["text"] for w in pg.extract_words() if q["x"]+q["w"] <= w["x0"]/W and abs((w["top"]+w["bottom"])/2/H-q["y"]-q["h"]/2) < .006)
                out.append(dict(id=f"q{s+1}.{n+1}", s=s, x=round(q["x"], 4), y=round(q["y"], 4), w=round(q["w"], 4), h=round(q["h"], 4), t=krotko(et) or "Zaznacz", o="Zaznacz, jeśli o to wnioskujesz. Możesz zaznaczyć więcej niż jedno.", p="", typ="ptak", sek=""))
    for i in filter(None, h.get("rozbij", "").split(",")):    # w jednej ramce kilka wykropkowanych miejsc (np. metraż i numer księgi)
        q = next(p for p in out if p["id"] == i); pg = strony[q["s"]]; W, H = float(pg.width), float(pg.height); n = 0
        w_r = sorted([c for c in pg.chars if q["x"]*W-1 < c["x0"] < (q["x"]+q["w"])*W and q["y"]*H-1 < c["top"] < (q["y"]+q["h"])*H and c["text"].strip()], key=lambda c: (round(c["bottom"]/3), c["x0"])); ciag, przed = [], ""
        def zamknij():
            nonlocal n, przed
            if len(ciag) >= 5:
                n += 1; a, b = ciag[0], ciag[-1]; et = re.sub(r"^\d+\.|[;,:]", "", przed).strip()[-60:]
                out.append(dict(id=f"{i}/{n}", s=q["s"], x=round(a["x0"]/W, 4), y=round((a["bottom"]-10)/H, 4), w=round((b["x1"]-a["x0"])/W, 4), h=round(10/H, 4), t=krotko(et) or q["t"], o="Wpisz w wykropkowane miejsce. Jeśli ten wiersz Cię nie dotyczy, zostaw puste.", p="", typ="tekst", sek=q["sek"], kr=True)); przed = ""
            ciag.clear()
        pop = None
        for c in w_r:
            if ciag and (c["text"] != "." or abs(c["bottom"]-ciag[-1]["bottom"]) > 3): zamknij()
            if c["text"] == ".": ciag.append(c)
            else: przed += (" " if pop and (c["x0"]-pop["x1"] > 1 or abs(c["bottom"]-pop["bottom"]) > 3) else "")+c["text"]
            pop = c
        zamknij()
        if n and "op" not in q: out.remove(q)
    for q in [p for p in out if p["typ"] == "konto" and "k" not in p]:    # dwa wpisy w jednej rubryce
        pg = strony[q["s"]]; r = {}
        for txt in ("Numer IBAN:", "Kod SWIFT:"):
            for n in range(1, 9):
                try: z = prostokat(pg, txt, n)
                except ValueError: break
                if q["y"] <= z["y"] <= q["y"]+q["h"]: r[txt] = z; break
        if len(r) < 2: continue
        a, b = r["Numer IBAN:"], r["Kod SWIFT:"]; kon = b["x"]-.022 if abs(a["y"]-b["y"]) < .005 else q["x"]+q["w"]
        for k, z, x1, naz, op, ty in (("a", a, kon, "Numer konta (IBAN)", "Dwadzieścia sześć cyfr numeru konta do zwrotu podatku. Przepisz je z aplikacji banku.", "konto"), ("b", b, q["x"]+q["w"], "Kod SWIFT", "Potrzebny tylko dla konta w zagranicznym banku.", "tekst")):
            x0 = z["x"]+z["w"]+.004; out.append(dict(id=q["id"]+k, s=q["s"], x=round(x0, 4), y=round(z["y"]-.003, 4), w=round(x1-x0, 4), h=round(z["h"]+.005, 4), t=naz, o=op, p="numer konta" if k == "a" else "", typ=ty, sek=q["sek"]))
        out.remove(q)
    kl, ln = {}, {}
    for p in out: k = re.sub(r"[\d\W]+", " ", (p.get("wz") or p["t"]).lower()).strip()+"|"+p.get("sek", "")[:30].lower()*(sposob == "zw"); ln[k] = ln.get(k, 0)+1; kl[p["id"]] = f"{k}#{ln[k]}"
    odc = [hashlib.sha256("".join(f"{c['text']}{round(c['x0'])},{round(c['top'])};" for c in pg.chars if c["text"].strip()).encode()).hexdigest()[:16] for pg in strony]; meta = dict(kl=kl, strony=odc)
    ids0 = list(kl); tr = {i: i for i in ids0}; proby = brak = 0
    if wzorzec: ids0 = list(wzorzec["kl"]); na = {k: i for i, k in kl.items()}; tr = {i: na.get(k) for i, k in wzorzec["kl"].items()}
    def cele(L):
        nonlocal proby, brak
        proby += len(L); brak += sum(tr[i] is None for i in L); return [tr[i] for i in L if tr[i] is not None]
    def ta_sama(s):
        if wzorzec and (s >= len(odc) or s >= len(wzorzec["strony"]) or odc[s] != wzorzec["strony"][s]): raise ValueError(f"ręcznie ustawiona rubryka na zmienionej stronie {s+1}")
    # opisy napisane ręcznie
    ile = 0
    for l in linie:
        l = l.strip()
        if not l: continue
        c = [x.strip() for x in l.split("|")]
        if l[0] == "-": u = set(cele(zakres(l[1:], ids0))); out = [p for p in out if p["id"] not in u]; continue
        if l[0] == "&":                           # jedna data lub numer pocięte na kilka grup kratek
            i = cele(zakres(c[0][1:], ids0)); qs = sorted((p for p in out if p["id"] in i), key=lambda p: p["x"]); out = [p for p in out if p["id"] not in i]
            if not qs: continue
            ile += 1; c += [""]*4; a = qs[0]
            out.append(dict(id=f"r{ile}", s=a["s"], x=a["x"], y=min(q["y"] for q in qs), w=round(max(q["x"]+q["w"] for q in qs)-a["x"], 4), h=max(q["h"] for q in qs), t=c[1], o=c[2], p=c[3], typ=c[4] or "tekst", sek=a["sek"], k=sorted(k for q in qs for k in q.get("k") or [[q["x"], q["w"]]]))); continue
        if l[0] == "+":
            a = c[0][1:].split(); s, x, y, w, hh = int(a[0])-1, *[float(z)/100 for z in a[1:5]]; ta_sama(s); ile += 1; c += [""]*5
            p = dict(id=f"r{ile}", s=s, x=round(x, 4), y=round(y, 4), w=round(w, 4), h=round(hh, 4), t=c[1], o=c[2], p=c[3], typ=c[4] or next((z for z in a[5:] if "=" not in z), "tekst"), sek="")
            for z in a[5:]:
                if z.startswith("k="): n = int(z[2:]); p["k"] = [[round(x+i*w/n, 4), round(w/n, 4)] for i in range(n)]
            out.append(p); continue
        if l[0] == "@":                           # kolumna tabeli: @ strona x y w h | tytuł | opis | przygotuj | typ; wiersze numerujemy od góry
            a = c[0][1:].split(); s, x, y, w, hh = int(a[0])-1, *[float(z)/100 for z in a[1:5]]; ta_sama(s); c += [""]*4
            L_ = sorted((p for p in out if p["s"] == s and x <= p["x"]+p["w"]/2 <= x+w and y <= p["y"]+p["h"]/2 <= y+hh), key=lambda p: (round(p["y"]*200), p["x"]))
            if not L_: raise ValueError(f"nic nie leży w kolumnie {l}")
            for n, p in enumerate(L_, 1): p.update(t=c[1]+(f", wiersz {n}" if len(L_) > 1 else ""), o=c[2], p=c[3], typ=c[4] or p["typ"]); p.pop("wz", None)
            continue
        if l[0] == "^":                           # własne nazwy kwadratów: ^ rubryka | nazwa; nazwa
            for p in out:
                if p["id"] == c[0][1:].strip():
                    n = [x.strip() for x in c[1].split(";")]; assert len(n) == len(p["op"]), l
                    for o, x in zip(p["op"], n): o["t"] = x
            continue
        if l[0] == "~":
            s = int(c[0][1:])-1; ta_sama(s); ile += 1; op = []
            for o in c[1].split(";"):
                o, _, n = o.partition("@")
                tn = n and o in ("tak", "nie"); r = prostokat(strony[s], "tak/nie" if tn else o, int(n or 1))
                if tn: r["w"] = round(r["w"]*.43, 4); r["x"] = round(r["x"]+(r["w"]/.43*.57 if o == "nie" else 0), 4)
                op.append(dict(r, t=o))
            b = [min(o[z] for o in op) for z in "xy"]
            out.append(dict(id=f"r{ile}", s=s, x=b[0], y=b[1], w=round(max(o["x"]+o["w"] for o in op)-b[0], 4), h=round(max(o["y"]+o["h"] for o in op)-b[1], 4), t=c[2], o=c[3], p="", typ="skresl", op=op, sek="")); continue
        c += [""]*4
        for i in cele([i for i in ids0 if re.fullmatch(c[0][3:], i)] if c[0].startswith("re:") else zakres(c[0], ids0) if sposob != "widg" else [i for i in ids0 if i.split("#")[0] == c[0].lower()] or zakres(c[0], ids0)):
            p = next((p for p in out if p["id"] == i), None)
            if not p: continue
            pelny = p.get("wz") or p["t"] or i
            if c[1].startswith("="): p["t"] = krotko(c[1][1:].replace("{po myślniku}", i.split(" - ", 1)[-1]).replace("{pełny}", re.sub(r"^\w\)\s*", "", pelny)), 150)
            elif c[1]: p["t"] = c[1]
            if c[2]: p["o"] = c[2]
            if c[3]: p["p"] = c[3]
            if c[4]: p["typ"] = c[4]
    if wzorzec and brak > max(3, (.6 if sposob == "num" else .3)*proby): raise ValueError(f"nie udało się przenieść {brak} z {proby} objaśnień")
    for p in out:
        if p["typ"] == "data" and len(p.get("k", [])) == 10: p["k"] = [p["k"][i] for i in ((8, 9, 5, 6, 0, 1, 2, 3) if h.get("daty") == "rmd" else (0, 1, 3, 4, 6, 7, 8, 9))]   # bez kratek na kreski; „rmd”: druk ma kolejność rok/miesiąc/dzień
        if len(p.get("k", [])) == 1 and p["k"][0][1] > .1: del p["k"]     # jedna szeroka „kratka” to zwykła ramka
        if h.get("czysto"): p.pop("wz", None); p["sek"] = ""     # tekst druku jest dwujęzyczny albo nieczytelny dla automatu
    out.sort(key=lambda p: (p["s"], round(p["y"]*70), p["x"]))
    return [{k: v for k, v in p.items() if v not in ("", None)} for p in out], meta

def obrazy(pdf, id_, kat, lekkie=False):
    """lekkie: druki pobierane z sieci przy otwarciu mają mniejsze obrazy, ok. 200 dpi i 8 odcieni."""
    szer, k = (1654, 36.5) if lekkie else (SZER, 17)
    d = P.PdfDocument(pdf); d.init_forms(); kat.mkdir(parents=True, exist_ok=True); out = []
    for i, pg in enumerate(d):
        w, h = pg.get_size(); im = pg.render(scale=szer/w, may_draw_forms=True).to_pil().convert("L").point([min(255, round(round(z/k)*k)) for z in range(256)])
        b = io.BytesIO(); im.convert("RGB").save(b, "WEBP", lossless=True, quality=70); n = f"{id_}-{i+1}-{hashlib.sha256(b.getvalue()).hexdigest()[:8]}.webp"; (kat/n).write_bytes(b.getvalue()); out.append(dict(plik=n, w=round(w, 1), h=round(h, 1)))
    return out

def sprawdz_dok(d):
    """Zatrzymuje publikację, jeśli wynik nie wygląda jak formularz."""
    n = len(d["strony"]); assert d["pola"], "brak rubryk"; ids = [p["id"] for p in d["pola"]]; assert len(ids) == len(set(ids)), "powtórzone id"
    for p in d["pola"]:
        assert 0 <= p["s"] < n and 0 <= p["x"] < 1 and 0 <= p["y"] < 1 and p["x"]+p["w"] <= 1.01 and p["y"]+p["h"] <= 1.01 and p["w"] > 0 and p["h"] > 0, f"rubryka poza stroną {p['id']}"
        assert p.get("t") and p.get("o"), f"rubryka bez opisu {p['id']}"
        assert p.get("op") or p["typ"] not in ("opcje", "skresl"), f"wybór bez kwadratów {p['id']}"

def dokument(id_, pdf, kat=None, wzorzec=None):
    h, linie = naglowek((T/"dokumenty"/f"{id_}.txt").read_text())
    if h["sposob"] == "wlasny": import wlasne; poz, meta = wlasne.rysuj(linie, pdf), dict(kl={}, strony=[])
    else: poz, meta = rubryki(str(pdf), h, linie, wzorzec)
    lista = lambda k: [x.strip() for x in h.get(k, "").split(";") if x.strip()]
    d = dict(id=id_, nazwa=h["nazwa"], krotko=h["krotko"], kategoria=h["kategoria"], skrot=h.get("skrot", h["nazwa"]), wersja=h["wersja"], kiedy=h["kiedy"], gdzie=h["gdzie"], tryb=h.get("tryb", "druk"), trybOpis=h.get("tryb_opis", "To wzór ułożony w Petencie na podstawie przepisów, a nie druk urzędowy. Sprawdź, czy pasuje do Twojej sytuacji." if h["sposob"] == "wlasny" else ""), uwaga=h.get("uwaga", ""), przygotuj=lista("przygotuj"),
             strona=h["strona"], waznyOd=h.get("wazny_od", ""), waznyDo=h.get("wazny_do", ""), nastepca=h.get("nastepca", ""), razem=lista("razem"), **(dict(dzial=h["dzial"]) if h.get("dzial") else {}), **(dict(zSieci=True) if h.get("zsieci") == "1" else {}), **(dict(wydawca=WLASNY) if h["sposob"] == "wlasny" else {}), kreskuj=h.get("kreskuj") == "1", strony=obrazy(str(pdf), id_, kat or D/"dokumenty", h.get("zsieci") == "1"), pola=poz)
    assert all((T/"dokumenty"/f"{x}.txt").exists() for x in d["razem"]), f"nie ma dokumentu z „razem: {d['razem']}”"
    import etykiety
    if d.get("zSieci"): etykiety.dokument(d)
    else:
        for p in d["pola"]: p.update({"sek": etykiety.naglowek(p["sek"])} if p.get("sek") else {})
    sprawdz_dok(d); return d, meta

if __name__ == "__main__":
    zr = Path(sys.argv[1]); wyb = sys.argv[2:] or sorted(p.stem for p in (T/"dokumenty").glob("*.txt")); zle = 0
    for i in wyb:
        try: d, _ = dokument(i, zr/i/"wzor.pdf"); (D/"dokumenty"/f"{i}.json").write_text(json.dumps(d, ensure_ascii=False, separators=(",", ":"))); print(i, len(d["strony"]), len(d["pola"]), sum("Wpisz dane, o które" in p["o"] or "Zastosuj się" in p["o"] for p in d["pola"]))
        except Exception as e: zle += 1; print("BŁĄD", i, type(e).__name__, e)
    sys.exit(zle > 0)
