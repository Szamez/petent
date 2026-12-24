"""Adresy urzędów z Katalogu Podmiotów Publicznych (dane.gov.pl) w skróconej postaci dla aplikacji. Użycie: urzedy.py [plik.csv]"""
import collections, csv, html, sys, json, re, subprocess, tempfile
from pathlib import Path
D = Path(__file__).resolve().parent.parent/"dane"
API = "https://api.dane.gov.pl/1.4/datasets/3520/resources?per_page=2&sort=-data_date&lang=pl"
NFZ = "https://www.nfz.gov.pl/kontakt/oddzialy-nfz/"
def rodzaj(r):
    t, n = r["Typ podmiotu"].strip(), r["Nazwa podmiotu"].upper()
    if t in ("urzędy miast i gmin", "urzędy dzielnicowe m. st. Warszawy"): return "gmina"
    if t == "starostwa powiatowe": return "starostwo"
    if t == "urzędy stanu cywilnego": return "usc"
    if t.startswith("jednostki Krajowej Administracji Skarbowej") and "URZĄD SKARBOWY" in n: return "us"
    if t.startswith("jednostki Krajowej Administracji Skarbowej") and "CELNO" in n: return "celny"
    if t == "inspektoraty nadzoru budowlanego" and "POWIATOWY" in n: return "nadzor"
    if t.startswith("placówki Zakładu Ubezpieczeń"): return "zus"
    if t == "urzędy pracy" and "WOJEW" not in n: return "pup"
    if t == "sądy rejonowe": return "sad"
    if t == "urzędy wojewódzkie": return "paszporty"
    if t.startswith("zespoły do spraw orzekania"): return "orzekanie"
MALE = {"W", "WE", "I", "DO", "SPRAW", "O", "NAD", "POD", "PRZY", "Z", "ZE", "NA", "ST.", "M."}
def ladnie(n):
    """Nazwy w katalogu są kapitalikami; przywracamy zwykłą pisownię, skróty rzymskie zostają."""
    if n != n.upper(): return n
    s = [w if re.fullmatch(r"[IVX]{1,4}", w) and w != "I" or w in ("ZUS", "US", "USC") else w.lower() if i and w in MALE else re.sub(r"[^\W\d_]+", lambda m: m[0].capitalize(), w) for i, w in enumerate(n.split())]
    return " ".join(s)
def adres(www):
    """W katalogu trafiają się literówki i polskie znaki w domenie; adres, którego nie da się naprawić, pomijamy."""
    m = re.fullmatch(r"(https?://)([^/?#]+)(.*)", www)
    try: h = re.sub(r"\.{2,}", ".", m[2]).lower().encode("idna").decode()
    except (UnicodeError, TypeError): return ""
    return m[1]+h+m[3] if re.fullmatch(r"([a-z0-9-]+\.)+[a-z]{2,}(:\d+)?", h) else ""
def polozenia(out):
    """Dopisuje położenie miejscowości (GeoNames, CC BY 4.0); trzecia liczba 1 znaczy, że to tylko środek powiatu. Dokładny punkt aplikacja ustala z adresu."""
    m = json.loads((Path(__file__).parent/"miejscowosci.json").read_text())
    pow = {k.split("|")[1]: v[:2]+[1] for k, v in m.items()}             # nieznana wieś: pokazujemy powiat
    return [u[:10]+(m.get(f"{u[2]}|{u[3]}") or pow.get(u[3], [])) for u in out]
def nfz(strona, out):
    """Oddziałów i delegatur NFZ nie ma w katalogu, więc bierzemy je ze strony NFZ. Powiat i gminę podpowiadają inne urzędy z tego miasta."""
    t = html.unescape(re.sub(r"<[^>]+>", "\n", re.sub(r"(?s)<(script|style).*?</\1>", "", strona))); w = [x for x in (re.sub(r"[\s\u200b]+", " ", l).strip() for l in t.split("\n")) if x]
    gdzie, nowe, tel, www = collections.defaultdict(collections.Counter), [], "", ""
    for u in out: gdzie[u[2]][u[3], u[4]] += 1
    for a, b in zip(w, w[1:]):
        if a.endswith("Oddział Wojewódzki NFZ"): tel = www = ""
        if m := re.match(r"(?:tel|.*, tel)[^\d(]*([\d() ]{9,})", a): tel = re.sub(r"\D", "", m[1])[:9]
        if a.startswith("www.nfz"): www = "https://"+a
        m = re.fullmatch(r"(.+?) ?, (\d\d) ?- ?(\d{3}) (.+)", b)
        if not (m and re.match("Sala Obs|Delegatura|Punkt Obs", a)): continue
        assert m[4] in gdzie, f"nieznane miasto {m[4]}"
        pow, gm = gdzie[m[4]].most_common(1)[0][0]; nowe.append(["nfz", "NFZ, "+re.sub(" w siedzibie głównej", "", a), m[4], pow, gm, re.sub(r" \(.*\)", "", m[1]).replace("Ul.", "ul."), f"{m[2]}-{m[3]}", tel, www, ""])
    assert len(nowe) > 60 and len({u[7] for u in nowe}) > 10, f"podejrzanie mało placówek NFZ: {len(nowe)}"
    return nowe
def skrot(f, strona):
    csv.field_size_limit(10**9); out = []
    for r in csv.DictReader(open(f, encoding="utf-8-sig"), delimiter=";"):
        k = r["Status"] == "ACTIVE" and rodzaj(r)
        if not k: continue
        ul = " ".join(x for x in (r["Ulica siedziby"], r["Numer budynku siedziby"]+("/"+r["Numer lokalu siedziby"] if r["Numer lokalu siedziby"] else "")) if x).strip()
        www = r["Strona www"].strip().split(",")[0].split(" ")[0]; www = www if www.startswith("http") else "https://"+www if "." in www else ""; www = adres(www)
        out.append([k, ladnie(r["Nazwa podmiotu"].strip()), r["Miasto siedziby"], r["Powiat siedziby"], r["Gmina siedziby"], ul, r["Kod pocztowy siedziby"], re.sub(r"\D", "", r["Telefon"].split(",")[0])[-9:], www, r["Adres do e-doręczeń (ADE)"].split(",")[0].strip()])
    assert len(out) > 6000, "podejrzanie mało urzędów"
    out += nfz(strona, out)
    return polozenia(sorted(out, key=lambda x: (x[2], x[1])))
if __name__ == "__main__":
    f = sys.argv[1] if len(sys.argv) > 1 else None
    if not f:
        j = json.loads(subprocess.run(["curl", "-sL", "--fail", "-m", "90", API], capture_output=True, check=True).stdout); u = next(a["attributes"]["csv_download_url"] or a["attributes"]["download_url"] for a in j["data"] if "csv" in str(a["attributes"].get("format", "")).lower() or "csv" in str(a["attributes"].get("download_url", "")))
        f = tempfile.mkstemp(suffix=".csv")[1]; subprocess.run(["curl", "-sL", "--fail", "--retry", "5", "-C", "-", "-m", "600", "-o", f, u], check=True)
    o = skrot(f, subprocess.run(["curl", "-sL", "--fail", "-m", "90", NFZ], capture_output=True, check=True).stdout.decode()); (D/"urzedy.json").write_text(json.dumps(o, ensure_ascii=False, separators=(",", ":"))); print(len(o))
