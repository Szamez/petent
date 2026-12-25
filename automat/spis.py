"""Spis wszystkich druków do SPIS.md: python3 automat/spis.py"""
import collections, sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).parent)); import buduj as B
G = collections.defaultdict(list)
for f in sorted((B.T/"dokumenty").glob("*.txt")):
    h, _ = B.naglowek(f.read_text()); s = h["strona"]; z = "Wzory Petenta" if h["sposob"] == "wlasny" else "ZUS" if "zus.pl" in s else "Dziennik Ustaw" if "eli.gov.pl" in s or "api.sejm" in h.get("wzor", "") else "Ministerstwo Finansów" if "podatki.gov.pl" in s or "finanse" in s else "Inne urzędy"
    G[z].append((h["kategoria"], h.get("dzial", ""), h["nazwa"], h["krotko"], h["wersja"]))
P = [[x.strip() for x in l.split("|")] for l in (B.T/"pominiete.txt").read_text().splitlines() if l and l[0] != "#"]
o = ["# Spis druków", "", f"Razem w aplikacji: {sum(map(len, G.values()))}. Plik powstaje sam z katalogu `tresc/`.", ""]+[f"- {k}: {len(v)}" for k, v in sorted(G.items(), key=lambda x: -len(x[1]))]
for k, v in sorted(G.items(), key=lambda x: -len(x[1])): o += ["", f"## {k}", "", "| Dział | Druk | Do czego | Wersja |", "|---|---|---|---|"]+[f"| {a}{' › '+b if b else ''} | {n} | {t} | {w} |" for a, b, n, t, w in sorted(v)]
o += ["", "## Czego nie ma i dlaczego", "", "| Urząd | Druk | Powód |", "|---|---|---|"]+[f"| {a} | {b} | {c} |" for a, b, c in P]
(B.T.parent/"SPIS.md").write_text("\n".join(o)+"\n"); print(o[2])
