package app.expressiveclock.update

import org.json.JSONObject
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

const val DEFAULT_UPDATE_REPO = "neteller/Prayer-2"

private val REPO_SLUG_REGEX = Regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
private val SHA256_PREFIXED_REGEX = Regex("sha-?256\\s*[:=]\\s*([0-9a-fA-F]{64})")
private val SHA256_PLAIN_REGEX = Regex("(?i)\\b([0-9a-f]{64})\\b")
private val VERSION_CODE_REGEX = Regex("(?i)version[_\\s-]?code\\s*[:=]\\s*(\\d+)")
private val UNSAFE_FILENAME_REGEX = Regex("[^A-Za-z0-9._-]")

data class GitHubReleaseInfo(
    val tagName: String,
    val versionName: String,
    val parsedVersionCode: Long?,
    val publishedAtIso: String,
    val releaseNotes: String,
    val apkAssetName: String,
    val apkDownloadUrl: String,
    val apkSizeBytes: Long,
    val sha256Hex: String?,
    val sha256SidecarUrl: String?,
    val htmlUrl: String,
)

sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val checkedAtMillis: Long, val latestTag: String? = null) : UpdateUiState
    data class Available(val release: GitHubReleaseInfo) : UpdateUiState
    data class Downloading(
        val release: GitHubReleaseInfo,
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
    ) : UpdateUiState
    data class Verifying(val release: GitHubReleaseInfo) : UpdateUiState
    data class PermissionRequired(val release: GitHubReleaseInfo, val apkPath: String) : UpdateUiState
    data class ReadyToInstall(val release: GitHubReleaseInfo, val apkPath: String) : UpdateUiState
    data class Installing(val release: GitHubReleaseInfo) : UpdateUiState
    data class Success(val versionName: String) : UpdateUiState
    data class Error(
        val message: String,
        val release: GitHubReleaseInfo? = null,
        val retryInstallPath: String? = null,
    ) : UpdateUiState
}

/**
 * Validates a GitHub repository identifier (`owner/repo`) or strips a full `https://github.com/`
 * URL down to `owner/repo`. Returns null when invalid.
 */
fun normalizeRepoSlug(raw: String): String? {
    val trimmed = raw.trim().removeSuffix("/").removeSuffix(".git")
    if (trimmed.isEmpty()) return null
    val candidate = if (trimmed.startsWith("https://github.com/", ignoreCase = true)) {
        trimmed.substringAfter("github.com/").trim('/')
    } else if (trimmed.startsWith("github.com/", ignoreCase = true)) {
        trimmed.substringAfter("github.com/").trim('/')
    } else {
        trimmed
    }
    return candidate.takeIf { REPO_SLUG_REGEX.matches(it) && !it.contains("..") }
}

/**
 * Restricts outbound API and APK download URLs (including redirect targets) to HTTPS on GitHub
 * domains only.
 */
fun isAllowedGitHubUrl(rawUrl: String): Boolean {
    val uri = runCatching { URI(rawUrl) }.getOrNull() ?: return false
    if (!uri.scheme.equals("https", ignoreCase = true)) return false
    if (uri.rawUserInfo != null) return false
    val host = uri.host?.lowercase(Locale.ROOT) ?: return false
    return host == "github.com" ||
        host == "api.github.com" ||
        host.endsWith(".githubusercontent.com")
}

fun sanitizeApkFileName(raw: String): String {
    val base = raw.substringAfterLast('/').substringAfterLast('\\')
    val cleaned = UNSAFE_FILENAME_REGEX.replace(base, "_").trim('.', '_')
    val nonEmpty = cleaned.ifBlank { "expressive-clock-update.apk" }
    return if (nonEmpty.endsWith(".apk", ignoreCase = true)) nonEmpty else "$nonEmpty.apk"
}

/** Extracts a 64-character lowercase SHA-256 hex digest from API digest fields, sidecar files, or release notes. */
fun extractSha256(text: String?): String? {
    if (text.isNullOrBlank()) return null
    val trimmed = text.trim()
    SHA256_PREFIXED_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.let {
        return it.lowercase(Locale.ROOT)
    }
    val firstLine = trimmed.lineSequence().firstOrNull()?.trim().orEmpty()
    val firstToken = firstLine.split(Regex("\\s+")).firstOrNull().orEmpty()
    if (firstToken.length == 64 && firstToken.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
        return firstToken.lowercase(Locale.ROOT)
    }
    return SHA256_PLAIN_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)
}

/** Extracts an optional Android `versionCode` declared in release notes (e.g. `versionCode: 32`). */
fun extractVersionCode(text: String?): Long? {
    if (text.isNullOrBlank()) return null
    return VERSION_CODE_REGEX.find(text)?.groupValues?.getOrNull(1)?.toLongOrNull()
        ?.takeIf { it > 0L }
}

/** Strips leading `v`/`V` and build suffixes such as `-debug` or `+123` for semantic version comparison. */
fun normalizeVersionName(raw: String): String =
    raw.trim()
        .removePrefix("v")
        .removePrefix("V")
        .substringBefore('-')
        .substringBefore('+')
        .trim()

/** Compares numeric dot-separated version segments (e.g. `0.1.28` vs `v0.1.29-debug`). */
fun compareVersionNames(current: String, candidate: String): Int {
    val aParts = normalizeVersionName(current).split('.').mapNotNull { it.toIntOrNull() }
    val bParts = normalizeVersionName(candidate).split('.').mapNotNull { it.toIntOrNull() }
    if (aParts.isEmpty() || bParts.isEmpty()) {
        return normalizeVersionName(current).compareTo(normalizeVersionName(candidate), ignoreCase = true)
    }
    val count = maxOf(aParts.size, bParts.size)
    for (i in 0 until count) {
        val a = aParts.getOrElse(i) { 0 }
        val b = bParts.getOrElse(i) { 0 }
        if (a != b) return a.compareTo(b)
    }
    return 0
}

/**
 * Returns true when [release] is strictly newer than the installed app.
 * Prefers numeric `versionCode` when the release publishes one; falls back to semver comparison.
 */
fun isReleaseNewer(
    installedVersionName: String,
    installedVersionCode: Long,
    release: GitHubReleaseInfo,
): Boolean {
    val remoteCode = release.parsedVersionCode
    if (remoteCode != null) {
        if (remoteCode != installedVersionCode) return remoteCode > installedVersionCode
    }
    return compareVersionNames(installedVersionName, release.versionName) > 0
}

/**
 * Parses the payload of `GET /repos/{owner}/{repo}/releases/latest`.
 * Prefers an APK matching the current build flavor (`preferDebug`) when multiple APK assets exist.
 */
fun parseGitHubReleaseJson(rawJson: String, preferDebug: Boolean = false): GitHubReleaseInfo? = runCatching {
    val obj = JSONObject(rawJson)
    if (obj.optBoolean("draft", false)) return null
    val tagName = obj.optString("tag_name").trim().ifBlank { return null }
    val releaseName = obj.optString("name").trim()
    val body = obj.optString("body").trim()
    val publishedAt = obj.optString("published_at").trim()
    val htmlUrl = obj.optString("html_url").trim()
    val assets = obj.optJSONArray("assets") ?: return null

    data class RawAsset(
        val name: String,
        val url: String,
        val size: Long,
        val digest: String?,
    )

    val allAssets = buildList {
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name").trim()
            val url = a.optString("browser_download_url").trim()
            if (name.isEmpty() || !isAllowedGitHubUrl(url)) continue
            val size = a.optLong("size", -1L)
            val digest = a.optString("digest").takeIf { it.isNotBlank() && it != "null" }
            add(RawAsset(name, url, size, digest))
        }
    }

    val apkAssets = allAssets.filter { it.name.endsWith(".apk", ignoreCase = true) }
    if (apkAssets.isEmpty()) return null

    val chosenApk = apkAssets.firstOrNull { asset ->
        val isDebug = asset.name.contains("debug", ignoreCase = true)
        if (preferDebug) isDebug else !isDebug
    } ?: apkAssets.first()

    val shaSidecar = allAssets.firstOrNull { asset ->
        asset.name.equals("${chosenApk.name}.sha256", ignoreCase = true) ||
            asset.name.equals("${chosenApk.name}.sha256sum", ignoreCase = true) ||
            asset.name.endsWith(".sha256", ignoreCase = true) ||
            asset.name.endsWith(".sha256sum", ignoreCase = true)
    }

    val sha256FromDigest = extractSha256(chosenApk.digest)
    val sha256FromBody = extractSha256(body)
    val versionName = normalizeVersionName(tagName.ifBlank { releaseName }).ifBlank { tagName }

    GitHubReleaseInfo(
        tagName = tagName,
        versionName = versionName,
        parsedVersionCode = extractVersionCode(body) ?: extractVersionCode(releaseName),
        publishedAtIso = publishedAt,
        releaseNotes = body,
        apkAssetName = chosenApk.name,
        apkDownloadUrl = chosenApk.url,
        apkSizeBytes = chosenApk.size,
        sha256Hex = sha256FromDigest ?: sha256FromBody,
        sha256SidecarUrl = shaSidecar?.url,
        htmlUrl = htmlUrl.takeIf(::isAllowedGitHubUrl).orEmpty(),
    )
}.getOrNull()

fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) {
        String.format(Locale.FRANCE, "%.1f Mo", mb)
    } else {
        String.format(Locale.FRANCE, "%.0f Ko", bytes / 1024.0)
    }
}

fun formatReleaseDate(iso: String): String {
    if (iso.isBlank()) return "Date inconnue"
    return runCatching {
        val instant = Instant.parse(iso)
        val formatter = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.FRANCE)
            .withZone(ZoneId.systemDefault())
        formatter.format(instant)
    }.getOrElse { iso }
}
