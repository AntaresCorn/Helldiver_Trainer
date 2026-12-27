package cn.antares.helldiver_trainer.data.update

import cn.antares.helldiver_trainer.data.github.repository.GithubRepository
import cn.antares.helldiver_trainer.util.LinkStore
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json

val DefaultUpdateJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
}

interface ReleaseRemoteSource {
    val kind: ReleaseSourceKind
    val isEnabled: Boolean

    suspend fun fetchLatestRelease(): AppReleaseInfo?
}

/**
 * 将 `cnb.cool/-/releases/latest` 返回的 JSON 解析并映射为统一的 [AppReleaseInfo]。
 */
fun parseCnbLatestReleaseJson(
    rawBody: String,
    repoSlug: String,
    json: Json = DefaultUpdateJson,
): AppReleaseInfo? {
    val entity = json.decodeFromString<CnbReleaseEntity>(rawBody)
    if (entity.draft || entity.prerelease || entity.tagName.isNullOrBlank()) {
        return null
    }

    val tag = entity.tagName.trim()
    val assets = entity.assets.mapNotNull { asset ->
        val name = asset.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
        val rawUrl = asset.browserDownloadUrl?.trim()?.takeIf { it.isNotEmpty() }
        val downloadUrl = when {
            rawUrl == null -> LinkStore.cnbReleaseAssetDownloadUrl(tag, name, repoSlug)
            rawUrl.startsWith("/") -> "https://cnb.cool$rawUrl"
            else -> rawUrl
        }
        AppReleaseAsset(
            name = name,
            downloadUrl = downloadUrl,
            sizeBytes = asset.size,
        )
    }

    return AppReleaseInfo(
        tagName = tag,
        releaseName = entity.name?.takeIf { it.isNotBlank() } ?: tag,
        description = entity.body.orEmpty(),
        pageUrl = LinkStore.cnbReleasePageUrl(tag, repoSlug),
        assets = assets,
        source = ReleaseSourceKind.CNB,
    )
}

class CnbReleaseRemoteSource(
    private val httpClient: HttpClient,
    private val repoSlug: String = LinkStore.CNB_REPO_SLUG,
    private val json: Json = DefaultUpdateJson,
) : ReleaseRemoteSource {
    override val kind: ReleaseSourceKind = ReleaseSourceKind.CNB
    override val isEnabled: Boolean = repoSlug.trim().trim('/').isNotBlank()

    override suspend fun fetchLatestRelease(): AppReleaseInfo? {
        if (!isEnabled) return null

        val response = httpClient.get(LinkStore.cnbLatestReleaseApiUrl(repoSlug)) {
            header(HttpHeaders.Accept, ContentType.Application.Json.toString())
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Release metadata request failed with status ${response.status.value}")
        }
        if (response.contentType()?.withoutParameters() == ContentType.Text.Html) {
            throw IllegalStateException("Unexpected HTML response while fetching release metadata")
        }

        val body = response.bodyAsText()
        return parseCnbLatestReleaseJson(body, repoSlug, json)
    }
}

class GithubReleaseRemoteSource(
    private val githubRepository: GithubRepository,
) : ReleaseRemoteSource {
    override val kind: ReleaseSourceKind = ReleaseSourceKind.GITHUB
    override val isEnabled: Boolean = true

    override suspend fun fetchLatestRelease(): AppReleaseInfo? {
        val entity = githubRepository.getLatestRelease()
        val tag = entity.tagName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val assets = entity.assets.mapNotNull { asset ->
            val name = asset.name?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val downloadUrl =
                asset.downloadUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            AppReleaseAsset(
                name = name,
                downloadUrl = downloadUrl,
                sizeBytes = asset.size,
            )
        }

        return AppReleaseInfo(
            tagName = tag,
            releaseName = entity.releaseName?.takeIf { it.isNotBlank() } ?: tag,
            description = entity.description.orEmpty(),
            pageUrl = entity.url?.trim()?.takeIf { it.isNotEmpty() } ?: LinkStore.GITHUB_REPO,
            assets = assets,
            source = ReleaseSourceKind.GITHUB,
        )
    }
}
