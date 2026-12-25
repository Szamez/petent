"""Wykrywanie rubryk na urzędowym wzorze PDF: geometria + etykieta, bez udziału człowieka."""
import re, sys, json
import cv2, pypdf, numpy as np, pypdfium2 as P
from komorki import wszystko, otworz

LP = r"pierwsza|druga|trzecia|czwarta|piąta|szósta|siódma|ósma|dziewiąta|dziesiąta|jedenasta|dwunasta|trzynasta|czternasta|piętnasta|szesnasta|siedemnasta|osiemnasta|dziewiętnasta|dwudziesta(?: pierwsza| druga| trzecia| czwarta| piąta)?"
czysc = lambda t: re.sub(r"\s+", " ", re.sub(r"(?<=\w)\d?\d\)(?=\s|$|,)", "", t)).strip(" ,;:")

SKLEJ = ((r"(?i)(poło) ?(ż) ?(enie)", r"\1\2\3"), (r"\b([Kk]si) ?(ę) ?(gi)", r"\1\2\3"), (r"\b(obr) ?(ę) ?(bu)", r"\1\2\3"), (r"\b(u) ?(ż) ?(ytku)", r"\1\2\3"), (r"\b([Ii]mi) ę\b", r"\1ę"), (r"(?i)\b(podlegaj) ?(ą) ?(cych)", r"\1\2\3"), (r"\bm 2\b", "m²"), (r"(?<=[a-z]\) )([wio]) (?=ynajem|płaty|nne)", r"\1"))       # druki MF z odstępami w środku wyrazów
# zwroty, które niektóre druki mają bez spacji („Datapowstaniaobowiązkupodatkowego”)
ZWROTY = """data powstania obowiązku podatkowego;obowiązku podatkowego w;podatkowego zgodnie z art;urząd skarbowy;do którego jest adresowane zeznanie;zeznanie SD;zaznaczyć właściwy;właściwy kwadrat;cel złożenia informacji;złożenie informacji;korekta informacji;pierwsze imię;imię matki;imię ojca;imię i nazwisko;data urodzenia;data śmierci spadkodawcy;nazwa pełna;nr domu;nr lokalu;kod pocztowy
określenie tytułu nabycia własności;własności rzeczy lub praw majątkowych;nieodpłatna renta;nieodpłatne użytkowanie;nieodpłatna służebność;polecenie testamentowe;polecenie darczyńcy;nieodpłatne zniesienie współwłasności;współwłasności i tytuły określone w art;nabycie praw do wkładów oszczędnościowych na podstawie dyspozycji wkładcy;nabycie jednostek uczestnictwa na podstawie dyspozycji uczestnika funduszu inwestycyjnego otwartego albo specjalistycznego funduszu;inwestycyjnego otwartego na wypadek jego śmierci
nieodpłatne nabycie własności rzeczy wspólnej;nieodpłatne nabycie własności części rzeczy wspólnej;wspólnego prawa majątkowego;na dalszą współwłasność;zwiększenie udziału;nieodpłatne wyodrębnienie własności lokalu;po potrąceniu długów i;od której lub po której nabyte zos;od której lub po której nabyte zostały rzeczy;kwota z poz;zeznania SD;stosunek pokrewieństwa;podatnika do osoby;lub prawa majątkowe;lub jego brak;rzeczy lub;rzeczy lub praw;prawa majątkowe według;data nabycia;miejsce położenia;wartość rynkowa;majątkowych w dniu;powstania obowiązku;kwota podatku;łączna wartość;łączna, czysta wartość;należy wpisać
pełny numer;w przypadku;zlecenia przelewu;osoby reprezentującej;cel złożenia zawiadomienia;cel złożenia formularza;podatkowy NIP;NIP podatnika;telefon kontaktowy;identyfikacyjny podmiotu zagranicznego;kolejny nr;naczelnik urzędu skarbowego właściwy w sprawach ewidencji podatników i płatników;naczelnik drugiego urzędu skarbowego Warszawa;podmiot niebędący osobą;osoba fizyczna;adres elektroniczny;należy zaznaczyć;kwadraty z numerami;w których nastąpiła zmiana danych;uwierzytelnienie odpisu zawiadomienia o zmianie lub odwołaniu;odwołaniu pełnomocnictwa;pełnomocnictwa przez;podpis pełnomocnika będącego adwokatem;pełnomocnika będącego adwokatem;uwierzytelniającego zawiadomienie o zmianie lub;uwierzytelniającego udzielone mu pełnomocnictwo;płatnika lub inkasenta;numery zmienionych pozycji
należy przekreślić rubryki od;przedmiot czynności;rodzaj czynności;adres poczty elektronicznej;wysokość podatku;wartość budynku;udział przychodu;ze świadczeń usług;wypełnić w;wskazać oznaczenie;nazwą aktu;wskazać organ;stroną postępowania;roku życia;jednego członka;jednego pełnomocnika;odjąć sumę kwot;liczbą ujemną;wartość świadczonych;zamówień publicznych;imię pracownika;wysokość miesięcznego;nazwa systemu ciepłowniczego;adres wykonawcy prac geodezyjnych;w centralnym rejestrze""".replace("\n", ";").split(";")
ZWROTY = [(re.compile("(?i)"+" ?".join(f"({re.escape(w)})" for w in z.split())), " ".join(f"\\{i}" for i in range(1, len(z.split())+1))) for z in sorted(ZWROTY, key=len, reverse=True)]
_czysc = czysc
def czysc(t):
    t = re.sub(r"(?<!\S)(?:[^\W\d_] ){4,}[^\W\d_]{1,2}(?!\S)", lambda m: m[0].replace(" ", ""), _czysc(t))      # „p r z e d ł u ż e n ie”
    if re.search(r"(?<!\w)[a-ząćęłńóśźż]{4,}[A-ZŁŚŻ](?!\w)", t): t = t[::-1]      # napis obrócony o 180 stopni: „einelśerkyW”
    if re.search(r"(?<!\w)(?:([^\W\d_])\1){5,}(?!\w)", t): t = re.sub(r"(?<!\w)(?:([^\W\d_])\1)+(?!\w)", lambda m: m[0][::2], t)      # „ggeeooddeezzjjii”: druk nałożony na siebie dwa razy
    for a, b in SKLEJ: t = re.sub(a, b, t)
    s = t
    for a, b in ZWROTY: t = a.sub(b, t)
    if t != s:      # tam, gdzie brakowało spacji między wyrazami, brakuje ich też przy znakach
        for a, b in ((r"(?<=[^\W\d_]),(?=[^\W\d_])", ", "), (r"\)(?=[^\W\d_]{3})", ") "), (r"(?<=[^\W\d_]{3})\((?=[^\W\d_]{3})", " ("), (r"\bw ?poz\.", "w poz."), (r"\b(art|poz)\.(\d+)", r"\1. \2"), (r"(?<=\d)(?=[^\W\d_]{4})", " ")): t = re.sub(a, b, t)
    return t

def widgety(pdf):
    r = pypdf.PdfReader(pdf); out = []
    for n, p in enumerate(r.pages):
        W, H = float(p.mediabox.width), float(p.mediabox.height); g = {}
        for a in p.get("/Annots") or []:
            a = a.get_object()
            if a.get("/Subtype") != "/Widget" or a.get("/FT") is None: continue
            x0, y0, x1, y1 = [float(v) for v in a["/Rect"]]
            t = str(a.get("/TU") or a.get("/T") or ""); krat = a.get("/MaxLen") == 1
            naz = re.sub(rf"\s*[-–]?\s*(dzień|miesiąc|rok)?\s*({LP})\s+(cyfra|litera|znak)\w*", "", t, flags=re.I).strip() if krat else t
            naz = re.sub(r"\s*[-–]?\s*(dzień|miesiąc|rok)$", "", naz.lower()).strip() or "data"
            c = dict(x=x0/W, y=1-y1/H, w=(x1-x0)/W, h=(y1-y0)/H)
            if krat:
                k = (naz, round(c["y"]*60)); q = next((g[z] for z in g if z[0] == naz and abs(z[1]-k[1]) <= 1), None)
                if not q: q = g[k] = dict(t=naz, k=[], y=c["y"], h=c["h"])
                q["k"].append([c["x"], c["w"]])
            else: g[(t, n, len(g))] = dict(t=t, ptak=a["/FT"] == "/Btn", **c)
        for q in g.values():
            if "k" in q: q["k"].sort(); q["x"] = q["k"][0][0]; q["w"] = q["k"][-1][0]+q["k"][-1][1]-q["x"]; q["k"] = [[round(a, 4), round(b, 4)] for a, b in q["k"]]
            q.update({z: round(q[z], 4) for z in "xywh"}); q["s"] = n; out.append(q)
    return out

def przypisy(pdf):
    """Objaśnienia „1) …” z końca formularza podatkowego."""
    t = "\n".join((p.extract_text() or "") for p in pypdf.PdfReader(pdf).pages[-2:])
    out = {}
    for m in re.finditer(r"(?:^|\n)\s*(\d{1,2})\)\s*(.+?)(?=\n\s*\d{1,2}\)\s|\n\s*(?:Pouczenia?|POUCZENI)|\Z)", t, re.S):
        out.setdefault(int(m[1]), czysc(re.sub(r"\s+", " ", m[2]))[:700])
    return out

ODN = r"(?<=[\w)])\s?(\d{1,2})\)(?=[\s,.:;]|$)"

def numerowane(strony):
    """Formularze podatkowe: białe komórki z numerem pozycji; opis z wiersza (szara komórka z lewej) i kolumny (szara nad nią)."""
    kom = []
    for s, (_, C) in enumerate(strony):
        jasne = max([c["tlo"] for c in C] or [255])
        for c in C: kom.append((s, c, bool(c["t"]) and c["tlo"] < jasne-8, re.match(r"(\d{1,3})\.(?!\d)\s*(.*)", c["t"])))
    biale = {(s, int(m[1])) for s, c, sz, m in kom if m and not sz}; nry = {n for _, n in biale}
    # sekcje z numeracją od nowa (PIT/O: D.1, D.2…, E.1…) dostają własny prefiks
    out = []; sek = pre = ""; wid = set()
    for s, c, sz, m in kom:
        if sz and c["w"] > .8 and (q := re.match(r"([A-Z]\.(?:\d+\.)*)\s", c["t"])): sek = czysc(c["t"])[:140]; pre = q[1].strip(".")
        if not m: continue
        nr = int(m[1])
        if sz and (nr in nry or c["y"] > .16 or not ({(s, nr-1), (s, nr+1)} & biale) or s): continue
        odn = {int(x) for x in re.findall(ODN, m[2])}
        wl = czysc(re.sub(r"(zł,?\s?(gr)?\s*,?\s*$|└.*|[,\s]+$)", "", m[2])); wl = re.sub(r"[❑□\uf000-\uf0ff]", "", wl).strip(" ,")
        if wl in ("zł", "zł gr"): wl = ""
        w = k = ""
        szare = [q for z, q, g, _ in kom if z == s and g and (len(q["t"]) > 2 or re.fullmatch("[IVX]+", q["t"]))]
        sr = c["y"]+c["h"]/2
        q = max([q for q in szare if q["x"]+q["w"] <= c["x"]+.01 and q["y"] <= sr <= q["y"]+q["h"]], key=lambda q: q["x"], default=None)
        if q: w = czysc(q["t"]); odn |= {int(x) for x in re.findall(ODN, q["t"])}
        if q or not wl:
            q = max([q for q in szare if q["y"]+q["h"] <= c["y"]+.005 and q["x"] < c["x"]+c["w"]*.6 and q["x"]+q["w"] > c["x"]+c["w"]*.4 and q["w"] < .5], key=lambda q: q["y"], default=None)
            if q: k = czysc(re.sub(r"zł[,.]?.*", "", q["t"]))
        if c.get("wiersz"): w = czysc(c["wiersz"])
        kl = f"{pre}/{nr}" if nr in wid else str(nr); wid.add(nr)
        if any(q["id"] == kl for q in out): continue
        out.append(dict(id=kl, nr=nr, s=s, x=c["x"], y=c["y"], w=c["w"], h=c["h"], t=wl, wiersz=w, kol=k, sek=sek, odn=sorted(odn), **{z: c[z] for z in ("k", "op", "kw") if z in c}, **({"urzad": 1} if sz else {})))
    return out

def bez_ramek(pg, ws, C, W, H):
    """Kwadraty do zaznaczenia w tekście oraz „Etykieta:” z wolnym miejscem po prawej (np. PB-2)."""
    out = []; w_c = lambda x, y: any(c["x"]-.003 <= x <= c["x"]+c["w"]+.003 and c["y"]-.003 <= y <= c["y"]+c["h"]+.003 for c in C)
    slowa = pg.extract_words() if pg.chars else []; prawy = max([w["x1"] for w in slowa] or [W*.9])/W
    for w in slowa:
        x, y = w["x0"]/W, (w["top"]+w["bottom"])/2/H
        if w["text"][0] in "❑☐□❏\uf0a8\uf06f\uf071" and not w_c(x, y):
            b = next(c for c in pg.chars if c["x0"] >= w["x0"]-.1 and abs(c["top"]-w["top"]) < 3)
            if any(q.get("gl") and abs(q["x"]-x) < .008 and abs(q["y"]-b["top"]/H) < .011 for q in out): continue       # ten sam znak wydrukowany dwa razy
            out.append(dict(x=x, y=b["top"]/H, w=max(b["x1"]-b["x0"], .75*b["size"])/W, h=(b["bottom"]-b["top"])/H, t="", maly=1, gl=1))
    lin = pg.extract_text_lines() if pg.chars else []
    for i, l in enumerate(lin):
        if re.search(r":\s*$", l["text"]) and len(l["text"]) < 70 and l["x1"]/W < .6 and not w_c(l["x0"]/W, (l["top"]+l["bottom"])/2/H):
            dol = lin[i+1]["top"] if i+1 < len(lin) else l["bottom"]+20; wys = dol-l["bottom"] > 40
            y0 = l["bottom"]+2 if wys else l["top"]-3; x0 = l["x0"] if wys else l["x1"]+4
            out.append(dict(x=x0/W, y=y0/H, w=prawy-x0/W, h=((dol-6 if wys else l["bottom"]+3)-y0)/H, t="", et=czysc(re.sub(r"\d\)|:", "", l["text"])), linia=1))
    return out

def ciag(ws):
    """Słowa jednego wiersza do pierwszej dużej przerwy: dalej jest już inna rubryka."""
    ws = sorted(ws, key=lambda w: w["x0"]); return ws[:next((i for i, (a, b) in enumerate(zip(ws, ws[1:]), 1) if b["x0"]-a["x1"] > .05), len(ws))]

KWADRAT = "[❑☐□❏\uf0a8\uf06f\uf071]"
OBCE = r"[\u0400-\u04ff\u1100-\u11ff\u3130-\u318f\uac00-\ud7af]"
def porzadek(pola, ws):
    """Co na pewno nie jest rubryką: ramka wokół innych rubryk, symbol druku, numer punktu, nagłówek kolumny i nazwa wiersza."""
    zle = set(); sr = lambda q: (q["x"]+q["w"]/2, q["y"]+q["h"]/2)
    for i, c in enumerate(pola):
        if c.get("tlo", 255) < 215 and len(c.get("k", ())) < 6 and not c.get("maly") and not c.get("op"): zle.add(i); continue      # ciemne tło: nagłówek albo miejsce urzędu
        if c["h"]*842 < 14 and "k" not in c and not c.get("maly") and not c["t"] and 130 < c["w"]*595 < 165 and any(re.match(r"\d{1,2}\)|\*", w["t"]) and abs(w["x0"]-c["x"]) < .07 and -.012 < w["y"]-c["y"]-c["h"] < .02 for w in ws): zle.add(i); continue      # kreska nad przypisem
        if c.get("maly") or "k" in c or c.get("kropki") or c.get("linia") or len(c.get("op", ())) > 1: continue
        if c["w"]*595 < 13 and c["h"]*842 > 20 or re.match(r"(WNIOSEK|ZAŁĄCZNIK|Załącznik|ZGŁOSZENIE|OŚWIADCZENIE|DEKLARACJA)\b", czysc(c["t"])): zle.add(i); continue      # wąska kolumna z numerem, tytuł druku w ramce
        if c["t"] and c.get("tlo", 255) < 246 and c["h"]*842 < 17: zle.add(i); continue        # niski szary pasek z nazwą rubryki
        w_ = [q for q in pola if q is not c and ("k" in q or q.get("kropki") or q.get("linia")) and q["w"] > .45*c["w"] and c["x"]-.008 < q["x"] and sr(q)[0] < c["x"]+c["w"]+.006 and c["y"] < sr(q)[1] < c["y"]+c["h"]+.003]
        if w_:                                    # ramka wokół kratek albo linii: rubryką są kratki, a nazwę mają z ramki
            zle.add(i)
            if len(w_) == 1 and re.search(r"[^\W\d_]{3}", c["t"]) and len(c["t"]) < 90: w_[0]["ramka"] = c["t"]
            continue
        x0, x1, y0, y1 = c["x"], c["x"]+c["w"], c["y"], c["y"]+c["h"]; t = czysc(c["t"])
        if sum(q is not c and x0 <= sr(q)[0] <= x1 and y0 <= sr(q)[1] <= y1 for q in pola) >= 2 or re.fullmatch(r"(\d+[.,]?)+|[IVX]+\.?", t) or (y0 < .12 and len(t) < 30 and re.search(r"\d", t) and t.upper() == t): zle.add(i); continue
        if len(t) < 2:
            if c["w"] < .055 and any(re.fullmatch(r"\d+\.\d+\.?|L\.? ?p\.?", czysc(q["t"])) and abs(q["x"]-x0) < .01 for q in pola): zle.add(i)      # kolumna z numerem wiersza
            continue
        obok = [q for q in pola if q is not c and (not q["t"] or re.fullmatch(r"\d{1,2}", q["t"])) and not q.get("maly") and not q.get("kropki")]; sl = [w for w in ws if x0 < w["x0"] < x1 and y0 < w["y"] < y1]
        if re.match(r"(KRS|RFR|KW|DEK|INF)-\w|Krajowy ?Rejestr|Rejestr (Fundacji|Ksiąg)", t) or sl and not t.endswith(":") and (y1-y0)*842 < 26 and len(t) > 10 and not re.match(r"\d+\.", t) and not re.search(r"\.{4}|…|__", c["t"]) and max(w["x1"] for w in sl)-x0 > .3*c["w"]: zle.add(i); continue       # symbol druku albo nazwa wiersza bez miejsca na wpis
        if sl and not t.endswith(":") and (y1-max(w["y1"] for w in sl))*842 < 9 and max(w["x1"] for w in sl)-x0 > .4*c["w"]: zle.add(i); continue       # tekst na całą ramkę, nie ma gdzie pisać
        if any(abs(q["y"]-y1) < .008 and x0-.008 <= q["x"] and q["x"]+q["w"] <= x1+.008 for q in obok) or any((abs(q["x"]-x1) < .008 or abs(q["x"]+q["w"]-x0) < .008) and abs(q["y"]-y0) < .008 and abs(q["h"]-c["h"]) < .012 for q in obok): zle.add(i)
    return zle

def z_obrazu(ob, W, H, zajete, znaki=(), mn=4.6):
    """Puste kwadraty do zaznaczenia widoczne na stronie, bez względu na to, czym je narysowano."""
    k = ob.shape[1]/W; kw = []
    for prog in (205, 235):                       # drugi próg łapie kwadraty z cieniutkich, szarych kresek
        _, _, S, _ = cv2.connectedComponentsWithStats((ob > prog).astype(np.uint8), connectivity=4)
        kw += [q[:4] for q in S[1:] if mn*k < q[2] < 19.5*k and mn*1.05*k < q[3] < 19.5*k and abs(int(q[2])-q[3]) < 3.3*k and q[4] > .9*q[2]*q[3] and not any(abs(int(z[0])-q[0]) < 3*k and abs(int(z[1])-q[1]) < 3*k for z in kw)]
    srodki = [((c["x0"]+c["x1"])/2*k, (c["top"]+c["bottom"])/2*k) for c in znaki if re.match(r"[\w.,/]", c["text"])]
    def dobry(q):                                 # w środku litera albo cyfra, szara komórka tabeli, biały znak na czarnym tle: to nie kwadrat do zaznaczenia
        x, y, w, h = (int(v) for v in q); m = int(3*k); ob_ = ob[max(0, y-m):y+h+m, max(0, x-m):x+w+m].astype(float); wn = ob[y:y+h, x:x+w]
        return not any(x < a < x+w and y < b < y+h for a, b in srodki) and not (w > 15*k and wn.mean() < 240) and (ob_.sum()-wn.sum())/max(1, ob_.size-wn.size) > 105
    kw = [q for q in kw if dobry(q)]
    rzad = lambda q: any(abs(int(z[1])-q[1]) < 1.2*k and 0 < abs(int(z[0])-q[0]) < q[2]*1.35 for z in kw)      # stykające się kratki są na litery
    return [dict(x=(q[0]-k)/k/W, y=(q[1]-k)/k/H, w=(q[2]+2*k)/k/W, h=(q[3]+2*k)/k/H, t="", maly=1, gl=1, px=(0, 0), tlo=255) for q in kw if not rzad(q) and not zajete((q[0]+q[2]/2)/k/W, (q[1]+q[3]/2)/k/H)]

def otwarte(pg, C, W, H, ob=None):
    """Kratki bez górnej krawędzi: krótkie pionowe kreski w równych odstępach (daty w drukach dwujęzycznych)."""
    R = {}; out = []
    for o in pg.lines+pg.rects+pg.curves:
        if o["x1"]-o["x0"] < 1.6 and 2 < o["bottom"]-o["top"] < 16: R.setdefault(round(o["bottom"]/2), []).append(((o["x0"]+o["x1"])/2, o["bottom"], o["bottom"]-o["top"]))
    for c in pg.chars:
        if c["text"] in "│└┴┘": b = H-c["matrix"][5]; R.setdefault("z%d" % round(b/3), []).append(((c["x0"]+c["x1"])/2, b, 10))
    for L in R.values():
        L.sort(); xs = [z for i, z in enumerate(L) if not i or z[0]-L[i-1][0] > 2]; r = xs[:1]
        for a, b in list(zip(xs, xs[1:]))+[(None, None)]:
            if b and 7 < b[0]-a[0] < 21 and (len(r) < 2 or abs(b[0]-a[0]-r[1][0]+r[0][0]) < 2.5): r.append(b); continue
            if len(r) >= 3:
                y1 = max(z[1] for z in r); h = max(max(z[2] for z in r), 11); x0, x1 = r[0][0], r[-1][0]
                if not any("k" in c and c["x"]-.01 < (x0+x1)/2/W < c["x"]+c["w"]+.01 and abs(c["y"]+c["h"]-y1/H) < .02 or c.get("maly") and x0/W-.005 < c["x"] < x1/W and abs(c["y"]+c["h"]/2-(y1-h/2)/H) < .01 for c in C): out.append(dict(x=x0/W, y=(y1-h)/H, w=(x1-x0)/W, h=h/H, t="", px=(0, 0), tlo=255, k=[[p[0]/W, (q[0]-p[0])/W] for p, q in zip(r, r[1:])]))
            r = [b] if b else []
    # kwadraty do zaznaczenia narysowane z czterech kresek
    gora = [o for o in pg.rects+pg.lines if o["bottom"]-o["top"] < 1.3 and 4.5 < o["x1"]-o["x0"] < 15]; bok = [o for o in pg.rects+pg.lines if o["x1"]-o["x0"] < 1.3 and 4.5 < o["bottom"]-o["top"] < 15]
    for o in gora+[o for o in pg.rects+pg.curves if 4.5 < o["x1"]-o["x0"] < 15 and abs(o["x1"]-o["x0"]-o["bottom"]+o["top"]) < 1.5 and o.get("stroke")]:
        w = o["x1"]-o["x0"]; caly = o["bottom"]-o["top"] > 4
        if not caly and not any(abs(z["x0"]-o["x0"]) < 1.5 and abs(z["x1"]-o["x1"]) < 1.5 and abs(z["top"]-o["top"]-w) < 2.5 for z in gora): continue
        if not caly and sum(any(abs(z["x0"]-x) < 1.7 and abs(z["top"]-o["top"]) < 1.7 and abs(z["bottom"]-o["top"]-w) < 3 for z in bok) for x in (o["x0"], o["x1"])) < 2: continue
        q = dict(x=o["x0"]/W, y=o["top"]/H, w=w/W, h=w/H, t="", maly=1, gl=1, px=(0, 0), tlo=255); mx, my = q["x"]+q["w"]/2, q["y"]+q["h"]/2
        if pg.crop((o["x0"]+.5, o["top"]+.5, o["x1"]-.5, o["top"]+w-.5), strict=False).extract_text().strip() or any(c["x"]-.003 < mx < c["x"]+c["w"]+.003 and c["y"]-.003 < my < c["y"]+c["h"]+.003 and (c["w"] < .035 or "k" in c or c.get("maly") or any(abs(z["x"]-q["x"]) < .006 and abs(z["y"]-q["y"]) < .006 for z in c.get("op", ()))) for c in C+out): continue
        out.append(q)
    zajete = lambda x, y: any(c["x"]-.004 < x < c["x"]+c["w"]+.004 and c["y"]-.004 < y < c["y"]+c["h"]+.004 and ("k" in c or c.get("maly")) or any(abs(z["x"]+z["w"]/2-x) < .008 and abs(z["y"]+z["h"]/2-y) < .008 for z in c.get("op", ())) for c in C+out)
    for c in pg.chars:                            # kwadraty wydrukowane jako znak, także w środku ramek
        if re.match(KWADRAT, c["text"]):
            b = dict(x=c["x0"]/W, y=c["top"]/H, w=max(c["x1"]-c["x0"], .75*c["size"])/W, h=(c["bottom"]-c["top"])/H, t="", maly=1, gl=1, px=(0, 0), tlo=255)
            if not zajete(b["x"]+b["w"]/2, b["y"]+b["h"]/2): out.append(b)
    if ob is not None:
        kw = z_obrazu(ob, W, H, lambda x, y: False, pg.chars)
        drobne = z_obrazu(ob, W, H, lambda x, y: False, pg.chars, 3.2)
        for c in out+C:
            if c.get("maly") and (b := min((q for q in drobne if abs(q["x"]+q["w"]/2-c["x"]-c["w"]/2)*W < 5 and abs(q["y"]+q["h"]/2-c["y"]-c["h"]/2)*H < 14), key=lambda q: abs(q["y"]+q["h"]/2-c["y"]-c["h"]/2), default=None)): c.update({z: b[z] for z in "xywh"})
        out += [q for q in kw if not zajete(q["x"]+q["w"]/2, q["y"]+q["h"]/2)]
    pod = {}                                      # osobne kreski „_ _ _”, po jednej na znak
    for c in pg.chars:
        if c["text"] == "_": pod.setdefault(round(c["bottom"]), []).append(c)
    for L in pod.values():
        L.sort(key=lambda c: c["x0"]); r = L[:1]
        for c in L[1:]+[None]:
            if c and 1.2 < c["x0"]-r[-1]["x1"] < 6: r.append(c); continue
            if len(r) >= 3 and not zajete((r[0]["x0"]+r[-1]["x1"])/2/W, r[0]["bottom"]/H-.006): out.append(dict(x=r[0]["x0"]/W, y=(r[0]["bottom"]-12)/H, w=(r[-1]["x1"]-r[0]["x0"])/W, h=12/H, t="", px=(0, 0), tlo=255, k=[[z["x0"]/W, (z["x1"]-z["x0"])/W] for z in r]))
            r = [c] if c else []
    kr = {}                                       # wykropkowane miejsca z odstępami między kropkami
    for c in pg.chars:
        if c["text"] in ".…": kr.setdefault(round(c["bottom"]), []).append(c)
    for L in kr.values():
        L.sort(key=lambda c: c["x0"]); r = L[:1]
        for c in L[1:]+[None]:
            if c and c["x0"]-r[-1]["x1"] < 6: r.append(c); continue
            q = dict(x=r[0]["x0"]/W, y=(r[0]["bottom"]-11)/H, w=(r[-1]["x1"]-r[0]["x0"])/W, h=11/H, t="", px=(0, 0), tlo=255, kropki=1)
            if q["w"] > .06 and not any(c_.get("kropki") and abs(c_["y"]-q["y"]) < .006 and c_["x"] < q["x"]+q["w"] and q["x"] < c_["x"]+c_["w"] for c_ in C+out): out.append(q)
            r = [c] if c else []
    kr = []                                       # linia narysowana kreskami albo kropkami, czasem w kawałkach
    for o in sorted(pg.lines+pg.curves, key=lambda o: (round(o["bottom"]), o["x0"])):
        d = o.get("dash") or (); d = d[0] if d and isinstance(d[0], (list, tuple)) else d
        if not d or o["bottom"]-o["top"] > 1.5 or not 40 < o["bottom"] < H-40: continue
        if kr and abs(kr[-1]["bottom"]-o["bottom"]) < .6 and -1 < o["x0"]-kr[-1]["x1"] < 1.5: kr[-1]["x1"] = max(kr[-1]["x1"], o["x1"])
        else: kr.append({z: o[z] for z in ("x0", "x1", "top", "bottom")})
    for o in kr:
        if o["x1"]-o["x0"] > 28:
            q = dict(x=o["x0"]/W, y=(o["bottom"]-11)/H, w=(o["x1"]-o["x0"])/W, h=11/H, t="", px=(0, 0), tlo=255, kropki=1)
            if pg.crop((o["x0"]+3, o["bottom"]-8, o["x1"]-3, o["bottom"]-1), strict=False).extract_text().strip() or any(abs(z["y"]+z["h"]-q["y"]-q["h"]) < .009 and z["x"] < q["x"]+q["w"]-.01 and q["x"] < z["x"]+z["w"]-.01 and not z["t"] for z in C+out): continue
            if any(abs(z["x0"]-x) < 2 and abs(z["x1"]-x) < 2 and min(abs(z["top"]-o["top"]), abs(z["bottom"]-o["top"])) < 3 and z["bottom"]-z["top"] > 8 for z in pg.lines for x in (o["x0"], o["x1"])): continue      # bok ramki z kresek
            out.append(q)
    return out

def zwykle(pdf, strony, luzne=False, marg=0, czysto=False):
    """Pozostałe wzory: puste ramki, kratki, kropki i kwadraty; etykieta z tekstu obok, nad ramką albo wewnątrz."""
    out = []; dok = P.PdfDocument(pdf) if czysto else None
    if dok: dok.init_forms()
    d = otworz(pdf, marg); dwu = czysto and any(re.search(r"(?i)surname|\bprénom|фамилия", p.extract_text() or "") for p in d if p.chars)
    for s, (_, C) in enumerate(strony):
        pg = d[s]; W, H = float(pg.width), float(pg.height)
        ws = [dict(t=w["text"], x0=w["x0"]/W, x1=w["x1"]/W, y=(w["top"]+w["bottom"])/2/H, y1=w["bottom"]/H) for w in (pg.extract_words() if pg.chars else []) if not re.fullmatch(r"[.…_ ·]{3,}|\(cid:1\)|[❑☐□❏]", w["text"])]
        lin = [l for l in (pg.extract_text_lines(return_chars=True) if pg.chars else []) if re.search(r"\w{3}", l["text"])]
        if czysto:
            gl = [l["top"]/H for l in lin if re.search(r"Dziennik Ustaw|^(Strona|str\.?) ?\d+ ?(z|/) ?\d+|Z?ałączniki? (nr \d+|do rozporz)|^W*Z*[ÓO]*R* ?WZ[ÓO]R$|WWZZ|z dnia \d+ .*poz\.", l["text"]) and (l["top"]/H < .2 or l["top"]/H > .9)]
            ws = [w for w in ws if not any(abs(w["y"]-.006-g) < .007 for g in gl)]; lin = [l for l in lin if l["top"]/H not in gl]
        med = sorted(c["size"] for c in pg.chars)[len(pg.chars)//2] if pg.chars else 9
        nagl = [(l["top"]/H, czysc(l["text"])) for l in lin if sum(("old" in c["fontname"] or "eavy" in c["fontname"] or c["size"] > med*1.18) for c in l["chars"]) > .6*len(l["chars"]) and not re.search(r"rrrr|^[A-Z]{3}(-\d)?$|^Strona|^\(|^(TAK|NIE)", l["text"])]
        pyt = [(l["top"]/H, czysc(l["text"])) for l in lin if re.search(r"[?:]\s*$", l["text"])]
        C0 = C
        if czysto:
            for i, c in enumerate(C):             # kwadraty rozrzucone po ramce i odstępy między literami to nie kratki na litery
                k = c.get("k", ())
                if k and (len(k) < 3 and len(c["t"]) > 12 or any(b[0]-a[0]-a[1] > .012 for a, b in zip(k, k[1:]))): C[i] = c = {z: v for z, v in c.items() if z != "k"}
                if c["t"] and c["w"] < .07 and re.fullmatch(KWADRAT+"+", c["t"].strip()): C[i] = dict(c, t="", maly=1)
        if czysto:                                # ramka z jednym kwadratem w środku to po prostu ten kwadrat
            C = [dict({z: v for z, v in c.items() if z != "op"}, maly=1, gl=1, t="", **{z: c["op"][0][z] for z in "xywh"}) if len(c.get("op", ())) == 1 and "k" not in c else c for c in C]
        if czysto:                                # duże ramki z całą częścią druku nie są rubrykami, a ich zawartość tak
            C = [c for c in C if c.get("kropki") or not (c["h"] > .035 and (len(c["t"]) > 90 or "op" in c and len(c["op"]) != 1 and c["w"] > .3))]; C = C+otwarte(pg, C, W, H, np.array(dok[s].render(scale=4, may_draw_forms=True).to_pil().convert("L")))
        pola = [c for c in C if not (c["t"] and len(c["t"]) > 90 and "op" not in c and not c.get("kw"))]
        if luzne:
            L = bez_ramek(pg, ws, C, W, H)
            if czysto:                            # same etykiety z dwukropkiem, bez linii do pisania (druki PB): tylko tam, gdzie jest ich cała lista
                E = [q for q in L if q.get("linia") and len(q["et"]) < 60 and not any(q["x"]+.004 < w["x0"] < q["x"]+q["w"] and q["y"] < w["y"] < q["y"]+q["h"] for w in ws) and not any(z["x"]+z["w"] > q["x"] and z["y"] < q["y"]+q["h"]/2 < z["y"]+z["h"] for z in C if not z["t"])]
                if len(E) >= 5:                   # nagłówek z numerem, a pod nim puste miejsce
                    Z = [l for l in (pg.extract_text_lines() if pg.chars else []) if l["top"] < H-60]; pr = max(q["x"]+q["w"] for q in E)
                    for l, n in zip(Z, Z[1:]):
                        if re.match(r"\d+(\.\d+)*\. ?[A-ZĄĆĘŁŃÓŚŹŻ]{4}", l["text"]) and n["top"]-l["bottom"] > 24: E.append(dict(x=l["x0"]/W, y=(l["bottom"]+3)/H, w=pr-l["x0"]/W, h=min(n["top"]-l["bottom"]-8, 40)/H, t="", et=czysc(re.sub(r"^[\d.]+|\d\)", "", l["text"])).capitalize(), linia=1))
                L = [q for q in L if q.get("maly") and not any(z.get("maly") and abs(z["x"]-q["x"])*W < 6 and abs(z["y"]-q["y"])*H < 14 for z in C)]+(E if len(E) >= 5 else [])
            pola += L
        if luzne: pola.sort(key=lambda c: (round(c["y"]*117), c["x"]))
        zle = porzadek(pola, ws) if czysto else ()
        for i, c in enumerate(pola):
            if i in zle: continue
            x0, x1, y0, y1 = c["x"], c["x"]+c["w"], c["y"], c["y"]+c["h"]; et = c.get("et", "")
            rz = [w for w in ws if y0-.004 <= w["y"] <= y1+.002]
            if c.get("maly"):
                et = " ".join(w["t"] for w in rz if x1-.002 <= w["x0"] < min([q["x"] for q in C+pola if q["x"] > x1+.01 and abs(q["y"]-y0) < .008] or [1]))
            if not et:
                lewo = max([q["x"]+q["w"] for q in C if q is not c and q["x"]+q["w"] <= x0+.003 and q["y"] < (y0+y1)/2 < q["y"]+q["h"] and not q["t"]] or [0])
                et = " ".join(w["t"] for w in sorted([w for w in rz if lewo-.003 <= w["x0"] and w["x1"] <= x0+.004], key=lambda w: (round(w["y"]*150), w["x0"])))
            if not re.search(r"\w{2}", et):
                nad = [w for w in ws if y0-.03 <= w["y1"] <= y0+.003 and w["x1"] > x0 and w["x0"] < x1]
                if nad: my = max(w["y"] for w in nad); et = " ".join(w["t"] for w in sorted([w for w in nad if my-w["y"] < .004], key=lambda w: w["x0"]))
            if (not re.search(r"\w{2}", et) or c["t"]) and not c.get("gl"): et = (c["t"]+" "+et).strip()
            nr_l = [(l["top"]/H, czysc(l["text"])) for l in lin if l["top"]/H < y0+.004]
            if czysc(et) in ("TAK", "NIE"):       # samo „TAK” nic nie mówi, więc doczytujemy pytanie z lewej albo znad kratki
                pyt_ = czysc(" ".join(w["t"] for w in sorted([w for w in ws if w["x1"] < x0-.01 and y0-.006 < w["y"] < y1+.012 and w["t"] not in ("TAK", "NIE")], key=lambda w: (round(w["y"]*150), w["x0"]))))
                if len(pyt_) < 12:
                    n = next((i for i in range(len(nr_l)-1, -1, -1) if re.match(r"\d+\.\s", nr_l[i][1]) and y0-nr_l[i][0] < .08), None)
                    pyt_ = " ".join(z for _, z in nr_l[n:] if not re.match("TAK|NIE", z))[:220] if n is not None else ""
                c = dict(c, pytanie=re.sub(r"^\d+\.\s*|\s*(Jeżeli|Jeśli) TAK.*", "", pyt_).strip(" :,?"))
            if not c.get("maly") and "k" not in c:
                pod = next((czysc(l["text"]) for l in lin if -.003 < l["top"]/H-y1 < .012 and l["x0"]/W < x0+.05 and re.match("Podaj|Jeśli|Jeżeli|Wpisz|Wymień", l["text"])), "")
                if pod: c = dict(c, pod=pod); et = et if x0 > .2 else pod
            if c.get("ramka"): et = c["ramka"]
            tab = ""
            if czysto and len(c["t"]) > 2 and "k" not in c: et = c["t"]      # nazwa wydrukowana w samej ramce
            if czysto and re.fullmatch("(TAK|NIE| )+", et) and not c.get("maly"): et = next((czysc(l["text"]) for l in lin if -.003 < l["top"]/H-y1 < .014 and x0-.02 < l["x0"]/W < x1), et)
            if czysto and c.get("maly"):
                nx = min([q["x"] for q in pola if q.get("maly") and q["x"] > x1 and abs(q["y"]-y0) < .008] or [1])-.004; dol_ = min([q["y"] for q in pola if q.get("maly") and q["y"] > y1 and q["x"] < nx and q["x"]+q["w"] > x0-.01] or [1]); r_ = [w for w in ws if x1-.004 <= w["x0"] < nx and y0-.004 <= w["y"] <= min(y1+.02, dol_)]
                w1 = [w for w in r_ if abs(w["y"]-min(z["y"] for z in r_)) < .006]; w2 = [w for w in r_ if w not in w1]; w1, w2 = ciag(w1), [w for w in ciag(w2) if w1]; w2 = w2 if w1 and w2 and abs(w2[0]["x0"]-w1[0]["x0"]) < .02 else []; e1, e2 = (" ".join(w["t"] for w in z) for z in (w1, w2))
                et = e2 if re.search(OBCE, e1) and re.search("[a-ząćęłńóśźż]{2}", e2) and not re.search(OBCE, e2) else e1 if re.fullmatch(r"(tak|nie)( ?\(\d*\)?)?", czysc(e1).lower()) else e1+(" "+e2 if e2 and not re.search(OBCE, e2) else "") or et
                if re.fullmatch(r"(tak|nie)( ?\(\d*\)?)?", czysc(et).lower()):
                    lw = [w for w in ws if y0-.006 <= w["y"] <= y1+.02 and w["x1"] < x0-.01 and not re.fullmatch("tak|nie|так|ні|да|не|yes|no|oui|non", w["t"].lower()) and not re.search(OBCE, w["t"])]; q_ = " ".join(w["t"] for w in sorted(lw, key=lambda w: (round(w["y"]*150), w["x0"])))
                    if len(q_) < 8: q_ = next((czysc(l["text"]) for l in sorted(lin, key=lambda l: -l["top"]) if .004 < y0-l["top"]/H < .06 and not re.search(OBCE, l["text"]) and len(l["text"]) > 12 and not re.match("(tak|nie)\\b", l["text"].lower())), "")
                    et = czysc(et)[:3]; c = dict(c, pytanie=re.sub(r"^[\d.]+\s+|\s*\(\d+\)?|\s*\(\)", "", q_).strip(" :,?–-")[:200])
            elif czysto and not c["t"] and (pr_ := next((q for q in C if len(q["t"]) > 3 and abs(q["x"]-x1) < .008 and abs(q["y"]-y0) < .008 and re.search("[ąćęłńóśźżĄĆĘŁŃÓŚŹŻ]|PESEL|Imi|Nazw|Adres|Kod|Ulica", q["t"])), None)) and not re.search("[ąćęłńśźż]", et): et = pr_["t"]       # polska nazwa po prawej (druki niemieckie)
            elif czysto and re.search(OBCE, et):        # druk dwujęzyczny: polska nazwa jest w wierszu niżej albo wyżej
                lewo_ = max([q["x"]+q["w"] for q in pola if q is not c and q["x"]+q["w"] <= x0+.003 and q["y"] < (y0+y1)/2 < q["y"]+q["h"]] or [0]); rz_ = [l for l in lin if abs((l["top"]+l["bottom"])/2/H-(y0+y1)/2) < .022 and l["x0"]/W < x1]
                pl = [czysc(" ".join(w["t"] for w in sorted([w for w in ws if abs(w["y"]-(l["top"]+l["bottom"])/2/H) < .004 and (x1-.01 < w["x0"] < x1+.3 if c.get("maly") else lewo_-.003 < w["x0"] < x1)], key=lambda w: w["x0"]))) for l in sorted(rz_, key=lambda l: abs((l["top"]+l["bottom"])/2/H-(y0+y1)/2-.012))]
                pl = [re.sub(r"^[\d.]+\s+", "", z) for z in pl if z and not re.search(OBCE, z) and re.search(r"[^\W\d_]{3}", z)]
                if pl: et = pl[0]
                else: et = re.sub(r"\s+", " ", re.sub(OBCE+r"+|[()]", " ", et)) if re.search(r"[A-Za-zĄ-ż]{3}", et) else et
            if not re.search(r"[^\W\d_]{3}", czysc(et)):      # komórka tabeli bez własnego podpisu: nazwa wiersza i nagłówek kolumny
                opis = [q for q in C0 if q["t"] and not re.search("(?i)fotogra|zdjęci", q["t"]) and re.search(r"[^\W\d_]{3}|\d", q["t"]) and len(q["t"]) < 300]
                l_ = max([q for q in opis if q["x"]+q["w"] <= x0+.004 and q["y"]-.002 <= (y0+y1)/2 <= q["y"]+q["h"]+.002], key=lambda q: q["x"], default=None)
                g_ = max([q for q in opis if q["y"]+q["h"] <= y0+.004 and min(x1, q["x"]+q["w"])-max(x0, q["x"]) > .6*min(c["w"], q["w"]) and re.search(r"[^\W\d_]{3}", q["t"]) and q["w"] < c["w"]*3+.02], key=lambda q: q["y"], default=None)
                tab = " – ".join(czysc(re.sub(OBCE+r"+['’-]?|\(\d{1,2}\)?", " ", q["t"]) if czysto else q["t"])[:70] for q in (l_, g_) if q).strip(" –")
                if m_ := re.fullmatch(r"(\d{1,2})\.? – (.+)", tab): tab = f"{m_[2]}, wiersz {m_[1]}"
            if czysto and not tab and not c.get("maly") and not re.search(r"[^\W\d_]{3}", czysc(et)):      # kolejna linia tej samej odpowiedzi albo pytanie nad linią
                w_ = [l for l in lin if .002 < y0-l["top"]/H < .07 and re.search(r"[^\W\d_]{3}", l["text"]) and l["x0"]/W < x1]; nad_ = max(w_, key=lambda l: l["top"], default=None)
                pop = next((q for q in reversed(out) if q["s"] == s and 0 < y0-q["y"] < .035 and abs(q["x"]+q["w"]-x1) < .03), None)
                if pop and re.search(r"[^\W\d_]{3}", pop.get("t") or pop["tab"]) and (not nad_ or nad_["top"]/H < pop["y"]+pop["h"]*.6): et = (pop.get("t") or pop["tab"]).removesuffix(", dalszy ciąg")+", dalszy ciąg"
                elif nad_: et = re.sub(r"^\w\d*[.)]\s+", "", czysc(nad_["text"]))
            if czysto and not tab and not re.search(r"[^\W\d_]{3}", czysc(et)):      # tabela ciągnie się z poprzedniej strony
                tab = next((q["tab"] for q in reversed(out) if q["s"] in (s-1, s) and q["tab"] and abs(q["x"]-x0) < .006 and abs(q["w"]-c["w"]) < .008), "")
            if dwu and c.get("maly") and re.search(r"\w{3}.* ?/ ", et): et = re.split(r"\s?/\s", et)[0]
            if dwu and tab: tab = " – ".join(re.split(r"\s?/\s", z)[0] for z in tab.split(" – "))
            if czysto and not tab and not c.get("maly") and "op" not in c: et = cala(et, lin, pola, y0, x1, H, W, dwu)
            sek = next((t for y, t in reversed(nagl) if y < y0-.003 and t[:40] not in et), "")
            p = next((t for y, t in reversed(pyt) if y < y1 and t[:40] not in et), "") if c.get("maly") else ""
            if czysto: et = re.sub(r"[│☐]|(?<!\S)[.…]+(?!\S)|^\s*\d+(\.\d+)+\.?\s+|\s*\(\d{1,2}\)?(?=\s|$)|(?<=[a-zż])\d(?=\s|$)", " ", et).strip(); c = {k: v for k, v in c.items() if k != "op" or len(v) > 1}
            out.append(dict(id=f"{s+1}:{i}", s=s, tab=tab, t=czysc(et)[:200], sek=sek[:120], pyt=p[:160], **{k: c[k] for k in ("x", "y", "w", "h", "k", "op", "kw", "maly", "kropki", "pod", "pytanie") if k in c}))
    return scal(out) if czysto else out

def kwadraty_num(pdf, F):
    """Druki podatkowe: kwadraty, których nie objęła żadna numerowana rubryka. Kilka w jednej komórce to jedna odpowiedź do wyboru."""
    dok = P.PdfDocument(pdf); dok.init_forms()
    for s, pg in enumerate(otworz(pdf)):
        W, H = float(pg.width), float(pg.height); T = [q for q in F if q["s"] == s]; w_ = lambda q, x, y: q["x"] < x < q["x"]+q["w"] and q["y"] < y < q["y"]+q["h"]
        ma = lambda x, y: any(q.get("urzad") and w_(q, x, y) or (q.get("maly") or "k" in q) and w_(q, x, y) or any(abs(o["x"]+o["w"]/2-x)*W < 8 and abs(o["y"]+o["h"]/2-y)*H < 8 for o in q.get("op", ())) for q in T)
        ob = np.array(dok[s].render(scale=4, may_draw_forms=True).to_pil().convert("L")); wsz = z_obrazu(ob, W, H, lambda x, y: False, pg.chars)
        for q in T:                               # znak z czcionki ma inną ramkę niż narysowany kwadrat, więc wybór układamy z kwadratów
            L = [z for z in wsz if w_(q, z["x"]+z["w"]/2, z["y"]+z["h"]/2)]
            if q.get("op") and len(L) >= max(2, .5*len(q["op"])): q["stare"] = q.pop("op")
            elif "k" in q and len(L) > 1: q.pop("k")      # kwadraty stojące osobno udawały kratki na litery
            elif q.get("op") and not L and all(any(abs(z["x"]-o["x"])*W < 7 and abs(z["y"]-o["y"])*H < 14 for z in wsz) for o in q["op"]): q.pop("op")      # znak zahacza o tę komórkę, a kwadrat stoi w sąsiedniej
        kw = [q for q in wsz if not ma(q["x"]+q["w"]/2, q["y"]+q["h"]/2)]
        if not kw: continue
        ws = [dict(t=w["text"], x0=w["x0"]/W, x1=w["x1"]/W, y=(w["top"]+w["bottom"])/2/H) for w in pg.extract_words() if not re.match(KWADRAT, w["text"])]; grupy = {}
        for q in kw:
            x, y = q["x"]+q["w"]/2, q["y"]+q["h"]/2; nx = min([z["x"] for z in wsz if z["x"] > q["x"]+q["w"] and abs(z["y"]-q["y"]) < .008] or [1]); kom = min((i for i, z in enumerate(F) if z["s"] == s and w_(z, x, y)), key=lambda i: F[i]["w"]*F[i]["h"], default=None)
            r = [w for w in ws if q["x"]+q["w"]-.003 < w["x0"] < nx and abs(w["y"]-y)*H < 5.5 and (kom is None or w["x0"] < F[kom]["x"]+F[kom]["w"])]; r = ciag(r)
            if r and sum(len(w["t"]) < 3 for w in r) > .4*len(r) > 1.5: r = [dict(t=pg.crop((r[0]["x0"]*W-1, y*H-6, min(r[-1]["x1"]*W+1, W), y*H+6), strict=False).extract_text(x_tolerance=4.5) or "", x0=r[0]["x0"], x1=r[-1]["x1"])]      # litery rozstrzelone po wierszu
            q["t"] = czysc(re.sub(r"^\d+\.\s*|[.…\s]+$|\s\d{1,2}\)", "", " ".join(w["t"] for w in r)))[:120]
            grupy.setdefault(kom, []).append(q)
        for q in T: q.get("stare") and "op" not in q and not any(k is not None and F[k] is q for k in grupy) and q.update(op=q["stare"])
        for kom, L in grupy.items():
            z = F[kom] if kom is not None else None
            if z and len(L)+len(z.get("op", ())) > 1 and "k" not in z:
                for o in L: o["t"] = o["t"] or min(z.get("stare", ()), key=lambda n: abs(n["x"]-o["x"])*W+abs(n["y"]-o["y"])*H, default=o)["t"]
                z["op"] = sorted([{k: o[k] for k in ("x", "y", "w", "h", "t")} for o in L]+list(z.get("op", ())), key=lambda o: (round(o["y"]*100), o["x"])); z.pop("kw", None); continue
            for n, q in enumerate(L):
                nad = czysc(z.get("t", "") or z.get("wiersz", "")) if z else ""; lewo = czysc(" ".join(w["t"] for w in sorted([w for w in ws if abs(w["y"]-q["y"]-q["h"]/2)*H < 9 and w["x1"] < q["x"]], key=lambda w: w["x0"])))
                tn = czysc(q["t"]).lower() in ("tak", "nie"); F.append(dict(id=f"k{s+1}.{round(q['x']*1000)}.{round(q['y']*1000)}", s=s, sek=next((p["sek"] for p in reversed(T) if p.get("sek") and p["y"] < q["y"]), ""), maly=1, t=q["t"] or nad or lewo or "Kwadrat do zaznaczenia", **{k: q[k] for k in "xywh"}, **({"pytanie": nad or lewo} if tn and (nad or lewo) else {})))

OBCY = r"(?i)\b(the|of|and|du|de|des|la|le|les|et|ou|or|number|name|names|date|place|please|leur|dans|personne|numéro|nom|noms|on|in|to|with|if|yes|no)\b"
def cala(et, lin, pola, y0, x1, H, W, dwu):
    """Etykieta bywa zdaniem na kilka wierszy, a przy rubryce stoi tylko jego koniec. Doczytujemy je od początku i zostawiamy część polską."""
    e, dal, _ = czysc(et).partition(", dalszy ciąg"); polska = lambda t: not re.search(OBCE, t) and not (len(re.findall(OBCY, t)) >= 2 and not re.search("[ąęłńśźż]", t))
    urwana = lambda t: bool(t) and (t[0].islower() or t[0] in "(,;–-" or t.count(")") > t.count("(") or dwu and not polska(t))
    if e and urwana(e):
        L = sorted([l for l in lin if l["x0"]/W < x1], key=lambda l: l["top"]); k = e[:22]
        j = max((i for i, l in enumerate(L) if k in czysc(l["text"]) and -.012 < y0-l["top"]/H < .09), default=None)
        if j is not None:
            cz = [czysc(L[j]["text"]).split(k)[0]+e]
            while j and len(cz) < 9 and 0 < L[j]["top"]-L[j-1]["top"] < 24:
                if not re.match(r"[a-ząćęłńóśźż(,;–-]|"+OBCE, cz[0]) and not (dwu and not polska(cz[0].split(" / ")[0])): break
                j -= 1; t = czysc(L[j]["text"])
                if re.search(r"[.…_]{4}|[:?.]$", L[j]["text"]) and not (dwu and not polska(t)): break
                cz.insert(0, t)
            e = " ".join(cz)
    if dwu: e = next((z for z in re.split(r"\s?/\s", e) if polska(z) and re.search(r"[^\W\d_]{3}", z)), e); e = re.split(OBCE, e)[0].strip(" /(") or e
    return e+dal

def scal(F):
    """Kilka wykropkowanych linii jednej odpowiedzi to jedna rubryka z tyloma wierszami."""
    out = []
    for q in F:
        p = out[-1] if out else None; t = lambda z: (z["t"] or z["tab"]).removesuffix(", dalszy ciąg")
        if p and (q["t"].endswith(", dalszy ciąg") or q.get("kropki") and p.get("kropki") and len(q["t"]) > 12) and p["s"] == q["s"] and not any(k in z for z in (p, q) for k in ("k", "op", "maly", "kw")) and t(p) == t(q) and abs(p["x"]-q["x"]) < .012 and abs(p["x"]+p["w"]-q["x"]-q["w"]) < .03 and 0 < (d := q["y"]+q["h"]-p["y"]-p["h"]) < .035 and abs(d-p.get("d", d)) < .005:
            if "d" not in p: p["y"] = p["y"]+p["h"]-d; p["h"] = d; p["ln"] = 1
            p["ln"] += 1; p["d"] = d; p["h"] += d; continue
        out.append(dict(q))
    return out

def podpisy(pdf, F, marg=0):
    """Miejsca na podpis: linia nad słowem „podpis” albo ramka, w której to słowo jest nazwą."""
    out = []
    for s, pg in enumerate(otworz(pdf, marg)):
        W, H = float(pg.width), float(pg.height); T = [w for w in pg.extract_words() if re.match(r"\(?(czytelny )?podpis\b", w["text"].lower()) or w["text"].lower() == "czytelny"]
        lin = [(o["x0"], o["x1"], o["bottom"]) for o in pg.lines+pg.rects if o["x1"]-o["x0"] > 80 and o["bottom"]-o["top"] < 2]
        kr = [(q["x"]*W, (q["x"]+q["w"])*W, (q["y"]+q["h"])*H) for q in F if q["s"] == s and q.get("kropki")]; ram = [o for o in pg.rects if o["x1"]-o["x0"] > 80 and 22 < o["bottom"]-o["top"] < 160]
        for w in T:
            sr = (w["x0"]+w["x1"])/2; l = max([z for z in lin+kr if z[0]-4 <= sr <= z[1]+4 and -2 < w["top"]-z[2] < 15 and z[1]-z[0] < .7*W], key=lambda z: z[2], default=None); r = next((o for o in ram if o["x0"] < sr < o["x1"] and o["top"]-2 < w["top"] < o["bottom"]), None)
            if l: q = dict(x=l[0]/W, y=(l[2]-20)/H, w=(l[1]-l[0])/W, h=20/H)
            elif r and r["bottom"]-w["bottom"] > 14: q = dict(x=r["x0"]/W, y=(w["bottom"]+1)/H, w=(r["x1"]-r["x0"])/W, h=(r["bottom"]-w["bottom"]-2)/H)
            else: continue
            if any(z["s"] == s and re.search("(?i)podpis", z.get("t", "")) and abs(z["y"]+z["h"]-q["y"]-q["h"]) < .04 and min(z["x"]+z["w"], q["x"]+q["w"])-max(z["x"], q["x"]) > .5*min(z["w"], q["w"]) for z in F+out): continue
            if any(z["s"] == s and not z.get("kropki") and z["x"] < q["x"]+q["w"]/2 < z["x"]+z["w"] and z["y"]-.004 < q["y"]+q["h"]/2 < z["y"]+z["h"]+.004 for z in F+out): continue
            for z in [z for z in F if z["s"] == s and z.get("kropki") and abs((z["y"]+z["h"])-(q["y"]+q["h"])) < .004 and abs(z["x"]-q["x"]) < .01]: F.remove(z)
            out.append(dict(id=f"p{s+1}.{len(out)+1}", s=s, t="Podpis", sek="", **q))
    return out

def grzebienie(pdf):
    """Druki rozliczeniowe ZUS (DRA, RCA, RIA…): rubryka to rząd kratek co 14,17 pt z grubymi kreskami u dołu, a przy niej „NN. nazwa”. Szarych kratek płatnik nie wypełnia."""
    out = []; R = 14.17; dok = P.PdfDocument(pdf)
    for s, pg in enumerate(otworz(pdf)):
        W, H = float(pg.width), float(pg.height); kr = {}; ob = np.array(dok[s].render(scale=3).to_pil().convert("L")); pg = pg.filter(lambda o: o.get("upright", True))
        for o in pg.lines+pg.rects:
            gr = max(o["x1"]-o["x0"], o.get("linewidth") or 0) if o["x1"]-o["x0"] < 3.5 else 0
            if gr >= 1.9 and 4 <= o["bottom"]-o["top"] <= 17: kr.setdefault(round(o["bottom"]), set()).add(round((o["x0"]+o["x1"])/2, 1))
        rz = {}
        for y in sorted(kr): rz.setdefault(next((z for z in rz if abs(z-y) <= 1), y), set()).update(kr[y])
        dolne = {y: xs for y, xs in rz.items() if not any(5 <= z-y <= 7 and len(rz[z]) >= len(xs) for z in rz)}
        for y in dolne: dolne[y] = sorted(dolne[y].union(*[rz[z] for z in rz if 5 <= y-z <= 7]))       # przecinek między złotymi i groszami ma tylko górną część kreski
        ws = pg.extract_words(); lin = pg.extract_text_lines(return_chars=True); num = [w for w in ws if re.fullmatch(r"\d{2}\.", w["text"])]; n = 0
        nagl = [(l["top"], czysc(l["text"])) for l in lin if re.match(r"[IVX]+\.\s?[A-Z ]", l["text"]) and l["text"].upper() == l["text"]]
        for y, xs in sorted(dolne.items()):
            g = y-15.5; ciag = [[]]
            xs = [x for i, x in enumerate(xs) if not i or x-xs[i-1] > 3]
            for a, b in zip(xs, xs[1:]):
                o = ob[int((g+2.5)*3):int((y-7.5)*3), int((a+2.5)*3):int((b-2.5)*3)]; pusta = abs(b-a-R) < 2.2 and o.size and np.percentile(o, 80) >= 252
                if pusta: ciag[-1] = ciag[-1] or [a]; ciag[-1].append(b)
                elif ciag[-1]: ciag.append([])
            for c in filter(None, ciag):
                x0, x1 = c[0], c[-1]; pop = max([z for z in dolne if z < y-2] or [0])
                w_ = "".join(z["text"] for z in ws if x0-1 < z["x0"] < x1 and g-1 < z["top"] < y); kw = "gr" in w_ and "zł" in w_
                bok = [w for w in num if g-4 < w["top"] < y+2 and x1-2 < w["x0"] < x1+14] if len(c) <= 5 and not kw else []       # numer obok kwadratu, nad kratkami albo po lewej
                nad = [w for w in num if x0-8 <= w["x0"] < x1+4 and g-36 < w["top"] < g+5 and w["bottom"] > pop-2]
                lew = [w for w in num if g-22 < w["top"] < y and w["x0"] < x0 and x0-w["x0"] < 330 and not any(w["x0"] < z["x0"] < x0 and abs(z["top"]-w["top"]) < 9 for z in num)]
                m = (sorted(bok, key=lambda w: w["x0"]) or sorted(nad, key=lambda w: (-round(w["top"]/4), abs(w["x0"]-x0))) or sorted(lew, key=lambda w: (-w["top"], -w["x0"])) or [None])[0]; t = ""
                if m:
                    pr = min([w["x0"] for w in num if w is not m and w["x0"] > m["x0"]+4 and abs(w["top"]-m["top"]) < 12] or [W])
                    if m not in nad and m not in bok: pr = min(pr, x0-1)
                    dol = min([w["top"] for w in num if w is not m and w["top"] > m["top"]+5 and m["x0"]-6 <= w["x0"] < pr] or [H]); dol = min(dol, y+6 if m not in nad or m in bok else g+4)
                    cz = [w for w in ws if w is not m and m["x0"]-2 <= w["x0"] < pr-2 and m["top"]-3 <= w["top"] < dol and not re.fullmatch(r"zł|gr|zł,gr|,?gr|r|d|m|/|,|\d+\)", w["text"])]
                    t = czysc(" ".join(w["text"] for w in sorted(cz, key=lambda w: (round(w["top"]/4), w["x0"])))); t = re.sub(r"\s\d{1,2}\)", "", t)
                if not re.search(r"[^\W\d_]{3}", t):
                    t = czysc(" ".join(w["text"] for w in ws if w["x1"] < x0+1 and x0-w["x0"] < 230 and g+1 < (w["top"]+w["bottom"])/2 < y+2 and w["text"] != "—")) or next((q["t"].removesuffix(", dalszy ciąg")+", dalszy ciąg" for q in reversed(out) if q["s"] == s and q["t"] and abs(q["x"]-x0/W) < .01), "")
                k = [[a/W, (b-a)/W] for a, b in zip(c, c[1:])]; n += 1; znak = len(k) == 1 and (m in bok or "zaznacz X" in t)
                out.append(dict(id=f"{s+1}:{m['text'][:2] if m else 'x'}.{n}", s=s, x=x0/W, y=g/H, w=(x1-x0)/W, h=15.5/H, t=t[:200], sek=next((z for h, z in reversed(nagl) if h < y-8), "")[:120], **(dict(maly=1) if znak else dict(k=k)), **(dict(kw=1, gr=1) if kw else {})))
    return out

if __name__ == "__main__":
    pdf = sys.argv[1]; W = widgety(pdf)
    if W:
        for q in W: print(q["s"]+1, q["t"][:90], "ptak" if q.get("ptak") else "", "kratek %d" % len(q["k"]) if "k" in q else "")
    else:
        if "-z" in sys.argv:
            for q in zwykle(pdf, wszystko(pdf)): print(q["id"], "M" if q.get("maly") else "K%d" % len(q["k"]) if "k" in q else "." if q.get("kropki") else "", "|", q["t"][:80], "|", q["sek"][:45], "|", q["pyt"][:60], "| op %s" % [o["t"][:25] for o in q["op"]] if "op" in q else "")
        else:
          for q in numerowane(wszystko(pdf)): print(q["id"], "U" if q.get("urzad") else "", "|", q["t"][:150], "|", q["wiersz"][:170], "|", q["kol"][:60])
