package app.expressiveclock.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.io.File
import java.io.FileInputStream

sealed interface InstallCallbackEvent {
    data object Success : InstallCallbackEvent
    data class Failed(val message: String) : InstallCallbackEvent
    data object Canceled : InstallCallbackEvent
}

object UpdateInstallEvents {
    private val _events = MutableSharedFlow<InstallCallbackEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<InstallCallbackEvent> = _events.asSharedFlow()

    internal fun emit(event: InstallCallbackEvent) {
        _events.tryEmit(event)
    }
}

object AppUpdateInstaller {
    internal const val ACTION_INSTALL_RESULT = "app.expressiveclock.action.UPDATE_INSTALL_RESULT"

    fun canInstallPackages(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

    /**
     * Streams a verified APK into the official Android [PackageInstaller] session and commits it.
     * Android displays the standard system confirmation dialog before replacing the app in place.
     */
    fun commitInstallSession(context: Context, apkFile: File): Result<Unit> = runCatching {
        val packageInstaller = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apkFile.length())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
            }
        }
        val sessionId = packageInstaller.createSession(params)
        var committed = false
        try {
            packageInstaller.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apkFile.length()).use { out ->
                    FileInputStream(apkFile).use { input ->
                        input.copyTo(out, bufferSize = DEFAULT_BUFFER_SIZE * 2)
                    }
                    session.fsync(out)
                }

                val callbackIntent = Intent(context, UpdateInstallReceiver::class.java).apply {
                    action = ACTION_INSTALL_RESULT
                    setPackage(context.packageName)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val statusIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    flags,
                )
                session.commit(statusIntent.intentSender)
                committed = true
            }
        } finally {
            if (!committed) {
                runCatching { packageInstaller.abandonSession(sessionId) }
            }
        }
    }

    /** Fallback using FileProvider + ACTION_VIEW for devices where PackageInstaller session fails. */
    fun launchSystemInstallerFallback(context: Context, apkFile: File): Result<Unit> = runCatching {
        val authority = "${context.packageName}.fileprovider"
        val contentUri = FileProvider.getUriForFile(context, authority, apkFile)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != AppUpdateInstaller.ACTION_INSTALL_RESULT) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirmation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (confirmation != null) {
                    runCatching {
                        context.startActivity(confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.onFailure {
                        UpdateInstallEvents.emit(
                            InstallCallbackEvent.Failed("Impossible d'ouvrir la fenêtre d'installation Android.")
                        )
                    }
                } else {
                    UpdateInstallEvents.emit(
                        InstallCallbackEvent.Failed("Confirmation d'installation Android introuvable.")
                    )
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                UpdateInstallEvents.emit(InstallCallbackEvent.Success)
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                UpdateInstallEvents.emit(InstallCallbackEvent.Canceled)
            }
            PackageInstaller.STATUS_FAILURE_CONFLICT -> {
                UpdateInstallEvents.emit(
                    InstallCallbackEvent.Failed(
                        "Conflit de signature ou de paquet. Vérifiez que l'APK est signé avec la même clé que la version installée."
                    )
                )
            }
            PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> {
                UpdateInstallEvents.emit(
                    InstallCallbackEvent.Failed("Cet APK n'est pas compatible avec cet appareil ou cette version d'Android.")
                )
            }
            PackageInstaller.STATUS_FAILURE_STORAGE -> {
                UpdateInstallEvents.emit(
                    InstallCallbackEvent.Failed("Espace de stockage insuffisant pour installer la mise à jour.")
                )
            }
            PackageInstaller.STATUS_FAILURE_BLOCKED -> {
                UpdateInstallEvents.emit(
                    InstallCallbackEvent.Failed("Installation bloquée par le système Android.")
                )
            }
            PackageInstaller.STATUS_FAILURE_INVALID -> {
                UpdateInstallEvents.emit(
                    InstallCallbackEvent.Failed("Le fichier APK est invalide ou incomplet.")
                )
            }
            else -> {
                val extra = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                val message = if (extra.isNotBlank()) "Échec de l'installation : $extra"
                else "Échec de l'installation de la mise à jour."
                UpdateInstallEvents.emit(InstallCallbackEvent.Failed(message))
            }
        }
    }
}
