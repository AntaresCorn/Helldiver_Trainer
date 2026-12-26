package cn.antares.helldiver_trainer.bridge

const val DEFAULT_LLAMATIK_MODEL_FILE = "MiniCPM5-2B-Q4_K_M.gguf"

sealed interface ModelFileAccessState {
    data class Ready(val path: String, val sizeBytes: Long) : ModelFileAccessState
    data class PermissionRequired(val path: String) : ModelFileAccessState
    data class NotFound(val path: String) : ModelFileAccessState
    data class Unreadable(val path: String) : ModelFileAccessState
}

expect fun resolveDownloadModelPath(fileName: String = DEFAULT_LLAMATIK_MODEL_FILE): String

expect fun checkModelFileAccess(path: String): ModelFileAccessState

expect fun requestStoragePermission()
