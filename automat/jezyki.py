"""Tłumaczenia: z krótkiego słownika zdań (tresc/jezyki.txt) składa pełne teksty dla aplikacji w dane/jezyki/*.json.
Czego nie ma w słowniku, to aplikacja pokazuje po polsku. Liczby w słowniku zastępuje „#”, a daty „@”."""
import json, re, sys
from itertools import cycle
from pathlib import Path
R = Path(__file__).resolve().parent.parent; D = R/"dane"; JEZYKI = ("en", "de", "uk", "ru")
ZDANIA = re.compile(r'(?<=[.!?…”]) (?=[A-ZĄĆĘŁŃÓŚŹŻ„])'); LICZBA = re.compile(r"\d+(?:[.,]\d+)*")
PRZED = re.compile(r"^(Tak|Nie|Pytanie|Powód|Zgoda|Zaznacz, jeśli to właściwa odpowiedź na pytanie)(: ?)(.+)$|^(Np\.)( )(.+)$"); NUMER = re.compile(r"^((?:[A-Z]\.)?\d+[.)] ?|\d+\) ?|[a-z]\) ?)(.+)$")
NAGL = re.compile(r"^((?:(?:[IVX]+|[A-ZŁ])\.(?:\d+\.?)*(?:[A-Z]\.)?|\d+(?:\.\d+)*[.)]?)(?:\s+|(?<=\.)(?=[A-ZŁŚŻ]))(?:[A-Z]\.\s+)?|[☐□❑─—–−]\s*)(.+?)((?:[\s,]*(?:\(?\d+\)|\*+\)?))*)$")      # nagłówki części: „A.3 Dane”, „III. J. Okresy 5)”, „☐ budowa”
OZDOBY = re.compile(r"^((?:[−•❑*\s]|[A-Za-z]{1,2}\)|[IVX]{1,4}\.(?=\s)|\((?=[^)]*$))*\s*)(.*?)(\s*(?:[└─┴┘_❑*:/(\s]|\.{4,}|…{2,}|(?<=\s)…|\d+(?=[\s└─_:]*$)|(?<=[┘\s])\d+)*)$")
def slownik():
    s = {}
    for l in (R/"tresc"/"jezyki.txt").read_text().splitlines():
        if l.strip(): c = l.split("|"); assert len(c) in (2, 5), l[:120]; assert len(c) == 5 or c[0] == c[1], "brak de/uk/ru: "+l[:120]; s[c[0]] = c[1:] if len(c) == 5 else c[1:]*4      # dwie kolumny tylko dla nazw bez tłumaczenia
    return s
S = slownik()
def male(z): return bool(re.search(r"[a-ząćęłńóśźż]{2}", z))
def jedno(z, j):
    """Jeden fragment: wprost, bez kropki, po zdjęciu numeru lub wstępu, albo po myślnikach."""
    n = LICZBA.findall(z); k = LICZBA.sub("#", z)
    for a, b in ((k, ""), (k[:-1], ".") if k.endswith(".") else (k+".", None)):
        if a in S:
            t = S[a][j]; t = t.rstrip(".") if b is None else t.rstrip(".")+b if b else t; i = cycle(n or [""]); return re.sub("#", lambda _: next(i, ""), t)
    duza = z[:1].isupper(); y = LICZBA.sub("#", (z[:1].lower() if duza else z[:1].upper())+z[1:]); y = y if y in S else y.rstrip(".")      # to samo zaczęte małą albo wielką literą
    if y in S and y != k.rstrip("."):
        i = cycle(n or [""]); x = re.sub("#", lambda _: next(i, ""), S[y][j].rstrip(".")); x = (x[:1].upper() if duza else x[:1] if j == 1 else x[:1].lower())+x[1:]      # niemieckie rzeczowniki zostają wielką
        return x+("." if z.endswith(".") else "")
    if not male(z): return z
    m = PRZED.match(z)
    if m:
        a, sep, b = (m[1], m[2], m[3]) if m[1] else (m[4], m[5], m[6]); t = jedno(b, j); return None if t is None else S[a][j]+sep+t
    m = NUMER.match(z)
    if m: t = jedno(m[2], j); return None if t is None else m[1]+t
    if (m := NAGL.match(z)) and (t := jedno(m[2], j)) is not None: return m[1]+t+m[3]
    if m := re.match(r"^(.+), (pozycja|stawka|wiersz|rubryka|dalszy ciąg)(?: (\S+))?$", z):     # rubryki tabel: „Kwota VAT, pozycja 3”
        t = jedno(m[1], j); return None if t is None else f"{t}, {S[m[2]][j]}"+(f" {m[3]}" if m[3] else "")
    if m := re.match(r"^([^:„]{2,45}): (.+)$", z):                # „Najemca: adres”
        a, b = jedno(m[1], j), jedno(m[2], j); return None if None in (a, b) else f"{a}: {b}"
    for sep in (" – ", " / "):
        if sep in z: t = [jedno(x, j) for x in z.split(sep)]; return None if None in t else sep.join(t)
    if (m := OZDOBY.match(z)) and m[2] and m[2] != z:             # „C) powiat”, „− gmina”, „Numer KRS └─┴─┘ #”: tłumaczy sam środek
        t = jedno(m[2], j); return None if t is None else m[1]+t+m[3]
    if m := re.match(r"^(.{3,}?) (\([^()]+\)|\[[^\[\]]+\])$", z):      # „Adres (jeżeli jest inny)”
        a, b = jedno(m[1], j), jedno(m[2][1:-1], j); return None if None in (a, b) else f"{a} {m[2][0]}{b}{m[2][-1]}"
    return None
def przeloz(s, j):
    t = jedno(s, j)
    if t is not None: return t
    t = [jedno(z, j) for z in ZDANIA.split(s)]; return None if None in t else " ".join(t)
def teksty():
    for f in sorted((D/"dokumenty").glob("*.json")):
        d = json.loads(f.read_text())
        for k in ("nazwa", "krotko", "kategoria", "kiedy", "gdzie", "trybOpis", "uwaga"): yield d.get(k, "")
        yield from d.get("przygotuj", [])
        for p in d["pola"]:
            for k in ("t", "o", "p", "sek"): yield p.get(k, "")
            for o in p.get("op", []): yield o.get("t", "")
    for i in json.loads((D/"indeks.json").read_text())["dokumenty"]: yield i.get("skrot", "")
    for s in json.loads((D/"sprawy.json").read_text()):
        for k, v in s.items():
            if k in ("id", "zrodlo", "online", "urzad", "sprawdzono", "dokumenty", "nieaktualna", "wydawca"): continue
            if isinstance(v, str): yield v
        yield from s.get("przygotuj", []); yield from s.get("kroki", [])+s.get("przed", [])+s.get("po", [])+s.get("problem", []); yield (s.get("email") or {}).get("opis", ""); yield (s.get("mobywatel") or {}).get("opis", "")
    for z in json.loads((D/"zmiany.json").read_text()): yield z["tytul"]; yield z["tresc"]; yield from z.get("lista", [])
def zbuduj():
    (D/"jezyki").mkdir(exist_ok=True); T = [t for t in dict.fromkeys(teksty()) if t and male(t)]; brak = []
    for j, n in enumerate(JEZYKI):
        w = {k: v[j] for k, v in S.items() if v[j].count("#") == k.count("#")}      # przykład powtórzony w nawiasie ma dwa razy więcej liczb, telefon dostaje go gotowego
        for t in T:
            x = przeloz(t, j)
            if x is None: brak += [t] if j == 0 else []
            elif LICZBA.sub("#", t) not in w: w[t] = x
        s = json.dumps(dict(sorted(w.items())), ensure_ascii=False, separators=(",", ":")); f = D/"jezyki"/f"{n}.json"
        if not f.exists() or f.read_text() != s: f.write_text(s)
    return brak
if __name__ == "__main__":
    b = zbuduj(); print("bez tłumaczenia", len(b)); [print("  ", x[:160]) for x in b[:int(sys.argv[1]) if len(sys.argv) > 1 else 25]]
