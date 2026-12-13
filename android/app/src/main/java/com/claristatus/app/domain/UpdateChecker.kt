package com.claristatus.app.domain

/** In-app update: check GitHub releases, prompt, never silent-install. */
object UpdateChecker {
    private val tagRegex = Regex("""^v[\d.]+-combined-\d{8}-r(\d{1,6})$""")
    fun isValidTag(tag: String): Boolean = tagRegex.matches(tag.trim())
    fun releaseNumber(tag: String): Int? =
        tagRegex.matchEntire(tag.trim())?.groupValues?.get(1)?.toIntOrNull()
    /** Highest valid rN among non-draft releases; null = unknown, fail closed. */
    fun highestRelease(tagsAndDraft: List<Pair<String, Boolean>>): Int? =
        tagsAndDraft.filter { !it.second }.mapNotNull { releaseNumber(it.first) }.maxOrNull()
    fun isNewer(latestTag: String, currentVersionCode: Int): Boolean {
        if (currentVersionCode <= 0 || currentVersionCode == Int.MAX_VALUE) return false
        val release = releaseNumber(latestTag) ?: return false
        return release - 3 > currentVersionCode
    }
    fun apkAssetUrl(assetsJson: String): String? =
        Regex(""""browser_download_url"\s*:\s*"([^"]+\.apk)"""").findAll(assetsJson).map{it.groupValues[1]}.toList().singleOrNull()
}
