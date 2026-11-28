package pl.allphotoaistudio

import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** LiteRT/TensorFlow Lite adapter for a single FLOAT32 input and output tensor. */
object LiteRtModelRuntime {
    data class ModelInfo(val inputShape: IntArray, val outputShape: IntArray, val inputType: String, val outputType: String)

    fun inspect(model: File): ModelInfo {
        require(model.isFile && model.length() > 0L) { "Plik modelu nie istnieje lub jest pusty." }
        Interpreter(model).use { interpreter ->
            require(interpreter.inputTensorCount == 1 && interpreter.outputTensorCount == 1) {
                "Ogólny adapter obsługuje jeden tensor wejściowy i jeden wyjściowy."
            }
            val input = interpreter.getInputTensor(0)
            val output = interpreter.getOutputTensor(0)
            return ModelInfo(input.shape(), output.shape(), input.dataType().name, output.dataType().name)
        }
    }

    fun runSingleFloatInput(model: File, values: FloatArray): FloatArray {
        require(model.isFile && model.length() > 0L) { "Plik modelu nie istnieje lub jest pusty." }
        Interpreter(model).use { interpreter ->
            require(interpreter.inputTensorCount == 1 && interpreter.outputTensorCount == 1) {
                "Ten adapter wymaga jednego wejścia i jednego wyjścia."
            }
            val inputTensor = interpreter.getInputTensor(0)
            val outputTensor = interpreter.getOutputTensor(0)
            require(inputTensor.dataType() == DataType.FLOAT32 && outputTensor.dataType() == DataType.FLOAT32) {
                "Ten adapter obsługuje tensory FLOAT32. Modele INT8/UINT8 wymagają adaptera kwantyzacji."
            }
            val inputShape = inputTensor.shape()
            val expectedInput = inputShape.fold(1L) { acc, dim ->
                require(dim > 0) { "Model ma dynamiczny wymiar wejściowy." }
                Math.multiplyExact(acc, dim.toLong())
            }
            require(expectedInput == values.size.toLong()) { "Liczba danych nie pasuje do kształtu wejścia." }
            val outputShape = outputTensor.shape()
            val outputCount = outputShape.fold(1L) { acc, dim ->
                require(dim > 0) { "Model ma dynamiczny wymiar wyjściowy." }
                Math.multiplyExact(acc, dim.toLong())
            }
            require(outputCount <= Int.MAX_VALUE / 4) { "Wyjście modelu jest zbyt duże." }
            val input = ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder())
            values.forEach(input::putFloat)
            input.rewind()
            val output = ByteBuffer.allocateDirect(outputCount.toInt() * 4).order(ByteOrder.nativeOrder())
            interpreter.run(input, output)
            output.rewind()
            return FloatArray(outputCount.toInt()) { output.float }
        }
    }
}
