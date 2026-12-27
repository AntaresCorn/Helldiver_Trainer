package cn.antares.helldiver_trainer.ai

import cn.antares.helldiver_trainer.bridge.ModelFileAccessState
import cn.antares.helldiver_trainer.bridge.ModelPartFileWriter
import cn.antares.helldiver_trainer.bridge.ModelStoragePlatform
import cn.antares.helldiver_trainer.bridge.StoredModelFileInfo
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalModelManagerTest {

    private class FakeModelStoragePlatform(
        private val modelDir: String = "/models",
        var availableSpaceBytes: Long = 10L * 1024L * 1024L * 1024L,
        var meteredNetwork: Boolean = false,
        var sha256Provider: (ByteArray) -> String = { "fake-sha" },
    ) : ModelStoragePlatform {
        val files: MutableMap<String, ByteArray> = mutableMapOf()
        val unreadablePaths: MutableSet<String> = mutableSetOf()

        override fun resolveModelDirPath(): String = modelDir

        override fun resolveModelFilePath(fileName: String): String = "$modelDir/$fileName"

        override fun resolvePartFilePath(fileName: String): String = "$modelDir/$fileName.part"

        override fun checkModelFileAccess(path: String): ModelFileAccessState {
            if (path in unreadablePaths) return ModelFileAccessState.Unreadable(path)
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
            val content = initial.toMutableList()
            return object : ModelPartFileWriter {
                override fun write(buffer: ByteArray, offset: Int, length: Int) {
                    for (i in offset until offset + length) {
                        content.add(buffer[i])
                    }
                }

                override fun flush() {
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

    private class FakeModelDownloader(
        private val onDownload: suspend (
            spec: LocalModelSpec,
            onEvent: (ModelDownloadEvent) -> Unit,
        ) -> ModelDownloadResult,
    ) : ModelDownloader {
        var downloadCalls: Int = 0
            private set

        override suspend fun download(
            spec: LocalModelSpec,
            onEvent: (ModelDownloadEvent) -> Unit,
        ): ModelDownloadResult {
            downloadCalls++
            return onDownload(spec, onEvent)
        }
    }

    private fun spec(
        id: String,
        fileName: String,
        sizeBytes: Long = 1024L * 1024L * 10L,
        compatibleWithCurrentApp: Boolean = true,
    ): LocalModelSpec = LocalModelSpec(
        id = id,
        displayName = id,
        fileName = fileName,
        sizeBytes = sizeBytes,
        sha256 = "0".repeat(64),
        downloadSources = listOf(ModelDownloadSource("Mirror", "https://mirror.example/$fileName")),
        promptProfile = PromptProfile.MINICPM_NOTHINK_JSON,
        inferenceConfig = LocalModelConfig(),
        compatibleWithCurrentApp = compatibleWithCurrentApp,
    )

    @Test
    fun `first launch download verifies transitions to READY then loadModel and unloadModel`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val storage = FakeModelStoragePlatform()
            val v1 =
                spec(id = "model-v1", fileName = "ModelV1.gguf", sizeBytes = 512L * 1024L * 1024L)
            val downloadGate = CompletableDeferred<Unit>()
            val loadGate = CompletableDeferred<Boolean>()
            val unloadGate = CompletableDeferred<Unit>()
            var loadInvocations = 0
            var unloadInvocations = 0
            var persistedId: String? = null

            val downloader = FakeModelDownloader { target, onEvent ->
                onEvent(
                    ModelDownloadEvent.Progress(
                        ModelDownloadProgress(
                            downloadedBytes = target.sizeBytes / 2,
                            totalBytes = target.sizeBytes,
                            speedBytesPerSec = 1024L * 1024L,
                            sourceName = "Mirror",
                        ),
                    ),
                )
                downloadGate.await()
                onEvent(
                    ModelDownloadEvent.Verifying(
                        sourceName = "Mirror",
                        totalBytes = target.sizeBytes,
                    ),
                )
                val targetPath = storage.resolveModelFilePath(target.fileName)
                storage.files[targetPath] = ByteArray(1024)
                onEvent(
                    ModelDownloadEvent.Completed(
                        filePath = targetPath,
                        sizeBytes = target.sizeBytes,
                        sourceName = "Mirror",
                    ),
                )
                ModelDownloadResult.Success(targetPath, target.sizeBytes, "Mirror")
            }

            val manager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = storage,
                downloader = downloader,
                activeModelIdGetter = { persistedId },
                activeModelIdSetter = { persistedId = it },
                recommendedSpec = v1,
                legacySpecs = emptyList(),
                ioDispatcher = dispatcher,
                modelLoader = { _, _ ->
                    loadInvocations++
                    loadGate.await()
                },
                modelUnloader = {
                    unloadInvocations++
                    unloadGate.await()
                },
                initialModelLoaded = false,
                scope = TestScope(dispatcher),
            )

            assertEquals(ModelDownloadStatus.NOT_DOWNLOADED, manager.state.value.downloadStatus)
            assertEquals(ModelLoadStatus.IDLE, manager.state.value.status)

            manager.startOrResumeDownload()
            dispatcher.scheduler.runCurrent()
            assertEquals(ModelDownloadStatus.DOWNLOADING, manager.state.value.downloadStatus)
            assertEquals(v1.sizeBytes / 2, manager.state.value.downloadedBytes)

            downloadGate.complete(Unit)
            dispatcher.scheduler.runCurrent()

            // 下载完成后自动触发挂载进入 LOADING
            assertEquals(ModelDownloadStatus.READY, manager.state.value.downloadStatus)
            assertEquals(v1.id, persistedId)
            assertEquals(ModelLoadStatus.LOADING, manager.state.value.status)

            // 挂载中重复加载或卸载均被忽略
            manager.loadModel()
            manager.unloadModel()
            dispatcher.scheduler.runCurrent()
            assertEquals(1, loadInvocations)
            assertEquals(ModelLoadStatus.LOADING, manager.state.value.status)

            loadGate.complete(true)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ModelLoadStatus.LOADED, manager.state.value.status)

            // 已挂载后重复加载被忽略
            manager.loadModel()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, loadInvocations)

            manager.unloadModel()
            assertEquals(ModelLoadStatus.UNLOADING, manager.state.value.status)
            manager.unloadModel()
            manager.loadModel()
            dispatcher.scheduler.runCurrent()
            assertEquals(1, unloadInvocations)

            unloadGate.complete(Unit)
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ModelLoadStatus.IDLE, manager.state.value.status)
            assertEquals("模型已卸载", manager.state.value.statusMessage)
        }

    @Test
    fun `pauseDownload preserves part file and resumes then cancelDownloadAndDiscardPart clears part`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val storage = FakeModelStoragePlatform()
            val v1 = spec(id = "model-v1", fileName = "ModelV1.gguf", sizeBytes = 4096L)
            val partPath = storage.resolvePartFilePath(v1.fileName)
            val targetPath = storage.resolveModelFilePath(v1.fileName)
            val pauseGate = CompletableDeferred<Unit>()
            var attempt = 0

            val downloader = FakeModelDownloader { target, onEvent ->
                attempt++
                if (attempt == 1) {
                    storage.files[partPath] = ByteArray(1024)
                    onEvent(
                        ModelDownloadEvent.Progress(
                            ModelDownloadProgress(1024L, target.sizeBytes, 512L, "Mirror"),
                        ),
                    )
                    pauseGate.await()
                    ModelDownloadResult.Failed("unexpected")
                } else {
                    storage.files.remove(partPath)
                    storage.files[targetPath] = ByteArray(target.sizeBytes.toInt())
                    onEvent(
                        ModelDownloadEvent.Progress(
                            ModelDownloadProgress(
                                target.sizeBytes,
                                target.sizeBytes,
                                1024L,
                                "Mirror",
                            ),
                        ),
                    )
                    onEvent(ModelDownloadEvent.Verifying("Mirror", target.sizeBytes))
                    onEvent(ModelDownloadEvent.Completed(targetPath, target.sizeBytes, "Mirror"))
                    ModelDownloadResult.Success(targetPath, target.sizeBytes, "Mirror")
                }
            }

            val manager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = storage,
                downloader = downloader,
                recommendedSpec = v1,
                legacySpecs = emptyList(),
                ioDispatcher = dispatcher,
                modelLoader = { _, _ -> true },
                scope = TestScope(dispatcher),
            )

            // 1) 下载中暂停 → 保留 .part 并进入 PAUSED
            manager.startOrResumeDownload()
            dispatcher.scheduler.runCurrent()
            assertEquals(ModelDownloadStatus.DOWNLOADING, manager.state.value.downloadStatus)

            manager.pauseDownload()
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(ModelDownloadStatus.PAUSED, manager.state.value.downloadStatus)
            assertEquals(1024L, manager.state.value.downloadedBytes)
            assertEquals(1024L, storage.getFileSizeBytes(partPath))

            // 2) 再次 startOrResumeDownload 续传完成并自动挂载
            manager.startOrResumeDownload()
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(ModelDownloadStatus.READY, manager.state.value.downloadStatus)
            assertEquals(ModelLoadStatus.LOADED, manager.state.value.status)
            assertNull(storage.getFileSizeBytes(partPath))
            assertEquals(4096L, storage.getFileSizeBytes(targetPath))

            // 3) 测试取消并丢弃 .part
            storage.files.clear()
            attempt = 0
            val cancelGate = CompletableDeferred<Unit>()
            val cancelDownloader = FakeModelDownloader { target, onEvent ->
                storage.files[partPath] = ByteArray(768)
                onEvent(
                    ModelDownloadEvent.Progress(
                        ModelDownloadProgress(768L, target.sizeBytes, 256L, "Mirror"),
                    ),
                )
                cancelGate.await()
                ModelDownloadResult.Failed("cancelled")
            }
            val cancelManager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = storage,
                downloader = cancelDownloader,
                recommendedSpec = v1,
                legacySpecs = emptyList(),
                ioDispatcher = dispatcher,
                scope = TestScope(dispatcher),
            )

            cancelManager.startOrResumeDownload()
            dispatcher.scheduler.runCurrent()
            cancelManager.cancelDownloadAndDiscardPart()
            dispatcher.scheduler.advanceUntilIdle()

            assertNull(storage.getFileSizeBytes(partPath))
            assertEquals(
                ModelDownloadStatus.NOT_DOWNLOADED,
                cancelManager.state.value.downloadStatus,
            )
            assertEquals(0L, cancelManager.state.value.downloadedBytes)
        }

    @Test
    fun `deleteActiveModel unloads active model deletes files clears activeModelId and resets status`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val storage = FakeModelStoragePlatform()
            val v1 = spec(id = "model-v1", fileName = "ModelV1.gguf", sizeBytes = 2048L)
            val modelPath = storage.resolveModelFilePath(v1.fileName)
            val partPath = storage.resolvePartFilePath(v1.fileName)
            storage.files[modelPath] = ByteArray(2048)
            storage.files[partPath] = ByteArray(128)
            var persistedId: String? = v1.id
            var unloadCount = 0

            val manager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = storage,
                downloader = FakeModelDownloader { _, _ -> ModelDownloadResult.Failed("unused") },
                activeModelIdGetter = { persistedId },
                activeModelIdSetter = { persistedId = it },
                recommendedSpec = v1,
                legacySpecs = emptyList(),
                ioDispatcher = dispatcher,
                modelLoader = { _, _ -> true },
                modelUnloader = { unloadCount++ },
                initialModelLoaded = false,
                scope = TestScope(dispatcher),
            )

            manager.loadModel()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ModelLoadStatus.LOADED, manager.state.value.status)

            manager.deleteActiveModel()
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(1, unloadCount)
            assertEquals(ModelLoadStatus.IDLE, manager.state.value.status)
            assertEquals(ModelDownloadStatus.NOT_DOWNLOADED, manager.state.value.downloadStatus)
            assertNull(persistedId)
            assertNull(storage.getFileSizeBytes(modelPath))
            assertNull(storage.getFileSizeBytes(partPath))
        }

    @Test
    fun `compatible legacy upgrade keeps v1 usable until v2 finishes then auto-unloads switches and cleans v1`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val storage = FakeModelStoragePlatform()
            val v1Compatible = spec(
                id = "model-v1",
                fileName = "ModelV1.gguf",
                sizeBytes = 1024L,
                compatibleWithCurrentApp = true,
            )
            val v2Recommended = spec(
                id = "model-v2",
                fileName = "ModelV2.gguf",
                sizeBytes = 2048L,
                compatibleWithCurrentApp = true,
            )
            val v1Path = storage.resolveModelFilePath(v1Compatible.fileName)
            val v2Path = storage.resolveModelFilePath(v2Recommended.fileName)
            storage.files[v1Path] = ByteArray(1024)

            var persistedId: String? = v1Compatible.id
            var loadedSpecId: String? = null
            var unloadCount = 0

            val downloader = FakeModelDownloader { target, onEvent ->
                assertEquals(v2Recommended.id, target.id)
                storage.files[v2Path] = ByteArray(2048)
                onEvent(ModelDownloadEvent.Verifying("Mirror", target.sizeBytes))
                onEvent(ModelDownloadEvent.Completed(v2Path, target.sizeBytes, "Mirror"))
                ModelDownloadResult.Success(v2Path, target.sizeBytes, "Mirror")
            }

            val manager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = storage,
                downloader = downloader,
                activeModelIdGetter = { persistedId },
                activeModelIdSetter = { persistedId = it },
                recommendedSpec = v2Recommended,
                legacySpecs = listOf(v1Compatible),
                ioDispatcher = dispatcher,
                modelLoader = { _, spec ->
                    loadedSpecId = spec.id
                    true
                },
                modelUnloader = { unloadCount++ },
                initialModelLoaded = false,
                scope = TestScope(dispatcher),
            )

            // 初始化保留兼容旧模型 v1 并标记有新推荐版本
            val initialState = manager.state.value
            assertEquals(v1Compatible.id, initialState.activeSpec.id)
            assertEquals(ModelDownloadStatus.READY, initialState.downloadStatus)
            assertTrue(initialState.hasNewerRecommendedModel)
            assertTrue(initialState.incompatibleLegacyFiles.isEmpty())

            // 允许挂载兼容旧模型 v1
            manager.loadModel()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ModelLoadStatus.LOADED, manager.state.value.status)
            assertEquals(v1Compatible.id, loadedSpecId)

            // 后台下载 v2 成功后自动卸载 v1、切换 activeSpec = v2 并自动挂载 v2
            manager.startOrResumeDownload()
            dispatcher.scheduler.advanceUntilIdle()

            val upgradedState = manager.state.value
            assertEquals(1, unloadCount)
            assertEquals(ModelLoadStatus.LOADED, upgradedState.status)
            assertEquals(v2Recommended.id, loadedSpecId)
            assertEquals(v2Recommended.id, upgradedState.activeSpec.id)
            assertEquals(v2Recommended.id, persistedId)
            assertEquals(ModelDownloadStatus.READY, upgradedState.downloadStatus)
            assertFalse(upgradedState.hasNewerRecommendedModel)
            assertEquals(
                listOf(v1Compatible.fileName),
                upgradedState.reclaimableFiles.map { it.fileName },
            )

            // 清理可回收文件仅释放 v1，不删除 v2
            val reclaimed = manager.cleanupReclaimableFiles()
            assertEquals(1024L, reclaimed)
            assertNull(storage.getFileSizeBytes(v1Path))
            assertEquals(2048L, storage.getFileSizeBytes(v2Path))
            assertTrue(manager.state.value.reclaimableFiles.isEmpty())
        }

    @Test
    fun `incompatible legacy model cannot be mounted and appears in incompatible and reclaimable lists`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val storage = FakeModelStoragePlatform()
            val v1Incompatible = spec(
                id = "model-v1-old",
                fileName = "ModelV1Old.gguf",
                sizeBytes = 1536L,
                compatibleWithCurrentApp = false,
            )
            val v2Recommended = spec(
                id = "model-v2",
                fileName = "ModelV2.gguf",
                sizeBytes = 2048L,
                compatibleWithCurrentApp = true,
            )
            val v1Path = storage.resolveModelFilePath(v1Incompatible.fileName)
            storage.files[v1Path] = ByteArray(1536)

            var loadCount = 0
            val manager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = storage,
                downloader = FakeModelDownloader { _, _ -> ModelDownloadResult.Failed("unused") },
                activeModelIdGetter = { v1Incompatible.id },
                recommendedSpec = v2Recommended,
                legacySpecs = listOf(v1Incompatible),
                ioDispatcher = dispatcher,
                modelLoader = { _, _ ->
                    loadCount++
                    true
                },
                scope = TestScope(dispatcher),
            )

            val state = manager.state.value
            assertEquals(v2Recommended.id, state.activeSpec.id)
            assertEquals(ModelDownloadStatus.NOT_DOWNLOADED, state.downloadStatus)
            assertFalse(manager.isModelDownloaded())
            assertEquals(
                listOf(v1Incompatible.fileName),
                state.incompatibleLegacyFiles.map { it.fileName },
            )
            assertEquals(
                listOf(v1Incompatible.fileName),
                state.reclaimableFiles.map { it.fileName },
            )

            manager.loadModel()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(0, loadCount)
            assertEquals(ModelLoadStatus.ERROR, manager.state.value.status)

            val reclaimed = manager.cleanupReclaimableFiles()
            assertEquals(1536L, reclaimed)
            assertNull(storage.getFileSizeBytes(v1Path))
            assertTrue(manager.state.value.incompatibleLegacyFiles.isEmpty())
            assertTrue(manager.state.value.reclaimableFiles.isEmpty())
        }

    @Test
    fun `loadModel handles NotFound Unreadable and loader failure cleanly`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val modelSpec = spec(id = "model-v1", fileName = "Model.gguf")
        val modelPath = "/models/${modelSpec.fileName}"

        val missingStorage = FakeModelStoragePlatform()
        val missingManager = LocalModelManager(
            llamatikClient = LlamatikLLMClient(),
            storage = missingStorage,
            downloader = FakeModelDownloader { _, _ -> ModelDownloadResult.Failed("unused") },
            recommendedSpec = modelSpec,
            legacySpecs = emptyList(),
            ioDispatcher = dispatcher,
            modelLoader = { _, _ -> true },
            scope = TestScope(dispatcher),
        )
        missingManager.loadModel()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ModelLoadStatus.ERROR, missingManager.state.value.status)
        assertTrue(missingManager.state.value.statusMessage.contains("未找到离线模型文件"))
        assertFalse(missingManager.state.value.statusMessage.contains(modelPath))

        val unreadableStorage = FakeModelStoragePlatform().apply {
            unreadablePaths += modelPath
        }
        val unreadableManager = LocalModelManager(
            llamatikClient = LlamatikLLMClient(),
            storage = unreadableStorage,
            downloader = FakeModelDownloader { _, _ -> ModelDownloadResult.Failed("unused") },
            recommendedSpec = modelSpec,
            legacySpecs = emptyList(),
            ioDispatcher = dispatcher,
            modelLoader = { _, _ -> true },
            scope = TestScope(dispatcher),
        )
        unreadableManager.loadModel()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ModelLoadStatus.ERROR, unreadableManager.state.value.status)
        assertTrue(unreadableManager.state.value.statusMessage.contains("离线模型文件不可读"))
        assertFalse(unreadableManager.state.value.statusMessage.contains(modelPath))

        val brokenStorage = FakeModelStoragePlatform().apply {
            files[modelPath] = ByteArray(1024)
        }
        val failedManager = LocalModelManager(
            llamatikClient = LlamatikLLMClient(),
            storage = brokenStorage,
            downloader = FakeModelDownloader { _, _ -> ModelDownloadResult.Failed("ModelScope: HTTP 500；HF-Mirror: timeout") },
            recommendedSpec = modelSpec,
            legacySpecs = emptyList(),
            ioDispatcher = dispatcher,
            modelLoader = { _, _ -> false },
            scope = TestScope(dispatcher),
        )
        failedManager.loadModel()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ModelLoadStatus.ERROR, failedManager.state.value.status)
        assertEquals("离线模型加载失败，请重试", failedManager.state.value.statusMessage)
        assertFalse(failedManager.state.value.statusMessage.contains("initGenerateModel"))

        // 验证下载失败文案不暴露下载源名称
        failedManager.startOrResumeDownload()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ModelDownloadStatus.ERROR, failedManager.state.value.downloadStatus)
        assertEquals(
            "模型下载失败，请检查网络连接后重试",
            failedManager.state.value.downloadErrorMessage,
        )
        assertFalse(failedManager.state.value.downloadErrorMessage!!.contains("ModelScope"))
        assertFalse(failedManager.state.value.downloadErrorMessage!!.contains("HF-Mirror"))
    }

    @Test
    fun `autoMountIfReady mounts ready active or compatible legacy model and skips missing or incompatible`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val v1 = spec(id = "model-v1", fileName = "ModelV1.gguf", sizeBytes = 1024L)
            val v2 = spec(id = "model-v2", fileName = "ModelV2.gguf", sizeBytes = 2048L)
            val noOpDownloader =
                FakeModelDownloader { _, _ -> ModelDownloadResult.Failed("unused") }

            // 1) 已下载当前推荐模型 → 启动自动挂载
            val readyStorage = FakeModelStoragePlatform().apply {
                files[resolveModelFilePath(v2.fileName)] = ByteArray(2048)
            }
            var loadedId: String? = null
            val readyManager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = readyStorage,
                downloader = noOpDownloader,
                recommendedSpec = v2,
                legacySpecs = listOf(v1),
                ioDispatcher = dispatcher,
                modelLoader = { _, s ->
                    loadedId = s.id
                    true
                },
                scope = TestScope(dispatcher),
            )
            readyManager.autoMountIfReady()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ModelLoadStatus.LOADED, readyManager.state.value.status)
            assertEquals(v2.id, loadedId)

            // 2) 未下载或仅存在 .part → 启动静默跳过，不报错不加载
            val partOnlyStorage = FakeModelStoragePlatform().apply {
                files[resolvePartFilePath(v2.fileName)] = ByteArray(512)
            }
            var partLoadCount = 0
            val partManager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = partOnlyStorage,
                downloader = noOpDownloader,
                recommendedSpec = v2,
                legacySpecs = listOf(v1),
                ioDispatcher = dispatcher,
                modelLoader = { _, _ ->
                    partLoadCount++
                    true
                },
                scope = TestScope(dispatcher),
            )
            partManager.autoMountIfReady()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(0, partLoadCount)
            assertEquals(ModelLoadStatus.IDLE, partManager.state.value.status)
            assertEquals(ModelDownloadStatus.PAUSED, partManager.state.value.downloadStatus)

            // 3) 仅存在兼容旧模型 → 启动自动挂载旧模型并保留更新提示
            val legacyStorage = FakeModelStoragePlatform().apply {
                files[resolveModelFilePath(v1.fileName)] = ByteArray(1024)
            }
            var legacyLoadedId: String? = null
            val legacyManager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = legacyStorage,
                downloader = noOpDownloader,
                recommendedSpec = v2,
                legacySpecs = listOf(v1),
                ioDispatcher = dispatcher,
                modelLoader = { _, s ->
                    legacyLoadedId = s.id
                    true
                },
                scope = TestScope(dispatcher),
            )
            legacyManager.autoMountIfReady()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(ModelLoadStatus.LOADED, legacyManager.state.value.status)
            assertEquals(v1.id, legacyLoadedId)
            assertTrue(legacyManager.state.value.hasNewerRecommendedModel)

            // 4) 仅存在不兼容旧模型 → 启动不挂载
            val incompat = v1.copy(compatibleWithCurrentApp = false)
            val incompatStorage = FakeModelStoragePlatform().apply {
                files[resolveModelFilePath(incompat.fileName)] = ByteArray(1024)
            }
            var incompatLoadCount = 0
            val incompatManager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = incompatStorage,
                downloader = noOpDownloader,
                recommendedSpec = v2,
                legacySpecs = listOf(incompat),
                ioDispatcher = dispatcher,
                modelLoader = { _, _ ->
                    incompatLoadCount++
                    true
                },
                scope = TestScope(dispatcher),
            )
            incompatManager.autoMountIfReady()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(0, incompatLoadCount)
            assertEquals(ModelLoadStatus.IDLE, incompatManager.state.value.status)
        }

    @Test
    fun `isModelDownloaded returns expected values across not-downloaded paused ready and loaded`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val modelSpec = spec(id = "model-v1", fileName = "Model.gguf", sizeBytes = 4096L)
            val noOpDownloader =
                FakeModelDownloader { _, _ -> ModelDownloadResult.Failed("unused") }

            // 1) 未下载
            val notDownloaded = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = FakeModelStoragePlatform(),
                downloader = noOpDownloader,
                recommendedSpec = modelSpec,
                legacySpecs = emptyList(),
                ioDispatcher = dispatcher,
                initialModelLoaded = false,
                scope = TestScope(dispatcher),
            )
            assertFalse(notDownloaded.isModelDownloaded())

            // 2) 暂停仅有 .part 文件
            val pausedStorage = FakeModelStoragePlatform().apply {
                files[resolvePartFilePath(modelSpec.fileName)] = ByteArray(512)
            }
            val pausedManager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = pausedStorage,
                downloader = noOpDownloader,
                recommendedSpec = modelSpec,
                legacySpecs = emptyList(),
                ioDispatcher = dispatcher,
                initialModelLoaded = false,
                scope = TestScope(dispatcher),
            )
            assertEquals(ModelDownloadStatus.PAUSED, pausedManager.state.value.downloadStatus)
            assertFalse(pausedManager.isModelDownloaded())

            // 3) 已下载未挂载
            val readyStorage = FakeModelStoragePlatform().apply {
                files[resolveModelFilePath(modelSpec.fileName)] = ByteArray(4096)
            }
            val downloadedUnmounted = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = readyStorage,
                downloader = noOpDownloader,
                recommendedSpec = modelSpec,
                legacySpecs = emptyList(),
                ioDispatcher = dispatcher,
                initialModelLoaded = false,
                scope = TestScope(dispatcher),
            )
            assertEquals(ModelDownloadStatus.READY, downloadedUnmounted.state.value.downloadStatus)
            assertTrue(downloadedUnmounted.isModelDownloaded())

            // 4) 已挂载
            val alreadyLoaded = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                storage = FakeModelStoragePlatform(),
                downloader = noOpDownloader,
                recommendedSpec = modelSpec,
                legacySpecs = emptyList(),
                ioDispatcher = dispatcher,
                initialModelLoaded = true,
                scope = TestScope(dispatcher),
            )
            assertTrue(alreadyLoaded.isModelDownloaded())
        }
}
