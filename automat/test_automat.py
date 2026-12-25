"""Próba na podmienionych wzorach: automat sam przebudowuje podobny druk, a przy zupełnie innym ostrzega i potem odwołuje ostrzeżenie."""
import json, os, shutil, subprocess, sys, tempfile
from pathlib import Path
R = Path(__file__).resolve().parent.parent
def uruchom(kat, podmiana=""):
    r = subprocess.run([sys.executable, "automat/sprawdz.py", "--tylko", "pit-37,pobyt-staly"], cwd=kat, env=dict(os.environ, PODMIANA=podmiana), capture_output=True, text=True); assert r.returncode == 0, r.stderr[-800:]
    return [(z["rodzaj"], z["cel"]) for z in json.loads((kat/"dane/zmiany.json").read_text())], json.loads((kat/"dane/zmiany.json").read_text())
with tempfile.TemporaryDirectory() as k:
    k = Path(k); [shutil.copytree(R/d, k/d) for d in ("automat", "tresc", "dane")]; sys.path.insert(0, str(k/"automat")); import sprawdz as S
    # nowela PCC z września 2026: karta z kwotą 1000 zł ma dostać ostrzeżenie, karta z inną kwotą nie
    import pola; z = lambda x: (S.B.szukaj("etykieta", x) or [""])[0]; assert "pracowałeś" in z("Nazwa pracodawcy") and not z("Na podstawie ustawy o ochronie roszczeń w razie niewypłacalności pracodawcy wnoszę o pieniądze"); assert pola.czysc("einelśerkyW") == "Wykreślenie"; assert pola.czysc("Urządskarbowy,doktóregojestadresowanezeznanieSD-3 wpoz.4") == "Urząd skarbowy, do którego jest adresowane zeznanie SD-3 w poz. 4" and pola.czysc("ggeeooddeezzjjaa") == "geodezja"
    n = "w art. 9 w pkt 6 wyrazy „1000 zł” zastępuje się wyrazami „3000 zł”."; assert S.podmiany(n, "Auto za 1000 zł") == ["1000 zł → 3000 zł"] and not S.podmiany(n, "Auto za 3000 zł")
    stary = k/"pit37-30.pdf"; stary.write_bytes(S.pobierz("https://www.gov.pl/attachment/81af17b5-62d1-4d9f-a144-83c36ff6befc")); inny = k/"inny.pdf"; inny.write_bytes(S.pobierz("https://www.gov.pl/attachment/7f92212b-0623-4c71-a3a1-efe6513f08d1"))
    bylo = len(json.loads((k/"dane/zmiany.json").read_text()))
    z, pelne = uruchom(k, f"pit-37={stary};pobyt-staly={inny}"); nowe = z[:len(z)-bylo]
    assert ("zmiana", "pit-37") in nowe and ("naprawiony", "pit-37") in nowe and ("nieaktualny", "pobyt-staly") in nowe, nowe
    lista = next(x["lista"] for x in pelne if x["rodzaj"] == "zmiana" and x["cel"] == "pit-37"); assert lista; print("Co zmienił urząd (próba na PIT-37 z poprzednich lat):", *lista[:8], sep="\n - ")
    d = json.loads((k/"dane/dokumenty/pit-37.json").read_text()); print("rubryk po przebudowie:", len(d["pola"]), "wersja:", d["wersja"])
    z2, _ = uruchom(k, f"pit-37={stary};pobyt-staly={inny}"); assert z2 == z, "ta sama zmiana zgłoszona drugi raz"
    z3, _ = uruchom(k); assert z3[0][0] in ("naprawiony", "zmiana") and ("naprawiony", "pobyt-staly") in z3[:len(z3)-len(z)], z3[:4]
print("OK")
