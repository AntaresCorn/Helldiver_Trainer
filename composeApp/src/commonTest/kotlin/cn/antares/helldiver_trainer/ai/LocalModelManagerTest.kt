package cn.antares.helldiver_trainer.ai

import cn.antares.helldiver_trainer.bridge.ModelFileAccessState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class LocalModelManagerTest {

    @Test
    fun `loadModel transitions through LOADING to LOADED and ignores duplicate requests`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val loaderGate = CompletableDeferred<Boolean>()
            var loadInvocations = 0

            val manager = LocalModelManager(
                llamatikClient = LlamatikLLMClient(),
                ioDispatcher = dispatcher,
                pathResolver = { "/downloads/model.gguf" },
                accessChecker = { ModelFileAccessState.Ready(it, 1024L * 1024L * 512L) },
                modelLoader = {
                    loadInvocations++
                    loaderGate.await()
                },
                modelUnloader = {},
                initialModelLoaded = false,
                scope = TestScope(dispatcher),
            )

            assertEquals(ModelLoadStatus.IDLE, manager.state.value.status)

            manager.loadModel()
            assertEquals(ModelLoadStatus.LOADING, manager.state.value.status)

            // 挂载中再次调用应被忽略
            manager.loadModel()
            dispatcher.scheduler.runCurrent()
            assertEquals(1, loadInvocations)

            // 挂载中调用卸载应被忽略
            manager.unloadModel()
            assertEquals(ModelLoadStatus.LOADING, manager.state.value.status)

            loaderGate.complete(true)
            dispatcher.scheduler.advanceUntilIdle()

            assertEquals(ModelLoadStatus.LOADED, manager.state.value.status)
            assertFalse(manager.state.value.needsStoragePermission)
            assertTrue(manager.state.value.statusMessage.contains("512 MB"))

            // 已挂载后重复加载应被忽略
            manager.loadModel()
            dispatcher.scheduler.advanceUntilIdle()
            assertEquals(1, loadInvocations)
        }

    @Test
    fun `unloadModel transitions through UNLOADING to IDLE`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val unloadGate = CompletableDeferred<Unit>()
        var unloadInvocations = 0

        val manager = LocalModelManager(
            llamatikClient = LlamatikLLMClient(),
            ioDispatcher = dispatcher,
            pathResolver = { "/downloads/model.gguf" },
            modelLoader = { true },
            modelUnloader = {
                unloadInvocations++
                unloadGate.await()
            },
            initialModelLoaded = true,
            scope = TestScope(dispatcher),
        )

        assertEquals(ModelLoadStatus.LOADED, manager.state.value.status)

        manager.unloadModel()
        assertEquals(ModelLoadStatus.UNLOADING, manager.state.value.status)

        // 卸载中再次调用卸载或加载均应被忽略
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
    fun `loadModel sets permission error and delegates requestPermission`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var requestedPermission = false

        val manager = LocalModelManager(
            llamatikClient = LlamatikLLMClient(),
            ioDispatcher = dispatcher,
            pathResolver = { "/downloads/model.gguf" },
            accessChecker = { ModelFileAccessState.PermissionRequired(it) },
            permissionRequester = { requestedPermission = true },
            modelLoader = { true },
            modelUnloader = {},
            initialModelLoaded = false,
            scope = TestScope(dispatcher),
        )

        manager.loadModel()
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(ModelLoadStatus.ERROR, manager.state.value.status)
        assertTrue(manager.state.value.needsStoragePermission)

        manager.requestPermission()
        assertTrue(requestedPermission)
    }

    @Test
    fun `loadModel handles NotFound and loader failure cleanly`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)

        val missingManager = LocalModelManager(
            llamatikClient = LlamatikLLMClient(),
            ioDispatcher = dispatcher,
            pathResolver = { "/downloads/missing.gguf" },
            accessChecker = { ModelFileAccessState.NotFound(it) },
            modelLoader = { true },
            modelUnloader = {},
            initialModelLoaded = false,
            scope = TestScope(dispatcher),
        )
        missingManager.loadModel()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ModelLoadStatus.ERROR, missingManager.state.value.status)
        assertFalse(missingManager.state.value.needsStoragePermission)
        assertTrue(missingManager.state.value.statusMessage.contains("未找到模型文件"))

        val failedManager = LocalModelManager(
            llamatikClient = LlamatikLLMClient(),
            ioDispatcher = dispatcher,
            pathResolver = { "/downloads/broken.gguf" },
            accessChecker = { ModelFileAccessState.Ready(it, 1024L) },
            modelLoader = { false },
            modelUnloader = {},
            initialModelLoaded = false,
            scope = TestScope(dispatcher),
        )
        failedManager.loadModel()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(ModelLoadStatus.ERROR, failedManager.state.value.status)
        assertTrue(failedManager.state.value.statusMessage.contains("initGenerateModel 返回 false"))
    }

    @Test
    fun `isModelDownloaded reflects local file availability and active load state`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)

        val notDownloaded = LocalModelManager(
            llamatikClient = LlamatikLLMClient(),
            ioDispatcher = dispatcher,
            pathResolver = { "/downloads/missing.gguf" },
            accessChecker = { ModelFileAccessState.NotFound(it) },
            initialModelLoaded = false,
            scope = TestScope(dispatcher),
        )
        assertFalse(notDownloaded.isModelDownloaded())

        val noPermission = LocalModelManager(
            llamatikClient = LlamatikLLMClient(),
            ioDispatcher = dispatcher,
            pathResolver = { "/downloads/model.gguf" },
            accessChecker = { ModelFileAccessState.PermissionRequired(it) },
            initialModelLoaded = false,
            scope = TestScope(dispatcher),
        )
        assertFalse(noPermission.isModelDownloaded())

        val downloadedUnmounted = LocalModelManager(
            llamatikClient = LlamatikLLMClient(),
            ioDispatcher = dispatcher,
            pathResolver = { "/downloads/model.gguf" },
            accessChecker = { ModelFileAccessState.Ready(it, 1024L) },
            initialModelLoaded = false,
            scope = TestScope(dispatcher),
        )
        assertTrue(downloadedUnmounted.isModelDownloaded())

        val alreadyLoaded = LocalModelManager(
            llamatikClient = LlamatikLLMClient(),
            ioDispatcher = dispatcher,
            pathResolver = { "/downloads/missing.gguf" },
            accessChecker = { ModelFileAccessState.NotFound(it) },
            initialModelLoaded = true,
            scope = TestScope(dispatcher),
        )
        assertTrue(alreadyLoaded.isModelDownloaded())
    }
}
