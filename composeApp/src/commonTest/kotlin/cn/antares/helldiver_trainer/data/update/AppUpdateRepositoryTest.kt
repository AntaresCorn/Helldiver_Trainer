package cn.antares.helldiver_trainer.data.update

import cn.antares.helldiver_trainer.bridge.DevicePlatform
import cn.antares.helldiver_trainer.data.github.entity.GithubReleaseEntity
import cn.antares.helldiver_trainer.data.github.repository.GithubRepository
import cn.antares.helldiver_trainer.util.LinkStore
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppUpdateRepositoryTest {

    private class FakeReleaseRemoteSource(
        override val kind: ReleaseSourceKind,
        override val isEnabled: Boolean = true,
        private val fetcher: suspend () -> AppReleaseInfo?,
    ) : ReleaseRemoteSource {
        var callCount: Int = 0
            private set

        override suspend fun fetchLatestRelease(): AppReleaseInfo? {
            callCount++
            return fetcher()
        }
    }

    private class FakeGithubRepository(
        private val fetcher: suspend () -> GithubReleaseEntity,
    ) : GithubRepository {
        var callCount: Int = 0
            private set

        override suspend fun getLatestRelease(): GithubReleaseEntity {
            callCount++
            return fetcher()
        }
    }

    private fun sampleRelease(
        source: ReleaseSourceKind,
        tagName: String = "v1.9.0",
    ): AppReleaseInfo = AppReleaseInfo(
        tagName = tagName,
        releaseName = "Release $tagName",
        description = "更新说明",
        pageUrl = when (source) {
            ReleaseSourceKind.CNB -> LinkStore.cnbReleasePageUrl(tagName, "org/repo")
            ReleaseSourceKind.GITHUB -> LinkStore.GITHUB_REPO
        },
        assets = listOf(
            AppReleaseAsset(
                name = "Helldiver_Trainer-android-$tagName.apk",
                downloadUrl = "https://example.invalid/app-$tagName.apk",
                sizeBytes = 1024L,
            ),
        ),
        source = source,
    )

    @Test
    fun `repository prefers enabled CNB source and does not invoke GitHub`() = runTest {
        val expected = sampleRelease(ReleaseSourceKind.CNB)
        val cnbSource =
            FakeReleaseRemoteSource(ReleaseSourceKind.CNB, isEnabled = true) { expected }
        val githubSource = FakeReleaseRemoteSource(ReleaseSourceKind.GITHUB, isEnabled = true) {
            sampleRelease(ReleaseSourceKind.GITHUB)
        }

        val repository = AppUpdateRepositoryImpl(listOf(cnbSource, githubSource))
        val actual = repository.getLatestRelease()

        assertEquals(expected, actual)
        assertEquals(1, cnbSource.callCount)
        assertEquals(0, githubSource.callCount)
    }

    @Test
    fun `disabled CNB source is skipped and hits GitHub directly`() = runTest {
        val httpClient = HttpClient()
        try {
            val emptySlugSource = CnbReleaseRemoteSource(httpClient, repoSlug = "")
            val blankSlugSource = CnbReleaseRemoteSource(httpClient, repoSlug = "  /  ")
            val validSlugSource =
                CnbReleaseRemoteSource(httpClient, repoSlug = "AntaresCorn/Helldiver_Trainer")

            assertFalse(emptySlugSource.isEnabled)
            assertFalse(blankSlugSource.isEnabled)
            assertTrue(validSlugSource.isEnabled)
            assertNull(emptySlugSource.fetchLatestRelease())
        } finally {
            httpClient.close()
        }

        val cnbDisabledFake = FakeReleaseRemoteSource(ReleaseSourceKind.CNB, isEnabled = false) {
            sampleRelease(ReleaseSourceKind.CNB)
        }
        val expectedGithub = sampleRelease(ReleaseSourceKind.GITHUB)
        val githubSource = FakeReleaseRemoteSource(ReleaseSourceKind.GITHUB, isEnabled = true) {
            expectedGithub
        }

        val repository = AppUpdateRepositoryImpl(listOf(cnbDisabledFake, githubSource))
        val actual = repository.getLatestRelease()

        assertEquals(expectedGithub, actual)
        assertEquals(0, cnbDisabledFake.callCount)
        assertEquals(1, githubSource.callCount)
    }

    @Test
    fun `CNB exception falls back to GitHub source`() = runTest {
        val cnbSource = FakeReleaseRemoteSource(ReleaseSourceKind.CNB) {
            throw IllegalStateException("connect timed out to cnb.cool")
        }
        val expectedGithub = sampleRelease(ReleaseSourceKind.GITHUB)
        val githubSource = FakeReleaseRemoteSource(ReleaseSourceKind.GITHUB) { expectedGithub }

        val repository = AppUpdateRepositoryImpl(listOf(cnbSource, githubSource))
        val actual = repository.getLatestRelease()

        assertEquals(expectedGithub, actual)
        assertEquals(1, cnbSource.callCount)
        assertEquals(1, githubSource.callCount)
    }

    @Test
    fun `CNB returning null falls back to GitHub source`() = runTest {
        val cnbSource = FakeReleaseRemoteSource(ReleaseSourceKind.CNB) { null }
        val expectedGithub = sampleRelease(ReleaseSourceKind.GITHUB)
        val githubSource = FakeReleaseRemoteSource(ReleaseSourceKind.GITHUB) { expectedGithub }

        val repository = AppUpdateRepositoryImpl(listOf(cnbSource, githubSource))
        val actual = repository.getLatestRelease()

        assertEquals(expectedGithub, actual)
        assertEquals(1, cnbSource.callCount)
        assertEquals(1, githubSource.callCount)
    }

    @Test
    fun `throws friendly error without internal hostnames when all enabled sources fail`() =
        runTest {
            val cnbSource = FakeReleaseRemoteSource(ReleaseSourceKind.CNB) {
                throw RuntimeException("failed connecting to https://cnb.cool/org/repo")
            }
            val githubSource = FakeReleaseRemoteSource(ReleaseSourceKind.GITHUB) {
                throw RuntimeException("timeout reaching https://api.github.com/repos/foo")
            }

            val repository = AppUpdateRepositoryImpl(listOf(cnbSource, githubSource))
            val error = assertFailsWith<IllegalStateException> {
                repository.getLatestRelease()
            }

            val message = assertNotNull(error.message)
            assertTrue(message.isNotBlank())
            assertFalse(message.contains("cnb.cool", ignoreCase = true))
            assertFalse(message.contains("github.com", ignoreCase = true))
            assertFalse(message.contains("http", ignoreCase = true))
            assertEquals(1, cnbSource.callCount)
            assertEquals(1, githubSource.callCount)
        }

    @Test
    fun `CancellationException propagates without falling back to next source`() = runTest {
        val cnbSource = FakeReleaseRemoteSource(ReleaseSourceKind.CNB) {
            throw CancellationException("caller cancelled")
        }
        val githubSource = FakeReleaseRemoteSource(ReleaseSourceKind.GITHUB) {
            sampleRelease(ReleaseSourceKind.GITHUB)
        }

        val repository = AppUpdateRepositoryImpl(listOf(cnbSource, githubSource))
        val cancelled = assertFailsWith<CancellationException> {
            repository.getLatestRelease()
        }

        assertEquals("caller cancelled", cancelled.message)
        assertEquals(1, cnbSource.callCount)
        assertEquals(0, githubSource.callCount)
    }

    @Test
    fun `parseCnbLatestReleaseJson parses realistic payload with extra fields and dual platform assets`() {
        val jsonPayload = """
            {
              "id": "rel_123456",
              "is_latest": true,
              "tag_name": "v1.9.0",
              "name": "绝地潜兵训练器 v1.9.0",
              "body": "1. 新增备源\n2. 修复已知问题",
              "draft": false,
              "prerelease": false,
              "assets": [
                {
                  "id": "asset_1",
                  "name": "Helldiver_Trainer-1.9.0-android.apk",
                  "browser_download_url": "https://cnb.cool/AntaresCorn/Helldiver_Trainer/-/releases/download/v1.9.0/Helldiver_Trainer-1.9.0-android.apk",
                  "size": 45678901,
                  "hash_algo": "sha256",
                  "hash_value": "deadbeef"
                },
                {
                  "id": "asset_2",
                  "name": "Helldiver_Trainer-1.9.0-win-portable.zip",
                  "browser_download_url": "https://cnb.cool/AntaresCorn/Helldiver_Trainer/-/releases/download/v1.9.0/Helldiver_Trainer-1.9.0-win-portable.zip",
                  "size": 98765432,
                  "hash_algo": "sha256",
                  "hash_value": "cafebabe"
                }
              ]
            }
        """.trimIndent()

        val release =
            parseCnbLatestReleaseJson(jsonPayload, repoSlug = "AntaresCorn/Helldiver_Trainer")
        assertNotNull(release)
        assertEquals("v1.9.0", release.tagName)
        assertEquals("绝地潜兵训练器 v1.9.0", release.releaseName)
        assertEquals("1. 新增备源\n2. 修复已知问题", release.description)
        assertEquals(
            "https://cnb.cool/AntaresCorn/Helldiver_Trainer/-/releases/tag/v1.9.0",
            release.pageUrl,
        )
        assertEquals(ReleaseSourceKind.CNB, release.source)
        assertEquals(2, release.assets.size)
        assertEquals(
            AppReleaseAsset(
                name = "Helldiver_Trainer-1.9.0-android.apk",
                downloadUrl = "https://cnb.cool/AntaresCorn/Helldiver_Trainer/-/releases/download/v1.9.0/Helldiver_Trainer-1.9.0-android.apk",
                sizeBytes = 45678901L,
            ),
            release.assets[0],
        )
        assertEquals(
            AppReleaseAsset(
                name = "Helldiver_Trainer-1.9.0-win-portable.zip",
                downloadUrl = "https://cnb.cool/AntaresCorn/Helldiver_Trainer/-/releases/download/v1.9.0/Helldiver_Trainer-1.9.0-win-portable.zip",
                sizeBytes = 98765432L,
            ),
            release.assets[1],
        )
    }

    @Test
    fun `parseCnbLatestReleaseJson resolves missing or relative asset URLs and filters invalid assets`() {
        val jsonPayload = """
            {
              "tag_name": " v1.9.1 ",
              "name": "   ",
              "body": null,
              "assets": [
                {
                  "name": "app-android.apk",
                  "size": 100
                },
                {
                  "name": "app-win-portable.zip",
                  "browser_download_url": "/AntaresCorn/Helldiver_Trainer/-/releases/download/v1.9.1/app-win-portable.zip",
                  "size": 200
                },
                {
                  "name": "   ",
                  "browser_download_url": "https://cnb.cool/ignored.apk"
                }
              ]
            }
        """.trimIndent()

        val release =
            parseCnbLatestReleaseJson(jsonPayload, repoSlug = " /AntaresCorn/Helldiver_Trainer/ ")
        assertNotNull(release)
        assertEquals("v1.9.1", release.tagName)
        assertEquals("v1.9.1", release.releaseName)
        assertEquals("", release.description)
        assertEquals(2, release.assets.size)
        assertEquals(
            LinkStore.cnbReleaseAssetDownloadUrl(
                "v1.9.1",
                "app-android.apk",
                "AntaresCorn/Helldiver_Trainer",
            ),
            release.assets[0].downloadUrl,
        )
        assertEquals(
            "https://cnb.cool/AntaresCorn/Helldiver_Trainer/-/releases/download/v1.9.1/app-win-portable.zip",
            release.assets[1].downloadUrl,
        )
    }

    @Test
    fun `parseCnbLatestReleaseJson returns null for draft, prerelease, or blank tag`() {
        val draftJson = """{"tag_name":"v1.9.0","draft":true,"prerelease":false}"""
        val prereleaseJson = """{"tag_name":"v1.9.0-rc1","draft":false,"prerelease":true}"""
        val emptyTagJson = """{"tag_name":"","draft":false,"prerelease":false}"""
        val blankTagJson = """{"tag_name":"   ","draft":false,"prerelease":false}"""
        val missingTagJson = """{"name":"No tag"}"""

        assertNull(parseCnbLatestReleaseJson(draftJson, "org/repo"))
        assertNull(parseCnbLatestReleaseJson(prereleaseJson, "org/repo"))
        assertNull(parseCnbLatestReleaseJson(emptyTagJson, "org/repo"))
        assertNull(parseCnbLatestReleaseJson(blankTagJson, "org/repo"))
        assertNull(parseCnbLatestReleaseJson(missingTagJson, "org/repo"))
    }

    @Test
    fun `GithubReleaseEntity deserializes with or without assets and maps via GithubReleaseRemoteSource`() =
        runTest {
            val withAssetsJson = """
                {
                  "tag_name": "v1.9.0",
                  "name": "v1.9.0 Release",
                  "html_url": "https://github.com/AntaresCorn/Helldiver_Trainer/releases/tag/v1.9.0",
                  "body": "notes",
                  "assets": [
                    {
                      "name": "trainer-android.apk",
                      "browser_download_url": "https://github.com/AntaresCorn/Helldiver_Trainer/releases/download/v1.9.0/trainer-android.apk",
                      "size": 12345
                    },
                    {
                      "name": "broken.apk",
                      "browser_download_url": "   "
                    }
                  ]
                }
            """.trimIndent()
            val withoutAssetsJson = """
                {
                  "tag_name": "v1.8.0",
                  "name": "",
                  "body": "legacy"
                }
            """.trimIndent()

            val withAssetsEntity =
                DefaultUpdateJson.decodeFromString<GithubReleaseEntity>(withAssetsJson)
            val withoutAssetsEntity =
                DefaultUpdateJson.decodeFromString<GithubReleaseEntity>(withoutAssetsJson)
            assertEquals(2, withAssetsEntity.assets.size)
            assertTrue(withoutAssetsEntity.assets.isEmpty())

            val mappedWithAssets = GithubReleaseRemoteSource(
                FakeGithubRepository { withAssetsEntity },
            ).fetchLatestRelease()
            assertNotNull(mappedWithAssets)
            assertEquals("v1.9.0", mappedWithAssets.tagName)
            assertEquals("v1.9.0 Release", mappedWithAssets.releaseName)
            assertEquals(
                "https://github.com/AntaresCorn/Helldiver_Trainer/releases/tag/v1.9.0",
                mappedWithAssets.pageUrl,
            )
            assertEquals(ReleaseSourceKind.GITHUB, mappedWithAssets.source)
            assertEquals(1, mappedWithAssets.assets.size)
            assertEquals(
                AppReleaseAsset(
                    name = "trainer-android.apk",
                    downloadUrl = "https://github.com/AntaresCorn/Helldiver_Trainer/releases/download/v1.9.0/trainer-android.apk",
                    sizeBytes = 12345L,
                ),
                mappedWithAssets.assets[0],
            )

            val mappedWithoutAssets = GithubReleaseRemoteSource(
                FakeGithubRepository { withoutAssetsEntity },
            ).fetchLatestRelease()
            assertNotNull(mappedWithoutAssets)
            assertEquals("v1.8.0", mappedWithoutAssets.tagName)
            assertEquals("v1.8.0", mappedWithoutAssets.releaseName)
            assertEquals(LinkStore.GITHUB_REPO, mappedWithoutAssets.pageUrl)
            assertTrue(mappedWithoutAssets.assets.isEmpty())

            val mappedBlankTag = GithubReleaseRemoteSource(
                FakeGithubRepository { GithubReleaseEntity(tagName = "  ") },
            ).fetchLatestRelease()
            assertNull(mappedBlankTag)
        }

    @Test
    fun `selectPlatformInstallerAsset and resolveDownloadUrl handle platform priority, invalid assets, and fallback`() {
        val androidSpecific =
            AppReleaseAsset("Helldiver-Android-arm64.APK", "https://dl/android.apk")
        val genericApk = AppReleaseAsset("Helldiver-universal.apk", "https://dl/universal.apk")
        val portableZip =
            AppReleaseAsset("Helldiver-win-portable.zip", "https://dl/win-portable.zip")
        val plainZip = AppReleaseAsset("Helldiver-archive.zip", "https://dl/archive.zip")
        val msiAsset = AppReleaseAsset("Helldiver-installer.msi", "https://dl/installer.msi")
        val exeAsset = AppReleaseAsset("Helldiver-setup.exe", "https://dl/setup.exe")
        val invalidBlankUrl = AppReleaseAsset("Helldiver-android.apk", "   ")
        val invalidBlankName = AppReleaseAsset(" ", "https://dl/blank-name.apk")

        // Android 优先选含 android 且以 .apk 结尾，并过滤空白名称/链接
        assertEquals(
            androidSpecific,
            selectPlatformInstallerAsset(
                listOf(invalidBlankUrl, invalidBlankName, genericApk, androidSpecific, portableZip),
                DevicePlatform.Android,
            ),
        )
        // 无含 android 的 apk 时退回普通 .apk
        assertEquals(
            genericApk,
            selectPlatformInstallerAsset(
                listOf(invalidBlankUrl, portableZip, genericApk),
                DevicePlatform.Android,
            ),
        )

        // Windows 优先选含 win 或 portable 的 .zip
        assertEquals(
            portableZip,
            selectPlatformInstallerAsset(
                listOf(plainZip, msiAsset, exeAsset, portableZip),
                DevicePlatform.Windows,
            ),
        )
        // Windows 其次选 .msi，再次 .exe，最后普通 .zip
        assertEquals(
            msiAsset,
            selectPlatformInstallerAsset(
                listOf(plainZip, exeAsset, msiAsset),
                DevicePlatform.Windows,
            ),
        )
        assertEquals(
            exeAsset,
            selectPlatformInstallerAsset(listOf(plainZip, exeAsset), DevicePlatform.Windows),
        )
        assertEquals(
            plainZip,
            selectPlatformInstallerAsset(listOf(androidSpecific, plainZip), DevicePlatform.Windows),
        )

        // 无匹配附件时 resolveDownloadUrl 回退到 pageUrl
        val noMatchRelease = AppReleaseInfo(
            tagName = "v1.9.0",
            releaseName = "v1.9.0",
            description = "",
            pageUrl = "https://cnb.cool/org/repo/-/releases/tag/v1.9.0",
            assets = listOf(
                AppReleaseAsset("source.tar.gz", "https://dl/source.tar.gz"),
                invalidBlankUrl,
            ),
            source = ReleaseSourceKind.CNB,
        )
        assertEquals(
            noMatchRelease.pageUrl,
            noMatchRelease.resolveDownloadUrl(DevicePlatform.Android),
        )
        assertEquals(
            noMatchRelease.pageUrl,
            noMatchRelease.resolveDownloadUrl(DevicePlatform.Windows),
        )
    }

    @Test
    fun `LinkStore normalizes slashes and whitespace for CNB URLs`() {
        assertEquals(
            "https://cnb.cool/org/repo/-/releases/latest",
            LinkStore.cnbLatestReleaseApiUrl("  /org/repo/  "),
        )
        assertEquals(
            "https://cnb.cool/org/repo/-/releases/tag/v1.9.0",
            LinkStore.cnbReleasePageUrl(tagName = " v1.9.0 ", repoSlug = " /org/repo/ "),
        )
        assertEquals(
            "https://cnb.cool/org/repo/-/releases",
            LinkStore.cnbReleasePageUrl(tagName = null, repoSlug = " /org/repo/ "),
        )
        assertEquals(
            "https://cnb.cool/org/repo/-/releases",
            LinkStore.cnbReleasePageUrl(tagName = "   ", repoSlug = " /org/repo/ "),
        )
        assertEquals(
            "https://cnb.cool/org/repo/-/releases/download/v1.9.0/Helldiver-android.apk",
            LinkStore.cnbReleaseAssetDownloadUrl(
                tagName = " v1.9.0 ",
                assetName = " Helldiver-android.apk ",
                repoSlug = " /org/repo/ ",
            ),
        )
    }
}
