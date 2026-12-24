"""Wzory ułożone w Petencie (umowy, pisma, faktury): z treści pod „==” powstaje druk PDF i spis rubryk.
Zapis: „# tytuł”, „## nagłówek”, zwykły akapit z miejscami do wpisania {nazwa | opis | przygotuj | typ | mm albo * | klucz | wzór},
„> nazwa | opis | przygotuj | mm” ramka na dłuższy tekst, „[] nazwa | opis | a; b; c” kwadraty, „^ mm” odstęp, „@strony”, „@tabela”, „@pole”, „@suma”, „@vat”, „@podpisy”, „@data”."""
import re, unicodedata
from pathlib import Path
from reportlab.pdfgen import canvas
from reportlab.pdfbase import pdfmetrics
from reportlab.pdfbase.ttfonts import TTFont
R = Path(__file__).resolve().parent.parent/"app/src/main/res/font"; MM = 72/25.4; W, H = 210*MM, 297*MM; L, P = 20*MM, 190*MM; DOL = 285*MM
for n in ("regular", "semibold"): pdfmetrics.registerFont(TTFont(n, str(R/f"barlow_{n}.ttf")))
szer = lambda t, f="regular", z=10: pdfmetrics.stringWidth(t, f, z)
OSOBA = dict(
    nazwa=("Imię i nazwisko lub firma", "Osoba: imię i nazwisko. Firma: pełna nazwa z CEIDG albo KRS.", "", ""), osoba=("Imię i nazwisko", "Wpisz tak, jak w dowodzie osobistym.", "", ""), adres=("Adres", "Ulica, numer, kod i miejscowość.", "", ""),
    nip=("NIP", "10 cyfr bez kresek.", "", "nip"), pesel=("PESEL", "11 cyfr z dowodu lub mObywatela.", "", "pesel"), dowod=("Seria i numer dowodu", "Przepisz z dowodu osobistego. Może być też numer paszportu.", "dowód osobisty", ""),
    tel=("Telefon", "Nie jest obowiązkowy, ale przyspiesza kontakt.", "", "tel"), email=("E-mail", "Nie jest obowiązkowy, ale przyspiesza kontakt.", "", "email"), konto=("Numer konta", "26 cyfr z aplikacji banku.", "numer konta", "konto"))

def slug(t): return re.sub(r"[^a-z0-9]+", "-", unicodedata.normalize("NFKD", t.lower().replace("ł", "l")).encode("ascii", "ignore").decode()).strip("-")[:28] or "x"
def wzor(s, n=""):
    """„ilosc*cena+x” albo „(a*100)/(100+st)” -> suma iloczynów przez sumę iloczynów; „slownie razem” -> kwota słownie. „#” to numer wiersza."""
    s = s.replace("#", str(n)).replace(" ", "") if not s.startswith("slownie") else s
    if m := re.fullmatch(r"@([a-z]+)(\d+)", s.strip()): s = "+".join(f"{m[1]}{i}" for i in range(1, int(m[2])+1))
    if s.startswith("slownie"): return dict(sl=s.split()[1])
    g, _, d = s.partition("/"); f = lambda x: [y.split("*") for y in x.strip("()").split("+")]
    return dict(s=f(g)) | (dict(p=f(d)) if d else {})

def rysuj(linie, cel):
    """Gdy mniejsze ramki na tekst pozwalają zmieścić podpisy o stronę wcześniej, zmniejszamy ramki."""
    pola, n = uloz(linie, cel, 1)
    for sk in (.8, .62, .5):
        if n > 1 and uloz(linie, cel, sk)[1] < n: return uloz(linie, cel, sk)[0]
    return uloz(linie, cel, 1)[0]

def uloz(linie, cel, skala):
    c = canvas.Canvas(str(cel), pagesize=(W, H), invariant=1); out, ids, st = [], {}, dict(y=20*MM, s=0)
    def strona(ile):
        if st["y"]+ile > DOL: c.showPage(); st.update(y=20*MM, s=st["s"]+1)
    def pisz(x, y, t, f="regular", z=10, szary=False): c.setFont(f, z); c.setFillGray(.4 if szary else 0); c.drawString(x, H-y, t)
    def linia(x0, y, x1, gr=.5, sz=.45): c.setLineWidth(gr); c.setStrokeGray(sz); c.line(x0, H-y, x1, H-y)
    def pole(x, y, w, h, t, o, p="", typ="", klucz="", licz="", n="", **k):
        i = (klucz.replace("#", str(n)) if klucz else slug(t)); ids[i] = ids.get(i, 0)+1; i += f"-{ids[i]}" if ids[i] > 1 else ""
        q = dict(id=i, s=st["s"], x=round(x/W, 4), y=round(y/H, 4), w=round(w/W, 4), h=round(h/H, 4), t=t, o=o, p=p, typ=typ or "tekst", **k)
        if q["typ"] == "slownie": q["typ"] = "tekst"
        if q["typ"] in ("tekst", "kwota"): q["male"] = True      # kwota: zawsze z groszami
        if licz: q["licz"] = wzor(licz, n); q["o"] = (o+" " if o else "")+"Petent wpisuje to sam. Możesz to zmienić."
        out.append(q)
    def miejsce(b):
        b = [x.strip() for x in b.split("|")]+[""]*7; return dict(t=b[0], o=b[1], p=b[2], typ=b[3], klucz=b[5], licz=b[6]), b[4]
    def akapit(tekst, x0=L, x1=P, f="regular", z=10):
        """Zwykłe zawijanie wierszy, w którym miejsca do wpisania zachowują się jak długie słowa."""
        cz = []
        for a in re.split(r"(\{[^}]*\}[.,;:)]?)", tekst):
            if a.startswith("{"):
                kon = a[-1] if a[-1] != "}" else ""; m, sz = miejsce(a.rstrip(".,;:)")[1:-1] if kon else a[1:-1]); cz.append((m, sz, kon))
            else: cz += a.split()
        sp = szer(" ", f, z); pola = any(isinstance(a, tuple) for a in cz); lead = 7.6*MM if pola else 4.9*MM; w = [[]]; x = x0
        for a in cz:
            s = szer(a, f, z) if isinstance(a, str) else min(x1-x0, (45 if a[1] in ("", "*") else float(a[1]))*MM)+szer(a[2], f, z)
            if x+s > x1+.5 and w[-1]: w.append([]); x = x0
            w[-1].append((a, x, s)); x += s+sp
        for i, wi in enumerate(w):
            strona(lead); st["y"] += lead; y = st["y"]
            for j, (a, x, s) in enumerate(wi):
                if isinstance(a, str): pisz(x, y, a, f, z); continue
                if a[1] == "*" and j == len(wi)-1: s = x1-x
                k = szer(a[2], f, z); linia(x, y+1.6, x+s-k); pisz(x+s-k, y, a[2], f, z); pole(x, y-5.2*MM, s-k, 5.7*MM, **a[0])
        st["y"] += 1.6*MM
    def etykieta(x0, x1, y, et, m): linia(x0, y, x1); pisz(x0, y+3.4*MM, et, z=7.5, szary=True); pole(x0, y-6.4*MM, x1-x0, 6.6*MM, **m)
    tab = None; i = 0
    while i < len(linie):
        l = linie[i].strip(); i += 1
        if not l: continue
        zn, _, r = l.partition(" "); r = r.strip()
        if zn == "#" and "{" in r:
            a, b = r.split("{"); m, sz = miejsce(b.rstrip("}")); s1 = szer(a, "semibold", 16); s2 = float(sz)*MM; x = (W-s1-s2)/2; st["y"] += 7*MM; pisz(x, st["y"], a, "semibold", 16); linia(x+s1, st["y"]+2, x+s1+s2); pole(x+s1, st["y"]-6*MM, s2, 6.8*MM, **m); st["y"] += 4*MM
        elif zn == "#": st["y"] += 7*MM; pisz((W-szer(r, "semibold", 16))/2, st["y"], r, "semibold", 16); st["y"] += 5*MM
        elif zn == "##": strona(22*MM); st["y"] += 6*MM; pisz(L, st["y"], r, "semibold", 11); st["y"] += .8*MM
        elif zn == "^": st["y"] += float(r)*MM
        elif zn == ">":
            b = [x.strip() for x in r.split("|")]+[""]*4; h = float(b[3] or 24)*MM*skala; strona(h+7*MM); st["y"] += 4.5*MM; pisz(L, st["y"], b[0], z=8.5, szary=True); st["y"] += 1.5*MM
            c.setLineWidth(.5); c.setStrokeGray(.45); c.rect(L, H-st["y"]-h, P-L, h); pole(L, st["y"], P-L, h, b[0], b[1], b[2]); st["y"] += h+1.5*MM
        elif zn == "[]":
            b = [x.strip() for x in r.split("|")]; op = [x.strip() for x in b[2].split(";")]; wsz = sum(szer(o)+9*MM for o in op) < P-L; strona((6 if wsz else 6*len(op))*MM+7*MM); st["y"] += 5.5*MM; pisz(L, st["y"], b[0], "semibold"); y0 = st["y"]+1*MM; k = []; x = L
            for o in op:
                if x == L or not wsz: st["y"] += 6*MM; x = L
                a = 3.6*MM; c.setLineWidth(.6); c.setStrokeGray(.2); c.rect(x, H-st["y"]-.3*MM, a, a); pisz(x+5.2*MM, st["y"], o)
                k.append(dict(x=round((x-2)/W, 4), y=round((st["y"]-a+.3*MM-2)/H, 4), w=round((a+4)/W, 4), h=round((a+4)/H, 4), t=o)); x += szer(o)+9*MM
            pole(L-2, y0, P-L+2, st["y"]+1.6*MM-y0, b[0], b[1], typ="opcje", op=k); st["y"] += 2*MM
        elif zn == "@data": strona(12*MM); st["y"] += 8*MM; a = P-85*MM; etykieta(a, a+45*MM, st["y"], "miejscowość", dict(t="Miejscowość", o="Miejscowość, w której piszesz.")); etykieta(a+50*MM, P, st["y"], "data", dict(t="Data", o="Dzień podpisania.", typ="data")); st["y"] += 6*MM
        elif zn == "@strony":                     # „@strony Sprzedawca: nazwa adres nip; Nabywca: nazwa adres”; jedna strona zajmuje lewą połowę
            s = [(a.partition(":")[0].strip(), a.partition(":")[2].split()) for a in r.split(";")]; n = max(len(a[1]) for a in s); strona((8+11*n)*MM); st["y"] += 6*MM; y0 = st["y"]; pol = (P-L-8*MM)/2
            for j, (kto, co) in enumerate(s):
                x = L+j*(pol+8*MM); pisz(x, y0, kto, "semibold", 11)
                for m, q in enumerate(co): t, o, p, ty = OSOBA[q]; etykieta(x, x+pol, y0+(8.5+11*m)*MM, t+(" (jeśli jest)" if q in ("tel", "email") else ""), dict(t=f"{kto}: {t if t.isupper() or t[:4] == 'NIP' else t[0].lower()+t[1:]}", o=o, p=p, typ=ty, klucz=f"{slug(kto)}-{q}"))
            st["y"] = y0+(3+11*n)*MM
        elif zn == "@pole":
            m, _ = miejsce("|".join((r.split("|")+[""]*4)[:4]+[""]+(r.split("|")+[""]*6)[4:6])); strona(10*MM); st["y"] += 7.6*MM; pisz(L, st["y"], m["t"]+":"); x = L+max(szer(m["t"]+": "), 52*MM); linia(x, st["y"]+1.6, P); pole(x, st["y"]-5.4*MM, P-x, 5.9*MM, **m)
        elif zn == "@suma":
            b = [x.strip() for x in r.split("|")]+[""]*5; strona(9*MM); st["y"] += 7.6*MM; x = P-38*MM; pisz(x-3*MM-szer(b[0], "semibold", 10.5), st["y"], b[0], "semibold", 10.5); c.setLineWidth(.6); c.setStrokeGray(.3); c.rect(x, H-st["y"]-1.8*MM, 38*MM, 6.8*MM); pole(x, st["y"]-5*MM, 38*MM, 6.8*MM, b[0], b[3], typ=b[4] or "kwota", klucz=b[1], licz=b[2])
        elif zn in ("@tabela", "@vat"):
            if zn == "@vat": n = ["23%", "8%", "5%", "0%", "zw"]; w = int(r); kol = [("Stawka VAT", 24, "", "", "", ""), ("Wartość netto", 32, "sn#", "kwota", "+".join(f"wn{j}*st{j}=@" for j in range(1, w+1)), "Suma pozycji z tą stawką."), ("Kwota VAT", 32, "sv#", "kwota", "+".join(f"kv{j}*st{j}=@" for j in range(1, w+1)), "Suma VAT z tą stawką."), ("Wartość brutto", 32, "sb#", "kwota", "sn#+sv#", "Netto i VAT razem.")]
            else:
                ile, _, dwie = r.partition(" "); n = list(range(1, int(ile)+1)); kol = []
                while i < len(linie) and linie[i].strip().startswith("- "): b = [x.strip() for x in linie[i].strip()[2:].split("|")]+[""]*6; kol.append((b[0], float(b[1]), b[2], b[3], b[4], b[5])); i += 1
            if zn == "@tabela" and dwie: kol = kol+[(*k, len(n)) for k in kol]
            sz = sum(k[1] for k in kol)*MM; x0 = P-sz if zn == "@vat" else L; wys = (6 if zn == "@vat" or dwie else 9 if skala == 1 else 7.5)*MM; strona((8+wys/MM*len(n))*MM+4); st["y"] += 3*MM; y = st["y"]; c.setLineWidth(.5); c.setStrokeGray(.4); c.setFillGray(.93); c.rect(x0, H-y-8*MM, sz, 8*MM, fill=1)
            for w in range(len(n)): c.rect(x0, H-y-8*MM-(w+1)*wys, sz, wys)
            x = x0
            for et, mm, kl, ty, li, op, *plus in kol:
                if x > x0: c.line(x, H-y, x, H-y-8*MM-wys*len(n))
                sl = et.split(" "); wi = [et] if szer(et, "semibold", 8) < mm*MM-3 else [" ".join(sl[:-(len(sl)//2)]), " ".join(sl[-(len(sl)//2):])]
                for q, e in enumerate(wi): pisz(x+(mm*MM-szer(e, "semibold", 8))/2, y+(5 if len(wi) == 1 else 3.4+3.2*q)*MM, e, "semibold", 8)
                for w, nr in enumerate(n):
                    yy = y+8*MM+w*wys
                    if not kl: pisz(x+2*MM, yy+wys/2+1.2*MM, f"{nr}." if isinstance(nr, int) else {"zw": "zwolnione"}.get(nr, nr), z=9); continue
                    if plus: nr += plus[0]
                    k = nr if isinstance(nr, int) else nr.strip("%"); pole(x, yy, mm*MM, wys, f"{et}, {'pozycja' if isinstance(nr, int) else 'stawka'} {nr}", op, typ=ty, klucz=kl, licz=li.replace("@", str(k)), n=k)
                x += mm*MM
            st["y"] = y+8*MM+wys*len(n)
        elif zn == "@podpisy":
            s = [x.strip() for x in r.split(";")]; strona(23*MM); st["y"] += 18*MM; pol = (P-L-20*MM)/2
            for j, k in enumerate(s): x = L+j*(pol+20*MM) if len(s) > 1 else P-pol; linia(x, st["y"], x+pol); pisz(x+(pol-szer(k, z=8))/2, st["y"]+3.6*MM, k, z=8, szary=True); pole(x, st["y"]-13*MM, pol, 13*MM, "Podpis: "+k, "Podpisz długopisem na wydruku.", typ="podpis", klucz=f"podpis{j+1}")
            st["y"] += 5*MM
        elif zn == "%": 
            for a in [r]: akapit(a, z=8)
        else: akapit(l)
    c.save(); klucze = {q["id"] for q in out}
    for q in out:                                 # literówka w kluczu nie może dać po cichu złej sumy
        for g in [*q.get("licz", {}).get("s", []), *q.get("licz", {}).get("p", []), [q["licz"]["sl"]] if "sl" in q.get("licz", {}) else []]:
            for z in g: assert re.fullmatch(r"\d+", z) or z.split("=")[0] in klucze, f"nieznany klucz {z} w {q['id']}"
    return [{k: v for k, v in q.items() if v not in ("", None)} for q in out], st["s"]+1
