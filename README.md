# WatchTime

Aplikacja na Androida do śledzenia obejrzanych filmów i seriali, napisana w ramach przedmiotu **Systemy urządzeń mobilnych (SUM)** (Informatyka II stopnia, WSB Merito – Chorzów, prowadzący: mgr inż. Arkadiusz Banasik).

## O aplikacji

WatchTime pozwala zapisywać postęp oglądania seriali i filmów oraz sprawdzać, ile łącznie czasu spędziło się przed ekranem. Dane o tytułach, odcinkach, obsadzie i premierach pobierane są automatycznie z bazy TMDB – po instalacji aplikacja działa od razu, bez konieczności zakładania konta czy wpisywania własnych kluczy API.

Inspiracją były aplikacje takie jak TV Time, Letterboxd i Trakt.tv.

## Co potrafi aplikacja

- **Biblioteka i postęp oglądania** – podział na seriale i filmy, filtrowanie (wszystkie, zakończone, w trakcie) oraz przełączanie widoku między listą a siatką plakatów. Karta serialu otwiera się automatycznie na sezonie, który aktualnie oglądasz.
- **Oznaczanie odcinków i całych sezonów** – pojedyncze odhaczanie odcinków albo zaznaczenie całego sezonu jednym kliknięciem (z uwzględnieniem czasu trwania każdego odcinka).
- **Szczegóły odcinka** – po kliknięciu odcinka można sprawdzić jego opis, datę emisji, ocenę, obsadę (w tym występy gościnne), reżyserię, scenariusz oraz kompozytorów muzyki.
- **Kalendarz nadchodzących premier** – podgląd przyszłych odcinków obserwowanych seriali z tygodniowym paskiem dat oraz opcjonalnym zapisywaniem premier w kalendarzu systemowym telefonu.
- **Statystyki** – przeliczanie łącznego czasu oglądania na dni, godziny i minuty, liczba obejrzanych filmów i odcinków, wykres miesięczny oraz historia ostatnich seansów.
- **Wyszukiwarka i rekomendacje** – wyszukiwanie filmów i seriali z TMDB, lista popularnych tytułów w danym tygodniu oraz propozycje dopasowane do historii oglądania.
- **Publiczne komentarze i oceny** – dodawanie ocen (1–10) i publicznych komentarzy widocznych dla innych widzów, zarówno do całego tytułu, jak i do konkretnego odcinka, z możliwością ustawienia własnego nicku i polubienia wpisów.
- **Automatyczna synchronizacja i kopia zapasowa** – postęp synchronizuje się w tle automatycznie. Dodatkowo w ustawieniach można zapisać lub przywrócić pełną kopię zapasową (JSON) z Google Drive, OneDrive lub pamięci telefonu, a także wyeksportować historię oglądania do pliku CSV.

## Technologie

- **Język:** Kotlin
- **Interfejs:** Jetpack Compose, Material 3 (ciemny motyw)
- **Architektura:** MVVM + warstwa Use Cases
- **Baza lokalna:** Room (SQLite) + `Flow` / `StateFlow`
- **Sieć i obrazy:** Retrofit 2, OkHttp, Gson, Coil
- **Asynchroniczność:** Kotlin Coroutines
- **Integracje systemowe:** Storage Access Framework (kopia w chmurze), CalendarContract (kalendarz systemowy), FileProvider (eksport CSV)

### Encje w bazie Room

- `MediaEntity` – zapisane filmy i seriale (ID z TMDB, tytuł, typ, plakat, czas trwania, liczba sezonów i odcinków, ocena).
- `WatchRecordEntity` – pojedyncze obejrzane seanse (powiązanie z tytułem, numer sezonu i odcinka, data obejrzenia, czas trwania w minutach).
- `CommentEntity` – publiczne komentarze i oceny (zarówno do całego filmu/serialu, jak i przypisane do konkretnego sezonu i odcinka).

## Uruchomienie projektu

1. Otwórz folder `WatchTime` w Android Studio (wymagane JDK 17 i Android SDK 35).
2. Podłącz telefon z włączonym debugowaniem USB albo uruchom emulator (min. Android 8.0 / API 26).
3. Uruchom konfigurację `app` (`Shift + F10`) lub zbuduj projekt z terminala:
   ```bash
   ./gradlew assembleDebug
   ```
4. Testy jednostkowe można uruchomić poleceniem:
   ```bash
   ./gradlew testDebugUnitTest
   ```

## Przypadki testowe

- **Pusta historia seansów** – licznik pokazuje `0 min`, brak wyjątków przy obliczeniach.
- **Walidacja komentarza** – `CommentEntity` odrzuca pustą treść oraz ocenę spoza zakresu `1–10`.
- **Walidacja czasu trwania** – obliczenia odrzucają ujemne wartości czasu seansu (`IllegalArgumentException`).
- **Zaznaczanie całego sezonu** – dodanie rekordów dla wszystkich odcinków sezonu od razu aktualizuje łączny czas w statystykach.
- **Eksport CSV** – wygenerowany plik zawiera nagłówki, kodowanie UTF-8 z BOM (poprawne polskie znaki w Excelu) oraz escapowanie cudzysłowów.
