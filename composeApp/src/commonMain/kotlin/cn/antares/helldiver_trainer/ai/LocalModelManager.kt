package cn.antares.helldiver_trainer.ai

import ai.koog.prompt.llm.LLModel
import cn.antares.helldiver_trainer.bridge.ModelFileAccessState
import cn.antares.helldiver_trainer.bridge.ModelStoragePlatform
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.concurrent.Volatile

enum class ModelLoadStatus {
    IDLE,
    LOADING,
    LOADED,
    UNLOADING,
    ERROR,
}

enum class ModelDownloadStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    PAUSED,
    VERIFYING,
    READY,
    ERROR,
}

data class ReclaimableModelFile(
    val fileName: String,
    val path: String,
    val sizeBytes: Long,
    val displayName: String,
    val isPartFile: Boolean,
)

data class LocalModelState(
    val activeSpec: LocalModelSpec = LocalModelRegistry.ACTIVE_MODEL,
    val recommendedSpec: LocalModelSpec = LocalModelRegistry.ACTIVE_MODEL,
    val downloadingSpec: LocalModelSpec? = null,
    val modelPath: String = "",
    val status: ModelLoadStatus = ModelLoadStatus.IDLE,
    val statusMessage: String = "未挂载本地模型",
    val downloadStatus: ModelDownloadStatus = ModelDownloadStatus.NOT_DOWNLOADED,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = LocalModelRegistry.ACTIVE_MODEL.sizeBytes,
    val speedBytesPerSec: Long = 0L,
    val activeDownloadSource: String? = null,
    val downloadErrorMessage: String? = null,
    val hasNewerRecommendedModel: Boolean = false,
    val incompatibleLegacyFiles: List<ReclaimableModelFile> = emptyList(),
    val reclaimableFiles: List<ReclaimableModelFile> = emptyList(),
)

/**
 * 本地 Llamatik 模型生命周期、应用内下载与版本迁移管理器。
 * 供设置页与本地 AI 问答模块共享同一份下载、挂载与状态流。
 */
class LocalModelManager(
    private val llamatikClient: LlamatikLLMClient,
    private val storage: ModelStoragePlatform,
    private val downloader: ModelDownloader,
    private val activeModelIdGetter: () -> String? = { null },
    private val activeModelIdSetter: (String?) -> Unit = {},
    private val recommendedSpec: LocalModelSpec = LocalModelRegistry.ACTIVE_MODEL,
    private val legacySpecs: List<LocalModelSpec> = LocalModelRegistry.LEGACY_MODELS,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val modelLoader: suspend (String, LocalModelSpec) -> Boolean = { path, spec ->
        llamatikClient.loadModel(path, spec)
    },
    private val modelUnloader: suspend () -> Unit = { llamatikClient.unloadModel() },
    initialModelLoaded: Boolean = llamatikClient.isModelLoaded,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
) {
    private val allKnownSpecs: List<LocalModelSpec> =
        (listOf(recommendedSpec) + legacySpecs).distinctBy { it.id }

    @Volatile
    private var downloadJob: Job? = null

    private val _state = MutableStateFlow(
        if (initialModelLoaded) {
            LocalModelState(
                activeSpec = llamatikClient.activeSpec,
                recommendedSpec = recommendedSpec,
                modelPath = storage.resolveModelFilePath(llamatikClient.activeSpec.fileName),
                status = ModelLoadStatus.LOADED,
                statusMessage = "模型已加载",
                totalBytes = recommendedSpec.sizeBytes,
            )
        } else {
            LocalModelState(
                activeSpec = recommendedSpec,
                recommendedSpec = recommendedSpec,
                modelPath = storage.resolveModelFilePath(recommendedSpec.fileName),
                totalBytes = recommendedSpec.sizeBytes,
            )
        },
    )
    val state: StateFlow<LocalModelState> = _state.asStateFlow()

    init {
        try {
            refreshLocalFiles()
        } catch (_: Throwable) {
        }
    }

    fun refreshLocalFiles() {
        val recPath = storage.resolveModelFilePath(recommendedSpec.fileName)
        val recAccess = storage.checkModelFileAccess(recPath)
        val recReady = recAccess as? ModelFileAccessState.Ready

        val resolvedActiveSpec: LocalModelSpec
        val resolvedModelPath: String
        val resolvedHasNewer: Boolean
        val activeFileReady: Boolean
        val resolvedDownloadStatus: ModelDownloadStatus
        val resolvedDownloadedBytes: Long
        val resolvedTotalBytes: Long

        if (recReady != null) {
            // 1) 推荐模型已就绪
            resolvedActiveSpec = recommendedSpec
            resolvedModelPath = recReady.path
            resolvedHasNewer = false
            activeFileReady = true
            resolvedDownloadStatus = ModelDownloadStatus.READY
            resolvedDownloadedBytes = recReady.sizeBytes
            resolvedTotalBytes = recommendedSpec.sizeBytes.takeIf { it > 0L } ?: recReady.sizeBytes
            activeModelIdSetter(recommendedSpec.id)
        } else {
            // 2) 检查已持久化的兼容旧模型或其他兼容旧模型
            val compatMatch = findReadyCompatibleLegacySpec()
            if (compatMatch != null) {
                val (compatSpec, compatReady) = compatMatch
                resolvedActiveSpec = compatSpec
                resolvedModelPath = compatReady.path
                resolvedHasNewer = true
                activeFileReady = true
                resolvedDownloadStatus = ModelDownloadStatus.READY
                resolvedDownloadedBytes = compatReady.sizeBytes
                resolvedTotalBytes =
                    compatSpec.sizeBytes.takeIf { it > 0L } ?: compatReady.sizeBytes
            } else {
                // 3 & 4) 无可用模型，回退推荐模型并检查是否存在断点续传 .part
                resolvedActiveSpec = recommendedSpec
                resolvedModelPath = recPath
                resolvedHasNewer = false
                activeFileReady = false
                val recPartPath = storage.resolvePartFilePath(recommendedSpec.fileName)
                val recPartSize = (storage.getFileSizeBytes(recPartPath) ?: 0L).coerceAtLeast(0L)
                if (recPartSize > 0L) {
                    resolvedDownloadStatus = ModelDownloadStatus.PAUSED
                    resolvedDownloadedBytes = recPartSize
                    resolvedTotalBytes = recommendedSpec.sizeBytes
                } else {
                    resolvedDownloadStatus = ModelDownloadStatus.NOT_DOWNLOADED
                    resolvedDownloadedBytes = 0L
                    resolvedTotalBytes = recommendedSpec.sizeBytes
                }
            }
        }

        val currentDownloadingSpec = if (downloadJob?.isActive == true) {
            _state.value.downloadingSpec
        } else {
            null
        }
        val recPartFileName = "${recommendedSpec.fileName}.part"
        val recPartSize =
            (storage.getFileSizeBytes(storage.resolvePartFilePath(recommendedSpec.fileName)) ?: 0L)
                .coerceAtLeast(0L)
        val keepRecommendedPart = recReady == null &&
                (currentDownloadingSpec?.id == recommendedSpec.id || recPartSize > 0L)
        val activeDownloadingPartFileName = currentDownloadingSpec?.let { "${it.fileName}.part" }

        val dirFiles = runCatching { storage.listModelDirFiles() }.getOrDefault(emptyList())
        val incompatibleFiles = mutableListOf<ReclaimableModelFile>()
        val reclaimableFiles = mutableListOf<ReclaimableModelFile>()

        for (file in dirFiles) {
            val isModelOrPart = file.isPartFile ||
                    file.fileName.endsWith(".gguf", ignoreCase = true) ||
                    file.fileName.endsWith(".part", ignoreCase = true)
            if (!isModelOrPart) continue

            val baseFileName = if (file.isPartFile) {
                file.fileName.removeSuffix(".part")
            } else {
                file.fileName
            }
            val matchedSpec = allKnownSpecs.firstOrNull { it.fileName == baseFileName }
            val displayName = matchedSpec?.displayName ?: file.fileName

            val item = ReclaimableModelFile(
                fileName = file.fileName,
                path = file.path,
                sizeBytes = file.sizeBytes,
                displayName = displayName,
                isPartFile = file.isPartFile,
            )

            if (!file.isPartFile && matchedSpec != null && !matchedSpec.compatibleWithCurrentApp) {
                incompatibleFiles += item
            }

            val isCurrentActiveFile = !file.isPartFile &&
                    activeFileReady &&
                    file.fileName == resolvedActiveSpec.fileName
            val isProtectedRecommendedPart = file.isPartFile &&
                    keepRecommendedPart &&
                    file.fileName == recPartFileName
            val isActiveDownloadingPart = file.isPartFile &&
                    activeDownloadingPartFileName != null &&
                    file.fileName == activeDownloadingPartFileName

            if (!isCurrentActiveFile && !isProtectedRecommendedPart && !isActiveDownloadingPart) {
                reclaimableFiles += item
            }
        }

        val isActivelyDownloading = downloadJob?.isActive == true
        _state.update { current ->
            current.copy(
                activeSpec = resolvedActiveSpec,
                recommendedSpec = recommendedSpec,
                downloadingSpec = if (isActivelyDownloading) current.downloadingSpec else null,
                modelPath = resolvedModelPath,
                downloadStatus = if (isActivelyDownloading) current.downloadStatus else resolvedDownloadStatus,
                downloadedBytes = if (isActivelyDownloading) current.downloadedBytes else resolvedDownloadedBytes,
                totalBytes = if (isActivelyDownloading) current.totalBytes else resolvedTotalBytes,
                speedBytesPerSec = if (isActivelyDownloading) current.speedBytesPerSec else 0L,
                activeDownloadSource = if (isActivelyDownloading) current.activeDownloadSource else null,
                downloadErrorMessage = if (isActivelyDownloading) current.downloadErrorMessage else null,
                hasNewerRecommendedModel = resolvedHasNewer,
                incompatibleLegacyFiles = incompatibleFiles,
                reclaimableFiles = reclaimableFiles,
            )
        }
    }

    /**
     * 若本地已有兼容的已下载模型且尚未挂载，自动触发后台挂载。
     * 供应用启动时调用，确保已下载模型无需用户每次手动开关。
     */
    fun autoMountIfReady() {
        refreshLocalFiles()
        val current = _state.value
        if (current.status != ModelLoadStatus.IDLE) return
        if (current.downloadStatus == ModelDownloadStatus.READY &&
            current.activeSpec.compatibleWithCurrentApp
        ) {
            loadModel()
        }
    }

    fun loadModel() {
        val currentState = _state.value
        val specToLoad = currentState.activeSpec
        if (!specToLoad.compatibleWithCurrentApp) {
            _state.update {
                it.copy(
                    status = ModelLoadStatus.ERROR,
                    statusMessage = "当前模型与本应用版本不兼容，请下载最新推荐模型",
                )
            }
            return
        }

        val resolvedPath = storage.resolveModelFilePath(specToLoad.fileName)
        while (true) {
            val current = _state.value
            if (current.status == ModelLoadStatus.LOADING ||
                current.status == ModelLoadStatus.UNLOADING ||
                current.status == ModelLoadStatus.LOADED
            ) {
                return
            }
            val next = current.copy(
                modelPath = resolvedPath,
                status = ModelLoadStatus.LOADING,
                statusMessage = "正在加载模型...",
            )
            if (_state.compareAndSet(current, next)) break
        }

        scope.launch(ioDispatcher) {
            when (val access = storage.checkModelFileAccess(resolvedPath)) {
                is ModelFileAccessState.NotFound -> {
                    _state.update {
                        it.copy(
                            status = ModelLoadStatus.ERROR,
                            statusMessage = "未找到离线模型文件，请先下载",
                        )
                    }
                }

                is ModelFileAccessState.Unreadable -> {
                    _state.update {
                        it.copy(
                            status = ModelLoadStatus.ERROR,
                            statusMessage = "离线模型文件不可读，请尝试重新下载",
                        )
                    }
                }

                is ModelFileAccessState.Ready -> {
                    val result = runCatching {
                        modelLoader(access.path, specToLoad)
                    }
                    result.fold(
                        onSuccess = { loaded ->
                            if (loaded) {
                                _state.update {
                                    it.copy(
                                        status = ModelLoadStatus.LOADED,
                                        statusMessage = "模型已加载",
                                    )
                                }
                            } else {
                                _state.update {
                                    it.copy(
                                        status = ModelLoadStatus.ERROR,
                                        statusMessage = "离线模型加载失败，请重试",
                                    )
                                }
                            }
                        },
                        onFailure = { error ->
                            if (error is CancellationException) throw error
                            _state.update {
                                it.copy(
                                    status = ModelLoadStatus.ERROR,
                                    statusMessage = "离线模型加载失败，请重试",
                                )
                            }
                        },
                    )
                }
            }
        }
    }

    fun unloadModel() {
        while (true) {
            val current = _state.value
            if (current.status != ModelLoadStatus.LOADED) return
            val next = current.copy(
                status = ModelLoadStatus.UNLOADING,
                statusMessage = "正在卸载模型...",
            )
            if (_state.compareAndSet(current, next)) break
        }

        scope.launch(ioDispatcher) {
            try {
                modelUnloader()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
            }
            _state.update {
                it.copy(
                    status = ModelLoadStatus.IDLE,
                    statusMessage = "模型已卸载",
                )
            }
        }
    }

    fun startOrResumeDownload(targetSpec: LocalModelSpec = _state.value.recommendedSpec) {
        val partPath = storage.resolvePartFilePath(targetSpec.fileName)
        val existingBytes = (storage.getFileSizeBytes(partPath) ?: 0L).coerceAtLeast(0L)

        while (true) {
            val current = _state.value
            if (current.downloadStatus == ModelDownloadStatus.DOWNLOADING ||
                current.downloadStatus == ModelDownloadStatus.VERIFYING ||
                downloadJob?.isActive == true
            ) {
                return
            }
            val next = current.copy(
                downloadingSpec = targetSpec,
                downloadStatus = ModelDownloadStatus.DOWNLOADING,
                downloadedBytes = existingBytes,
                totalBytes = targetSpec.sizeBytes,
                speedBytesPerSec = 0L,
                activeDownloadSource = targetSpec.downloadSources.firstOrNull()?.name,
                downloadErrorMessage = null,
            )
            if (_state.compareAndSet(current, next)) break
        }

        val job = scope.launch(ioDispatcher, start = CoroutineStart.LAZY) {
            val selfJob = coroutineContext[Job]
            val result = try {
                downloader.download(targetSpec) { event ->
                    if (downloadJob !== selfJob) return@download
                    when (event) {
                        is ModelDownloadEvent.Progress -> {
                            _state.update {
                                it.copy(
                                    downloadStatus = ModelDownloadStatus.DOWNLOADING,
                                    downloadedBytes = event.progress.downloadedBytes,
                                    totalBytes = event.progress.totalBytes,
                                    speedBytesPerSec = event.progress.speedBytesPerSec,
                                    activeDownloadSource = event.progress.sourceName,
                                )
                            }
                        }

                        is ModelDownloadEvent.Verifying -> {
                            _state.update {
                                it.copy(
                                    downloadStatus = ModelDownloadStatus.VERIFYING,
                                    speedBytesPerSec = 0L,
                                    activeDownloadSource = event.sourceName,
                                )
                            }
                        }

                        is ModelDownloadEvent.Completed -> Unit
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ModelDownloadResult.Failed(t.message ?: t::class.simpleName ?: "下载异常")
            }

            if (downloadJob !== selfJob) return@launch
            downloadJob = null

            when (result) {
                is ModelDownloadResult.Success -> {
                    val currentStatus = _state.value.status
                    if (currentStatus == ModelLoadStatus.LOADED) {
                        _state.update {
                            it.copy(
                                status = ModelLoadStatus.UNLOADING,
                                statusMessage = "新模型已就绪，正在卸载旧模型...",
                            )
                        }
                        try {
                            modelUnloader()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                        }
                        _state.update {
                            it.copy(
                                status = ModelLoadStatus.IDLE,
                                statusMessage = "新模型已就绪，正在自动挂载...",
                            )
                        }
                    }
                    activeModelIdSetter(targetSpec.id)
                    _state.update {
                        it.copy(
                            activeSpec = targetSpec,
                            downloadingSpec = null,
                            speedBytesPerSec = 0L,
                            activeDownloadSource = null,
                            downloadErrorMessage = null,
                        )
                    }
                    refreshLocalFiles()
                    // 下载完成后自动挂载模型
                    loadModel()
                }

                is ModelDownloadResult.InsufficientSpace -> {
                    val requiredMb = result.requiredBytes / (1024L * 1024L)
                    val availableMb = result.availableBytes / (1024L * 1024L)
                    val msg = "存储空间不足：需要约 $requiredMb MB，当前可用 $availableMb MB"
                    _state.update {
                        it.copy(
                            downloadingSpec = null,
                            downloadStatus = ModelDownloadStatus.ERROR,
                            speedBytesPerSec = 0L,
                            activeDownloadSource = null,
                            downloadErrorMessage = msg,
                        )
                    }
                }

                is ModelDownloadResult.Failed -> {
                    _state.update {
                        it.copy(
                            downloadingSpec = null,
                            downloadStatus = ModelDownloadStatus.ERROR,
                            speedBytesPerSec = 0L,
                            activeDownloadSource = null,
                            downloadErrorMessage = "模型下载失败，请检查网络连接后重试",
                        )
                    }
                }
            }
        }
        downloadJob = job
        job.start()
    }

    fun pauseDownload() {
        val job = downloadJob
        downloadJob = null
        val currentState = _state.value
        val targetSpec = currentState.downloadingSpec ?: currentState.recommendedSpec
        job?.cancel()

        val activeReady = currentState.activeSpec.compatibleWithCurrentApp &&
                storage.checkModelFileAccess(
                    storage.resolveModelFilePath(currentState.activeSpec.fileName),
                ) is ModelFileAccessState.Ready

        val isUpgradeDownload = activeReady && targetSpec.id != currentState.activeSpec.id
        if (isUpgradeDownload) {
            _state.update {
                it.copy(
                    downloadingSpec = null,
                    speedBytesPerSec = 0L,
                    activeDownloadSource = null,
                    downloadErrorMessage = null,
                )
            }
            refreshLocalFiles()
            return
        }

        val partPath = storage.resolvePartFilePath(targetSpec.fileName)
        val partSize = (storage.getFileSizeBytes(partPath) ?: 0L).coerceAtLeast(0L)
        val effectiveDownloaded = if (partSize > 0L) partSize else currentState.downloadedBytes
        _state.update {
            it.copy(
                downloadingSpec = null,
                downloadStatus = if (effectiveDownloaded > 0L) {
                    ModelDownloadStatus.PAUSED
                } else {
                    ModelDownloadStatus.NOT_DOWNLOADED
                },
                downloadedBytes = effectiveDownloaded,
                totalBytes = targetSpec.sizeBytes,
                speedBytesPerSec = 0L,
                activeDownloadSource = null,
                downloadErrorMessage = null,
            )
        }
        if (job != null) {
            scope.launch(ioDispatcher) {
                job.join()
                if (downloadJob == null && _state.value.downloadStatus == ModelDownloadStatus.PAUSED) {
                    val flushedSize = (storage.getFileSizeBytes(partPath) ?: 0L).coerceAtLeast(0L)
                    if (flushedSize > 0L) {
                        _state.update { it.copy(downloadedBytes = flushedSize) }
                    }
                }
            }
        }
    }

    fun cancelDownloadAndDiscardPart() {
        val job = downloadJob
        downloadJob = null
        val targetSpec = _state.value.downloadingSpec ?: _state.value.recommendedSpec
        val partPath = storage.resolvePartFilePath(targetSpec.fileName)
        job?.cancel()
        storage.deleteFile(partPath)
        _state.update {
            it.copy(
                downloadingSpec = null,
                speedBytesPerSec = 0L,
                activeDownloadSource = null,
                downloadErrorMessage = null,
            )
        }
        refreshLocalFiles()
        if (job != null) {
            scope.launch(ioDispatcher) {
                job.join()
                if (downloadJob == null) {
                    storage.deleteFile(partPath)
                    refreshLocalFiles()
                }
            }
        }
    }

    fun deleteActiveModel() {
        val current = _state.value
        val activeSpec = current.activeSpec
        val activeJob =
            if (current.downloadingSpec == null || current.downloadingSpec.id == activeSpec.id) {
                downloadJob.also { downloadJob = null }
            } else {
                null
            }
        activeJob?.cancel()

        val wasLoadedOrLoading = current.status == ModelLoadStatus.LOADED ||
                current.status == ModelLoadStatus.LOADING
        if (wasLoadedOrLoading) {
            _state.update {
                it.copy(
                    status = ModelLoadStatus.UNLOADING,
                    statusMessage = "正在卸载并删除模型...",
                )
            }
        }

        scope.launch(ioDispatcher) {
            activeJob?.join()
            if (wasLoadedOrLoading) {
                try {
                    modelUnloader()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Throwable) {
                }
            }
            storage.deleteFile(storage.resolveModelFilePath(activeSpec.fileName))
            storage.deleteFile(storage.resolvePartFilePath(activeSpec.fileName))
            activeModelIdSetter(null)
            _state.update {
                it.copy(
                    status = ModelLoadStatus.IDLE,
                    statusMessage = "未挂载本地模型",
                    downloadingSpec = if (activeJob != null) null else it.downloadingSpec,
                    speedBytesPerSec = if (activeJob != null) 0L else it.speedBytesPerSec,
                    activeDownloadSource = if (activeJob != null) null else it.activeDownloadSource,
                    downloadErrorMessage = null,
                )
            }
            refreshLocalFiles()
        }
    }

    fun cleanupReclaimableFiles(): Long {
        val current = _state.value
        val activeFilePath = storage.resolveModelFilePath(current.activeSpec.fileName)
        val activeReady = storage.checkModelFileAccess(activeFilePath) is ModelFileAccessState.Ready
        val downloadingPartPath = current.downloadingSpec?.let {
            storage.resolvePartFilePath(it.fileName)
        }
        var reclaimedBytes = 0L
        for (file in current.reclaimableFiles) {
            if (activeReady && file.path == activeFilePath) continue
            if (downloadingPartPath != null && file.path == downloadingPartPath) continue
            val sizeBeforeDelete = storage.getFileSizeBytes(file.path) ?: file.sizeBytes
            if (storage.deleteFile(file.path)) {
                reclaimedBytes += sizeBeforeDelete
            }
        }
        refreshLocalFiles()
        return reclaimedBytes
    }

    fun isMeteredNetwork(): Boolean =
        runCatching { storage.isMeteredNetwork() }.getOrDefault(false)

    fun currentLLModel(): LLModel = _state.value.activeSpec.toLLModel()

    /**
     * 判断当前激活的本地模型文件是否已下载可用。
     */
    fun isModelDownloaded(): Boolean {
        val current = _state.value
        if (current.status == ModelLoadStatus.LOADED ||
            current.status == ModelLoadStatus.LOADING ||
            current.status == ModelLoadStatus.UNLOADING
        ) {
            return true
        }
        if (!current.activeSpec.compatibleWithCurrentApp) {
            return false
        }
        val activePath = storage.resolveModelFilePath(current.activeSpec.fileName)
        return storage.checkModelFileAccess(activePath) is ModelFileAccessState.Ready
    }

    private fun findReadyCompatibleLegacySpec(): Pair<LocalModelSpec, ModelFileAccessState.Ready>? {
        val persistedId = activeModelIdGetter()
        val candidates = buildList {
            val persisted = allKnownSpecs.firstOrNull {
                it.id == persistedId && it.compatibleWithCurrentApp && it.id != recommendedSpec.id
            }
            if (persisted != null) add(persisted)
            legacySpecs
                .filter {
                    it.compatibleWithCurrentApp &&
                            it.id != recommendedSpec.id &&
                            it.id != persisted?.id
                }
                .forEach(::add)
        }
        for (candidate in candidates) {
            val path = storage.resolveModelFilePath(candidate.fileName)
            val access = storage.checkModelFileAccess(path)
            if (access is ModelFileAccessState.Ready) {
                return candidate to access
            }
        }
        return null
    }
}
