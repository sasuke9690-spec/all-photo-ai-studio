# ALL PHOTO AI STUDIO — wersja startowa

To jest **projekt Android**, a nie gotowy plik APK. Zawiera prostą aplikację startową:
- polski interfejs,
- wybór zdjęcia z pamięci telefonu,
- podgląd zdjęcia,
- zapis kopii do Galerii.

**Nie zawiera jeszcze funkcji AI** (retuszu generatywnego, zmiany ubrań/tła, masek, warstw, animacji ani generowania wideo). Do tych funkcji trzeba dodać silniki/model AI i ewentualny serwer.

## Jak uzyskać APK samym telefonem

1. Wejdź na https://github.com i zaloguj się lub utwórz konto.
2. Utwórz nowe repozytorium, np. `all-photo-ai-studio` (może być Private).
3. Rozpakuj ZIP. W repozytorium wybierz **Add file → Upload files** i wgraj zawartość folderu projektu (nie sam ZIP).
4. Zatwierdź przyciskiem **Commit changes**.
5. Otwórz zakładkę **Actions**. Workflow „Build Android APK” powinien uruchomić się automatycznie.
6. Po zakończeniu zadania otwórz jego wynik i pobierz artefakt `ALL-PHOTO-AI-STUDIO-APK`.
7. Rozpakuj pobrany ZIP na telefonie. W środku będzie `app-debug.apk`. Otwórz go i zezwól Androidowi na instalację z tej przeglądarki/menedżera plików.

Jeżeli kompilacja zakończy się błędem, otwórz log zadania w GitHub Actions i przekaż jego treść — trzeba wtedy poprawić projekt.

## Wymagania
- Android 8.0 lub nowszy (minSdk 26).
- Kompilacja w chmurze: Java 17, Gradle 8.9, Android Gradle Plugin 8.7.3, SDK 35.
