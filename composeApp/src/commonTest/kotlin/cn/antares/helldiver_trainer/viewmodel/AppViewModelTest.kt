package cn.antares.helldiver_trainer.viewmodel

import cn.antares.helldiver_trainer.bridge.DevicePlatform
import cn.antares.helldiver_trainer.data.update.AppReleaseAsset
import cn.antares.helldiver_trainer.data.update.AppReleaseInfo
import cn.antares.helldiver_trainer.data.update.AppUpdateRepository
import cn.antares.helldiver_trainer.data.update.ReleaseSourceKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeAppUpdateRepository(
        private val fetcher: suspend () -> AppReleaseInfo,
    ) : AppUpdateRepository {
        var callCount: Int = 0
            private set

        override suspend fun getLatestRelease(): AppReleaseInfo {
            callCount++
            return fetcher()
        }
    }

    private fun dualPlatformRelease(tagName: String = "v1.9.0"): AppReleaseInfo = AppReleaseInfo(
        tagName = tagName,
        releaseName = "Release $tagName",
        description = "更新日志",
        pageUrl = "https://cnb.cool/org/repo/-/releases/tag/$tagName",
        assets = listOf(
            AppReleaseAsset(
                name = "Helldiver_Trainer-$tagName-android.apk",
                downloadUrl = "https://cnb.cool/org/repo/-/releases/download/$tagName/Helldiver_Trainer-$tagName-android.apk",
                sizeBytes = 10_000L,
            ),
            AppReleaseAsset(
                name = "Helldiver_Trainer-$tagName-win-portable.zip",
                downloadUrl = "https://cnb.cool/org/repo/-/releases/download/$tagName/Helldiver_Trainer-$tagName-win-portable.zip",
                sizeBytes = 20_000L,
            ),
        ),
        source = ReleaseSourceKind.CNB,
    )

    @Test
    fun `newer release on Android resolves apk direct download URL`() = runTest(testDispatcher) {
        val release = dualPlatformRelease("v1.9.0")
        val repository = FakeAppUpdateRepository { release }
        val viewModel = AppViewModel(
            appUpdateRepository = repository,
            platformProvider = { DevicePlatform.Android },
            currentVersionProvider = { "1.8.0" },
        )

        assertEquals(AppViewModel.UpdateState.Idle, viewModel.state.value)

        viewModel.checkForUpdates()
        advanceUntilIdle()

        val state = assertIs<AppViewModel.UpdateState.NewRelease>(viewModel.state.value)
        assertEquals(release, state.release)
        assertEquals(
            "https://cnb.cool/org/repo/-/releases/download/v1.9.0/Helldiver_Trainer-v1.9.0-android.apk",
            state.downloadUrl,
        )
    }

    @Test
    fun `newer release on Windows resolves win portable zip direct download URL`() =
        runTest(testDispatcher) {
            val release = dualPlatformRelease("v1.9.0")
            val repository = FakeAppUpdateRepository { release }
            val viewModel = AppViewModel(
                appUpdateRepository = repository,
                platformProvider = { DevicePlatform.Windows },
                currentVersionProvider = { "1.8.0" },
            )

            viewModel.checkForUpdates()
            advanceUntilIdle()

            val state = assertIs<AppViewModel.UpdateState.NewRelease>(viewModel.state.value)
            assertEquals(release, state.release)
            assertEquals(
                "https://cnb.cool/org/repo/-/releases/download/v1.9.0/Helldiver_Trainer-v1.9.0-win-portable.zip",
                state.downloadUrl,
            )
        }

    @Test
    fun `newer release without matching asset falls back to release pageUrl`() =
        runTest(testDispatcher) {
            val release = AppReleaseInfo(
                tagName = "v1.9.0",
                releaseName = "Release v1.9.0",
                description = "无对应平台安装包",
                pageUrl = "https://github.com/AntaresCorn/Helldiver_Trainer/releases/tag/v1.9.0",
                assets = listOf(
                    AppReleaseAsset(
                        name = "Helldiver_Trainer-v1.9.0-source.tar.gz",
                        downloadUrl = "https://example.invalid/source.tar.gz",
                    ),
                ),
                source = ReleaseSourceKind.GITHUB,
            )
            val repository = FakeAppUpdateRepository { release }
            val viewModel = AppViewModel(
                appUpdateRepository = repository,
                platformProvider = { DevicePlatform.Android },
                currentVersionProvider = { "1.8.0" },
            )

            viewModel.checkForUpdates()
            advanceUntilIdle()

            val state = assertIs<AppViewModel.UpdateState.NewRelease>(viewModel.state.value)
            assertEquals(release.pageUrl, state.downloadUrl)
        }

    @Test
    fun `equal or lower remote versions resolve to UpToDate`() = runTest(testDispatcher) {
        val cases = listOf(
            "1.8.0" to "v1.8.0",
            "1.8" to "v1.8.0",
            "1.8.0" to "1.8",
            "1.8.0" to "v1.7.9",
        )

        for ((current, remote) in cases) {
            val viewModel = AppViewModel(
                appUpdateRepository = FakeAppUpdateRepository { dualPlatformRelease(remote) },
                platformProvider = { DevicePlatform.Windows },
                currentVersionProvider = { current },
            )

            viewModel.checkForUpdates()
            advanceUntilIdle()

            assertEquals(
                AppViewModel.UpdateState.UpToDate,
                viewModel.state.value,
                "Expected UpToDate for current=$current, remote=$remote",
            )
        }
    }

    @Test
    fun `default constructor detects remote version higher than BuildKonfig version`() =
        runTest(testDispatcher) {
            val release = dualPlatformRelease("v999.0.0")
            val viewModel = AppViewModel(
                appUpdateRepository = FakeAppUpdateRepository { release },
            )

            viewModel.checkForUpdates()
            advanceUntilIdle()

            val state = assertIs<AppViewModel.UpdateState.NewRelease>(viewModel.state.value)
            assertEquals(release, state.release)
            assertTrue(state.downloadUrl.isNotBlank())
        }

    @Test
    fun `repository exception with internal domains surfaces sanitized Error state`() =
        runTest(testDispatcher) {
            val repository = FakeAppUpdateRepository {
                throw RuntimeException("connect failed to https://cnb.cool/foo and api.github.com")
            }
            val viewModel = AppViewModel(
                appUpdateRepository = repository,
                platformProvider = { DevicePlatform.Android },
                currentVersionProvider = { "1.8.0" },
            )

            viewModel.checkForUpdates()
            advanceUntilIdle()

            val error = assertIs<AppViewModel.UpdateState.Error>(viewModel.state.value)
            assertTrue(error.message.isNotBlank())
            assertFalse(error.message.contains("cnb.cool", ignoreCase = true))
            assertFalse(error.message.contains("github.com", ignoreCase = true))
            assertFalse(error.message.contains("http", ignoreCase = true))
        }

    @Test
    fun `duplicate checkForUpdates calls are ignored while Checking`() = runTest(testDispatcher) {
        val deferred = CompletableDeferred<AppReleaseInfo>()
        val repository = FakeAppUpdateRepository { deferred.await() }
        val viewModel = AppViewModel(
            appUpdateRepository = repository,
            platformProvider = { DevicePlatform.Windows },
            currentVersionProvider = { "1.8.0" },
        )

        viewModel.checkForUpdates()
        assertEquals(AppViewModel.UpdateState.Checking, viewModel.state.value)

        runCurrent()
        assertEquals(1, repository.callCount)
        assertEquals(AppViewModel.UpdateState.Checking, viewModel.state.value)

        // 检查中再次触发应被直接忽略
        viewModel.checkForUpdates()
        runCurrent()
        assertEquals(1, repository.callCount)

        val release = dualPlatformRelease("v2.0.0")
        assertTrue(deferred.complete(release))
        advanceUntilIdle()

        val state = assertIs<AppViewModel.UpdateState.NewRelease>(viewModel.state.value)
        assertEquals(release, state.release)
        assertEquals(1, repository.callCount)
    }
}
