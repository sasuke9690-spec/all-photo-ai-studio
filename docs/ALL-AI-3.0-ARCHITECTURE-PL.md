# ALL PHOTO AI STUDIO 3.0.0 — architektura przebudowy

## Cel
Nowa, polskojęzyczna aplikacja Android typu local-first: asystent konwersacyjny i studio multimedialne. Projekt nie jest kopią kodu ani wag GPT-6. Korzysta z legalnie dystrybuowanych modeli open-weight i jawnie pokazuje, które funkcje działają lokalnie, a które wymagają usługi zewnętrznej.

## Zasady wydania
- Nie deklarować funkcji jako gotowej, jeśli nie ma implementacji i testu.
- Brak obowiązkowej subskrypcji. Modele lokalne są bezpłatne w użyciu, ale wymagają pobrania i miejsca na dysku; usługi chmurowe mogą naliczać opłaty.
- Działać offline w zakresie pobranych modeli i lokalnych narzędzi.
- Nie obiecywać nieograniczonej jakości, szybkości ani pamięci; zależą od modelu, pamięci RAM, temperatury i pamięci urządzenia.
- Zabezpieczenia: brak seksualizacji osób nieletnich, brak tworzenia/rozpowszechniania intymnych materiałów bez zgody, ochrona prywatności i plików użytkownika.

## Moduły docelowe
1. **Asystent** — wymienny runtime lokalnych modeli językowych, pobieranie z weryfikacją SHA-256, streaming odpowiedzi, historia rozmów w Room, eksport/import, kontekst i ustawienia modelu.
2. **Studio zdjęć** — import bez nadmiarowych uprawnień, podgląd, kadrowanie, obrót, korekcja ekspozycji/koloru, maski i warstwy, cofanie/ponawianie, niedestrukcyjny projekt, eksport PNG/JPEG/WebP.
3. **AI zdjęć** — osobny interfejs do segmentacji, inpaintingu, outpaintingu, transferu stylu i generowania. Każda operacja ma pokazywać wymagany model, rozmiar pobrania i kompatybilność urządzenia. Nie zastępować generatywnej edycji prostym filtrem.
4. **Media** — konwersja i podstawowy montaż wideo/GIF z podglądem, kolejką zadań i kontrolą pamięci.
5. **Modele i aktualizacje** — katalog modeli z licencją, sumą kontrolną, wersją, źródłem i możliwością usunięcia; aktualizacje aplikacji podpisane, z rollbackiem i kopią ustawień.
6. **Diagnostyka** — testy dostępności modeli, pamięci, uprawnień, miejsca i logów; naprawy tylko po potwierdzeniu użytkownika.

## Architektura techniczna
- Kotlin, Android, moduły oddzielone warstwami UI / domena / dane.
- Room dla historii i metadanych; DataStore dla ustawień.
- WorkManager dla pobierania modeli i długich zadań.
- SAF / Photo Picker dla dostępu do plików.
- Adaptery runtime (np. MediaPipe/LiteRT/ONNX) zamiast wiązania logiki aplikacji z jednym modelem.
- Każdy model ma manifest: identyfikator, licencję, URL źródłowy, rozmiar, SHA-256, wymagania RAM i format wejścia/wyjścia.
- Sekrety API wyłącznie w Android Keystore; żadnych kluczy w repozytorium.

## Bramka jakości przed APK
1. Gradle assembleDebug i assembleRelease.
2. Testy jednostkowe logiki domenowej i testy instrumentacyjne kluczowych przepływów.
3. Test: wybór zdjęcia → edycja → zapis i ponowne otwarcie.
4. Test: pobranie modelu → walidacja SHA-256 → uruchomienie inferencji → obsługa błędu.
5. Test: brak sieci, brak miejsca, anulowanie, obrót ekranu, przerwanie procesu.
6. Weryfikacja podpisu APK i SHA-256.
7. Test na urządzeniu docelowym. Bez testu na fizycznym telefonie nie deklarować pełnej zgodności urządzenia.

## Priorytet realizacji
P0: stabilny szkielet, wybór/zapis zdjęć, historia i diagnostyka.
P1: lokalny asystent z zarządzaniem modelem i historią.
P2: edytor zdjęć warstwowy i segmentacja lokalna.
P3: generatywna edycja z obsługiwanymi modelami i testem pamięci.
P4: GIF/wideo, aktualizator, rozszerzenia.

## Uczciwe ograniczenia
Nie istnieje legalny ani techniczny sposób na skopiowanie zamkniętego GPT-6 wraz z wagami, infrastrukturą i jakością. Lokalne modele open-weight mogą zapewnić prywatność i brak opłat za inferencję, ale ich jakość i możliwości będą różne. Nie można zagwarantować „bez limitów” — ograniczenia sprzętu, licencji, bezpieczeństwa i formatów pozostają.
