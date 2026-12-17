<p align="center">
  <img src="logo.png" alt="WatchTime Logo" width="128" />
</p>

# WatchTime — TV Time Alternative

> **Darmowa, otwarta alternatywa dla TV Time (TV Time alternative)** na system Android.

Aplikacja na Androida do śledzenia obejrzanych filmów i seriali, wykonana na przedmiot **Systemy urządzeń mobilnych (SUM)** (Informatyka II stopnia, WSB Merito – Chorzów, prowadzący: mgr inż. Arkadiusz Banasik).

## Pobierz aplikację (Android APK)

- **Bezpośrednie pobranie najnowszej wersji:** [Pobierz WatchTime.apk](https://github.com/NickyMB/WatchTime/releases/latest/download/WatchTime.apk)
- **Wszystkie wydania:** [GitHub Releases](https://github.com/NickyMB/WatchTime/releases)

Pełny opis architektury, modelu danych, przypadków użycia i testów znajduje się również w pliku [DOKUMENTACJA.md](DOKUMENTACJA.md).

## Cel projektu

WatchTime służy do rejestrowania obejrzanych seansów, automatycznego sumowania czasu spędzonego przed ekranem oraz dodawania ocen i komentarzy do filmów, seriali i konkretnych odcinków. Dane o tytułach, odcinkach, obsadzie i premierach pobierane są automatycznie z API TMDB – aplikacja działa zaraz po instalacji, bez ręcznego podawania kluczy API.

Inspiracją funkcjonalną były serwisy TV Time, Letterboxd i Trakt.tv.

## Środowisko i technologie

- **Język:** Kotlin 2.0.20 (JVM 17)
- **Android SDK:** `compileSdk = 35`, `targetSdk = 35`, `minSdk = 26` (Android 8.0+)
- **Interfejs:** Jetpack Compose + Material 3 (ciemny motyw), Navigation Compose
- **Architektura:** MVVM + warstwa Use Cases (`domain/usecase`)
- **Baza danych:** Room 2.6.1 (SQLite) + `Flow` / `StateFlow`
- **Sieć i obrazy:** Retrofit 2, OkHttp, Gson, Coil
- **Integracje systemowe:** Share Intent (`ACTION_SEND`), Storage Access Framework (kopia JSON), `CalendarContract` (kalendarz systemowy), `FileProvider` (eksport CSV)

## Główne funkcje

- **Biblioteka (Moje Seriale / Moje Filmy)** – filtrowanie (wszystkie, zakończone, w trakcie), przełączanie lista/siatka, paski postępu, karuzela rekomendacji.
- **Karta tytułu i odcinków** – automatyczne otwieranie na aktualnie oglądanym sezonie, oznaczanie pojedynczych odcinków lub całego sezonu jednym przyciskiem, dynamiczna średnia ocen użytkowników.
- **Szczegóły odcinka** – opis, data emisji, ocena, obsada i występy gościnne, reżyseria, scenariusz, kompozytorzy muzyki oraz publiczne komentarze do odcinka.
- **Kalendarz premier** – tygodniowy pasek dat, grupowanie nadchodzących emisji i opcjonalny zapis w kalendarzu systemowym telefonu.
- **Statystyki** – łączny czas oglądania, podział na filmy i odcinki, wykres miesięczny, ostatnia aktywność oraz przycisk udostępniania wyniku (`Share Intent`).
- **Automatyczna synchronizacja i kopia zapasowa** – zapis kopii w tle, ręczny zapis/odczyt pliku JSON (Google Drive / OneDrive / telefon) oraz eksport do CSV.

## Przypadki użycia (skrót)

1. **Rejestracja seansu** – użytkownik otwiera serial lub film, zaznacza odcinek (albo cały sezon / film), a baza Room zapisuje `WatchRecordEntity` i automatycznie przelicza statystyki.
2. **Wyświetlenie i udostępnienie sumarycznego czasu** – ekran Statystyki pobiera strumień `Flow` z bazy, przelicza minuty na dni, godziny i minuty oraz pozwala wysłać wynik przez systemowy `Share Intent`.
3. **Dodanie publicznej recenzji i oceny** – użytkownik wpisuje nick, ustawia ocenę `1–10` i publikuje komentarz pod tytułem lub odcinkiem; średnia ocen przelicza się automatycznie.
4. **Filtrowanie biblioteki i podgląd szczegółów** – przełączanie między serialami i filmami, filtrowanie statusu (`Wszystkie`, `Zakończone`, `W trakcie`) oraz przejście do ekranu szczegółów z przekazaniem `mediaId`.
5. **Usunięcie / odznaczenie wpisu** – ponowne kliknięcie obejrzanego odcinka, sezonu lub filmu usuwa odpowiadający rekord `WatchRecordEntity` i natychmiast zmniejsza licznik czasu.

## Przejścia między ekranami

```text
[Dolny pasek nawigacji w MainActivity]
 ├── Główna (HomeScreen) ──────────────┐
 ├── Szukaj (SearchScreen) ────────────┼──> Szczegóły (media_details/{mediaId}/{mediaType})
 ├── Nadchodzące (UpcomingScreen) ─────┘        └──> Arkusz odcinka (EpisodeDetailsBottomSheet)
 ├── Statystyki (StatsScreen) ──> Share Intent (udostępnienie wyniku)
 └── Ustawienia (SettingsScreen) ──> SAF (Zapisz / Przywróć JSON), Eksport CSV, Kalendarz
```

## Zasady konwersji czasu i obsługi braku ocen

- **Konwersja czasu (`WatchStats.formatMinutes`)**:
  - `dni = totalMinutes / 1440`
  - `godziny = (totalMinutes % 1440) / 60`
  - `minuty = totalMinutes % 60`
  - Wartość `0` wyświetlana jest jako `0 min`. Ujemny czas trwania zgłasza `IllegalArgumentException`.
- **Brak ocen użytkowników**:
  - Gdy tytuł nie ma jeszcze lokalnych ocen, średnia przyjmuje wartość `null`, a interfejs wyświetla komunikat `Ocena użytkowników: brak ocen` (bez dzielenia przez zero i bez sztucznego zera).

## Wybór bazy Room i tryb offline

Wybrano lokalną bazę **Room (SQLite)** zamiast wymaganego zewnętrznego backendu, ponieważ aplikacja do śledzenia seansów musi działać niezawodnie również bez zasięgu (np. w podróży). Wszystkie zapisy (obejrzane odcinki, biblioteka, komentarze, statystyki) działają w pełni offline. Po odzyskaniu dostępu do sieci aplikacja automatycznie dociąga plakaty, szczegóły odcinków, obsadę, rekomendacje i nadchodzące premiery z TMDB.

## Pierwsze uruchomienie

Aplikacja startuje **na czysto** – bez predefiniowanych danych testowych w bibliotece (`0 min` w statystykach). Użytkownik od razu wyszukuje i dodaje własne filmy oraz seriale z bazy TMDB w zakładce **Szukaj** lub przywraca wcześniej zapisaną kopię zapasową JSON w **Ustawieniach**.

## Instrukcja uruchomienia

1. Otwórz folder `WatchTime` w Android Studio (JDK 17, Android SDK 35).
2. Podłącz telefon z włączonym debugowaniem USB albo uruchom emulator (min. API 26).
3. Zbuduj i uruchom aplikację przyciskiem **Run (`Shift + F10`)** lub z terminala:
   ```bash
   ./gradlew assembleDebug
   ```
4. Uruchom testy jednostkowe:
   ```bash
   ./gradlew testDebugUnitTest
   ```

## Znane ograniczenia

- Publiczne komentarze zapisywane są lokalnie w bazie Room i synchronizowane w kopii JSON; współdzielenie w czasie rzeczywistym między wieloma urządzeniami wymagałoby podpięcia własnego serwera (np. Firebase Firestore lub REST API).
- W trybie całkowicie offline nowe wyszukiwania w TMDB oraz ładowanie niepobranych jeszcze plakatów nie są dostępne (działają wyłącznie dane zapisane lokalnie).
- Część starszych lub bardzo nowych odcinków w TMDB nie ma pełnego polskiego opisu – aplikacja automatycznie pobiera wtedy opis w języku angielskim.

## Źródła

- Dokumentacja Android Developers (Jetpack Compose, Room, Navigation, CalendarContract, Storage Access Framework): https://developer.android.com/
- The Movie Database (TMDB) API v3: https://developer.themoviedb.org/reference/intro/getting-started
- Retrofit & OkHttp: https://square.github.io/retrofit/
- Coil for Jetpack Compose: https://coil-kt.github.io/coil/compose/
