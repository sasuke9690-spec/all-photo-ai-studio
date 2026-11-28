package pl.allphotoaistudio

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelRuntimeRegistryTest {
    private fun sample(name: String) = File.createTempFile("model-test-", ".$name")

    @Test
    fun ggufIsNotClaimedAsRunnableWithoutNativeRuntime() {
        val file = sample("gguf")
        try {
            val result = ModelRuntimeRegistry.inspect(file)
            assertEquals(ModelRuntimeRegistry.State.IMPORT_ONLY, result.state)
        } finally {
            file.delete()
        }
    }

    @Test
    fun checkpointFormatsRequireConversion() {
        val file = sample("safetensors")
        try {
            val result = ModelRuntimeRegistry.inspect(file)
            assertEquals(ModelRuntimeRegistry.State.NEEDS_CONVERSION, result.state)
        } finally {
            file.delete()
        }
    }

    @Test
    fun unknownFormatsAreRejectedExplicitly() {
        val file = sample("unknownmodel")
        try {
            val result = ModelRuntimeRegistry.inspect(file)
            assertEquals(ModelRuntimeRegistry.State.UNSUPPORTED, result.state)
        } finally {
            file.delete()
        }
    }
}
