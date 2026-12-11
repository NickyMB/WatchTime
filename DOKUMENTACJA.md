# Dokumentacja projektu WatchTime

**Przedmiot:** Systemy urządzeń mobilnych (SUM), Informatyka II stopnia, 2026/2027  
**Uczelnia:** WSB Merito – Chorzów  
**Prowadzący:** mgr inż. Arkadiusz Banasik  

---

## 1. Opis i zakres projektu

WatchTime to natywna aplikacja na system Android (Kotlin + Jetpack Compose) służąca do rejestrowania obejrzanych filmów i seriali, obliczania sumarycznego czasu oglądania, przeglądania kalendarza premier oraz dodawania ocen i komentarzy do tytułów i konkretnych odcinków.

Projekt powstał w oparciu o założenia z instrukcji laboratoryjnej (*Wprowadzenie do projektu aplikacji WatchTime*). Rdzeń aplikacji opiera się na lokalnej bazie danych Room i własnym modelu domenowym, a jako rozszerzenie zintegrowano API The Movie Database (TMDB), eksport CSV, kopię zapasową JSON (SAF) oraz zapis premier w kalendarzu systemowym Androida.

---

## 2. Architektura aplikacji

Projekt podzielono na trzy główne warstwy w pakiecie `pl.wsb.watchtime`:

- **`data`** – źródła danych:
  - `data/local` – baza Room (`AppDatabase`), encje (`MediaEntity`, `WatchRecordEntity`, `CommentEntity`) oraz interfejsy DAO (`MediaDao`, `WatchRecordDao`, `CommentDao`).
  - `data/remote` – komunikacja z TMDB API (`TmdbApiService`, `TmdbClient`, `TmdbModels`).
  - `data/sync` – automatyczna synchronizacja i kopia JSON (`GoogleSyncManager`) oraz integracja z kalendarzem Androida (`SystemCalendarHelper`).
  - `data/export` – generator plików CSV zgodny z RFC 4180 z UTF-8 BOM (`CsvExporter`).
- **`domain`** – logika biznesowa niezależna od widoków:
  - `domain/model` – modele prezentacyjne i domenowe (`WatchStats`, `MediaProgressItem`, `UpcomingGroup`, `EpisodeDetailsUiState`, `CombinedComment`).
  - `domain/usecase` – przypadki użycia (`CalculateWatchTimeUseCase`, `MarkSeasonWatchedUseCase`, `RecommendationEngineUseCase`, `ExportCsvUseCase`).
- **`ui`** – warstwa prezentacji w Jetpack Compose:
  - `ui/viewmodel/WatchTimeViewModel.kt` – zarządzanie stanem przez `StateFlow`, obsługa zdarzeń i automatyczna synchronizacja w tle.
  - `ui/navigation` – graf nawigacji (`WatchTimeNavGraph`, `Screen`) z przekazywaniem argumentów `mediaId` i `mediaType`.
  - `ui/screens` – ekrany: `HomeScreen`, `SearchScreen`, `UpcomingScreen`, `StatsScreen`, `SettingsScreen`, `MediaDetailsScreen` (wraz z `EpisodeDetailsBottomSheet`).

### Cykl życia i zachowanie stanu

- Dane aplikacji przechowywane są w `WatchTimeViewModel` oraz w bazie Room, dzięki czemu przetrwają obrót ekranu oraz ponowne uruchomienie aplikacji.
- Identyfikator otwartej pozycji (`mediaId` oraz `mediaType`) przekazywany jest w trasie nawigacji `media_details/{mediaId}/{mediaType}`.
- Pola formularza dodawania komentarza (treść opinii, wybrana ocena na suwaku, publiczny nick) korzystają z `rememberSaveable`, więc obrót urządzenia nie powoduje utraty wpisywanych danych.

---

## 3. Model danych (Room)

Baza `watchtime_database` (wersja 5) zawiera trzy tabele:

1. **`media_items` (`MediaEntity`)**
   - `id` (PK, ID z TMDB), `title`, `mediaType` (`"movie"` lub `"tv"`), `posterPath`, `backdropPath`, `overview`, `releaseDate`, `runtimeMinutes`, `numberOfSeasons`, `numberOfEpisodes`, `genres`, `voteAverage`, `inLibrary`.
2. **`watch_records` (`WatchRecordEntity`)**
   - `id` (PK, autoincrement), `mediaId` (FK -> `media_items.id`, `CASCADE`), `seasonNumber` (`0` dla filmu), `episodeNumber` (`0` dla filmu), `episodeTitle`, `watchedAt` (timestamp), `durationMinutes`.
3. **`comments` (`CommentEntity`)**
   - `id` (PK, autoincrement), `mediaId` (FK -> `media_items.id`, `CASCADE`), `seasonNumber`, `episodeNumber` (`0/0` dla opinii o całym tytule), `author`, `content`, `rating` (`1..10`), `createdAt`, `isPublic`, `likesCount`, `isSyncedToGoogle`.
   - Konstruktor wymusza walidację: `content.isNotBlank()` oraz `rating in 1..10`.

---

## 4. Przypadki użycia

| ID | Przypadek użycia | Aktor | Przebieg główny | Rezultat |
|----|------------------|-------|-----------------|----------|
| UC-1 | Rejestracja seansu (odcinek / cały sezon / film) | Użytkownik | Otwiera kartę tytułu, zaznacza checkbox odcinka, przycisk całego sezonu albo przycisk filmu. | Zapis rekordów w `watch_records`, aktualizacja paska postępu, statystyk i automatyczna synchronizacja. |
| UC-2 | Wyświetlenie i udostępnienie statystyk | Użytkownik | Przechodzi do zakładki `Statystyki`, przegląda licznik czasu, wykres miesięczny i klika ikonę udostępniania. | Dynamiczne obliczenie sumy z bazy Room oraz otwarcie systemowego `Share Intent` z podsumowaniem. |
| UC-3 | Dodanie publicznej recenzji i oceny | Użytkownik | Na karcie tytułu lub w szczegółach odcinka podaje nick, wybiera ocenę `1–10`, wpisuje treść i klika publikację. | Walidacja danych, zapis w `comments`, przeliczenie średniej ocen użytkowników i wyświetlenie wpisu z możliwością polubienia. |
| UC-4 | Filtrowanie biblioteki i wyszukiwanie | Użytkownik | Przełącza zakładkę `Moje Seriale` / `Moje Filmy`, wybiera filtr (`Wszystkie`, `Zakończone`, `W trakcie`) lub wpisuje frazę w `Szukaj`. | Filtrowanie lokalnej listy lub pobranie wyników z TMDB `search/multi` i przejście do `media_details/{mediaId}/{mediaType}`. |
| UC-5 | Usunięcie / odznaczenie obejrzanego wpisu | Użytkownik | Odznacza wcześniej zaznaczony odcinek, cały sezon albo film. | Usunięcie wpisów z `watch_records`, natychmiastowe zmniejszenie licznika czasu oglądania i aktualizacja postępu. |

---

## 5. Schemat przejść między ekranami

```text
                       ┌─────────────────────────────┐
                       │         MainActivity        │
                       │    (WatchTimeNavGraph)      │
                       └──────────────┬──────────────┘
                                      │
       ┌──────────────┬───────────────┼───────────────┬──────────────┐
       ▼              ▼               ▼               ▼              ▼
  [Główna]        [Szukaj]      [Nadchodzące]   [Statystyki]   [Ustawienia]
  HomeScreen     SearchScreen   UpcomingScreen   StatsScreen   SettingsScreen
       │              │               │               │              │
       └──────────────┴───────────────┘               │              ├──> SAF Zapisz/Przywróć JSON
                      │                               │              ├──> Eksport CSV (Share Intent)
                      ▼                               ▼              └──> Kalendarz systemowy
      [media_details/{mediaId}/{mediaType}]      Share Intent
              MediaDetailsScreen              (wynik czasowy)
                      │
                      ▼ (kliknięcie odcinka)
          EpisodeDetailsBottomSheet
     (obsada, muzyka, twórcy, komentarze)
```

---

## 6. Zasady obliczeń i zachowanie w przypadkach brzegowych

### Konwersja i formatowanie czasu
Funkcja `WatchStats.formatMinutes(totalMin: Int)` przelicza sumę minut w następujący sposób:
- `totalMin <= 0` -> zwraca `"0 min"`.
- `days = totalMin / (24 * 60)` -> jeśli `> 0`, dodaje `"$days dni"`.
- `hours = (totalMin % (24 * 60)) / 60` -> jeśli `> 0`, dodaje `"$hours godz."`.
- `minutes = totalMin % 60` -> jeśli `> 0` lub wynik jest pusty, dodaje `"$minutes min"`.
- Przykład: `5180 min` -> `"3 dni 14 godz. 20 min"`.
- Próba przekazania ujemnej długości seansu do `CalculateWatchTimeUseCase.calculateFromRecords` kończy się wyjątkiem `IllegalArgumentException`.

### Zachowanie przy braku ocen
- Średnia ocen użytkowników obliczana jest wyłącznie z zarejestrowanych komentarzy użytkowników dla danego `mediaId`.
- Jeśli lista ocen jest pusta, `userAverageRating` ma wartość `null`, a ekran szczegółów wyświetla tekst `Ocena użytkowników: brak ocen` zamiast wartości liczbowej.

### Uzasadnienie wyboru Room i tryb offline
- **Dlaczego Room:** aplikacja ma działać szybko i bez konieczności stałego połączenia z internetem. Room zapewnia typowane zapytania SQL weryfikowane w czasie kompilacji oraz reaktywne aktualizacje UI przez `Flow`.
- **Zachowanie offline:**
  - przeglądanie biblioteki, oznaczanie obejrzanych odcinków/filmów, przeliczanie statystyk, dodawanie komentarzy oraz zapis/odczyt kopii lokalnej działają w pełni bez sieci,
  - przy braku internetu zapytania do TMDB są bezpiecznie przechwytywane, a aplikacja korzysta z danych zapisanych lokalnie lub list zapasowych (fallback).

---

## 7. Dane testowe i weryfikacja

### Dane startowe (`AppDatabase`)
- **4 seriale** o różnej liczbie i długości odcinków:
  1. *The Simpsons* – 38 sezonów, 801 odcinków, 23 min/odc.
  2. *Solar Opposites* – 5 sezonów, 59 odcinków, 22 min/odc.
  3. *Rick and Morty* – 7 sezonów, 91 odcinków, 22 min/odc.
  4. *Breaking Bad* – 5 sezonów, 62 odcinki, 47 min/odc.
- **2 filmy bez recenzji**:
  1. *Incepcja* – 148 min.
  2. *Interstellar* – 169 min.

### Testy jednostkowe (`app/src/test/java/pl/wsb/watchtime/`)
- `WatchTimeCalculationTest`:
  - dokładność formatowania `5180 min` -> `"3 dni 14 godz. 20 min"`,
  - obsługa pustej listy (`0 min`),
  - formatowanie godzin i minut bez dni (`145 min` -> `"2 godz. 25 min"`),
  - rozdział minut i liczby pozycji na filmy oraz seriale,
  - odrzucenie ujemnego czasu trwania (`IllegalArgumentException`),
  - odrzucenie pustego komentarza oraz oceny spoza zakresu `1–10` w `CommentEntity`.
- `CsvExportTest`:
  - poprawność nagłówków, UTF-8 BOM oraz escapowania cudzysłowów zgodnie z RFC 4180.

---

## 8. Znane ograniczenia i źródła

### Ograniczenia
- Komentarze użytkowników zapisywane są lokalnie w Room i w pliku kopii zapasowej JSON; synchronizacja komentarzy między różnymi użytkownikami w czasie rzeczywistym wymagałaby zewnętrznego serwera bazodanowego.
- W trybie offline wyszukiwarka TMDB nie zwróci nowych tytułów spoza lokalnej bazy.
- Integracja z kalendarzem systemowym wymaga przyznania przez użytkownika uprawnień `READ_CALENDAR` i `WRITE_CALENDAR`.

### Źródła
- Android Developers Documentation: https://developer.android.com/docs
- Jetpack Compose & Navigation: https://developer.android.com/jetpack/compose
- Room Persistence Library: https://developer.android.com/training/data-storage/room
- TMDB API v3 Documentation: https://developer.themoviedb.org/reference/intro/getting-started
- Retrofit 2: https://square.github.io/retrofit/
- Coil Image Loading: https://coil-kt.github.io/coil/
