package cn.antares.helldiver_trainer.ai

import cn.antares.helldiver_trainer.bridge.ModelStoragePlatform
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.contentLength
import io.ktor.http.contentType
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.CancellationException
import kotlin.time.TimeMark
import kotlin.time.TimeSource

data class ModelDownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val speedBytesPerSec: Long,
    val sourceName: String,
)

sealed interface ModelDownloadEvent {
    data class Progress(val progress: ModelDownloadProgress) : ModelDownloadEvent
    data class Verifying(val sourceName: String, val totalBytes: Long) : ModelDownloadEvent
    data class Completed(
        val filePath: String,
        val sizeBytes: Long,
        val sourceName: String,
    ) : ModelDownloadEvent
}

sealed interface ModelDownloadResult {
    data class Success(
        val filePath: String,
        val sizeBytes: Long,
        val sourceName: String,
    ) : ModelDownloadResult

    data class InsufficientSpace(
        val requiredBytes: Long,
        val availableBytes: Long,
    ) : ModelDownloadResult

    data class Failed(
        val message: String,
        val errorsBySource: List<String> = emptyList(),
    ) : ModelDownloadResult
}

interface ModelHttpStream : AutoCloseable {
    val statusCode: Int
    val contentType: String?
    val contentLength: Long?

    /**
     * 读取最多 `buffer.size` 字节到 [buffer]，到达流末尾时返回 `-1`。
     */
    suspend fun readChunk(buffer: ByteArray): Int
}

interface ModelHttpTransport {
    suspend fun <T> openGet(
        url: String,
        rangeStartBytes: Long?,
        block: suspend (ModelHttpStream) -> T,
    ): T
}

class KtorModelHttpTransport(
    private val httpClient: HttpClient,
) : ModelHttpTransport {
    override suspend fun <T> openGet(
        url: String,
        rangeStartBytes: Long?,
        block: suspend (ModelHttpStream) -> T,
    ): T {
        return httpClient.prepareGet(url) {
            if (rangeStartBytes != null && rangeStartBytes > 0L) {
                header(HttpHeaders.Range, "bytes=$rangeStartBytes-")
            }
        }.execute { response ->
            val channel = response.bodyAsChannel()
            val stream = object : ModelHttpStream {
                override val statusCode: Int = response.status.value
                override val contentType: String? = response.contentType()?.toString()
                override val contentLength: Long? = response.contentLength()

                override suspend fun readChunk(buffer: ByteArray): Int =
                    channel.readAvailable(buffer, 0, buffer.size)

                override fun close() {
                    try {
                        channel.cancel(null)
                    } catch (_: Throwable) {
                    }
                }
            }
            try {
                block(stream)
            } finally {
                try {
                    stream.close()
                } catch (_: Throwable) {
                }
            }
        }
    }
}

interface ModelDownloader {
    suspend fun download(
        spec: LocalModelSpec,
        onEvent: (ModelDownloadEvent) -> Unit,
    ): ModelDownloadResult
}

class KtorModelDownloader(
    private val transport: ModelHttpTransport,
    private val storage: ModelStoragePlatform,
    private val extraSpaceHeadroomBytes: Long = 200L * 1024L * 1024L,
    private val progressIntervalMs: Long = DEFAULT_PROGRESS_INTERVAL_MS,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) : ModelDownloader {

    constructor(
        httpClient: HttpClient,
        storage: ModelStoragePlatform,
        extraSpaceHeadroomBytes: Long = 200L * 1024L * 1024L,
        progressIntervalMs: Long = DEFAULT_PROGRESS_INTERVAL_MS,
        timeSource: TimeSource = TimeSource.Monotonic,
    ) : this(
        transport = KtorModelHttpTransport(httpClient),
        storage = storage,
        extraSpaceHeadroomBytes = extraSpaceHeadroomBytes,
        progressIntervalMs = progressIntervalMs,
        timeSource = timeSource,
    )

    override suspend fun download(
        spec: LocalModelSpec,
        onEvent: (ModelDownloadEvent) -> Unit,
    ): ModelDownloadResult {
        if (spec.downloadSources.isEmpty()) {
            return ModelDownloadResult.Failed("未配置可用的模型下载源")
        }

        val targetPath = storage.resolveModelFilePath(spec.fileName)
        val partPath = storage.resolvePartFilePath(spec.fileName)

        // 清理超长的异常 .part 文件
        val initialPartSize = (storage.getFileSizeBytes(partPath) ?: 0L).coerceAtLeast(0L)
        if (spec.sizeBytes > 0L && initialPartSize > spec.sizeBytes) {
            storage.deleteFile(partPath)
        }
        val existingBytes = (storage.getFileSizeBytes(partPath) ?: 0L).coerceAtLeast(0L)

        // 磁盘可用空间检查
        if (spec.sizeBytes > 0L) {
            val needed =
                (spec.sizeBytes - existingBytes).coerceAtLeast(0L) + extraSpaceHeadroomBytes
            val available = storage.getUsableSpaceBytes()
            if (available < needed) {
                return ModelDownloadResult.InsufficientSpace(
                    requiredBytes = needed,
                    availableBytes = available,
                )
            }
        }

        // 若 .part 大小已恰好等于目标大小，直接校验并落盘
        if (spec.sizeBytes > 0L && existingBytes == spec.sizeBytes) {
            val verifiedResult = verifyAndPromotePart(
                spec = spec,
                partPath = partPath,
                targetPath = targetPath,
                actualSize = existingBytes,
                sourceName = LOCAL_CACHE_SOURCE_NAME,
                onEvent = onEvent,
            )
            when (verifiedResult) {
                is VerifyOutcome.Success -> return verifiedResult.result
                is VerifyOutcome.Failure -> {
                    storage.deleteFile(partPath)
                }
            }
        }

        val errors = mutableListOf<String>()
        for (source in spec.downloadSources) {
            try {
                when (
                    val outcome = downloadFromSource(
                        source = source,
                        spec = spec,
                        partPath = partPath,
                        targetPath = targetPath,
                        onEvent = onEvent,
                    )
                ) {
                    is SourceAttemptOutcome.Success -> return outcome.result
                    is SourceAttemptOutcome.Failed -> errors += outcome.error
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                errors += "${source.name}: ${t.message ?: t::class.simpleName ?: "未知网络错误"}"
            }
        }

        return ModelDownloadResult.Failed(
            message = errors.joinToString("；"),
            errorsBySource = errors,
        )
    }

    private suspend fun downloadFromSource(
        source: ModelDownloadSource,
        spec: LocalModelSpec,
        partPath: String,
        targetPath: String,
        onEvent: (ModelDownloadEvent) -> Unit,
    ): SourceAttemptOutcome {
        var existingBytes = (storage.getFileSizeBytes(partPath) ?: 0L).coerceAtLeast(0L)
        if (spec.sizeBytes > 0L && existingBytes > spec.sizeBytes) {
            storage.deleteFile(partPath)
            existingBytes = 0L
        }

        var retriedAfter416 = false
        while (true) {
            val rangeStart = existingBytes.takeIf { it > 0L }
            val streamOutcome = transport.openGet(
                url = source.url,
                rangeStartBytes = rangeStart,
            ) { stream ->
                when (stream.statusCode) {
                    416 -> {
                        if (spec.sizeBytes > 0L && existingBytes == spec.sizeBytes) {
                            StreamReadOutcome.ReadyToVerify(existingBytes)
                        } else if (!retriedAfter416) {
                            StreamReadOutcome.RetryFromScratch
                        } else {
                            StreamReadOutcome.Error("${source.name}: HTTP 416 Range 不可用")
                        }
                    }

                    200, 206 -> {
                        val contentType = stream.contentType?.lowercase()
                        if (contentType != null &&
                            (contentType.contains("text/html") || contentType.contains("application/json"))
                        ) {
                            StreamReadOutcome.Error("${source.name}: 响应内容类型异常 (${stream.contentType})")
                        } else {
                            val append = stream.statusCode == 206 && existingBytes > 0L
                            val initialWritten = if (append) existingBytes else 0L
                            val totalBytes = when {
                                spec.sizeBytes > 0L -> spec.sizeBytes
                                stream.contentLength != null -> initialWritten + stream.contentLength!!
                                else -> 0L
                            }
                            val writtenBytes = streamToPartFile(
                                stream = stream,
                                partPath = partPath,
                                append = append,
                                initialWrittenBytes = initialWritten,
                                totalBytes = totalBytes,
                                sourceName = source.name,
                                onEvent = onEvent,
                            )
                            StreamReadOutcome.ReadyToVerify(writtenBytes)
                        }
                    }

                    else -> StreamReadOutcome.Error("${source.name}: HTTP ${stream.statusCode}")
                }
            }

            when (streamOutcome) {
                is StreamReadOutcome.RetryFromScratch -> {
                    retriedAfter416 = true
                    storage.deleteFile(partPath)
                    existingBytes = 0L
                    continue
                }

                is StreamReadOutcome.Error -> return SourceAttemptOutcome.Failed(streamOutcome.error)
                is StreamReadOutcome.ReadyToVerify -> {
                    val actualPartSize =
                        storage.getFileSizeBytes(partPath) ?: streamOutcome.writtenBytes
                    if (spec.sizeBytes > 0L) {
                        if (actualPartSize < spec.sizeBytes) {
                            // 截断未下完：保留 .part 以便切到下一源继续断点续传
                            return SourceAttemptOutcome.Failed(
                                "${source.name}: 下载中断 ($actualPartSize/${spec.sizeBytes} bytes)",
                            )
                        }
                        if (actualPartSize > spec.sizeBytes) {
                            storage.deleteFile(partPath)
                            return SourceAttemptOutcome.Failed(
                                "${source.name}: 下载文件超出预期大小 ($actualPartSize > ${spec.sizeBytes})",
                            )
                        }
                    }

                    return when (
                        val verifyOutcome = verifyAndPromotePart(
                            spec = spec,
                            partPath = partPath,
                            targetPath = targetPath,
                            actualSize = actualPartSize,
                            sourceName = source.name,
                            onEvent = onEvent,
                        )
                    ) {
                        is VerifyOutcome.Success -> SourceAttemptOutcome.Success(verifyOutcome.result)
                        is VerifyOutcome.Failure -> {
                            storage.deleteFile(partPath)
                            SourceAttemptOutcome.Failed(verifyOutcome.error)
                        }
                    }
                }
            }
        }
    }

    private suspend fun streamToPartFile(
        stream: ModelHttpStream,
        partPath: String,
        append: Boolean,
        initialWrittenBytes: Long,
        totalBytes: Long,
        sourceName: String,
        onEvent: (ModelDownloadEvent) -> Unit,
    ): Long {
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        var writtenBytes = initialWrittenBytes
        var bytesSinceLastProgress = 0L
        var totalStreamBytes = 0L
        var smoothedSpeed = 0L
        var lastProgressMark: TimeMark = timeSource.markNow()
        val streamStartMark: TimeMark = timeSource.markNow()

        onEvent(
            ModelDownloadEvent.Progress(
                ModelDownloadProgress(
                    downloadedBytes = writtenBytes,
                    totalBytes = totalBytes,
                    speedBytesPerSec = 0L,
                    sourceName = sourceName,
                ),
            ),
        )

        var normalCompletion = false
        val writer = storage.openPartFileWriter(partPath, append = append)
        try {
            while (true) {
                val read = stream.readChunk(buffer)
                if (read < 0) break
                if (read == 0) continue

                writer.write(buffer, 0, read)
                writtenBytes += read
                bytesSinceLastProgress += read
                totalStreamBytes += read

                val elapsed = lastProgressMark.elapsedNow()
                if (elapsed.inWholeMilliseconds >= progressIntervalMs) {
                    val windowSec = elapsed.inWholeNanoseconds / 1_000_000_000.0
                    val instantSpeed = if (windowSec > 0.0) {
                        (bytesSinceLastProgress / windowSec).toLong()
                    } else {
                        val totalSec =
                            streamStartMark.elapsedNow().inWholeNanoseconds / 1_000_000_000.0
                        if (totalSec > 0.0) (totalStreamBytes / totalSec).toLong() else 0L
                    }
                    smoothedSpeed = if (smoothedSpeed == 0L) {
                        instantSpeed
                    } else {
                        ((smoothedSpeed * 0.7) + (instantSpeed * 0.3)).toLong()
                    }
                    lastProgressMark = timeSource.markNow()
                    bytesSinceLastProgress = 0L
                    onEvent(
                        ModelDownloadEvent.Progress(
                            ModelDownloadProgress(
                                downloadedBytes = writtenBytes,
                                totalBytes = totalBytes,
                                speedBytesPerSec = smoothedSpeed,
                                sourceName = sourceName,
                            ),
                        ),
                    )
                }
            }

            if (bytesSinceLastProgress > 0L) {
                val totalSec = streamStartMark.elapsedNow().inWholeNanoseconds / 1_000_000_000.0
                val finalSpeed = if (smoothedSpeed > 0L) {
                    smoothedSpeed
                } else if (totalSec > 0.0) {
                    (totalStreamBytes / totalSec).toLong()
                } else {
                    0L
                }
                onEvent(
                    ModelDownloadEvent.Progress(
                        ModelDownloadProgress(
                            downloadedBytes = writtenBytes,
                            totalBytes = totalBytes,
                            speedBytesPerSec = finalSpeed,
                            sourceName = sourceName,
                        ),
                    ),
                )
            }

            writer.flush()
            normalCompletion = true
        } finally {
            if (normalCompletion) {
                writer.close()
            } else {
                // 取消或异常中断时尽可能刷盘并释放句柄，同时保留 .part 文件供后续断点续传
                try {
                    writer.flush()
                } catch (_: Throwable) {
                }
                try {
                    writer.close()
                } catch (_: Throwable) {
                }
            }
        }
        return writtenBytes
    }

    private fun verifyAndPromotePart(
        spec: LocalModelSpec,
        partPath: String,
        targetPath: String,
        actualSize: Long,
        sourceName: String,
        onEvent: (ModelDownloadEvent) -> Unit,
    ): VerifyOutcome {
        onEvent(
            ModelDownloadEvent.Verifying(
                sourceName = sourceName,
                totalBytes = actualSize,
            ),
        )
        val actualSha = storage.computeSha256(partPath)
        if (!actualSha.equals(spec.sha256, ignoreCase = true)) {
            return VerifyOutcome.Failure("$sourceName: SHA-256 校验失败")
        }
        val renamed = storage.renameAtomically(partPath, targetPath)
        if (!renamed) {
            return VerifyOutcome.Failure("$sourceName: 模型文件写入目标路径失败")
        }
        onEvent(
            ModelDownloadEvent.Completed(
                filePath = targetPath,
                sizeBytes = actualSize,
                sourceName = sourceName,
            ),
        )
        return VerifyOutcome.Success(
            ModelDownloadResult.Success(
                filePath = targetPath,
                sizeBytes = actualSize,
                sourceName = sourceName,
            ),
        )
    }

    private sealed interface SourceAttemptOutcome {
        data class Success(val result: ModelDownloadResult.Success) : SourceAttemptOutcome
        data class Failed(val error: String) : SourceAttemptOutcome
    }

    private sealed interface StreamReadOutcome {
        data object RetryFromScratch : StreamReadOutcome
        data class Error(val error: String) : StreamReadOutcome
        data class ReadyToVerify(val writtenBytes: Long) : StreamReadOutcome
    }

    private sealed interface VerifyOutcome {
        data class Success(val result: ModelDownloadResult.Success) : VerifyOutcome
        data class Failure(val error: String) : VerifyOutcome
    }

    companion object {
        private const val STREAM_BUFFER_BYTES = 64 * 1024
        private const val DEFAULT_PROGRESS_INTERVAL_MS = 500L
        private const val LOCAL_CACHE_SOURCE_NAME = "本地缓存"
    }
}
