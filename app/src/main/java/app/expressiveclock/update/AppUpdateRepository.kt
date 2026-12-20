package app.expressiveclock.update

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class DownloadedApk(
    val file: File,
    val sha256Hex: String,
    val sizeBytes: Long,
)

class AppUpdateRepository(
    private val context: Context,
) {
    private val updatesDir: File
        get() = File(context.cacheDir, "updates")

    suspend fun fetchLatestRelease(
        repoSlug: String,
        preferDebug: Boolean,
    ): Result<GitHubReleaseInfo> = withContext(Dispatchers.IO) {
        val normalized = normalizeRepoSlug(repoSlug)
            ?: return@withContext Result.failure(
                IllegalArgumentException("Dépôt GitHub invalide. Utilisez le format propriétaire/dépôt.")
            )
        val apiUrl = "https://api.github.com/repos/$normalized/releases/latest"
        runCatching {
            val connection = openGitHubConnection(apiUrl, accept = "application/vnd.github+json")
            try {
                when (val code = connection.responseCode) {
                    HttpURLConnection.HTTP_OK -> {
                        val body = readLimitedString(connection, maxBytes = 1024 * 1024)
                        val parsed = parseGitHubReleaseJson(body, preferDebug = preferDebug)
                            ?: throw IOException("La dernière release GitHub ne contient aucun fichier APK.")
                        val resolvedSha = parsed.sha256Hex
                            ?: parsed.sha256SidecarUrl?.let { fetchSha256Sidecar(it) }
                        parsed.copy(sha256Hex = resolvedSha)
                    }
                    HttpURLConnection.HTTP_NOT_FOUND ->
                        throw IOException("Aucune release publiée trouvée pour $normalized.")
                    HttpURLConnection.HTTP_FORBIDDEN, 429 ->
                        throw IOException("Limite de requêtes GitHub atteinte. Réessayez plus tard.")
                    else ->
                        throw IOException("Erreur GitHub (HTTP $code) lors de la vérification.")
                }
            } finally {
                connection.disconnect()
            }
        }
    }

    suspend fun downloadApk(
        release: GitHubReleaseInfo,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit,
    ): Result<DownloadedApk> = withContext(Dispatchers.IO) {
        runCatching {
            if (!isAllowedGitHubUrl(release.apkDownloadUrl)) {
                throw SecurityException("URL de téléchargement non autorisée.")
            }

            val dir = updatesDir.apply { mkdirs() }
            val canonicalBase = dir.canonicalPath + File.separator
            // Remove stale cached APKs before downloading the new release.
            dir.listFiles()?.forEach { existing ->
                if (existing.isFile) existing.delete()
            }

            val safeName = sanitizeApkFileName(release.apkAssetName)
            val partFile = File(dir, "$safeName.part")
            val finalFile = File(dir, safeName)
            if (!partFile.canonicalPath.startsWith(canonicalBase) ||
                !finalFile.canonicalPath.startsWith(canonicalBase)
            ) {
                throw SecurityException("Chemin de fichier APK invalide.")
            }

            val connection = openGitHubConnection(release.apkDownloadUrl, accept = "application/octet-stream")
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L

            try {
                val code = connection.responseCode
                if (code != HttpURLConnection.HTTP_OK) {
                    throw IOException("Échec du téléchargement de l'APK (HTTP $code).")
                }

                val reportedTotal = if (release.apkSizeBytes > 0L) release.apkSizeBytes else connection.contentLengthLong
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 2)
                var lastReportTime = 0L

                BufferedInputStream(connection.inputStream).use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastReportTime >= 100L || (reportedTotal > 0L && downloaded >= reportedTotal)) {
                                lastReportTime = now
                                onProgress(downloaded, reportedTotal)
                            }
                        }
                        output.flush()
                    }
                }

                if (downloaded <= 0L) {
                    throw IOException("Le fichier APK téléchargé est vide.")
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    throw IOException("Impossible de finaliser le fichier APK téléchargé.")
                }

                onProgress(downloaded, if (reportedTotal > 0L) reportedTotal else downloaded)
                DownloadedApk(
                    file = finalFile,
                    sha256Hex = digest.digest().toHex(),
                    sizeBytes = downloaded,
                )
            } catch (error: Throwable) {
                partFile.delete()
                throw error
            } finally {
                connection.disconnect()
            }
        }
    }

    fun clearCachedUpdates() {
        runCatching {
            updatesDir.listFiles()?.forEach { if (it.isFile) it.delete() }
        }
    }

    private fun fetchSha256Sidecar(url: String): String? = runCatching {
        if (!isAllowedGitHubUrl(url)) return@runCatching null
        val connection = openGitHubConnection(url, accept = "text/plain")
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) return@runCatching null
            val content = readLimitedString(connection, maxBytes = 4096)
            extractSha256(content)
        } finally {
            connection.disconnect()
        }
    }.getOrNull()

    private fun openGitHubConnection(startUrl: String, accept: String): HttpURLConnection {
        var currentUrl = startUrl
        repeat(MAX_REDIRECTS) {
            if (!isAllowedGitHubUrl(currentUrl)) {
                throw SecurityException("Redirection bloquée vers une URL non autorisée.")
            }
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", accept)
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "ExpressiveClock-Android-Updater")
            }
            val status = conn.responseCode
            if (status in listOf(
                    HttpURLConnection.HTTP_MOVED_PERM,
                    HttpURLConnection.HTTP_MOVED_TEMP,
                    HttpURLConnection.HTTP_SEE_OTHER,
                    307,
                    308,
                )
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Redirection HTTP invalide.")
                }
                val resolved = URL(URL(currentUrl), location).toString()
                if (!isAllowedGitHubUrl(resolved)) {
                    throw SecurityException("Redirection bloquée hors de GitHub.")
                }
                currentUrl = resolved
            } else {
                return conn
            }
        }
        throw IOException("Trop de redirections HTTP.")
    }

    private fun readLimitedString(connection: HttpURLConnection, maxBytes: Int): String {
        BufferedInputStream(connection.inputStream).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(4096)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) {
                    throw IOException("Réponse serveur trop volumineuse.")
                }
                out.write(buf, 0, n)
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    companion object {
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val MAX_REDIRECTS = 5
    }
}

internal fun ByteArray.toHex(): String = buildString(size * 2) {
    for (b in this@toHex) {
        val v = b.toInt() and 0xFF
        append(HEX_CHARS[v ushr 4])
        append(HEX_CHARS[v and 0x0F])
    }
}

private const val HEX_CHARS = "0123456789abcdef"
