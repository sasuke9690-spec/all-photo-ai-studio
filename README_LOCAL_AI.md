# Lokalny asystent AI — ALL AI Studio

## Architektura
- Silnik LiteRT-LM działa w procesie aplikacji Android na urządzeniu.
- Wbudowany serwer HTTP jest przypięty wyłącznie do 127.0.0.1:8765 (nie jest wystawiony do sieci Wi-Fi ani internetu).
- Endpoint diagnostyczny: GET /health.
- Endpoint zgodny z podstawowym formatem OpenAI Chat Completions: POST /v1/chat/completions.
- Model tekstowy: Qwen3 1.7B, wariant INT4 LiteRT-LM, licencja Apache-2.0.
- Pierwsze uruchomienie pobiera model (około 1 GB); kolejne uruchomienia korzystają z pliku lokalnego i mogą działać bez internetu.

## Uruchomienie
1. Otwórz ALL AI Studio.
2. Wejdź w „Uruchom lokalnego asystenta AI”.
3. Wybierz pobranie modelu i uruchomienie.
4. Po załadowaniu modelu rozmawiaj w czacie. Serwer API działa tylko lokalnie w procesie aplikacji.

## Ograniczenia
To lekki, lokalny model językowy, a nie kopia wag GPT-6. Nie ma automatycznie dostępu do internetu, aktualnych danych ani generatywnej edycji zdjęć. Generowanie tekstu i jego jakość zależą od modelu, pamięci i temperatury telefonu. Wersja ta nie wystawia API na inne urządzenia i nie uruchamia się jako serwer systemowy po wymuszeniu zatrzymania aplikacji.
