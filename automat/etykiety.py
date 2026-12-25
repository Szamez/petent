"""Porządki w nazwach rubryk odczytanych z druków: sklejone i rozbite wyrazy, kreski do wpisywania, litery punktów, nawiasy."""
import json, re
from collections import Counter
from functools import cache
from pathlib import Path
DOK = Path(__file__).resolve().parent.parent/"dane"/"dokumenty"; SLOWO = r"[^\W\d_]+"; DUZE = "A-ZĄĆĘŁŃÓŚŹŻ"
MAC = str.maketrans("∏àç´Ê˝ê∆ƒ", "łąćęśżźĆń")      # druk z polskimi literami w starym kodowaniu z Maca
DWA = dict(l.split(" → ") for l in (DOK.parent.parent/"tresc"/"dwujezyczne.txt").read_text().splitlines()[1:])      # „Nazwisko/ Family name” → „Nazwisko”
KONCOWKA = r"(?:, (?:wiersz|rubryka|pozycja) \d+|, dalszy ciąg)*$"
MIEJSCE = re.compile(r"[└┴┘─]{2,}|_{3,}|(?:_ ){3,}|[.…]{4,}|…[.…]+")

@cache
def slowa():
    return Counter(w for f in DOK.glob("*.json") for p in json.loads(f.read_text())["pola"] for w in re.findall(SLOWO, f"{p.get('t', '')} {p.get('wz', '')}".lower()))

def sklej(t, S):
    """„w ynajem”, „pozostaj ących”: łączy tylko wtedy, gdy całość to znany wyraz, a drugi kawałek nie."""
    def f(m):
        a, b = m[1], m[2]; return a+b if S[(a+b).lower()] >= 3 and S[b.lower()]*4 < S[(a+b).lower()] and (len(a) == 1 or S[a.lower()]*4 < S[(a+b).lower()]) else m[0]
    return re.sub(rf"(?<![^\W_])({SLOWO}) ((?=[a-ząćęłńóśźż]){SLOWO})(?![^\W_])", f, re.sub(rf"(?<![^\W_])([{DUZE}]+) ([{DUZE}]+)(?![^\W_])", f, t))

def ladnie(t, S=None, mac=False):
    S = slowa() if S is None else S; s = t
    if mac: t = t.translate(MAC)
    t = re.sub(r"\(cid:\d*\)?", " ", t)
    kon = re.search(KONCOWKA, t)[0]; t = t[:len(t)-len(kon)]
    if m := MIEJSCE.search(t): t = re.sub(r"\s*\([^()]*$", "", t[:m.start()]) if re.search(r"[^\W\d_]{3}", t[:m.start()]) else MIEJSCE.sub(" ", t)
    t = re.sub(r"^((?:\d+\.\s*)?)\([PFL](?:, ?[PFL])*\) ", r"\1", re.sub(r"\s+", " ", t).strip()); t = sklej(re.sub(r"(?<!\S)N (?=ie)", "N", t), S)
    if m := re.match(r"([A-Z]) (?!(?:jeśli|gdy|jeżeli|także|w|z|nie)\b)([a-ząćęłńóśźż].*)", t): t = t if m[1] in "IOUWZ" else m[2]      # litera punktu: „B kolor oczu”
    n = re.sub(r"(?<!\S)\w{1,2}\)", "", t)
    if re.fullmatch(r"\([^()]{4,}\)", t): t = t[1:-1]
    elif n.count("(") < n.count(")") and re.search(r"[^\W\d_]{3}\)$", t): t = t[:-1]
    elif t.startswith("(") and ")" not in t: t = t[1:]
    if t+kon == s: return s
    t = t.strip(" ,;:/-–"); t = t[:1].upper()+t[1:]
    return t+kon if re.search(r"[^\W\d_]{2}", t) else s

def jeden(t):
    p, b, kon = re.fullmatch(rf"((?:(?:Pytanie|Tak|Nie): )?)(.*?)({KONCOWKA[:-1]})", t, re.S).groups(); return p+DWA.get(b, b)+kon

def dokument(d):
    mac = any("∏" in p.get("t", "") for p in d["pola"])
    for p in d["pola"]:
        for x in [p, *p.get("op", [])]:
            if isinstance(x.get("o"), str): x["o"] = DWA.get(x["o"]) or re.sub(r"(?<=ytanie: )(.+?)(?=\.?$)", lambda m: jeden(m[1]), re.sub(r"(?<!\.)\.\.$", ".", x["o"]))
            if x.get("t"): x["t"] = jeden(ladnie(jeden(x["t"]), mac=mac))
        if p.get("sek"): p["sek"] = sklej(p["sek"], slowa())
        if mac and p.get("wz"): p["wz"] = p["wz"].translate(MAC)
    return d

if __name__ == "__main__":
    S = Counter({"wynajem": 9, "brak": 9, "pozostających": 9, "imię": 9, "matki": 9, "w": 99, "kolor": 9, "adres": 9})
    for a, b in {"w ynajem pokoi": "Wynajem pokoi", "B rak kwoty": "Brak kwoty", "B kolor oczu": "Kolor oczu", "pozostaj ących w": "Pozostających w", "Numer KRS └─┴─┘ DANE": "Numer KRS", "(adres)": "Adres", "KO LOR oczu": "KOLOR oczu", "Imię matki": "Imię matki", "W okresie": "W okresie",
                 "02. (P, L) Nazwa": "02. Nazwa", "Nazwa*)": "Nazwa*)", "Załącza wnioskodawca)": "Załącza wnioskodawca", "a) powiat": "a) powiat", "Imię (imiona)": "Imię (imiona)", "____": "____", "N ieprawidłowe dane": "Nieprawidłowe dane", "Składki (od dnia ….. do …..), wiersz 2": "Składki, wiersz 2", "E) Numer (jeżeli jest)": "E) Numer (jeżeli jest)"}.items(): assert ladnie(a, S) == b, (a, ladnie(a, S))
    assert not DWA.keys() & set(DWA.values()), DWA.keys() & set(DWA.values())
    assert jeden("Nie: Tak/ yes") == "Nie: Tak" and jeden("Kobieta/ female, wiersz 3") == "Kobieta, wiersz 3" and jeden("Adres") == "Adres"
    print("OK")
