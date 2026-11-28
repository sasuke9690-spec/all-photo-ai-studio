package pl.allphotoaistudio

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelRuntimeRegistryTest {
    private fun sample(name: String) = File.createTempFile("model-test-", ".$name").apply { writeBytes(byteArrayOf(1, 2, 3)) }

    @Test
    fun ggufIsNotClaimedAsRunnableWithoutNativeRuntime() {
        val file = sample("gguf")
        try {
            assertEquals(ModelRuntimeRegistry.State.IMPORT_ONLY, ModelRuntimeRegistry.inspect(file).state)
        } finally { file.delete() }
    }

    @Test
    fun checkpointFormatsRequireConversion() {
        val file = sample("safetensors")
        try {
            assertEquals(ModelRuntimeRegistry.State.NEEDS_CONVERSION, ModelRuntimeRegistry.inspect(file).state)
        } finally { file.delete() }
    }

    @Test
    fun unknownFormatsAreRejectedExplicitly() {
        val file = sample("unknownmodel")
        try {
            assertEquals(ModelRuntimeRegistry.State.UNSUPPORTED, ModelRuntimeRegistry.inspect(file).state)
        } finally { file.delete() }
    }

    @Test
    fun emptyOnnxFileIsRejectedBeforeNativeInspection() {
        val file = File.createTempFile("model-test-", ".onnx")
        try {
            assertEquals(ModelRuntimeRegistry.State.UNSUPPORTED, ModelRuntimeRegistry.inspect(file).state)
        } finally { file.delete() }
    }

    @Test
    fun emptyTfliteFileIsRejectedBeforeNativeInspection() {
        val file = File.createTempFile("model-test-", ".tflite")
        try {
            assertEquals(ModelRuntimeRegistry.State.UNSUPPORTED, ModelRuntimeRegistry.inspect(file).state)
        } finally { file.delete() }
    }

    @Test
    fun missingFileIsRejected() {
        val file = File.createTempFile("model-test-", ".onnx")
        file.delete()
        assertEquals(ModelRuntimeRegistry.State.UNSUPPORTED, ModelRuntimeRegistry.inspect(file).state)
    }
}
