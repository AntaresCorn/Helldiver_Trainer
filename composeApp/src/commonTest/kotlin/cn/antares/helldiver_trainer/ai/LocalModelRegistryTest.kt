package cn.antares.helldiver_trainer.ai

import ai.koog.prompt.llm.LLMCapability
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalModelRegistryTest {

    @Test
    fun activeModelSpecMatchesExpectedMetadataAndSha256() {
        val active = LocalModelRegistry.ACTIVE_MODEL
        assertEquals("minicpm5-2b-q4km-v1", active.id)
        assertEquals("MiniCPM5 2B (Q4_K_M)", active.displayName)
        assertEquals("MiniCPM5-2B-Q4_K_M.gguf", active.fileName)
        assertEquals(1561318368L, active.sizeBytes)

        val expectedSha = "ec2d5801640099e97d8d7e8003ad4d81f336e757811f03a26173dddf386602fd"
        assertEquals(64, active.sha256.length)
        assertTrue(active.sha256.all { it in '0'..'9' || it in 'a'..'f' })
        assertEquals(expectedSha, active.sha256)
        assertTrue(active.compatibleWithCurrentApp)
    }

    @Test
    fun activeModelConfiguresHttpsPrimaryAndFallbackDownloadSources() {
        val sources = LocalModelRegistry.ACTIVE_MODEL.downloadSources
        assertTrue(sources.size >= 2)
        assertTrue(sources.all { it.url.startsWith("https://") })
        assertEquals("ModelScope", sources[0].name)
        assertTrue(sources[0].url.contains("modelscope.cn"))
        assertEquals("HF-Mirror", sources[1].name)
        assertTrue(sources[1].url.contains("hf-mirror.com"))
    }

    @Test
    fun toLLModelMapsIdCapabilitiesAndTokenLimits() {
        val active = LocalModelRegistry.ACTIVE_MODEL
        val llModel = active.toLLModel()

        assertEquals(LlamatikLLMProvider, llModel.provider)
        assertEquals(active.fileName, llModel.id)
        assertEquals(active.contextLength, llModel.contextLength)
        assertEquals(active.maxOutputTokens, llModel.maxOutputTokens)
        val capabilities = assertNotNull(llModel.capabilities)
        assertTrue(capabilities.contains(LLMCapability.Completion))
        assertTrue(capabilities.contains(LLMCapability.Temperature))
        assertTrue(capabilities.contains(LLMCapability.Schema.JSON.Basic))
    }

    @Test
    fun findByIdAndFindByFileNameResolveKnownModelsAndReturnNullOnMiss() {
        val active = LocalModelRegistry.ACTIVE_MODEL

        assertEquals(active, LocalModelRegistry.findById(active.id))
        assertNull(LocalModelRegistry.findById(null))
        assertNull(LocalModelRegistry.findById("unknown-model-id"))

        assertEquals(active, LocalModelRegistry.findByFileName(active.fileName))
        assertNull(LocalModelRegistry.findByFileName("UnknownModel.gguf"))
        assertTrue(LocalModelRegistry.ALL_KNOWN_MODELS.contains(active))
    }
}
