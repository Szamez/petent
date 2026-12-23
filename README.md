# Petent

Nieoficjalna aplikacja na Androida: urzędowe formularze z klikalnymi rubrykami oraz przewodnik po sprawach urzędowych. Nie jest powiązana z żadnym urzędem.

- `app/` – aplikacja (Kotlin, Jetpack Compose). Budowanie: `./gradlew :app:assembleDebug`, testy: `./gradlew :app:testDebugUnitTest`.
- `docs/` – wersja w przeglądarce, m.in. na iPhone'a (czysty JavaScript, GitHub Pages). Te same dane i tłumaczenia. Próba: `python automat/proba_strony.py`.
- `tresc/` – objaśnienia rubryk i karty spraw pisane ręcznie.
- `automat/` – sprawdza źródła, przebudowuje dokumenty po zmianie wzoru i dopisuje komunikaty. Próba: `python automat/test_automat.py`.
- `dane/` – wynik automatu; stąd aplikacja pobiera aktualizacje. Nie edytuj ręcznie.

Automat działa dwa razy dziennie w GitHub Actions. Gdy naraz zmieni się ponad 20% źródeł, niczego nie publikuje i kończy się błędem.

Źródła: gov.pl, podatki.gov.pl, zus.pl, biznes.gov.pl, Dziennik Ustaw (api.sejm.gov.pl), dane.gov.pl. Czcionka Barlow: licencja OFL 1.1. Mapa w przeglądarce: MapLibre GL JS, licencja BSD.
