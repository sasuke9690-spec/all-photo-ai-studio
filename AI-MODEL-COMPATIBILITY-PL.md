# Zgodność modeli AI — ALL Photo AI Studio 1.7.0

Ten dokument rozróżnia **import pliku**, **inspekcję modelu** i **rzeczywiste uruchomienie zadania**. Samo dodanie modelu do biblioteki nie oznacza, że aplikacja potrafi go wykonać.

## Co działa w tej wersji

- Podstawowa edycja zdjęć, filtry, kadrowanie, obrót, odbicie, tekst, cofanie/ponawianie i eksport działają lokalnie.
- Segmentacja osoby, wybranych klas ubioru i tła działa lokalnie przez MediaPipe Tasks Vision po pobraniu modelu segmentacji.
- Lokalny chatbot korzysta z przygotowanej integracji MediaPipe Tasks GenAI i wymaga pobrania kompatybilnego pakietu modelu. Działa offline po pobraniu i poprawnym uruchomieniu modelu; szybkość i dostępna długość kontekstu zależą od pamięci oraz urządzenia.
- Retusz generatywny korzysta z wybranego przez użytkownika endpointu API. Wymaga klucza i może podlegać opłatom, limitom oraz zasadom dostawcy. Zdjęcie jest wysyłane do tego dostawcy.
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

## Czego jeszcze brakuje do pełnej edycji generatywnej offline

W tej wersji nie ma kompletnego lokalnego silnika Stable Diffusion, SDXL ani Flux. Segmentacja osoby/ubrania nie jest tym samym co realistyczne generowanie nowych ubrań, zmiana sylwetki, inpainting ani img2img.

Aby dodać tę funkcję bez udawania jej działania, potrzebne są:
1. Androidowy backend dyfuzji z natywnymi bibliotekami ABI arm64-v8a i kontrolą pamięci.
2. Konkretne pipeline'y txt2img, img2img i inpainting, w tym tokenizer, scheduler, VAE, UNet/DiT oraz obsługa masek.
3. Model i pliki wag pobierane z wiarygodnego źródła, z weryfikacją SHA-256, wersji i licencji.
4. Testy na rzeczywistym urządzeniu POCO X7 Pro: RAM, temperatura, czas generowania, anulowanie, wznowienie pobierania i brak awarii przy braku miejsca.
5. Adaptery do konkretnych architektur. Uniwersalny import pliku nie może bezpiecznie uruchomić każdego modelu.

## Bezpieczeństwo i prywatność

- Klucze API należy wprowadzać wyłącznie do zaufanych endpointów HTTPS; aplikacja nie powinna zawierać cudzych kluczy w kodzie.
- Nie wysyłaj prywatnych zdjęć do usługi, której zasad przetwarzania danych nie znasz.
- Sprawdzaj licencję modelu i warunki jego wykorzystania przed pobraniem.
- Funkcje generowania i edycji muszą respektować zgodę osób przedstawionych na zdjęciach, prywatność i prawo. Nie wolno używać ich do tworzenia intymnych materiałów osób bez zgody ani materiałów seksualnych z udziałem nieletnich.

## Rekomendowany dalszy etap

Najpierw wybrać jeden konkretny, możliwy do uruchomienia na Androidzie pipeline Stable Diffusion/SDXL dla arm64, następnie zintegrować i przetestować go na urządzeniu. Dopiero po testach można oznaczyć lokalne generowanie jako gotowe. Nie należy deklarować zgodności z „każdym modelem” ani „nielimitowanego generowania” — ograniczenia sprzętu, licencji i runtime'u nadal obowiązują.


## Status wydania

Wersja 1.7.0 zawiera poprawki oceny zgodności i importu. Pełny lokalny pipeline dyfuzji pozostaje oznaczony jako brakujący do czasu zintegrowania i przetestowania natywnego backendu Android.
