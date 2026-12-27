package cn.antares.helldiver_trainer.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import cn.antares.helldiver_trainer.BuildKonfig
import cn.antares.helldiver_trainer.bridge.DevicePlatform
import cn.antares.helldiver_trainer.bridge.getCurrentPlatform
import cn.antares.helldiver_trainer.data.update.AppReleaseInfo
import cn.antares.helldiver_trainer.data.update.AppUpdateRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class AppViewModel(
    private val appUpdateRepository: AppUpdateRepository,
    private val platformProvider: () -> DevicePlatform = { getCurrentPlatform() },
    private val currentVersionProvider: () -> String = { BuildKonfig.VERSION_NAME },
) : ViewModel() {

    sealed interface UpdateState {
        object Idle : UpdateState
        object Checking : UpdateState
        data class NewRelease(
            val release: AppReleaseInfo,
            val downloadUrl: String,
        ) : UpdateState
        object UpToDate : UpdateState
        data class Error(val message: String) : UpdateState
    }

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state = _state.asStateFlow()

    fun checkForUpdates() {
        if (_state.value == UpdateState.Checking) return
        _state.value = UpdateState.Checking
        viewModelScope.launch {
            try {
                val remoteVersion = appUpdateRepository.getLatestRelease()
                if (isRemoteVersionNewer(remoteVersion.tagName)) {
                    val downloadUrl = remoteVersion.resolveDownloadUrl(platformProvider())
                    _state.value = UpdateState.NewRelease(remoteVersion, downloadUrl)
                } else {
                    _state.value = UpdateState.UpToDate
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.value = UpdateState.Error("更新检查失败，请检查网络连接后重试")
            }
        }
    }

    private fun isRemoteVersionNewer(remote: String?): Boolean {
        if (remote.isNullOrBlank()) return false
        val current = currentVersionProvider()
        fun parse(v: String): List<Int> = v.trim()
            .removePrefix("v")
            .removePrefix("V")
            .split('.')
            .mapNotNull { segment ->
                segment.takeWhile { it.isDigit() }.toIntOrNull()
            }
        val a = parse(current)
        val b = parse(remote)
        if (b.isEmpty()) return false
        val n = maxOf(a.size, b.size)
        for (i in 0 until n) {
            val ai = a.getOrNull(i) ?: 0
            val bi = b.getOrNull(i) ?: 0
            if (bi > ai) return true
            if (bi < ai) return false
        }
        return false
    }
}