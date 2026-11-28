package pl.allphotoaistudio

import java.io.File

/**
 * Explicit model compatibility registry. Importing a file is not the same as being able
 * to execute it. Add a concrete adapter only when its Android runtime is bundled and tested.
 */
object ModelRuntimeRegistry {
    enum class State { RUNNABLE, IMPORT_ONLY, NEEDS_CONVERSION, REMOTE_SERVICE, UNSUPPORTED }

    data class Assessment(
        val format: String,
        val state: State,
        val runtime: String,
        val detail: String
    )

    fun inspect(file: File): Assessment {
        val ext = file.extension.lowercase()
        return when (ext) {
            "task" -> Assessment(
                ext, State.IMPORT_ONLY, "MediaPipe Tasks GenAI",
                "Obsługiwane są wyłącznie zgodne pakiety .task dla konkretnego zadania. Lokalny czat ma przygotowaną integrację LLM; pozostałe modele wymagają sprawdzenia architektury."
            )
            "gguf" -> Assessment(
                ext, State.IMPORT_ONLY, "llama.cpp / GGUF",
                "Plik zapisany. Silnik llama.cpp/JNI nie jest jeszcze dołączony do tej wersji, więc model nie zostanie uruchomiony."
            )
            "onnx" -> {
                val detail = try {
                    val info = OnnxModelRuntime.inspect(file)
                    "ONNX Runtime Android jest dołączony. Wejścia: ${info.inputs.joinToString()}. Wyjścia: ${info.outputs.joinToString()}. Ogólny adapter wykonuje modele z jednym wejściem float32; inne typy wymagają adaptera zadania."
                } catch (e: Exception) {
                    "ONNX Runtime jest dołączony, ale model nie przeszedł inspekcji: ${e.message}"
                }
                Assessment(ext, State.RUNNABLE, "ONNX Runtime Android 1.32", detail)
            }
            "tflite" -> {
                val detail = try {
                    val info = LiteRtModelRuntime.inspect(file)
                    "LiteRT Interpreter jest dołączony. Wejście: ${info.inputType} ${info.inputShape.contentToString()}; wyjście: ${info.outputType} ${info.outputShape.contentToString()}. Ogólny adapter wykonuje modele z jednym wejściem i wyjściem FLOAT32; modele kwantyzowane lub wielowejściowe wymagają adaptera zadania."
                } catch (e: Exception) {
                    "LiteRT jest dołączony, ale model nie przeszedł inspekcji: ${e.message}"
                }
                Assessment(ext, State.RUNNABLE, "LiteRT Interpreter 1.4.2", detail)
            }
            "litert" -> Assessment(
                ext, State.IMPORT_ONLY, "LiteRT",
                "Plik został rozpoznany, ale format .litert nie jest jeszcze obsługiwany przez ogólny adapter. Użyj kompatybilnego pliku .tflite."
            )
            "safetensors", "bin", "pt", "pth" -> Assessment(
                ext, State.NEEDS_CONVERSION, "Konwerter właściwy dla architektury",
                "To format wag lub checkpointu. Wymaga konwersji do formatu obsługiwanego przez wybrany silnik i sprawdzenia licencji modelu."
            )
            "sdf", "safetensor" -> Assessment(
                ext, State.NEEDS_CONVERSION, "Silnik generowania obrazów",
                "Wymagany jest zgodny pipeline generowania obrazów i przygotowanie wag."
            )
            else -> Assessment(
                ext.ifBlank { "brak rozszerzenia" }, State.UNSUPPORTED, "Brak rozpoznanego runtime",
                "Plik można zachować, ale aplikacja nie potrafi obecnie potwierdzić jego uruchamialności."
            )
        }
    }

    fun remote(url: String): Assessment = Assessment(
        "HTTPS", State.REMOTE_SERVICE, "Zewnętrzne API / przeglądarka",
        "Usługa działa poza aplikacją. Jej dostępność, opłaty i limity określa dostawca."
    )
}
