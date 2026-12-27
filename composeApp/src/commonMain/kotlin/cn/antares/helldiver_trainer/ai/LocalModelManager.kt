package cn.antares.helldiver_trainer.ai

import cn.antares.helldiver_trainer.bridge.ModelFileAccessState
import cn.antares.helldiver_trainer.bridge.checkModelFileAccess
import cn.antares.helldiver_trainer.bridge.requestStoragePermission
import cn.antares.helldiver_trainer.bridge.resolveDownloadModelPath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ModelLoadStatus {
    IDLE,
    LOADING,
    LOADED,
    UNLOADING,
    ERROR,
}

data class LocalModelState(
    val modelPath: String = "",
    val status: ModelLoadStatus = ModelLoadStatus.IDLE,
    val statusMessage: String = "未挂载本地模型",
    val needsStoragePermission: Boolean = false,
)

/**
 * 本地 Llamatik 模型生命周期与挂载状态共享管理器。
 * 供设置页与本地 AI 问答模块共享同一份加载/卸载流程与状态流。
 */
class LocalModelManager(
    private val llamatikClient: LlamatikLLMClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val pathResolver: () -> String = { resolveDownloadModelPath() },
    private val accessChecker: (String) -> ModelFileAccessState = { checkModelFileAccess(it) },
    private val permissionRequester: () -> Unit = { requestStoragePermission() },
    private val modelLoader: suspend (String) -> Boolean = { llamatikClient.loadModel(it) },
    private val modelUnloader: suspend () -> Unit = { llamatikClient.unloadModel() },
    initialModelLoaded: Boolean = llamatikClient.isModelLoaded,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
) {

    private val _state = MutableStateFlow(
        if (initialModelLoaded) {
            LocalModelState(
                modelPath = pathResolver(),
                status = ModelLoadStatus.LOADED,
                statusMessage = "模型已加载 (Koog)",
            )
        } else {
            LocalModelState(
                modelPath = pathResolver(),
            )
        },
    )
    val state: StateFlow<LocalModelState> = _state.asStateFlow()

    fun loadModel() {
        val resolvedPath = pathResolver()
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
                needsStoragePermission = false,
                statusMessage = "正在加载模型...",
            )
            if (_state.compareAndSet(current, next)) break
        }

        scope.launch(ioDispatcher) {
            when (val access = accessChecker(resolvedPath)) {
                is ModelFileAccessState.PermissionRequired -> {
                    _state.update {
                        it.copy(
                            status = ModelLoadStatus.ERROR,
                            needsStoragePermission = true,
                            statusMessage = "需要文件访问权限才能读取 Download 目录中的模型文件",
                        )
                    }
                }

                is ModelFileAccessState.NotFound -> {
                    _state.update {
                        it.copy(
                            status = ModelLoadStatus.ERROR,
                            needsStoragePermission = false,
                            statusMessage = "未找到模型文件: ${access.path}",
                        )
                    }
                }

                is ModelFileAccessState.Unreadable -> {
                    _state.update {
                        it.copy(
                            status = ModelLoadStatus.ERROR,
                            needsStoragePermission = false,
                            statusMessage = "模型文件不可读: ${access.path}",
                        )
                    }
                }

                is ModelFileAccessState.Ready -> {
                    val result = runCatching {
                        modelLoader(access.path)
                    }
                    result.fold(
                        onSuccess = { loaded ->
                            if (loaded) {
                                val sizeMb = access.sizeBytes / (1024 * 1024)
                                _state.update {
                                    it.copy(
                                        status = ModelLoadStatus.LOADED,
                                        needsStoragePermission = false,
                                        statusMessage = "模型已加载 (Koog / $sizeMb MB)",
                                    )
                                }
                            } else {
                                _state.update {
                                    it.copy(
                                        status = ModelLoadStatus.ERROR,
                                        needsStoragePermission = false,
                                        statusMessage = "模型加载失败: initGenerateModel 返回 false",
                                    )
                                }
                            }
                        },
                        onFailure = { error ->
                            _state.update {
                                it.copy(
                                    status = ModelLoadStatus.ERROR,
                                    needsStoragePermission = false,
                                    statusMessage = "模型加载失败: ${error.message ?: error::class.simpleName}",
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
                needsStoragePermission = false,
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
                    needsStoragePermission = false,
                    statusMessage = "模型已卸载",
                )
            }
        }
    }

    fun requestPermission() {
        permissionRequester()
    }

    /**
     * 判断本地模型文件是否已下载可用。
     * 后续接入应用内模型下载功能时，可在此统一扩展对下载记录或私有目录的判断。
     */
    fun isModelDownloaded(): Boolean {
        val currentStatus = _state.value.status
        if (currentStatus == ModelLoadStatus.LOADED ||
            currentStatus == ModelLoadStatus.LOADING ||
            currentStatus == ModelLoadStatus.UNLOADING
        ) {
            return true
        }
        return accessChecker(pathResolver()) is ModelFileAccessState.Ready
    }
}
