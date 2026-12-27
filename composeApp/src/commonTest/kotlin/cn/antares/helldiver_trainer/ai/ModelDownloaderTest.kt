package cn.antares.helldiver_trainer.ai

import cn.antares.helldiver_trainer.bridge.ModelFileAccessState
import cn.antares.helldiver_trainer.bridge.ModelPartFileWriter
import cn.antares.helldiver_trainer.bridge.ModelStoragePlatform
import cn.antares.helldiver_trainer.bridge.StoredModelFileInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TestTimeSource

@OptIn(ExperimentalCoroutinesApi::class)
class ModelDownloaderTest {

    private class FakeModelStoragePlatform(
        private val modelDir: String = "/models",
        var availableSpaceBytes: Long = 10L * 1024L * 1024L * 1024L,
        var meteredNetwork: Boolean = false,
        var sha256Provider: (ByteArray) -> String = { bytes ->
            val sum = bytes.fold(0L) { acc, b -> acc + (b.toInt() and 0xFF) }
            "sha-${bytes.size}-$sum"
        },
    ) : ModelStoragePlatform {
        val files: MutableMap<String, ByteArray> = mutableMapOf()
        var flushCount: Int = 0
            private set

        override fun resolveModelDirPath(): String = modelDir

        override fun resolveModelFilePath(fileName: String): String = "$modelDir/$fileName"

        override fun resolvePartFilePath(fileName: String): String = "$modelDir/$fileName.part"

        override fun checkModelFileAccess(path: String): ModelFileAccessState {
            val data = files[path] ?: return ModelFileAccessState.NotFound(path)
            return ModelFileAccessState.Ready(path, data.size.toLong())
        }

        override fun getFileSizeBytes(path: String): Long? = files[path]?.size?.toLong()

        override fun getUsableSpaceBytes(): Long = availableSpaceBytes

        override fun listModelDirFiles(): List<StoredModelFileInfo> =
            files.entries.mapNotNull { (path, data) ->
                if (!path.startsWith("$modelDir/")) return@mapNotNull null
                val name = path.removePrefix("$modelDir/")
                if (name.contains('/')) return@mapNotNull null
                StoredModelFileInfo(
                    fileName = name,
                    path = path,
                    sizeBytes = data.size.toLong(),
                    isPartFile = name.endsWith(".part"),
                )
            }

        override fun openPartFileWriter(path: String, append: Boolean): ModelPartFileWriter {
            val initial = if (append) files[path] ?: ByteArray(0) else ByteArray(0)
            if (!append) {
                files[path] = ByteArray(0)
            }
            val content = initial.toMutableList()
            return object : ModelPartFileWriter {
                override fun write(buffer: ByteArray, offset: Int, length: Int) {
                    for (i in offset until offset + length) {
                        content.add(buffer[i])
                    }
                }

                override fun flush() {
                    flushCount++
                    files[path] = content.toByteArray()
                }

                override fun close() {
                    files[path] = content.toByteArray()
                }
            }
        }

        override fun deleteFile(path: String): Boolean = files.remove(path) != null

        override fun renameAtomically(fromPath: String, toPath: String): Boolean {
            val data = files.remove(fromPath) ?: return false
            files[toPath] = data
            return true
        }

        override fun computeSha256(path: String): String =
            sha256Provider(files[path] ?: ByteArray(0))

        override fun isMeteredNetwork(): Boolean = meteredNetwork
    }

    private data class RecordedHttpRequest(
        val url: String,
        val rangeStartBytes: Long?,
    )

    private class FakeModelHttpTransport(
        private val handler: suspend (url: String, rangeStartBytes: Long?) -> ModelHttpStream,
    ) : ModelHttpTransport {
        val requests: MutableList<RecordedHttpRequest> = mutableListOf()

        override suspend fun <T> openGet(
            url: String,
            rangeStartBytes: Long?,
            block: suspend (ModelHttpStream) -> T,
        ): T {
            requests += RecordedHttpRequest(url = url, rangeStartBytes = rangeStartBytes)
            val stream = handler(url, rangeStartBytes)
            return try {
                block(stream)
            } finally {
                try {
                    stream.close()
                } catch (_: Throwable) {
                }
            }
        }
    }

    private class ByteArrayHttpStream(
        override val statusCode: Int,
        override val contentType: String? = "application/octet-stream",
        private val payload: ByteArray,
        override val contentLength: Long? = payload.size.toLong(),
        private val maxChunkSize: Int = 64,
    ) : ModelHttpStream {
        private var offset = 0

        override suspend fun readChunk(buffer: ByteArray): Int {
            if (offset >= payload.size) return -1
            val count = minOf(buffer.size, maxChunkSize, payload.size - offset)
            payload.copyInto(
                buffer,
                destinationOffset = 0,
                startIndex = offset,
                endIndex = offset + count,
            )
            offset += count
            return count
        }

        override fun close() = Unit
    }

    private fun testSpec(
        payload: ByteArray,
        sha256: String,
        sources: List<ModelDownloadSource> = listOf(
            ModelDownloadSource("Primary", "https://primary.example/model.gguf"),
            ModelDownloadSource("Fallback", "https://fallback.example/model.gguf"),
        ),
    ): LocalModelSpec = LocalModelSpec(
        id = "test-model-v1",
        displayName = "Test Model",
        fileName = "TestModel.gguf",
        sizeBytes = payload.size.toLong(),
        sha256 = sha256,
        downloadSources = sources,
        promptProfile = PromptProfile.MINICPM_NOTHINK_JSON,
        inferenceConfig = LocalModelConfig(),
    )

    @Test
    fun fullStreamingDownloadEmitsEventsVerifiesHashAndRenamesAtomically() = runTest {
        val payload = ByteArray(256) { (it % 251).toByte() }
        val expectedSha = "valid-sha-256"
        val storage = FakeModelStoragePlatform(
            sha256Provider = { data ->
                if (data.contentEquals(payload)) expectedSha else "bad-sha"
            },
        )
        val transport = FakeModelHttpTransport { _, _ ->
            ByteArrayHttpStream(
                statusCode = 200,
                payload = payload,
                maxChunkSize = 64,
            )
        }
        val downloader = KtorModelDownloader(
            transport = transport,
            storage = storage,
            extraSpaceHeadroomBytes = 64L,
        )
        val spec = testSpec(payload = payload, sha256 = expectedSha)
        val events = mutableListOf<ModelDownloadEvent>()

        val result = downloader.download(spec) { events += it }

        val success = assertIs<ModelDownloadResult.Success>(result)
        val targetPath = storage.resolveModelFilePath(spec.fileName)
        val partPath = storage.resolvePartFilePath(spec.fileName)
        assertEquals(targetPath, success.filePath)
        assertEquals(payload.size.toLong(), success.sizeBytes)
        assertEquals("Primary", success.sourceName)
        assertContentEquals(payload, storage.files[targetPath])
        assertNull(storage.files[partPath])

        assertTrue(events.any { it is ModelDownloadEvent.Progress })
        val verifyIdx = events.indexOfFirst { it is ModelDownloadEvent.Verifying }
        val completedIdx = events.indexOfFirst { it is ModelDownloadEvent.Completed }
        assertTrue(verifyIdx >= 0)
        assertTrue(completedIdx > verifyIdx)
        val completed = assertIs<ModelDownloadEvent.Completed>(events[completedIdx])
        assertEquals(targetPath, completed.filePath)
        assertEquals("Primary", completed.sourceName)
    }

    @Test
    fun resumeWith206AppendsRemainingBytesAndPassesVerification() = runTest {
        val fullPayload = ByteArray(200) { (it + 1).toByte() }
        val partialBytes = fullPayload.copyOfRange(0, 80)
        val remainingBytes = fullPayload.copyOfRange(80, 200)
        val expectedSha = "sha-206-ok"

        val storage = FakeModelStoragePlatform(
            sha256Provider = { data ->
                if (data.contentEquals(fullPayload)) expectedSha else "mismatch"
            },
        )
        val spec = testSpec(payload = fullPayload, sha256 = expectedSha)
        val partPath = storage.resolvePartFilePath(spec.fileName)
        storage.files[partPath] = partialBytes

        val transport = FakeModelHttpTransport { _, rangeStart ->
            assertEquals(80L, rangeStart)
            ByteArrayHttpStream(
                statusCode = 206,
                payload = remainingBytes,
            )
        }
        val downloader = KtorModelDownloader(transport, storage, extraSpaceHeadroomBytes = 64L)

        val result = downloader.download(spec) {}

        val success = assertIs<ModelDownloadResult.Success>(result)
        assertEquals(1, transport.requests.size)
        assertEquals(80L, transport.requests.single().rangeStartBytes)
        assertEquals(fullPayload.size.toLong(), success.sizeBytes)
        assertContentEquals(fullPayload, storage.files[storage.resolveModelFilePath(spec.fileName)])
        assertNull(storage.files[partPath])
    }

    @Test
    fun resumeWith200TruncatesExistingPartAndRewritesFullPayload() = runTest {
        val fullPayload = ByteArray(180) { (it * 3).toByte() }
        val stalePart = ByteArray(60) { 0x7F }
        val expectedSha = "sha-200-rewrite-ok"

        val storage = FakeModelStoragePlatform(
            sha256Provider = { data ->
                if (data.contentEquals(fullPayload)) expectedSha else "mismatch"
            },
        )
        val spec = testSpec(payload = fullPayload, sha256 = expectedSha)
        val partPath = storage.resolvePartFilePath(spec.fileName)
        storage.files[partPath] = stalePart

        val transport = FakeModelHttpTransport { _, rangeStart ->
            assertEquals(60L, rangeStart)
            ByteArrayHttpStream(
                statusCode = 200,
                payload = fullPayload,
            )
        }
        val downloader = KtorModelDownloader(transport, storage, extraSpaceHeadroomBytes = 64L)

        val result = downloader.download(spec) {}

        assertIs<ModelDownloadResult.Success>(result)
        assertEquals(60L, transport.requests.single().rangeStartBytes)
        assertContentEquals(fullPayload, storage.files[storage.resolveModelFilePath(spec.fileName)])
        assertNull(storage.files[partPath])
    }

    @Test
    fun primaryHttp404And403FallBackToSecondarySource() = runTest {
        val payload = ByteArray(128) { it.toByte() }
        val expectedSha = "sha-fallback-ok"
        val spec = testSpec(payload = payload, sha256 = expectedSha)

        for (errorCode in listOf(404, 403)) {
            val storage = FakeModelStoragePlatform(
                sha256Provider = { data ->
                    if (data.contentEquals(payload)) expectedSha else "bad"
                },
            )
            val transport = FakeModelHttpTransport { url, _ ->
                if (url.contains("primary")) {
                    ByteArrayHttpStream(
                        statusCode = errorCode,
                        payload = ByteArray(0),
                    )
                } else {
                    ByteArrayHttpStream(
                        statusCode = 200,
                        payload = payload,
                    )
                }
            }
            val downloader = KtorModelDownloader(transport, storage, extraSpaceHeadroomBytes = 64L)

            val result = downloader.download(spec) {}

            val success = assertIs<ModelDownloadResult.Success>(result)
            assertEquals("Fallback", success.sourceName)
            assertEquals(2, transport.requests.size)
            assertContentEquals(payload, storage.files[storage.resolveModelFilePath(spec.fileName)])
        }
    }

    @Test
    fun primaryHtmlErrorPageWith200IsRejectedAndFallsBackToSecondary() = runTest {
        val payload = ByteArray(128) { (it + 7).toByte() }
        val expectedSha = "sha-html-fallback"
        val storage = FakeModelStoragePlatform(
            sha256Provider = { data ->
                if (data.contentEquals(payload)) expectedSha else "bad"
            },
        )
        val spec = testSpec(payload = payload, sha256 = expectedSha)

        val transport = FakeModelHttpTransport { url, _ ->
            if (url.contains("primary")) {
                ByteArrayHttpStream(
                    statusCode = 200,
                    contentType = "text/html; charset=utf-8",
                    payload = "<html>Blocked</html>".encodeToByteArray(),
                )
            } else {
                ByteArrayHttpStream(
                    statusCode = 200,
                    contentType = "application/octet-stream",
                    payload = payload,
                )
            }
        }
        val downloader = KtorModelDownloader(transport, storage, extraSpaceHeadroomBytes = 64L)

        val result = downloader.download(spec) {}

        val success = assertIs<ModelDownloadResult.Success>(result)
        assertEquals("Fallback", success.sourceName)
        assertEquals(2, transport.requests.size)
        assertContentEquals(payload, storage.files[storage.resolveModelFilePath(spec.fileName)])
        assertNull(storage.files[storage.resolvePartFilePath(spec.fileName)])
    }

    @Test
    fun truncatedPrimaryStreamKeepsPartAndSecondarySeamlesslyResumesWithRange() = runTest {
        val fullPayload = ByteArray(240) { (it * 5).toByte() }
        val firstHalf = fullPayload.copyOfRange(0, 100)
        val secondHalf = fullPayload.copyOfRange(100, 240)
        val expectedSha = "sha-truncated-resume"

        val storage = FakeModelStoragePlatform(
            sha256Provider = { data ->
                if (data.contentEquals(fullPayload)) expectedSha else "bad"
            },
        )
        val spec = testSpec(payload = fullPayload, sha256 = expectedSha)
        val transport = FakeModelHttpTransport { url, rangeStart ->
            if (url.contains("primary")) {
                assertNull(rangeStart)
                ByteArrayHttpStream(
                    statusCode = 200,
                    payload = firstHalf,
                    contentLength = fullPayload.size.toLong(),
                )
            } else {
                assertEquals(100L, rangeStart)
                ByteArrayHttpStream(
                    statusCode = 206,
                    payload = secondHalf,
                )
            }
        }
        val downloader = KtorModelDownloader(transport, storage, extraSpaceHeadroomBytes = 64L)

        val result = downloader.download(spec) {}

        val success = assertIs<ModelDownloadResult.Success>(result)
        assertEquals("Fallback", success.sourceName)
        assertEquals(2, transport.requests.size)
        assertNull(transport.requests[0].rangeStartBytes)
        assertEquals(100L, transport.requests[1].rangeStartBytes)
        assertContentEquals(fullPayload, storage.files[storage.resolveModelFilePath(spec.fileName)])
        assertNull(storage.files[storage.resolvePartFilePath(spec.fileName)])
    }

    @Test
    fun insufficientSpaceReturnsImmediatelyWithoutIssuingHttpRequests() = runTest {
        val payload = ByteArray(1000) { 1 }
        val spec = testSpec(payload = payload, sha256 = "any")
        val headroom = 500L
        val storage = FakeModelStoragePlatform(
            availableSpaceBytes = 1499L,
        )
        val transport = FakeModelHttpTransport { _, _ ->
            error("Should not issue HTTP requests when disk space is insufficient")
        }
        val downloader = KtorModelDownloader(
            transport = transport,
            storage = storage,
            extraSpaceHeadroomBytes = headroom,
        )

        val result = downloader.download(spec) {}

        val insufficient = assertIs<ModelDownloadResult.InsufficientSpace>(result)
        assertEquals(1500L, insufficient.requiredBytes)
        assertEquals(1499L, insufficient.availableBytes)
        assertTrue(transport.requests.isEmpty())
    }

    @Test
    fun sha256FailureDeletesCorruptPartTriesNextSourceAndLeavesNoDirtyFilesOnTotalFailure() =
        runTest {
            val goodPayload = ByteArray(128) { 0x2A }
            val badPayload = ByteArray(128) { 0x11 }
            val expectedSha = "expected-valid-sha"
            val spec = testSpec(payload = goodPayload, sha256 = expectedSha)

            // 主源校验失败删除损坏 .part 后切到备源成功
            val recoverStorage = FakeModelStoragePlatform(
                sha256Provider = { data ->
                    if (data.contentEquals(goodPayload)) expectedSha else "corrupt-sha"
                },
            )
            val recoverTransport = FakeModelHttpTransport { url, rangeStart ->
                assertNull(rangeStart)
                val body = if (url.contains("primary")) badPayload else goodPayload
                ByteArrayHttpStream(statusCode = 200, payload = body)
            }
            val recoverDownloader =
                KtorModelDownloader(recoverTransport, recoverStorage, extraSpaceHeadroomBytes = 64L)
            val recoverResult = recoverDownloader.download(spec) {}
            val success = assertIs<ModelDownloadResult.Success>(recoverResult)
            assertEquals("Fallback", success.sourceName)
            assertContentEquals(
                goodPayload,
                recoverStorage.files[recoverStorage.resolveModelFilePath(spec.fileName)],
            )
            assertNull(recoverStorage.files[recoverStorage.resolvePartFilePath(spec.fileName)])

            // 全源校验失败时返回 Failed 且不留目标文件或 .part 脏文件
            val failStorage = FakeModelStoragePlatform(
                sha256Provider = { "always-mismatch" },
            )
            val failTransport = FakeModelHttpTransport { _, _ ->
                ByteArrayHttpStream(statusCode = 200, payload = badPayload)
            }
            val failDownloader =
                KtorModelDownloader(failTransport, failStorage, extraSpaceHeadroomBytes = 64L)
            val failResult = failDownloader.download(spec) {}
            val failed = assertIs<ModelDownloadResult.Failed>(failResult)
            assertEquals(2, failed.errorsBySource.size)
            assertFalse(failStorage.files.containsKey(failStorage.resolveModelFilePath(spec.fileName)))
            assertFalse(failStorage.files.containsKey(failStorage.resolvePartFilePath(spec.fileName)))
        }

    @Test
    fun coroutineCancellationFlushesPartFilePreservesItAndRethrowsCancellationException() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val chunk1 = ByteArray(96) { 0x33 }
            val fullPayload = ByteArray(256) { 0x33 }
            val spec = testSpec(payload = fullPayload, sha256 = "unused")
            val storage = FakeModelStoragePlatform()
            val firstChunkWritten = CompletableDeferred<Unit>()
            val blockSecondRead = CompletableDeferred<Unit>()

            val transport = FakeModelHttpTransport { _, _ ->
                object : ModelHttpStream {
                    override val statusCode: Int = 200
                    override val contentType: String = "application/octet-stream"
                    override val contentLength: Long = fullPayload.size.toLong()
                    private var step = 0

                    override suspend fun readChunk(buffer: ByteArray): Int {
                        return when (step++) {
                            0 -> {
                                chunk1.copyInto(buffer)
                                chunk1.size
                            }

                            else -> {
                                firstChunkWritten.complete(Unit)
                                blockSecondRead.await()
                                -1
                            }
                        }
                    }

                    override fun close() = Unit
                }
            }
            val downloader = KtorModelDownloader(transport, storage, extraSpaceHeadroomBytes = 64L)

            var caughtCancellation: CancellationException? = null
            val job = launch(dispatcher) {
                try {
                    downloader.download(spec) {}
                } catch (e: CancellationException) {
                    caughtCancellation = e
                    throw e
                }
            }

            dispatcher.scheduler.advanceUntilIdle()
            assertTrue(firstChunkWritten.isCompleted)

            job.cancel()
            dispatcher.scheduler.advanceUntilIdle()

            assertNotNull(caughtCancellation)
            val partPath = storage.resolvePartFilePath(spec.fileName)
            val targetPath = storage.resolveModelFilePath(spec.fileName)
            assertTrue(storage.flushCount >= 1)
            assertContentEquals(chunk1, storage.files[partPath])
            assertNull(storage.files[targetPath])
        }

    @Test
    fun progressCallbacksAreThrottledStrictlyByTimeIntervalEvenUnderHighThroughput() = runTest {
        val chunkSize = 64 * 1024
        val chunkCount = 16 // 1 MiB total (> old 256 KB threshold)
        val payload = ByteArray(chunkSize * chunkCount) { (it % 251).toByte() }
        val expectedSha = "sha-throttled"
        val storage = FakeModelStoragePlatform(
            sha256Provider = { data ->
                if (data.contentEquals(payload)) expectedSha else "bad-sha"
            },
        )
        val timeSource = TestTimeSource()
        val transport = FakeModelHttpTransport { _, _ ->
            object : ModelHttpStream {
                override val statusCode: Int = 200
                override val contentType: String = "application/octet-stream"
                override val contentLength: Long = payload.size.toLong()
                private var index = 0

                override suspend fun readChunk(buffer: ByteArray): Int {
                    if (index >= chunkCount) return -1
                    val start = index * chunkSize
                    payload.copyInto(buffer, 0, start, start + chunkSize)
                    index++
                    timeSource += 100.milliseconds
                    return chunkSize
                }

                override fun close() = Unit
            }
        }
        val downloader = KtorModelDownloader(
            transport = transport,
            storage = storage,
            extraSpaceHeadroomBytes = 64L,
            progressIntervalMs = 500L,
            timeSource = timeSource,
        )
        val spec = testSpec(payload = payload, sha256 = expectedSha)
        val progressEvents = mutableListOf<ModelDownloadProgress>()

        val result = downloader.download(spec) { event ->
            if (event is ModelDownloadEvent.Progress) {
                progressEvents += event.progress
            }
        }

        assertIs<ModelDownloadResult.Success>(result)
        // 初始 0ms + 500ms + 1000ms + 1500ms + 末尾 1600ms，共 5 次（而非 16 次）
        assertEquals(5, progressEvents.size)
        assertEquals(0L, progressEvents.first().downloadedBytes)
        assertEquals(payload.size.toLong(), progressEvents.last().downloadedBytes)
        assertTrue(progressEvents.drop(1).all { it.speedBytesPerSec > 0L })
    }
}
