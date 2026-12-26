package app.expressiveclock.alarm

import android.content.Context
import android.media.*
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import app.expressiveclock.R
import kotlinx.coroutines.*

/** Shared by preview and foreground ringing; never changes alarm volume or DND. */
internal class AlarmAudio(private val context: Context, private val looping: Boolean = true) {
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
    private val audio = context.getSystemService(AudioManager::class.java)
    private var focus: AudioFocusRequest? = null
    private var rampMillis = 0L
    var onFinished: (() -> Unit)? = null
    var onStarted: ((String) -> Unit)? = null
    var onFallback: (() -> Unit)? = null
    private val playback: SoundPlayback = SoundPlayback(object : SoundPlayback.Backend {
        override fun requestFocus(changed: (Boolean) -> Unit): Boolean {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(attributes).setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener({ change ->
                    changed(change == AudioManager.AUDIOFOCUS_GAIN)
                }, Handler(Looper.getMainLooper())).build()
            focus = request
            val result = audio.requestAudioFocus(request)
            Log.i("AlarmAudio", "focus=$result")
            return result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        override fun abandonFocus() { focus?.let { audio.abandonAudioFocusRequest(it) }; focus = null }
        override fun create(source: String): SoundPlayback.Player {
            val media = MediaPlayer()
            media.setWakeMode(context, android.os.PowerManager.PARTIAL_WAKE_LOCK)
            media.setAudioAttributes(attributes)
            media.isLooping = looping
            val handler = Handler(Looper.getMainLooper())
            val duration = rampMillis
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            var onFailure: (() -> Unit)? = null
            var timeout: Runnable? = null
            var startedAt: Long? = null
            val ramp = object : Runnable {
                override fun run() {
                    val start = startedAt ?: return
                    val gain = alarmPlaybackGain(SystemClock.elapsedRealtime() - start, duration)
                    try {
                        media.setVolume(gain, gain)
                        if (gain < 1f) handler.postDelayed(this, 50)
                    } catch (error: RuntimeException) {
                        Log.w("AlarmAudio", "Unable to adjust alarm playback gain", error)
                        runCatching { media.setVolume(1f, 1f) }
                    }
                }
            }
            return object : SoundPlayback.Player {
                override fun prepare(ready: () -> Unit, failed: () -> Unit) {
                    onFailure = failed
                    timeout = Runnable { onFallback?.invoke(); failed() }
                    handler.postDelayed(timeout!!, 5_000)
                    media.setOnPreparedListener { timeout?.let(handler::removeCallbacks); ready() }
                    media.setOnErrorListener { _, _, _ -> onFallback?.invoke(); failed(); true }
                    if (!looping) media.setOnCompletionListener { stop(); onFinished?.invoke() }
                    scope.launch {
                        var descriptor: android.content.res.AssetFileDescriptor? = null
                        try {
                            // Providers (including cloud documents) must never block the UI/ringer thread.
                            withContext(Dispatchers.IO) {
                                descriptor = context.contentResolver.openAssetFileDescriptor(Uri.parse(source), "r")
                            }
                            val fd = checkNotNull(descriptor) { "Audio provider returned no descriptor" }
                            if (fd.declaredLength < 0) media.setDataSource(fd.fileDescriptor)
                            else media.setDataSource(fd.fileDescriptor, fd.startOffset, fd.declaredLength)
                            media.prepareAsync()
                        } catch (cancelled: CancellationException) { throw cancelled }
                        catch (error: Exception) {
                            Log.w("AlarmAudio", "Audio source unavailable; trying fallback", error)
                            onFallback?.invoke()
                            failed()
                        } finally { runCatching { descriptor?.close() } }
                    }
                }
                override fun start() {
                    if (duration > 0) {
                        if (startedAt == null) startedAt = SystemClock.elapsedRealtime()
                        handler.removeCallbacks(ramp)
                        ramp.run()
                    }
                    runCatching {
                        media.start()
                        Log.i("AlarmAudio", "Playback started on alarm stream")
                        onStarted?.invoke(source)
                    }.onFailure {
                        handler.removeCallbacks(ramp)
                        onFallback?.invoke()
                        onFailure?.invoke()
                    }
                }
                override fun pause() {
                    handler.removeCallbacks(ramp)
                    runCatching { media.pause() }
                }
                override fun release() {
                    handler.removeCallbacks(ramp)
                    timeout?.let(handler::removeCallbacks)
                    scope.cancel()
                    media.release()
                }
            }
        }
        override fun exhausted() { Log.e("AlarmAudio", "No playable alarm source"); onFallback?.invoke() }
    })
    fun play(uri: String?, rampSeconds: Int = 0) {
        rampMillis = rampSeconds * 1_000L
        if (uri == app.expressiveclock.data.SILENT) { stop(); return }
        playback.play(listOfNotNull(uri,
            runCatching { RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)?.toString() }.getOrNull(),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)?.toString(),
            "android.resource://${context.packageName}/${R.raw.alarm_fallback}").distinct())
    }
    fun pause(): Unit { playback.pause() }
    fun resume(): Unit { playback.resume() }
    fun stop(): Unit { playback.stop() }
}

internal fun defaultPrayerSoundUri(context: Context): String =
    "android.resource://${context.packageName}/${R.raw.prayer_default_alert}"

internal fun defaultPrePrayerSoundUri(context: Context): String =
    "android.resource://${context.packageName}/${R.raw.pre_prayer_default_alert}"

internal fun alarmPlaybackGain(elapsedMillis: Long, durationMillis: Long): Float {
    if (durationMillis <= 0) return 1f
    val progress = elapsedMillis.coerceIn(0, durationMillis).toFloat() / durationMillis
    return 0.07f + 0.93f * progress * progress
}
