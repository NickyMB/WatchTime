# Polityka prywatności / Privacy Policy – WatchTime

**Ostatnia aktualizacja / Last updated:** 2026-12-17  
**Aplikacja / App:** WatchTime (`pl.wsb.watchtime`)

---

## Wersja polska

### 1. Zakres zbieranych danych
Aplikacja **WatchTime** nie zbiera, nie sprzedaje ani nie przekazuje danych osobowych użytkowników na własne serwery zewnętrzne. Nie zawiera reklam ani narzędzi śledzących (analytics/trackers).

Wszystkie dane wprowadzane przez użytkownika (biblioteka filmów i seriali, historia obejrzanych odcinków, statystyki, oceny, komentarze oraz wybrany nick) są przechowywane **lokalnie na urządzeniu** w bazie SQLite (Room).

### 2. Usługi zewnętrzne (TMDB API)
Aplikacja łączy się z publicznym API **The Movie Database (TMDB)** wyłącznie w celu pobierania metadanych filmów i seriali (tytułów, opisów, plakatów, listy odcinków, obsady, twórców oraz dat premier).  
*This product uses the TMDB API but is not endorsed or certified by TMDB.*

### 3. Uprawnienia systemu Android
- **Internet (`INTERNET`, `ACCESS_NETWORK_STATE`)** – pobieranie informacji o filmach i serialach z TMDB.
- **Kalendarz (`READ_CALENDAR`, `WRITE_CALENDAR`)** – opcjonalne; wykorzystywane wyłącznie wtedy, gdy użytkownik samodzielnie włączy opcję „Kalendarz systemowy” w ustawieniach aplikacji, aby zapisywać daty premier obserwowanych odcinków.
- **Powiadomienia (`POST_NOTIFICATIONS`)** – opcjonalne; wykorzystywane do wyświetlania przypomnień o nadchodzących odcinkach i premierach.

### 4. Kopie zapasowe i usuwanie danych
Użytkownik może w dowolnym momencie utworzyć lub przywrócić lokalną/chmurową kopię zapasową (JSON/CSV) za pomocą systemowego wyboru plików Androida. Odinstalowanie aplikacji lub wyczyszczenie jej danych w ustawieniach Androida powoduje trwałe usunięcie wszystkich lokalnych danych.

### 5. Kontakt
W sprawach dotyczących prywatności można skontaktować się poprzez repozytorium projektu:  
https://github.com/NickyMB/WatchTime/issues

---

## English Version

### 1. Data Collection
**WatchTime** does not collect, sell, or transmit personal user data to developer-owned servers. The app contains no ads and no third-party analytics or tracking SDKs.

All user data (tracked movies and series, watched episode history, statistics, ratings, comments, and display nickname) is stored **locally on the device** in a Room (SQLite) database.

### 2. Third-Party Services (TMDB API)
The app connects to **The Movie Database (TMDB) API** solely to retrieve movie and TV metadata (titles, synopses, posters, episode lists, cast, crew, and air dates).  
*This product uses the TMDB API but is not endorsed or certified by TMDB.*

### 3. Android Permissions
- **Internet (`INTERNET`, `ACCESS_NETWORK_STATE`)** – fetching movie and TV metadata from TMDB.
- **Calendar (`READ_CALENDAR`, `WRITE_CALENDAR`)** – optional; requested only if the user explicitly enables System Calendar sync in Settings to add upcoming premiere dates.
- **Notifications (`POST_NOTIFICATIONS`)** – optional; used to display upcoming episode and premiere reminders.

### 4. Backups & Data Deletion
Users may export or restore JSON/CSV backups using Android's Storage Access Framework. Clearing app data in Android Settings or uninstalling the app permanently removes all locally stored data.

### 5. Contact
For privacy inquiries, please open an issue at:  
https://github.com/NickyMB/WatchTime/issues
