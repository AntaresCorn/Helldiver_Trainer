package cn.antares.helldiver_trainer.data.github.entity

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class GithubReleaseAssetEntity(
    @SerialName("name") val name: String? = null,
    @SerialName("browser_download_url") val downloadUrl: String? = null,
    @SerialName("size") val size: Long? = null,
)

@Serializable
data class GithubReleaseEntity(
    @SerialName("tag_name") val tagName: String? = null,
    @SerialName("name") val releaseName: String? = null,
    @SerialName("html_url") val url: String? = null,
    @SerialName("body") val description: String? = null,
    @SerialName("assets") val assets: List<GithubReleaseAssetEntity> = emptyList(),
)
