package cn.antares.helldiver_trainer.data.update

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException

interface AppUpdateRepository {
    suspend fun getLatestRelease(): AppReleaseInfo
}

/**
 * 按顺序依次尝试已启用的更新源，遇到异常时记录日志并自动切换至下一个可用源。
 */
class AppUpdateRepositoryImpl(
    private val sources: List<ReleaseRemoteSource>,
) : AppUpdateRepository {
    override suspend fun getLatestRelease(): AppReleaseInfo {
        var lastError: Throwable? = null
        for (source in sources.filter { it.isEnabled }) {
            try {
                val release = source.fetchLatestRelease()
                if (release != null) {
                    return release
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
                Napier.w(
                    "Failed to fetch release from ${source.kind}: ${e.message ?: e::class.simpleName}",
                    e,
                    "AppUpdate",
                )
            }
        }
        throw IllegalStateException("无法获取版本信息，请检查网络连接后重试", lastError)
    }
}
