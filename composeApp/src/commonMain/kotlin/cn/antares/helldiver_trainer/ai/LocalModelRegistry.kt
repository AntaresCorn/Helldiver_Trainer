package cn.antares.helldiver_trainer.ai

import ai.koog.prompt.llm.LLMCapability
import ai.koog.prompt.llm.LLModel

enum class PromptProfile {
    MINICPM_NOTHINK_JSON,
    CHATML_STANDARD,
}

data class ModelDownloadSource(
    val name: String,
    val url: String,
)

data class LocalModelSpec(
    val id: String,
    val displayName: String,
    val fileName: String,
    val sizeBytes: Long,
    val sha256: String,
    val downloadSources: List<ModelDownloadSource>,
    val promptProfile: PromptProfile,
    val inferenceConfig: LocalModelConfig,
    val contextLength: Long = inferenceConfig.contextLength.toLong(),
    val maxOutputTokens: Long = inferenceConfig.maxTokens.toLong(),
    val compatibleWithCurrentApp: Boolean = true,
) {
    fun toLLModel(): LLModel = LLModel(
        provider = LlamatikLLMProvider,
        id = fileName,
        capabilities = listOf(
            LLMCapability.Completion,
            LLMCapability.Temperature,
            LLMCapability.Schema.JSON.Basic,
        ),
        contextLength = contextLength,
        maxOutputTokens = maxOutputTokens,
    )
}

object LocalModelRegistry {
    val ACTIVE_MODEL: LocalModelSpec = LocalModelSpec(
        id = "minicpm5-2b-q4km-v1",
        displayName = "MiniCPM5 2B (Q4_K_M)",
        fileName = "MiniCPM5-2B-Q4_K_M.gguf",
        sizeBytes = 1561318368L,
        sha256 = "ec2d5801640099e97d8d7e8003ad4d81f336e757811f03a26173dddf386602fd",
        downloadSources = listOf(
            ModelDownloadSource(
                name = "ModelScope",
                url = "https://www.modelscope.cn/models/OpenBMB/MiniCPM5-2B-GGUF/resolve/master/MiniCPM5-2B-Q4_K_M.gguf",
            ),
            ModelDownloadSource(
                name = "HF-Mirror",
                url = "https://hf-mirror.com/openbmb/MiniCPM5-2B-GGUF/resolve/main/MiniCPM5-2B-Q4_K_M.gguf",
            ),
        ),
        promptProfile = PromptProfile.MINICPM_NOTHINK_JSON,
        inferenceConfig = LocalModelConfig(),
    )

    val LEGACY_MODELS: List<LocalModelSpec> = emptyList()

    val ALL_KNOWN_MODELS: List<LocalModelSpec>
        get() = listOf(ACTIVE_MODEL) + LEGACY_MODELS

    fun findById(id: String?): LocalModelSpec? {
        if (id == null) return null
        return ALL_KNOWN_MODELS.firstOrNull { it.id == id }
    }

    fun findByFileName(fileName: String): LocalModelSpec? =
        ALL_KNOWN_MODELS.firstOrNull { it.fileName == fileName }
}
