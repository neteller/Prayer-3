package app.expressiveclock.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import app.expressiveclock.BuildConfig
import app.expressiveclock.R

private const val ISLAND_PACKAGE = "app.expressiveisland"
private const val SUPPORT_EMAIL = "support@samuelbeckman.com"
internal const val CLOCK_ISSUES_URL = "https://github.com/samuelbeckman/expressive-clock/issues"

internal fun Context.openExpressiveIsland() {
    val launch = packageManager.getLaunchIntentForPackage(ISLAND_PACKAGE)
    if (launch != null && tryOpen(launch)) return
    val play = Intent(Intent.ACTION_VIEW, "market://details?id=$ISLAND_PACKAGE".toUri())
        .setPackage("com.android.vending")
    if (!tryOpen(play)) openSettingsLink("https://play.google.com/store/apps/details?id=$ISLAND_PACKAGE")
}

internal fun Context.openSettingsLink(url: String, failureMessage: Int = R.string.external_link_unavailable) {
    if (!tryOpen(Intent(Intent.ACTION_VIEW, url.toUri()))) {
        Toast.makeText(this, failureMessage, Toast.LENGTH_SHORT).show()
    }
}

internal fun Context.composeSupportEmail() {
    val subject = getString(R.string.support_subject)
    val body = getString(R.string.support_diagnostics, BuildConfig.VERSION_NAME, Build.VERSION.RELEASE,
        Build.MANUFACTURER, Build.MODEL)
    val uri = "mailto:$SUPPORT_EMAIL?subject=${Uri.encode(subject)}&body=${Uri.encode(body)}".toUri()
    if (!tryOpen(Intent(Intent.ACTION_SENDTO, uri))) {
        getSystemService<ClipboardManager>()?.setPrimaryClip(ClipData.newPlainText(SUPPORT_EMAIL, SUPPORT_EMAIL))
        // Android 13+ already shows clipboard feedback.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(this, R.string.support_email_unavailable, Toast.LENGTH_SHORT).show()
        }
    }
}

private fun Context.tryOpen(intent: Intent): Boolean = try {
    startActivity(intent)
    true
} catch (_: ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
