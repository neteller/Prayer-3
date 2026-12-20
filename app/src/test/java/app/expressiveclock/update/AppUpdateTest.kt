package app.expressiveclock.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AppUpdateTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun normalizeRepoSlug_acceptsSlugAndGitHubUrl() {
        assertEquals("neteller/Prayer-2", normalizeRepoSlug("neteller/Prayer-2"))
        assertEquals("neteller/Prayer-2", normalizeRepoSlug("https://github.com/neteller/Prayer-2"))
        assertEquals("neteller/Prayer-2", normalizeRepoSlug("https://github.com/neteller/Prayer-2.git/"))
        assertNull(normalizeRepoSlug("https://evil.example/a/b"))
        assertNull(normalizeRepoSlug("invalid-repo"))
        assertNull(normalizeRepoSlug("../secret/repo"))
    }

    @Test
    fun isAllowedGitHubUrl_allowsOnlyHttpsGitHubHosts() {
        assertTrue(isAllowedGitHubUrl("https://api.github.com/repos/neteller/Prayer-2/releases/latest"))
        assertTrue(isAllowedGitHubUrl("https://github.com/neteller/Prayer-2/releases/download/v0.1.29/app.apk"))
        assertTrue(isAllowedGitHubUrl("https://objects.githubusercontent.com/github-production-release-asset/123"))
        assertFalse(isAllowedGitHubUrl("http://github.com/neteller/Prayer-2/releases/download/v1/app.apk"))
        assertFalse(isAllowedGitHubUrl("https://github.com.evil.example/app.apk"))
        assertFalse(isAllowedGitHubUrl("https://user:pass@github.com/neteller/Prayer-2"))
    }

    @Test
    fun sanitizeApkFileName_stripsPathsAndForcesExtension() {
        assertEquals("ExpressiveClock-v0.1.29.apk", sanitizeApkFileName("../../ExpressiveClock-v0.1.29.apk"))
        assertEquals("update_file.apk", sanitizeApkFileName("update file"))
    }

    @Test
    fun compareVersionNames_handlesTagsAndDebugSuffixes() {
        assertTrue(compareVersionNames("0.1.28-debug", "v0.1.29") < 0)
        assertEquals(0, compareVersionNames("0.1.28-debug", "v0.1.28"))
        assertTrue(compareVersionNames("0.1.30", "v0.1.29") > 0)
        assertTrue(compareVersionNames("0.1.28", "0.2") < 0)
    }

    @Test
    fun parseGitHubReleaseJson_prefersMatchingFlavorAndParsesDigestAndVersionCode() {
        val digest = "a1b2c3d4e5f60718293a4b5c6d7e8f90a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val json = """
            {
              "tag_name": "v0.1.29",
              "name": "Expressive Clock v0.1.29",
              "published_at": "2026-12-20T18:00:00Z",
              "body": "Amélioration des widgets\nversionCode: 32\n",
              "html_url": "https://github.com/neteller/Prayer-2/releases/tag/v0.1.29",
              "draft": false,
              "assets": [
                {
                  "name": "ExpressiveClock-v0.1.29-release.apk",
                  "browser_download_url": "https://github.com/neteller/Prayer-2/releases/download/v0.1.29/ExpressiveClock-v0.1.29-release.apk",
                  "size": 12345678,
                  "digest": "sha256:$digest"
                },
                {
                  "name": "ExpressiveClock-v0.1.29-debug.apk",
                  "browser_download_url": "https://github.com/neteller/Prayer-2/releases/download/v0.1.29/ExpressiveClock-v0.1.29-debug.apk",
                  "size": 22345678,
                  "digest": "sha256:$digest"
                },
                {
                  "name": "ExpressiveClock-v0.1.29-debug.apk.sha256",
                  "browser_download_url": "https://github.com/neteller/Prayer-2/releases/download/v0.1.29/ExpressiveClock-v0.1.29-debug.apk.sha256",
                  "size": 100
                }
              ]
            }
        """.trimIndent()

        val releaseApk = parseGitHubReleaseJson(json, preferDebug = false)
        assertNotNull(releaseApk)
        assertEquals("ExpressiveClock-v0.1.29-release.apk", releaseApk!!.apkAssetName)
        assertEquals(32L, releaseApk.parsedVersionCode)
        assertEquals(digest, releaseApk.sha256Hex)
        assertEquals(12345678L, releaseApk.apkSizeBytes)
        assertTrue(isReleaseNewer("0.1.28", 31L, releaseApk))
        assertFalse(isReleaseNewer("0.1.29", 32L, releaseApk))

        val debugApk = parseGitHubReleaseJson(json, preferDebug = true)
        assertNotNull(debugApk)
        assertEquals("ExpressiveClock-v0.1.29-debug.apk", debugApk!!.apkAssetName)
        assertNotNull(debugApk.sha256SidecarUrl)
    }

    @Test
    fun parseGitHubReleaseJson_extractsSha256FromReleaseBodyWhenDigestMissing() {
        val digest = "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
        val json = """
            {
              "tag_name": "v0.1.30",
              "body": "Correction de bugs\nSHA-256: $digest",
              "assets": [
                {
                  "name": "app-release.apk",
                  "browser_download_url": "https://github.com/neteller/Prayer-2/releases/download/v0.1.30/app-release.apk",
                  "size": 999999
                }
              ]
            }
        """.trimIndent()
        val parsed = parseGitHubReleaseJson(json)
        assertNotNull(parsed)
        assertEquals(digest, parsed!!.sha256Hex)
    }

    @Test
    fun sha256Verification_matchesRealFileDigest() {
        val file: File = tempFolder.newFile("sample.apk")
        file.writeText("expressive-clock-payload")
        val actual = AppUpdateVerifier.sha256HexOfFile(file)
        assertTrue(AppUpdateVerifier.matchesSha256(actual.uppercase(), actual))
        assertFalse(AppUpdateVerifier.matchesSha256("0".repeat(64), actual))
    }
}
