# ALL AI – Studio

Nowa gałąź projektu: `clean/all-ai-new-generation`.

## Aktualny zakres pierwszego działającego modułu
- wybór zdjęcia z pamięci urządzenia przez systemowy selektor;
- podgląd zdjęcia;
- korekcja jasności, kontrastu i nasycenia;
- podgląd czarno-biały;
- zapis nowego pliku JPEG w galerii, w katalogu `Pictures/ALL AI`.

## Budowanie
Projekt używa Android Gradle Plugin 8.7.3, Kotlin 2.0.21, JDK 17 i Android SDK 35.
Workflow GitHub Actions buduje instalowalny APK debug i publikuje go jako artefakt.

## Uczciwy status
To pierwszy fundament aplikacji, nie pełna generatywna edycja AI. Funkcje modeli lokalnych, czatu, retuszu generatywnego, zmiany ubrań/sylwetki i zaawansowanego przetwarzania będą osobnymi modułami i muszą być wdrażane oraz testowane przed oznaczeniem jako gotowe.
