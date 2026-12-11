# WatchTime - Aplikacja Mobilna Android

Projekt realizowany w ramach przedmiotu **Systemy urządzeń mobilnych (SUM)**  
**Kierunek:** Informatyka II stopnia, WSB Merito – Chorzów  
**Prowadzący:** mgr inż. Arkadiusz Banasik  

---

## 📱 O Projekcie

**WatchTime** to zaawansowana aplikacja mobilna na platformę Android służąca do rejestrowania i analizy konsumpcji multimediów (filmów i seriali). Aplikacja precyzyjnie zlicza łączny czas spędzony przed ekranem, umożliwia grupowe oznaczanie całych sezonów, dostarcza inteligentne propozycje z bazy **The Movie Database (TMDB)** na podstawie historii seansów, pozwala wymieniać opinie ze społecznością oraz integruje synchronizację z kontem Google i eksport danych do pliku CSV.

Inspiracją funkcjonalną projektu są serwisy takie jak *TV Time*, *Letterboxd* oraz *Trakt.tv*.

---

## 🌟 Główne Funkcjonalności

1. **Precyzyjny Licznik Czasu Oglądania (WatchTime Counter):**
   - Dynamiczne przeliczanie sumy minut na format `X dni Y godz. Z min` (np. *"3 dni 14 godz. 20 min"*).
   - Rozbicie statystyk na filmy vs seriale oraz zliczanie obejrzanych odcinków i filmów.
2. **Grupowe Zaznaczanie Całego Sezonu:**
   - Możliwość oznaczenia całego sezonu jako obejrzanego jednym kliknięciem. Aplikacja automatycznie dodaje rekordy dla wszystkich odcinków danego sezonu z uwzględnieniem ich indywidualnych czasów trwania.
   - Możliwość odznaczenia sezonu lub zaznaczania pojedynczych odcinków.
3. **Integracja z The Movie Database (TMDB API):**
   - Wyszukiwarka filmów i seriali na żywo (`search/multi`).
   - Szczegółowe metadane (plakaty, opisy, czas trwania, ocena, liczba sezonów i odcinków).
4. **Inteligentny System Rekomendacji:**
   - Generowanie propozycji "Dla Ciebie na bazie Twoich seansów" w oparciu o wcześniej obejrzane tytuły oraz najpopularniejsze trendy tygodnia.
5. **Komentarze i Opinie:**
   - Dodawanie własnych recenzji i ocen w skali 1–10 (z walidacją braku pustej treści).
   - Przeglądanie opinii innych użytkowników oraz oficjalnych recenzji pobieranych z TMDB.
6. **Śledzenie Nadchodzących Odcinków:**
   - Kalendarz premier z informacją o nadchodzących datach emisji odcinków seriali.
7. **Eksport do Pliku CSV:**
   - Generowanie pliku CSV zgodnego ze standardem RFC 4180 (z UTF-8 BOM dla MS Excel i Arkuszy Google).
   - Natychmiastowe udostępnianie pliku przez Android Share Sheet (`ACTION_SEND`).
8. **Synchronizacja z Kontem Google:**
   - Autoryzacja użytkownika kontem Google.
   - Dwukierunkowa synchronizacja kopii zapasowej w chmurze (Cloud Sync) dla pełnego bezpieczeństwa danych offline i po reinstalacji.

---

## 🏗️ Architektura i Stack Technologiczny

- **Język:** Kotlin
- **UI:** Jetpack Compose + Material 3 (deklaratywny interfejs użytkownika z kinowym ciemnym motywem)
- **Architektura:** MVVM (Model-View-ViewModel) + Clean Architecture (Use Cases)
- **Lokalna Baza Danych:** Room (SQLite) z reaktywnymi strumieniami `Flow`
- **Sieć:** Retrofit 2 + OkHttp 3 + Gson
- **Ładowanie Obrazów:** Coil Compose (plakaty i kadry z TMDB)
- **Asynchroniczność:** Kotlin Coroutines & StateFlow
- **Bezpieczeństwo & Chmura:** Google Credential Manager & FileProvider

### Struktura Bazy Danych (Encje Room):
- `MediaEntity` – Metadane filmu lub serialu (id TMDB, tytuł, typ, plakat, czas trwania, liczba sezonów, ocena).
- `WatchRecordEntity` – Pojedynczy seans (id, mediaId, numer sezonu, numer odcinka, znacznik czasu, czas trwania).
- `CommentEntity` – Recenzja (id, mediaId, autor, treść, ocena 1–10, znacznik czasu, flaga synchronizacji).

---

## 🚀 Instrukcja Uruchomienia w Android Studio

1. **Otwórz projekt:**
   - Uruchom **Android Studio**.
   - Wybierz **Open** i wskaż folder `WatchTime` (`c:\Users\mikol\OneDrive\WSB\Magister\Sem1\Systemy urządzeń mobilnych\WatchTime`).
2. **Klucz API TMDB (Opcjonalnie):**
   - Domyślnie aplikacja posiada wbudowane dane demonstracyjne (4 seriale i 2 filmy) oraz działa offline.
   - Aby korzystać z pełnego API TMDB na żywo, uzyskaj darmowy klucz na stronie [themoviedb.org](https://www.themoviedb.org/settings/api).
   - Możesz wkleić klucz bezpośrednio w aplikacji w zakładce **Profil & Sync -> Klucz API TMDB** lub w pliku `app/build.gradle.kts`.
3. **Uruchomienie:**
   - Podłącz telefon z Androidem (debugowanie USB) lub uruchom emulator (np. Pixel 8, Android 14/15 / API 34-35).
   - Kliknij zielony przycisk **Run ('app')** lub naciśnij `Shift + F10`.
4. **Uruchomienie Testów Jednostkowych:**
   - W terminalu projektu: `./gradlew test` lub kliknij prawym przyciskiem myszy na folderze `app/src/test` i wybierz **Run Tests**.

---

## 🧪 Scenariusze Testowe (Zgodnie z Instrukcją Lab)

1. **Pusta lista seansów:** Dashboard wyświetla `0 min`, a aplikacja nie rzuca błędów.
2. **Odrzucenie pustego komentarza:** Encja `CommentEntity` wymusza `content.isNotBlank()`.
3. **Odrzucenie ujemnego czasu trwania:** Encja `WatchRecordEntity` wymusza `durationMinutes >= 0`.
4. **Zaznaczenie całego sezonu:** Kliknięcie przycisku "Zaznacz cały Sezon 1 jako obejrzany" automatycznie wstawia wszystkie odcinki sezonu i natychmiast powiększa licznik WatchTime na Dashboardzie.
5. **Eksport CSV:** Kliknięcie przycisku generuje plik z nagłówkami i polskimi znakami, otwierając okno udostępniania systemowego.
