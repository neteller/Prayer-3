package app.expressiveclock.update

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest
import java.util.Locale

sealed interface ApkVerificationResult {
    data object Valid : ApkVerificationResult
    data class Invalid(val reason: String) : ApkVerificationResult
}

object AppUpdateVerifier {

    fun verify(
        context: Context,
        apkFile: File,
        release: GitHubReleaseInfo,
        actualSha256Hex: String,
    ): ApkVerificationResult {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            return ApkVerificationResult.Invalid("Le fichier APK téléchargé est introuvable ou vide.")
        }

        if (release.apkSizeBytes > 0L && apkFile.length() != release.apkSizeBytes) {
            return ApkVerificationResult.Invalid(
                "Taille du fichier incorrecte (${formatBytes(apkFile.length())} reçus sur ${formatBytes(release.apkSizeBytes)} attendus)."
            )
        }

        val expectedSha = release.sha256Hex
        if (expectedSha.isNullOrBlank()) {
            return ApkVerificationResult.Invalid(
                "Aucun hash SHA-256 n'est fourni avec cette release GitHub. Ajoutez un fichier .sha256 ou le digest SHA-256 dans la release pour garantir l'intégrité."
            )
        }

        if (!matchesSha256(expectedSha, actualSha256Hex)) {
            return ApkVerificationResult.Invalid(
                "Vérification d'intégrité SHA-256 échouée. Le fichier téléchargé est corrompu ou modifié."
            )
        }

        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

        val archiveInfo = getArchivePackageInfo(pm, apkFile.absolutePath, flags)
            ?: return ApkVerificationResult.Invalid("Le fichier téléchargé n'est pas un APK Android valide.")

        if (archiveInfo.packageName != context.packageName) {
            return ApkVerificationResult.Invalid(
                "Paquet incompatible (${archiveInfo.packageName}). L'APK doit utiliser ${context.packageName} pour mettre à jour sans désinstaller."
            )
        }

        val installedInfo = getInstalledPackageInfo(pm, context.packageName, flags)
            ?: return ApkVerificationResult.Invalid("Impossible de lire les informations de la version installée.")

        val archiveCode = archiveInfo.compatLongVersionCode()
        val installedCode = installedInfo.compatLongVersionCode()
        if (archiveCode < installedCode) {
            return ApkVerificationResult.Invalid(
                "Version incompatible : l'APK (versionCode $archiveCode) est plus ancien que l'application installée ($installedCode)."
            )
        }

        val installedCerts = installedInfo.signerSha256Digests()
        val archiveCerts = archiveInfo.signerSha256Digests().ifEmpty {
            // Fallback for OEMs where GET_SIGNING_CERTIFICATES returns empty signingInfo on archives.
            @Suppress("DEPRECATION")
            val legacy = getArchivePackageInfo(pm, apkFile.absolutePath, PackageManager.GET_SIGNATURES)
            legacy?.signerSha256Digests().orEmpty()
        }

        if (installedCerts.isEmpty() || archiveCerts.isEmpty()) {
            return ApkVerificationResult.Invalid(
                "Impossible de vérifier la signature cryptographique de l'APK."
            )
        }

        if (installedCerts.intersect(archiveCerts).isEmpty()) {
            return ApkVerificationResult.Invalid(
                "Signature incompatible : l'APK GitHub n'est pas signé avec la même clé que l'application installée."
            )
        }

        return ApkVerificationResult.Valid
    }

    /** Constant-time SHA-256 hex digest comparison. */
    fun matchesSha256(expectedHex: String, actualHex: String): Boolean {
        val a = expectedHex.trim().lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII)
        val b = actualHex.trim().lowercase(Locale.ROOT).toByteArray(Charsets.US_ASCII)
        return a.size == 64 && b.size == 64 && MessageDigest.isEqual(a, b)
    }

    fun sha256HexOfFile(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 2)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().toHex()
    }

    private fun getArchivePackageInfo(pm: PackageManager, path: String, flags: Int): PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(path, PackageManager.PackageInfoFlags.of(flags.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(path, flags)
        }

    private fun getInstalledPackageInfo(pm: PackageManager, packageName: String, flags: Int): PackageInfo? =
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(flags.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, flags)
            }
        }.getOrNull()

    private fun PackageInfo.compatLongVersionCode(): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) longVersionCode
        else @Suppress("DEPRECATION") versionCode.toLong()

    private fun PackageInfo.signerSha256Digests(): Set<String> {
        val rawSignatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = signingInfo
            when {
                info == null -> emptyList()
                info.hasMultipleSigners() -> info.apkContentsSigners.toList()
                else -> info.signingCertificateHistory.toList()
            }
        } else {
            @Suppress("DEPRECATION")
            signatures?.toList().orEmpty()
        }
        return rawSignatures.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).toHex()
        }.toSet()
    }
}
