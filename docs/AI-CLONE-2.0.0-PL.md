# ALL PHOTO AI STUDIO — AI CLONE 2.0.0

## Cel wydania
Nowa główna linia rozwojowa oparta na zachowanej bazie 1.8.2. Nie zastępuje istniejących modułów; rozszerza je etapami i utrzymuje kompatybilność danych użytkownika.

## Założenia produktu
- Polski interfejs jako domyślny język.
- Edytor zdjęć: korekty, kadrowanie, obrót, filtry, retusz, maski i warstwy.
- Generatywna edycja obrazów przez wymienne silniki lokalne i opcjonalne usługi zdalne.
- Lokalny asystent tekstowy z importem modeli i działaniem offline po pobraniu modelu.
- Obsługa GIF, wideo, grafiki, tekstu, projektów i eksportu.
- Biblioteka modeli, diagnostyka, kopie zapasowe i bezpieczny mechanizm aktualizacji.
- Nowa ikona smoka w stylu ciemnej zieleni i złota.

## Uczciwe granice techniczne
„Klon GPT” oznacza podobny zakres interfejsu i przepływów pracy, a nie kopię zamkniętego modelu GPT-6. Lokalne modele zależą od RAM, pamięci, formatu modelu i wydajności urządzenia. Funkcje generatywne wymagają odpowiedniego modelu lub skonfigurowanej usługi. Nie deklarować działania funkcji, dopóki testy funkcjonalne nie potwierdzą jej na urządzeniu.

## Zasady bezpieczeństwa
- Tylko dorośli i materiały, do których użytkownik ma prawa oraz zgodę.
- Blokada seksualizacji nieletnich oraz intymnych materiałów bez zgody.
- Aktualizacje podpisane, weryfikowane i możliwe do odrzucenia przy błędnej sumie.
- Diagnostyka nie może automatycznie nadpisywać danych użytkownika; kopia zapasowa przed migracją.

## Kryteria wydania
1. Gradle assembleDebug i testDebugUnitTest.
2. Gradle assembleRelease, weryfikacja podpisu i metadanych.
3. Test instalacji/aktualizacji na Android 16 / POCO X7 Pro.
4. Test wyboru, edycji, cofania, zapisu i ponownego otwarcia zdjęcia.
5. Test pobrania modelu, wznowienia, ładowania i generowania offline.
6. Testy importu/eksportu GIF i wideo.
7. Test awarii sieci, braku miejsca, błędnego modelu i przerwanej aktualizacji.
