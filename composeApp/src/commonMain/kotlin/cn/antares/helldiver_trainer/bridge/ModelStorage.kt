package cn.antares.helldiver_trainer.bridge

sealed interface ModelFileAccessState {
    data class Ready(val path: String, val sizeBytes: Long) : ModelFileAccessState
    data class NotFound(val path: String) : ModelFileAccessState
    data class Unreadable(val path: String) : ModelFileAccessState
}

data class StoredModelFileInfo(
    val fileName: String,
    val path: String,
    val sizeBytes: Long,
    val isPartFile: Boolean,
)

interface ModelPartFileWriter : AutoCloseable {
    fun write(buffer: ByteArray, offset: Int, length: Int)
    fun flush()
}

interface ModelStoragePlatform {
    fun resolveModelDirPath(): String
    fun resolveModelFilePath(fileName: String): String
    fun resolvePartFilePath(fileName: String): String
    fun checkModelFileAccess(path: String): ModelFileAccessState
    fun getFileSizeBytes(path: String): Long?
    fun getUsableSpaceBytes(): Long
    fun listModelDirFiles(): List<StoredModelFileInfo>
    fun openPartFileWriter(path: String, append: Boolean): ModelPartFileWriter
    fun deleteFile(path: String): Boolean
    fun renameAtomically(fromPath: String, toPath: String): Boolean
    fun computeSha256(path: String): String
    fun isMeteredNetwork(): Boolean
}

expect fun createPlatformModelStorage(): ModelStoragePlatform
