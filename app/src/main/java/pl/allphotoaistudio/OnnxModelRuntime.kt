package pl.allphotoaistudio

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import java.io.File
import java.lang.reflect.Array
import java.nio.FloatBuffer

/**
 * General ONNX Runtime adapter for models with one float32 tensor input.
 * Model-specific preprocessing/tokenization remains the responsibility of the model task adapter.
 */
object OnnxModelRuntime {
    data class ModelInfo(
        val inputs: List<String>,
        val outputs: List<String>
    )

    fun inspect(model: File): ModelInfo {
        require(model.isFile && model.length() > 0L) { "Plik ONNX nie istnieje lub jest pusty." }
        val env = OrtEnvironment.getEnvironment()
        OrtSession.SessionOptions().use { options ->
            env.createSession(model.absolutePath, options).use { session ->
                val inputs = session.inputInfo.map { (name, node) ->
                    val info = node.info as? TensorInfo
                    if (info == null) "$name: nietensorowe wejście"
                    else "$name: ${info.type} ${info.shape.contentToString()}"
                }
                val outputs = session.outputInfo.map { (name, node) ->
                    val info = node.info as? TensorInfo
                    if (info == null) "$name: nietensorowe wyjście"
                    else "$name: ${info.type} ${info.shape.contentToString()}"
                }
                return ModelInfo(inputs, outputs)
            }
        }
    }

    /**
     * Executes a single-input float32 ONNX graph and returns the first output flattened.
     * Dynamic dimensions and non-float input models must use a task-specific adapter.
     */
    fun runSingleFloatInput(model: File, values: FloatArray, shape: LongArray): FloatArray {
        require(model.isFile && model.length() > 0L) { "Plik ONNX nie istnieje lub jest pusty." }
        require(shape.isNotEmpty() && shape.all { it > 0L }) { "Wymiary tensora muszą być dodatnie." }
        val expected = shape.fold(1L) { acc, dim -> Math.multiplyExact(acc, dim) }
        require(expected == values.size.toLong()) { "Liczba wartości nie pasuje do wymiarów wejścia." }

        val env = OrtEnvironment.getEnvironment()
        OrtSession.SessionOptions().use { options ->
            env.createSession(model.absolutePath, options).use { session ->
                require(session.inputInfo.size == 1) {
                    "Ten ogólny adapter obsługuje jeden tensor wejściowy. Dla wielu wejść potrzebny jest adapter zadania."
                }
                val inputName = session.inputInfo.keys.first()
                val tensorInfo = session.inputInfo[inputName]?.info as? TensorInfo
                    ?: error("Wejście modelu nie jest tensorem.")
                require(tensorInfo.type.name == "FLOAT") { "Wejście musi mieć typ float32." }
                val modelShape = tensorInfo.shape
                require(modelShape.size == shape.size) { "Liczba wymiarów wejścia nie pasuje do modelu." }
                modelShape.indices.forEach { index ->
                    if (modelShape[index] > 0L) require(modelShape[index] == shape[index]) {
                        "Nieprawidłowy wymiar wejścia nr $index."
                    }
                }
                OnnxTensor.createTensor(env, FloatBuffer.wrap(values), shape).use { input ->
                    session.run(mapOf(inputName to input)).use { result ->
                        require(result.size() > 0) { "Model nie zwrócił żadnego wyniku." }
                        val outputTensor = result[0].value as? OnnxTensor
                            ?: error("Pierwsze wyjście modelu nie jest tensorem.")
                        val output = outputTensor.value
                        val flattened = ArrayList<Float>()
                        flatten(output, flattened)
                        return flattened.toFloatArray()
                    }
                }
            }
        }
    }

    private fun flatten(value: Any?, target: MutableList<Float>) {
        if (value == null) return
        when {
            value is Number -> target.add(value.toFloat())
            value.javaClass.isArray -> {
                for (i in 0 until Array.getLength(value)) flatten(Array.get(value, i), target)
            }
            value is Iterable<*> -> value.forEach { flatten(it, target) }
            else -> error("Nieobsługiwany typ wyjścia ONNX: ${value.javaClass.name}")
        }
    }
}
