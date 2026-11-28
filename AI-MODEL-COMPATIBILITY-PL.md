# Zgodność modeli AI — ALL Photo AI Studio 1.8.2

Ten dokument rozróżnia **import pliku**, **inspekcję modelu** i **rzeczywiste uruchomienie zadania**. Samo dodanie modelu do biblioteki nie oznacza, że aplikacja potrafi go wykonać.

## Co działa w tej wersji

- Podstawowa edycja zdjęć, filtry, kadrowanie, obrót, odbicie, tekst, cofanie/ponawianie i eksport działają lokalnie.
- Segmentacja osoby, wybranych klas ubioru i tła działa lokalnie przez MediaPipe Tasks Vision po pobraniu modelu segmentacji.
- Lokalny chatbot korzysta z przygotowanej integracji MediaPipe Tasks GenAI i wymaga pobrania kompatybilnego pakietu modelu. Działa offline po pobraniu i poprawnym uruchomieniu modelu; szybkość i dostępna długość kontekstu zależą od pamięci oraz urządzenia.
- Lokalny generator tekst-na-obraz wykorzystuje MediaPipe Image Generator dla modeli zgodnych z architekturą Stable Diffusion 1.5. Aplikacja udostępnia opcjonalne pobranie gotowego modelu społecznościowego `cuesetac/sd15-mediapipe` (archiwum ok. 2,07 GB) z Hugging Face; przed rozpakowaniem sprawdza SHA-256 `b8de2f5c339b63d9b9fb6c17d56b73128597e1189bda43965d86bc829b3cfc96`. Można też zaimportować własny katalog modelu MediaPipe. Wagi nie są dołączone do APK.
- Retusz generatywny istniejącego zdjęcia korzysta z wybranego przez użytkownika endpointu zgodnego z OpenAI Images Edits. Ekran zawiera presety realistycznej zmiany ubrań, subtelnej korekty sylwetki, zmiany tła, edycji łączonej i poprawy jakości. Dla modelu GPT Image wysyłany jest parametr `input_fidelity=high`, a prompty wymagają zachowania tożsamości, naturalnej anatomii, tekstury materiału i zgodnego oświetlenia. Wymaga klucza API; zdjęcie jest wysyłane do dostawcy i mogą obowiązywać opłaty, limity oraz zasady dostawcy. To nie jest lokalny ani nieograniczony silnik.
- Biblioteka pozwala importować pliki i przechowuje je w prywatnym katalogu aplikacji. Import ma limit zależny od wolnego miejsca, z rezerwą na działanie systemu.

## Rozpoznawane formaty

| Format | Status | Uwagi |
|---|---|---|
| ONNX | Warunkowo uruchamialny | Ogólny adapter obsługuje jeden tensor wejściowy FLOAT32 i jeden tensor wyjściowy FLOAT32. Wymagane jest przygotowanie danych właściwe dla modelu. |
| TFLite | Warunkowo uruchamialny | Ogólny adapter obsługuje pojedyncze wejście/wyjście FLOAT32 o stałych wymiarach. INT8/UINT8, wiele wejść/wyjść i niestandardowe preprocessing wymagają adaptera zadania. |
| GGUF | Import only | Natywny silnik llama.cpp/JNI nie jest dołączony w tej wersji. |
| MediaPipe .task | Import only w bibliotece | Pakiet musi pasować do konkretnego zadania i wersji runtime. Lokalny chatbot ma osobną, wbudowaną ścieżkę ładowania swojego modelu. |
| .safetensors, .pt, .pth, .bin | Wymaga konwersji | Sam format wag nie określa kompletnej architektury ani pipeline'u. |
| .litert | Import only | Obecny ogólny adapter korzysta z kompatybilnego TFLite. |
| Inne | Nieobsługiwane | Plik może zostać zachowany, ale nie jest uruchamiany. |

Status „warunkowo uruchamialny” oznacza jedynie, że model przeszedł podstawową inspekcję zgodności ogólnego adaptera. Nie gwarantuje poprawnych wyników dla dowolnego zadania AI.

## Model SD 1.5 i licencja

- Źródło modelu: [cuesetac/sd15-mediapipe na Hugging Face](https://huggingface.co/cuesetac/sd15-mediapipe).
- Model jest przekonwertowaną wersją Stable Diffusion 1.5 i jest udostępniany na licencji CreativeML OpenRAIL-M. Przed użyciem należy przeczytać jej warunki i ograniczenia zastosowań; aplikacja nie zmienia licencji modelu.
- Archiwum jest pobierane bezpośrednio z Hugging Face, a aplikacja odrzuca plik, jeśli suma SHA-256 nie zgadza się z opublikowaną wartością.
- Pobranie i rozpakowanie wymaga około 6 GB wolnego miejsca, stabilnego internetu i może potrwać. Model pozostaje w prywatnym katalogu aplikacji.

## Czego jeszcze brakuje do pełnej edycji generatywnej offline

Wersja 1.8.1 zawiera runtime MediaPipe Image Generator i ekran lokalnego generowania tekst-na-obraz. Nie zawiera wag modelu Stable Diffusion (użytkownik musi dostarczyć legalny, przekonwertowany katalog bins). Ekran nie udostępnia jeszcze image-to-image, inpainting ani pluginów ControlNet. Segmentacja osoby/ubrania nie jest tym samym co realistyczne generowanie nowych ubrań czy zmiana sylwetki. SDXL i Flux nie są obsługiwane przez ten backend — jego architektura docelowa to Stable Diffusion 1.5.

Aby dodać tę funkcję bez udawania jej działania, potrzebne są:
1. Dodać i przetestować pluginy warunkujące (np. ControlNet) oraz pipeline image-to-image i inpainting.
2. Udostępnić bezpieczny katalog sprawdzonych, legalnie licencjonowanych modeli SD 1.5 przekonwertowanych do MediaPipe, z sumami SHA-256 i pobieraniem wznawialnym.
3. Dodać zarządzanie pamięcią, anulowanie, odzyskiwanie po błędach i pomiar temperatury/czasu.
4. Przetestować rzeczywiste generowanie na POCO X7 Pro. Kompilacja CI nie zastępuje testu na fizycznym telefonie.
5. Osobno dobrać backend i adaptery dla innych architektur. Uniwersalny import pliku nie może bezpiecznie uruchomić każdego modelu.

## Bezpieczeństwo i prywatność

- Klucze API należy wprowadzać wyłącznie do zaufanych endpointów HTTPS; aplikacja nie powinna zawierać cudzych kluczy w kodzie.
- Nie wysyłaj prywatnych zdjęć do usługi, której zasad przetwarzania danych nie znasz.
- Sprawdzaj licencję modelu i warunki jego wykorzystania przed pobraniem.
- Funkcje generowania i edycji muszą respektować zgodę osób przedstawionych na zdjęciach, prywatność i prawo. Nie wolno używać ich do tworzenia intymnych materiałów osób bez zgody ani materiałów seksualnych z udziałem nieletnich.

## Rekomendowany dalszy etap

Najpierw dostarczyć legalny model SD 1.5 w formacie MediaPipe i przetestować generowanie na telefonie. Następnie dodać pluginy warunkujące oraz inpainting. Dopiero po testach na urządzeniu można oznaczyć lokalną edycję zdjęć jako gotową. Nie należy deklarować zgodności z „każdym modelem” ani „nielimitowanego generowania” — ograniczenia sprzętu, licencji i runtime'u nadal obowiązują.


## Status wydania

Wersja 1.8.1 integruje MediaPipe Image Generator dla lokalnego tekst-na-obraz oraz opcjonalne pobranie i weryfikację modelu SD 1.5. Pełna lokalna edycja istniejących zdjęć, w tym zmiana ubrań i sylwetki, pozostaje do wykonania.
