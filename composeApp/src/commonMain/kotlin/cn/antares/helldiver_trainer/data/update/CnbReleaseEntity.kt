package cn.antares.helldiver_trainer.data.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CnbReleaseAssetEntity(
    @SerialName("name") val name: String? = null,
    @SerialName("browser_download_url") val browserDownloadUrl: String? = null,
    @SerialName("size") val size: Long? = null,
)

@Serializable
data class CnbReleaseEntity(
    @SerialName("tag_name") val tagName: String? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("body") val body: String? = null,
    @SerialName("draft") val draft: Boolean = false,
    @SerialName("prerelease") val prerelease: Boolean = false,
    @SerialName("assets") val assets: List<CnbReleaseAssetEntity> = emptyList(),
)
