package pl.allphotoaistudio

import java.io.File

/**
 * Compatibility registry. A file is RUNNABLE only when its graph can be handled by
 * the bundled generic adapter. Task-specific preprocessing still requires a task adapter.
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
        if (!file.isFile || file.length() <= 0L) {
            return Assessment(ext.ifBlank { "brak rozszerzenia" }, State.UNSUPPORTED,
                "Brak", "Plik nie istnieje albo jest pusty.")
        }
        return when (ext) {
            "task" -> Assessment(
                ext, State.IMPORT_ONLY, "MediaPipe Tasks GenAI",
                "Pakiet .task musi pasować do konkretnego zadania i wersji MediaPipe. Sam import nie potwierdza zgodności."
            )
            "gguf" -> Assessment(
                ext, State.IMPORT_ONLY, "llama.cpp / GGUF",
                "GGUF można przechować, ale w tej wersji nie ma dołączonego natywnego silnika llama.cpp/JNI."
            )
            "onnx" -> {
                try {
                    val info = OnnxModelRuntime.inspect(file)
                    val compatible = info.inputs.size == 1 && info.outputs.size == 1 &&
                        info.inputs.single().contains(": FLOAT ") && info.outputs.single().contains(": FLOAT ")
                    Assessment(
                        ext, if (compatible) State.RUNNABLE else State.IMPORT_ONLY,
                        "ONNX Runtime Android 1.32",
                        "Wejścia: ${info.inputs.joinToString()}. Wyjścia: ${info.outputs.joinToString()}. " +
                            if (compatible) "Graf przeszedł podstawową kontrolę dla adaptera pojedynczego tensora FLOAT32; wymagane jest jeszcze właściwe przygotowanie danych dla zadania."
                            else "Nie pasuje do ogólnego adaptera pojedynczego wejścia/wyjścia FLOAT32."
                    )
                } catch (e: LinkageError) {
                    Assessment(ext, State.IMPORT_ONLY, "ONNX Runtime Android 1.32",
                        "Natywny runtime ONNX nie jest dostępny w tym środowisku testowym/uruchomieniowym. Plik nie jest oznaczany jako uruchamialny.")
                } catch (e: Exception) {
                    Assessment(ext, State.IMPORT_ONLY, "ONNX Runtime Android 1.32",
                        "Inspekcja nie powiodła się; plik nie jest oznaczany jako uruchamialny. ${e.message}")
                }
            }
            "tflite" -> {
                try {
                    val info = LiteRtModelRuntime.inspect(file)
                    val compatible = info.inputType == "FLOAT32" && info.outputType == "FLOAT32" &&
                        info.inputShape.all { it > 0 } && info.outputShape.all { it > 0 }
                    Assessment(
                        ext, if (compatible) State.RUNNABLE else State.IMPORT_ONLY,
                        "LiteRT Interpreter 1.4.2",
                        "Wejście: ${info.inputType} ${info.inputShape.contentToString()}; wyjście: ${info.outputType} ${info.outputShape.contentToString()}. " +
                            if (compatible) "Model przeszedł podstawową kontrolę adaptera FLOAT32; potrzebne jest jeszcze właściwe przygotowanie danych dla zadania."
                            else "Model nie pasuje do ogólnego adaptera FLOAT32 o stałych wymiarach."
                    )
                } catch (e: LinkageError) {
                    Assessment(ext, State.IMPORT_ONLY, "LiteRT Interpreter 1.4.2",
                        "Natywny runtime LiteRT nie jest dostępny w tym środowisku testowym/uruchomieniowym. Plik nie jest oznaczany jako uruchamialny.")
                } catch (e: Exception) {
                    Assessment(ext, State.IMPORT_ONLY, "LiteRT Interpreter 1.4.2",
                        "Inspekcja nie powiodła się; plik nie jest oznaczany jako uruchamialny. ${e.message}")
                }
            }
            "litert" -> Assessment(
                ext, State.IMPORT_ONLY, "LiteRT",
                "Rozszerzenie .litert nie jest obsługiwane przez obecny ogólny adapter. Użyj kompatybilnego .tflite."
            )
            "safetensors", "bin", "pt", "pth" -> Assessment(
                ext, State.NEEDS_CONVERSION, "Konwerter właściwy dla architektury",
                "To format wag/checkpointu. Wymaga konwersji do formatu obsługiwanego przez wybrany silnik i sprawdzenia licencji modelu."
            )
            "sdf", "safetensor" -> Assessment(
                ext, State.NEEDS_CONVERSION, "Silnik generowania obrazów",
                "Wymagany jest zgodny pipeline generowania obrazów i przygotowanie wag."
            )
            else -> Assessment(
                ext, State.UNSUPPORTED, "Brak rozpoznanego runtime",
                "Plik można zachować, ale aplikacja nie potrafi potwierdzić jego uruchamialności."
            )
        }
    }

    fun remote(url: String): Assessment = Assessment(
        "HTTPS", State.REMOTE_SERVICE, "Zewnętrzne API / przeglądarka",
        "Usługa działa poza aplikacją. Jej dostępność, opłaty, prywatność i limity określa dostawca."
    )
}
