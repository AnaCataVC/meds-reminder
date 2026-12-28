package com.medsreminder

import com.medsreminder.data.update.GitHubUpdateChecker
import com.medsreminder.data.update.ReleaseAsset
import com.medsreminder.data.update.SemVer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GitHubUpdateCheckerTest {

    @Test
    fun parseSemVer_handlesValidFormats() {
        assertEquals(SemVer(0, 10, 3), GitHubUpdateChecker.parseSemVer("v0.10.3"))
        assertEquals(SemVer(1, 12, 3), GitHubUpdateChecker.parseSemVer("V1.12.3"))
        assertEquals(SemVer(2, 2, 4), GitHubUpdateChecker.parseSemVer("2.2.4"))
        assertEquals(SemVer(1, 4, 0), GitHubUpdateChecker.parseSemVer("v1.4"))
        assertEquals(SemVer(1, 0, 2), GitHubUpdateChecker.parseSemVer(" 1.0.2+build.42 "))
    }

    @Test
    fun parseSemVer_rejectsPrereleaseAndInvalid() {
        assertNull(GitHubUpdateChecker.parseSemVer("v1.0.0-beta.1"))
        assertNull(GitHubUpdateChecker.parseSemVer("v1.0.0-rc1"))
        assertNull(GitHubUpdateChecker.parseSemVer("invalid"))
        assertNull(GitHubUpdateChecker.parseSemVer("1"))
        assertNull(GitHubUpdateChecker.parseSemVer("1.2.3.4"))
        assertNull(GitHubUpdateChecker.parseSemVer("-1.0.0"))
    }

    @Test
    fun isNewerVersion_comparesNumericallyNotLexicographically() {
        assertTrue(GitHubUpdateChecker.isNewerVersion("0.9.9", "v0.10.0"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("1.2.3", "v1.12.3"))
        assertTrue(GitHubUpdateChecker.isNewerVersion("1.2.3", "v2.0.0"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("0.10.3", "v0.10.3"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("1.12.3", "v1.2.3"))
        assertFalse(GitHubUpdateChecker.isNewerVersion("1.0.0", "v1.0.1-alpha"))
    }

    @Test
    fun selectApkAsset_picksSingleApkRegardlessOfNaming() {
        val htmlUrl = "https://github.com/AnaCataVC/example/releases/tag/v1.0.0"
        val assets = listOf(
            ReleaseAsset("SHA256SUMS.txt", "text/plain", "https://example.com/sums"),
            ReleaseAsset("meds-reminder-v1.12.3-release.apk", "application/octet-stream", "https://example.com/app.apk")
        )
        assertEquals("https://example.com/app.apk", GitHubUpdateChecker.selectApkAsset(assets, htmlUrl))
    }

    @Test
    fun selectApkAsset_prefersUniversalOrMatchingAbiOrFallsBackToHtml() {
        val htmlUrl = "https://github.com/AnaCataVC/example/releases/tag/v1.0.0"
        val withUniversal = listOf(
            ReleaseAsset("app-arm64-v8a.apk", "application/vnd.android.package-archive", "https://example.com/arm64.apk"),
            ReleaseAsset("app-universal.apk", "application/vnd.android.package-archive", "https://example.com/universal.apk")
        )
        assertEquals(
            "https://example.com/universal.apk",
            GitHubUpdateChecker.selectApkAsset(withUniversal, htmlUrl, "arm64-v8a")
        )

        val splitByAbi = listOf(
            ReleaseAsset("app-arm64-v8a.apk", "application/vnd.android.package-archive", "https://example.com/arm64.apk"),
            ReleaseAsset("app-armeabi-v7a.apk", "application/vnd.android.package-archive", "https://example.com/arm32.apk")
        )
        assertEquals(
            "https://example.com/arm64.apk",
            GitHubUpdateChecker.selectApkAsset(splitByAbi, htmlUrl, "arm64-v8a")
        )
        assertEquals(
            htmlUrl,
            GitHubUpdateChecker.selectApkAsset(splitByAbi, htmlUrl, "x86_64")
        )
        assertEquals(htmlUrl, GitHubUpdateChecker.selectApkAsset(emptyList(), htmlUrl))
    }
}
