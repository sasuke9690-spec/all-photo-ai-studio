# ALL PHOTO AI STUDIO

Aplikacja Android rozwijana jako lokalne studio zdjęć i multimediów.

## Funkcje obecne w kodzie
- Edytor zdjęć offline: jasność, kontrast, nasycenie, filtry, obrót, odbicie, kadrowanie, tekst, cofanie i ponawianie.
- Import zdjęć przez Android Storage Access Framework.
- Ograniczone dekodowanie zdjęć do maksymalnie 3072 px na dłuższej krawędzi w roboczej kopii edytora, aby ograniczyć zużycie pamięci.
- Studio MP4: wybór wielu zdjęć i renderowanie filmu H.264 z klipów zdjęciowych przez AndroidX Media3 Transformer.
- Lokalny chatbot Gemma 3 1B IT w formacie MediaPipe .task (wymaga pobrania modelu i zgodności urządzenia).
- Biblioteka importowanych modeli i usług AI; import nie oznacza, że każdy format można uruchomić.
- Eksport/import kopii danych aplikacji do zewnętrznego archiwum ZIP.

## Ważne: funkcje w trakcie rozwoju
Ta wersja nie jest jeszcze pełnym pakietem profesjonalnym. Nie zawiera jeszcze:
- eksportu animowanych GIF,
- zaawansowanej wielościeżkowej osi czasu i pełnego edytora wideo,
- pełnego silnika scen 3D, modelowania i renderowania 3D,
- kompletnego generatywnego retuszu AI, usuwania obiektów i zmiany tła,
- adapterów uruchomieniowych dla wszystkich modeli GGUF, ONNX, LiteRT/TFLite i Stable Diffusion.

Nie ma jednego silnika uruchamiającego każdy model AI. Obsługa kolejnych formatów wymaga osobnych runtime'ów, adapterów, pamięci i testów zgodności.

## Wydajność i wymagania
- Android 8.0+ (minSdk 26).
- Java 17, Gradle 8.9, Android Gradle Plugin 8.7.3, SDK 35.
- Renderowanie MP4 korzysta z Android MediaCodec przez Media3. Dostępne kodeki i maksymalna rozdzielczość zależą od urządzenia.
- Duże modele AI mogą wymagać wielu GB pamięci i miejsca. Aplikacja nie powinna jednocześnie ładować wielu dużych modeli.

## Kopie zapasowe
Workflow GitHub Actions publikuje:
1. APK jako artefakt Actions z retencją 90 dni.
2. Wersjonowaną kopię APK w GitHub Releases.
3. Plik SHA-256 do weryfikacji integralności APK.

Kopia APK pozwala ponownie zainstalować aplikację. Nie przywraca automatycznie prywatnych danych ani pobranych modeli. Aby zachować dane po odinstalowaniu lub resecie telefonu, użyj w aplikacji funkcji **Kopia zapasowa i odzyskiwanie** i zapisz ZIP poza telefonem, np. w chmurze lub na komputerze.

## Kompilacja
GitHub Actions buduje APK poleceniem:

```bash
gradle --no-daemon :app:assembleDebug
```

Plik wynikowy: `app/build/outputs/apk/debug/app-debug.apk`.

Build debug jest przeznaczony do instalacji i testów. Nie jest to produkcyjny podpisany pakiet do publikacji w Google Play.
