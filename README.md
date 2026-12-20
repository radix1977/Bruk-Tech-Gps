# Bruk-Tech GPS – Android + GitHub Actions

Aplikacja do segregowania lokalnych zdjęć budowy według GPS i daty wykonania. Nie wymaga konta w aplikacji ani dostępu do internetu. Nie wysyła zdjęć na serwer. Domyślne parametry: Gniezno, ul. Roosevelta 118 (pinezka 52.5402222222, 17.629750), promień 250 m, od 2026-06-01 do dziś. Wszystkie parametry można zmieniać.

## Kompilacja APK

1. Otwórz zakładkę Actions. Workflow „Buduj APK Bruk-Tech GPS” uruchamia się po zatwierdzeniu zmian na main lub master. Możesz również wybrać Run workflow.
2. Po pomyślnym zakończeniu otwórz szczegóły przebiegu. W sekcji Artifacts pobierz Bruk-Tech-GPS-APK. Archiwum zawiera Bruk-Tech-GPS.apk i SHA256.txt. Artefakt jest dostępny przez 30 dni.
3. Rozpakuj ZIP w Files by Google i otwórz APK. Jeśli Android poprosi o zezwolenie na instalację z tego źródła, zezwól tylko używanej aplikacji. Nie wyłączaj Play Protect.

## Używanie aplikacji

- Sprawdź współrzędne, promień i daty. Pusta data końcowa oznacza dzień bieżący.
- Kliknij Skanuj zdjęcia. Przyznaj dostęp do wszystkich zdjęć oraz metadanych lokalizacji. Wersja 1.1 najpierw filtruje DATE_TAKEN w MediaStore (z jednodniowym buforem UTC po obu stronach), włącza daty puste i niedodatnie, a następnie sprawdza dokładny zakres EXIF. Jeśli indeks zawiera błędną datę poza buforem, wybierz Pełne skanowanie.
- Pasek postępu pokazuje procent i liczbę kandydatów, nie całej galerii. Anuluj skanowanie odrzuca częściowy wynik. Parametry i tryb są zapamiętywane lokalnie.
- Wyniki są uporządkowane według daty i godziny od najstarszych, z odległością od pinezki w metrach. Lista wyświetla do 1000 pozycji, eksport obejmuje wszystkie znalezione zdjęcia.
- Kliknij Zapisz ZIP według dat albo Kopiuj wyniki do folderów według dat. Wybierz lokalny folder. Podfoldery mają nazwy RRRR-MM-DD, a pliki zawierają numer kolejny, godzinę i oryginalną nazwę.
- Oryginały nie są usuwane, przenoszone ani rekompresowane. Potrzebne jest wolne miejsce na kopie. Wybierz pamięć telefonu zamiast dostawcy chmurowego.
- Skanowanie obejmuje obrazy indeksowane przez Android MediaStore, nie zdjęcia wyłącznie w chmurze ani filmy. GPS jest odczytywany z EXIF, data z EXIF lub DATE_TAKEN. Brak GPS, daty i błędy są raportowane.
- Podczas skanowania i eksportu pozostaw aplikację otwartą. Zmiana parametrów wymaga ponownego skanowania.

## Aktualizacje

Workflow domyślnie tworzy APK debug podpisany kluczem wygenerowanym na serwerze. Klucz z wersji 1.0 nie był zachowany, więc aktualizacja może wymagać odinstalowania aplikacji (nie zdjęć). Dla kolejnych kompilacji można ustawić sekret BRUKTECH_DEBUG_KEYSTORE_B64 w Settings → Secrets and variables → Actions. Ma zawierać Base64 prywatnego debug.keystore (alias androiddebugkey, hasło android). Zachowaj klucz prywatnie i nie umieszczaj go w repozytorium. Użycie nowego klucza po raz pierwszy wymaga ponownej instalacji, ale następne kompilacje z tym samym kluczem pozwolą aktualizować aplikację.

## Kompilacja lokalna

AGP 8.7.3, Gradle 8.9, JDK 17 i Android SDK 35. Polecenie: gradle :app:assembleDebug. Wynik: app/build/outputs/apk/debug/app-debug.apk.

Testy logiki: bash tests/run.sh. Pierwsza kompilacja i test na telefonie są wymagane. GitHub otrzymuje tylko kod aplikacji, nie zdjęcia.
