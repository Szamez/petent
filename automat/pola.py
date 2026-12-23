"""Wykrywanie rubryk na urzędowym wzorze PDF: geometria + etykieta, bez udziału człowieka."""
import re, sys, json
import pypdf
from komorki import wszystko, otworz

LP = r"pierwsza|druga|trzecia|czwarta|piąta|szósta|siódma|ósma|dziewiąta|dziesiąta|jedenasta|dwunasta|trzynasta|czternasta|piętnasta|szesnasta|siedemnasta|osiemnasta|dziewiętnasta|dwudziesta(?: pierwsza| druga| trzecia| czwarta| piąta)?"
czysc = lambda t: re.sub(r"\s+", " ", re.sub(r"(?<=\w)\d?\d\)(?=\s|$|,)", "", t)).strip(" ,;:")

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
            b = next(c for c in pg.chars if c["x0"] >= w["x0"]-.1 and abs(c["top"]-w["top"]) < 3); out.append(dict(x=x, y=b["top"]/H, w=(b["x1"]-b["x0"])/W, h=(b["bottom"]-b["top"])/H, t="", maly=1, gl=1))
    lin = pg.extract_text_lines() if pg.chars else []
    for i, l in enumerate(lin):
        if re.search(r":\s*$", l["text"]) and len(l["text"]) < 70 and l["x1"]/W < .6 and not w_c(l["x0"]/W, (l["top"]+l["bottom"])/2/H):
            dol = lin[i+1]["top"] if i+1 < len(lin) else l["bottom"]+20; wys = dol-l["bottom"] > 40
            y0 = l["bottom"]+2 if wys else l["top"]-3; x0 = l["x0"] if wys else l["x1"]+4
            out.append(dict(x=x0/W, y=y0/H, w=prawy-x0/W, h=((dol-6 if wys else l["bottom"]+3)-y0)/H, t="", et=czysc(re.sub(r"\d\)|:", "", l["text"])), linia=1))
    return out

def zwykle(pdf, strony, luzne=False, marg=0):
    """Pozostałe wzory: puste ramki, kratki, kropki i kwadraty; etykieta z tekstu obok, nad ramką albo wewnątrz."""
    out = []
    d = otworz(pdf, marg)
    for s, (_, C) in enumerate(strony):
        pg = d[s]; W, H = float(pg.width), float(pg.height)
        ws = [dict(t=w["text"], x0=w["x0"]/W, x1=w["x1"]/W, y=(w["top"]+w["bottom"])/2/H, y1=w["bottom"]/H) for w in (pg.extract_words() if pg.chars else []) if not re.fullmatch(r"[.…_ ·]{3,}|\(cid:1\)|[❑☐□❏]", w["text"])]
        lin = [l for l in (pg.extract_text_lines(return_chars=True) if pg.chars else []) if re.search(r"\w{3}", l["text"])]
        med = sorted(c["size"] for c in pg.chars)[len(pg.chars)//2] if pg.chars else 9
        nagl = [(l["top"]/H, czysc(l["text"])) for l in lin if sum(("old" in c["fontname"] or "eavy" in c["fontname"] or c["size"] > med*1.18) for c in l["chars"]) > .6*len(l["chars"]) and not re.search(r"rrrr|^[A-Z]{3}(-\d)?$|^Strona|^\(|^(TAK|NIE)", l["text"])]
        pyt = [(l["top"]/H, czysc(l["text"])) for l in lin if re.search(r"[?:]\s*$", l["text"])]
        pola = [c for c in C if not (c["t"] and len(c["t"]) > 90 and "op" not in c and not c.get("kw"))]
        if luzne: pola += bez_ramek(pg, ws, C, W, H); pola.sort(key=lambda c: (round(c["y"]*117), c["x"]))
        for i, c in enumerate(pola):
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
            sek = next((t for y, t in reversed(nagl) if y < y0-.003 and t[:40] not in et), "")
            p = next((t for y, t in reversed(pyt) if y < y1 and t[:40] not in et), "") if c.get("maly") else ""
            out.append(dict(id=f"{s+1}:{i}", s=s, t=czysc(et)[:200], sek=sek[:120], pyt=p[:160], **{k: c[k] for k in ("x", "y", "w", "h", "k", "op", "kw", "maly", "kropki", "pod", "pytanie") if k in c}))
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
