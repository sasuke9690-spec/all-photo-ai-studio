# ALL PHOTO AI STUDIO

Aplikacja Android rozwijana jako lokalne studio zdjęć, multimediów i narzędzi AI.

## Funkcje w kodzie — wersja 1.4.0

- Edytor zdjęć offline: jasność, kontrast, nasycenie, filtry, obrót, odbicie, kadrowanie, tekst, cofanie i ponawianie.
- Import zdjęć przez Android Storage Access Framework.
- Studio GIF: tworzenie animowanego GIF z wielu zdjęć.
- Studio MP4: sekwencje zdjęć i filmów, zmiana kolejności klipów, opcjonalny podkład audio i eksport H.264 przez AndroidX Media3 Transformer.
- Podstawowe Studio 3D: obiekty demonstracyjne OpenGL ES 2.0, obracanie dotykiem i automatyczny obrót.
- Generatywny retusz AI przez skonfigurowany endpoint HTTPS zgodny z OpenAI Images Edits. Wymaga własnego klucza API i dostawcy; klucz jest szyfrowany przez Android Keystore.
- Lokalny chatbot Gemma 3 1B IT w formacie MediaPipe .task. Model trzeba pobrać; działanie zależy od zgodności urządzenia i dostępnej pamięci.
- Chatboty online zgodne z API OpenAI: konfiguracja endpointu HTTPS i modelu, OpenRouter oraz własne zgodne serwery; klucz API szyfrowany przez Android Keystore AES-GCM.
- ONNX Runtime Android 1.32: inspekcja modeli ONNX i ogólne uruchamianie modeli z pojedynczym wejściem float32. Modele językowe wymagają tokenizera i adaptera właściwego dla architektury.
- LiteRT Interpreter 1.4.2: inspekcja oraz ogólne uruchamianie zgodnych modeli .tflite z pojedynczym wejściem/wyjściem float32. Modele kwantyzowane, wielowejściowe i dynamiczne wymagają adapterów zadaniowych.
- Biblioteka modeli i usług AI: dodawanie odnośników oraz import plików. Rejestr formatów wyraźnie rozróżnia modele uruchamialne, importowane i wymagające konwersji.
- Kopia zapasowa i odzyskiwanie danych aplikacji w archiwum ZIP.
- Centrum utrzymania: sprawdzanie GitHub Releases, pobieranie APK, weryfikacja SHA-256 przed instalacją, diagnostyka oraz bezpieczne usuwanie starych plików tymczasowych. Instalację zawsze zatwierdza użytkownik w Androidzie.

## Ograniczenia — bez obietnic nieistniejących funkcji

Moduł chatbotów online wymaga klucza dostawcy i obsługuje protokół czatu zgodny z OpenAI API. Nie gwarantuje zgodności z każdym dostawcą ani darmowego/nielimitowanego dostępu: limity i ceny określa dostawca. Klucz jest przechowywany lokalnie w postaci zaszyfrowanej kluczem Android Keystore.

To nie jest uniwersalny silnik uruchamiający dowolny model AI. Nie wszystkie formaty i architektury można uruchomić przez samo skopiowanie pliku. GGUF wymaga np. silnika llama.cpp/JNI (nie jest jeszcze dołączony), ONNX — adaptera zgodnego z wejściami/wyjściami i tokenizerem, a modele Stable Diffusion — osobnego pipeline'u, wag i optymalizacji. ONNX Runtime oraz LiteRT są dołączone, ale nie oznacza to automatycznej obsługi wszystkich zadań i architektur. W tej wersji import pliku nie oznacza obsługi wykonania.

Nie należy traktować podstawowego podglądu 3D jako pełnego programu do modelowania 3D ani osi czasu MP4 jako profesjonalnego, wielościeżkowego edytora. Zaawansowane funkcje, w tym pełny silnik 3D, pełny edytor wideo, eksport GIF, kolejne runtime'y i zaawansowane narzędzia generatywne, wymagają osobnych implementacji i testów.

Bezpłatne chatboty i usługi zewnętrzne mogą mieć własne limity, kolejki, wymagania konta lub opłaty. Aplikacja nie może zagwarantować nielimitowanego dostępu do usług stron trzecich.

## Wymagania techniczne

- Android 8.0+ (minSdk 26).
- Java 17, Gradle 8.9, Android Gradle Plugin 8.7.3, SDK 35.
- Renderowanie MP4 korzysta z kodeków dostępnych na urządzeniu przez Media3/MediaCodec.
- Duże modele AI mogą wymagać wielu GB pamięci RAM i wolnego miejsca.

## Podpisywanie instalatora Release

Workflow buduje wyłącznie wariant **Release**, nie publikuje APK debug jako instalatora. Do podpisu wymagany jest trwały, prywatny klucz Android Keystore zapisany w GitHub Actions Secrets:

- `ANDROID_KEYSTORE_BASE64` — zawartość pliku JKS/keystore zakodowana Base64,
- `ANDROID_KEYSTORE_PASSWORD`,
- `ANDROID_KEY_ALIAS`,
- `ANDROID_KEY_PASSWORD`.

Klucz musi być zachowany na przyszłość. Nie wolno umieszczać go w publicznym repozytorium ani generować nowego klucza przy każdej kompilacji, ponieważ Android nie pozwoli wtedy zainstalować aktualizacji nad poprzednią wersją. Workflow oczekuje jednego sekretu GitHub Actions: `ANDROID_SIGNING_BUNDLE_BASE64`, zawierającego prywatny pakiet podpisujący. Workflow celowo przerywa publikację, jeśli sekret nie jest skonfigurowany. Przed kompilacją uruchamia testy jednostkowe.

## Kopie zapasowe

Wydanie publikuje APK, plik SHA-256 i artefakt Actions (retencja 90 dni). Kopia APK nie zawiera prywatnych danych ani pobranych modeli. Przed aktualizacją lub odinstalowaniem zapisz kopię ZIP z poziomu aplikacji poza telefonem.

## Testy

Udany build Gradle potwierdza kompilację, a weryfikacja podpisu potwierdza podpis APK. Żadne z tych działań nie zastępuje testu instalacji i działania na fizycznym telefonie. Nie deklarujemy funkcji jako przetestowanych, dopóki nie przejdą testów urządzeniowych.
