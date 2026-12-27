package app.expressiveclock.alarm

import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import android.os.Build
import androidx.core.content.getSystemService
import app.expressiveclock.data.ClockSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object HourlyChimeScheduler {
    const val ACTION_HOURLY_CHIME = "app.expressiveclock.HOURLY_CHIME"
    private const val REQUEST_CODE = 74_000
    private const val SAMPLE_RATE_HZ = 44_100
    private const val BEEP_FREQUENCY_HZ = 2_400.0
    private const val BEEP_DURATION_MS = 180L
    private const val BEEP_AMPLITUDE = 0.95
    private const val ATTACK_MS = 6.0
    private const val RELEASE_MS = 30.0

    fun sync(context: Context, settings: ClockSettings) {
        if (settings.hourlyChimeEnabled) scheduleNext(context)
        else cancel(context)
    }

    fun scheduleNext(context: Context, now: ZonedDateTime = ZonedDateTime.now()) {
        val manager = context.getSystemService<AlarmManager>() ?: return
        val nextHour = now.truncatedTo(ChronoUnit.HOURS).plusHours(1)
        val triggerMillis = nextHour.toInstant().toEpochMilli()
        val pi = pendingIntent(context)
        manager.cancel(pi)
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        runCatching {
            if (canExact) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
            else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
        }
    }

    fun cancel(context: Context) {
        val manager = context.getSystemService<AlarmManager>() ?: return
        manager.cancel(pendingIntent(context))
    }

    fun shouldRespectDnd(context: Context): Boolean {
        val nm = context.getSystemService<NotificationManager>() ?: return false
        return nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
    }

    suspend fun playBeep(context: Context, ignoreDnd: Boolean = false) {
        if (!ignoreDnd && shouldRespectDnd(context)) return
        val audio = context.getSystemService<AudioManager>() ?: return
        if (!ignoreDnd && audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        withContext(Dispatchers.Default) {
            if (!playHighPitchBeep()) {
                val tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 100) }.getOrNull() ?: return@withContext
                try {
                    tone.startTone(ToneGenerator.TONE_PROP_ACK, BEEP_DURATION_MS.toInt())
                    delay(BEEP_DURATION_MS + 80L)
                } finally {
                    runCatching { tone.release() }
                }
            }
        }
    }

    private suspend fun playHighPitchBeep(): Boolean {
        val samples = generateBeepPcm()
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE_HZ)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
        }.getOrNull() ?: return false

        return try {
            if (track.state != AudioTrack.STATE_INITIALIZED) return false
            val written = track.write(samples, 0, samples.size)
            if (written <= 0) return false
            track.play()
            delay(BEEP_DURATION_MS + 80L)
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun generateBeepPcm(): ShortArray {
        val totalSamples = (SAMPLE_RATE_HZ * BEEP_DURATION_MS / 1000L).toInt()
        val attackSamples = (SAMPLE_RATE_HZ * ATTACK_MS / 1000.0).toInt().coerceAtLeast(1)
        val releaseSamples = (SAMPLE_RATE_HZ * RELEASE_MS / 1000.0).toInt().coerceAtLeast(1)
        val samples = ShortArray(totalSamples)
        val omega = 2.0 * PI * BEEP_FREQUENCY_HZ / SAMPLE_RATE_HZ
        for (i in 0 until totalSamples) {
            val env = when {
                i < attackSamples -> 0.5 * (1.0 - cos(PI * i / attackSamples))
                i >= totalSamples - releaseSamples -> {
                    val remaining = (totalSamples - 1 - i).coerceAtLeast(0)
                    0.5 * (1.0 - cos(PI * remaining / releaseSamples))
                }
                else -> 1.0
            }
            val value = sin(omega * i) * BEEP_AMPLITUDE * env
            samples[i] = (value * Short.MAX_VALUE).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return samples
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, HourlyChimeReceiver::class.java).setAction(ACTION_HOURLY_CHIME),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
