package cn.antares.helldiver_trainer.bridge

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

class DesktopModelStoragePlatform : ModelStoragePlatform {

    override fun resolveModelDirPath(): String = resolveModelDir().absolutePath

    override fun resolveModelFilePath(fileName: String): String =
        File(resolveModelDir(), fileName).absolutePath

    override fun resolvePartFilePath(fileName: String): String =
        File(resolveModelDir(), "$fileName.part").absolutePath

    override fun checkModelFileAccess(path: String): ModelFileAccessState {
        val file = File(path)
        return when {
            !file.exists() -> ModelFileAccessState.NotFound(path)
            !file.isFile || !file.canRead() -> ModelFileAccessState.Unreadable(path)
            else -> ModelFileAccessState.Ready(path, file.length())
        }
    }

    override fun getFileSizeBytes(path: String): Long? {
        val file = File(path)
        return if (file.exists() && file.isFile) file.length() else null
    }

    override fun getUsableSpaceBytes(): Long = resolveModelDir().usableSpace

    override fun listModelDirFiles(): List<StoredModelFileInfo> {
        val files = resolveModelDir().listFiles() ?: return emptyList()
        return files
            .asSequence()
            .filter { file ->
                file.isFile && (
                        file.name.endsWith(".gguf", ignoreCase = true) ||
                                file.name.endsWith(".part", ignoreCase = true)
                        )
            }
            .sortedBy { it.name }
            .map { file ->
                StoredModelFileInfo(
                    fileName = file.name,
                    path = file.absolutePath,
                    sizeBytes = file.length(),
                    isPartFile = file.name.endsWith(".part", ignoreCase = true),
                )
            }
            .toList()
    }

    override fun openPartFileWriter(path: String, append: Boolean): ModelPartFileWriter {
        val file = File(path)
        file.parentFile?.let { parent ->
            if (!parent.exists()) {
                parent.mkdirs()
            }
        }
        val output = BufferedOutputStream(FileOutputStream(file, append), BUFFER_SIZE)
        return object : ModelPartFileWriter {
            override fun write(buffer: ByteArray, offset: Int, length: Int) {
                output.write(buffer, offset, length)
            }

            override fun flush() {
                output.flush()
            }

            override fun close() {
                output.close()
            }
        }
    }

    override fun deleteFile(path: String): Boolean {
        val file = File(path)
        return !file.exists() || file.delete()
    }

    override fun renameAtomically(fromPath: String, toPath: String): Boolean {
        val from = File(fromPath)
        if (!from.exists()) return false
        val to = File(toPath)
        to.parentFile?.let { parent ->
            if (!parent.exists()) {
                parent.mkdirs()
            }
        }
        val fromNio = from.toPath()
        val toNio = to.toPath()
        return try {
            Files.move(
                fromNio,
                toNio,
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
            true
        } catch (_: AtomicMoveNotSupportedException) {
            try {
                Files.move(
                    fromNio,
                    toNio,
                    StandardCopyOption.REPLACE_EXISTING,
                )
                true
            } catch (_: IOException) {
                false
            }
        } catch (_: IOException) {
            false
        }
    }

    override fun computeSha256(path: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        FileInputStream(File(path)).use { input ->
            while (true) {
                val bytesRead = input.read(buffer)
                if (bytesRead == -1) break
                if (bytesRead > 0) {
                    digest.update(buffer, 0, bytesRead)
                }
            }
        }
        return digest.digest().toLowerHexString()
    }

    override fun isMeteredNetwork(): Boolean = false

    private fun resolveModelDir(): File {
        val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
        val dir = if (localAppData != null) {
            File(File(localAppData, "Helldiver_Trainer"), "models")
        } else {
            File(File(System.getProperty("user.home"), ".helldiver_trainer"), "models")
        }
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    private fun ByteArray.toLowerHexString(): String {
        val hexChars = "0123456789abcdef"
        val result = StringBuilder(size * 2)
        for (byte in this) {
            val value = byte.toInt() and 0xFF
            result.append(hexChars[value ushr 4])
            result.append(hexChars[value and 0x0F])
        }
        return result.toString()
    }

    private companion object {
        const val BUFFER_SIZE = 64 * 1024
    }
}

actual fun createPlatformModelStorage(): ModelStoragePlatform = DesktopModelStoragePlatform()
