package app.expressiveclock.alarm

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import app.expressiveclock.core.TimerState
import app.expressiveclock.data.ClockStore
import app.expressiveclock.ui.DOCK_RESERVE
import app.expressiveclock.ui.GlassBackdrop
import app.expressiveclock.ui.responsive.LocalAppWindowSizeInfo
import app.expressiveclock.ui.responsive.rememberAppWindowSizeInfo
import app.expressiveclock.ui.screens.TimersScreen
import java.time.Duration
import app.expressiveclock.ui.theme.ClockTheme
import kotlinx.coroutines.launch

class TimerRingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra(AlarmReceiver.EXTRA_ID, -1L)
        if (AlarmService.ringingTimer.value != id) {
            finish()
            return
        }
        WindowCompat.enableEdgeToEdge(window)
        if (Build.VERSION.SDK_INT < 27) {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        val store = ClockStore(applicationContext)
        lifecycleScope.launch {
            AlarmService.ringingTimer.collect { if (it != id) finish() }
        }
        fun send(action: String) {
            sendBroadcast(Intent(this, ClockActionReceiver::class.java).setAction(action)
                .putExtra(AlarmReceiver.EXTRA_ID, id))
        }
        setContent {
            val settings by store.settings.collectAsStateWithLifecycle(initialValue = null)
            val timer by store.timer.collectAsStateWithLifecycle(initialValue = null)
            val theme = settings ?: return@setContent
            val completed = timer?.takeIf { it.id == id && it.state == TimerState.FINISHED } ?: return@setContent
            val dismiss = { send(ClockActionReceiver.ACTION_TIMER_DISMISS_FINISHED) }
            BackHandler(onBack = dismiss)
            ClockTheme(theme.theme) {
                val insets = WindowInsets.safeDrawing.asPaddingValues()
                CompositionLocalProvider(LocalAppWindowSizeInfo provides rememberAppWindowSizeInfo()) {
                    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                        GlassBackdrop(Modifier.fillMaxSize()) {
                            TimersScreen(
                                timer = completed,
                                draft = Duration.ZERO,
                                nowElapsedMillis = 0L,
                                incrementSeconds = theme.timers.incrementSeconds,
                                onDigit = {},
                                onBackspace = {},
                                onResetDraft = {},
                                onPreset = {},
                                onPresetsChanged = {},
                                onStart = {},
                                onPauseResume = {},
                                onExtend = {},
                                onCancel = dismiss,
                                contentPadding = PaddingValues(
                                    top = insets.calculateTopPadding() + 64.dp,
                                    bottom = insets.calculateBottomPadding() + DOCK_RESERVE,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    companion object {
        internal fun launchIntent(context: Context, id: Long) =
            Intent(context, TimerRingActivity::class.java)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .setData(Uri.parse("expressiveclock://timer-completion/$id"))
                .putExtra(AlarmReceiver.EXTRA_ID, id)

        internal fun pendingIntent(context: Context, id: Long): PendingIntent =
            PendingIntent.getActivity(context, 0, launchIntent(context, id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}
