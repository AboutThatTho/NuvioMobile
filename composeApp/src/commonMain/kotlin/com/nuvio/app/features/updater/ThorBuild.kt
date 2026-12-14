package com.nuvio.app.features.updater

/**
 * Nuvio Thor builds update from the fork's own GitHub release instead of the official Nuvio
 * releases. Each build is numbered by GitHub Actions; a higher number on the release is newer.
 */
internal object ThorBuild {
    /** Replaced with the GitHub Actions run number when the APK is built. */
    const val BUILD_NUMBER: Int = 0

    const val RELEASE_API_URL = "https://api.github.com/repos/AboutThatTho/NuvioMobile/releases/tags/thor-latest"

    private val buildNumberPattern = Regex("build\\s*(\\d+)", RegexOption.IGNORE_CASE)

    fun tagFor(buildNumber: Int): String = "thor-build-$buildNumber"

    /** Reads the build number from a release title such as "Nuvio Thor build 12". */
    fun buildNumberFrom(text: String?): Int? =
        text?.let { buildNumberPattern.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }

    fun isRemoteNewer(tag: String): Boolean {
        val remote = tag.removePrefix("thor-build-").toIntOrNull() ?: return false
        return remote > BUILD_NUMBER
    }
}
