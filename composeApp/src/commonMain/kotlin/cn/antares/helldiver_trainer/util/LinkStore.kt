package cn.antares.helldiver_trainer.util

object LinkStore {
    const val GITHUB_REPO = "https://github.com/AntaresCorn/Helldiver_Trainer/releases"
    const val HELLDIVERS_COMPANION = "https://helldiverscompanion.com/"

    /**
     * CNB 仓库标识，格式为 `org/repo`（不带 `.git` 后缀）；留空时跳过国内镜像直接走 GitHub。
     */
    const val CNB_REPO_SLUG = "AntaresCorn/HelldiverTrainer"

    fun cnbLatestReleaseApiUrl(repoSlug: String = CNB_REPO_SLUG): String =
        "https://cnb.cool/${repoSlug.trim().trim('/')}/-/releases/latest"

    fun cnbReleasePageUrl(tagName: String? = null, repoSlug: String = CNB_REPO_SLUG): String {
        val cleanSlug = repoSlug.trim().trim('/')
        val cleanTag = tagName?.trim()?.takeIf { it.isNotEmpty() }
        return if (cleanTag != null) {
            "https://cnb.cool/$cleanSlug/-/releases/tag/$cleanTag"
        } else {
            "https://cnb.cool/$cleanSlug/-/releases"
        }
    }

    fun cnbReleaseAssetDownloadUrl(
        tagName: String,
        assetName: String,
        repoSlug: String = CNB_REPO_SLUG,
    ): String =
        "https://cnb.cool/${
            repoSlug.trim().trim('/')
        }/-/releases/download/${tagName.trim()}/${assetName.trim()}"
}
