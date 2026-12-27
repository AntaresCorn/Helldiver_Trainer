package cn.antares.helldiver_trainer.data.update

import cn.antares.helldiver_trainer.bridge.DevicePlatform

enum class ReleaseSourceKind {
    CNB,
    GITHUB,
}

data class AppReleaseAsset(
    val name: String,
    val downloadUrl: String,
    val sizeBytes: Long? = null,
)

data class AppReleaseInfo(
    val tagName: String,
    val releaseName: String,
    val description: String,
    val pageUrl: String,
    val assets: List<AppReleaseAsset> = emptyList(),
    val source: ReleaseSourceKind,
) {
    /**
     * 根据当前运行平台解析优先直链，未匹配到安装包资产时回退到 Release 详情页。
     */
    fun resolveDownloadUrl(platform: DevicePlatform): String =
        selectPlatformInstallerAsset(assets, platform)?.downloadUrl ?: pageUrl
}

/**
 * 从 Release 资产列表中筛选当前平台最匹配的直链安装包。
 */
fun selectPlatformInstallerAsset(
    assets: List<AppReleaseAsset>,
    platform: DevicePlatform,
): AppReleaseAsset? {
    val validAssets = assets.filter { it.name.isNotBlank() && it.downloadUrl.isNotBlank() }
    if (validAssets.isEmpty()) return null

    return when (platform) {
        DevicePlatform.Android -> {
            validAssets.firstOrNull { asset ->
                val lower = asset.name.trim().lowercase()
                lower.endsWith(".apk") && lower.contains("android")
            } ?: validAssets.firstOrNull { asset ->
                asset.name.trim().lowercase().endsWith(".apk")
            }
        }

        DevicePlatform.Windows -> {
            validAssets.firstOrNull { asset ->
                val lower = asset.name.trim().lowercase()
                lower.endsWith(".zip") && (lower.contains("win") || lower.contains("portable"))
            }
                ?: validAssets.firstOrNull { it.name.trim().lowercase().endsWith(".msi") }
                ?: validAssets.firstOrNull { it.name.trim().lowercase().endsWith(".exe") }
                ?: validAssets.firstOrNull { it.name.trim().lowercase().endsWith(".zip") }
        }
    }
}
