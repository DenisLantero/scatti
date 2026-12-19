package it.scatti.service

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Handler
import android.os.Looper
import it.scatti.core.Cue
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

internal object CueWave {
    const val RATE = 48_000

    private data class Note(val hz: Int, val ms: Int)

    /** Mono PCM with 6 ms ramps to avoid clicks, playable with no speech engine or network. */
    fun samples(cue: Cue): ShortArray {
        val notes = when (cue) {
            Cue.TICK -> listOf(Note(1050, 100))
            Cue.GO -> listOf(Note(1650, 420))
            Cue.ARRIVAL -> listOf(Note(850, 170), Note(0, 90), Note(850, 170))
            Cue.COMPLETE -> listOf(Note(800, 170), Note(0, 70), Note(1100, 170), Note(0, 70), Note(1550, 340))
            Cue.GPS_LOST -> listOf(Note(1250, 250), Note(0, 70), Note(850, 250), Note(0, 70), Note(530, 430))
        }
        val buffer = ShortArray(notes.sumOf { it.ms } * (RATE / 1000))
        var offset = 0
        for (note in notes) {
            val length = note.ms * (RATE / 1000)
            for (i in 0 until length) {
                val ramp = min(1.0, min(i, length - 1 - i) / (RATE * 0.006))
                buffer[offset++] = (sin(2 * PI * note.hz * i / RATE) * ramp * 27000).toInt().toShort()
            }
        }
        return buffer
    }
}

internal fun audioWarning(context: Context): String? {
    val audio = context.getSystemService(AudioManager::class.java)
    val quiet = audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0 || audio.isStreamMute(AudioManager.STREAM_MUSIC)
    val connected = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        it.type in setOf(
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE,
        ) || (Build.VERSION.SDK_INT >= 31 &&
            (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
    }
    return listOfNotNull(
        if (quiet) "Il volume multimediale è a zero. Alzalo per sentire i bip." else null,
        if (connected) "È collegata un’uscita audio esterna. I bip potrebbero uscire dalle cuffie." else null,
    ).joinToString(" ").ifEmpty { null }
}

/** Called on the main thread. Preloading keeps allocation out of the start and arrival events. */
internal class CueAudio(context: Context, private val onFailure: () -> Unit) {
    private val manager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes).build()
    private val tracks = mutableMapOf<Cue, AudioTrack>()
    private val abandon = Runnable { manager.abandonAudioFocusRequest(focus) }
    private var closing = false

    fun prepare() {
        if (closing) return
        try {
            for (cue in Cue.entries) {
                if (cue in tracks) continue
                val pcm = CueWave.samples(cue)
                val track = AudioTrack.Builder().setAudioAttributes(attributes)
                    .setAudioFormat(AudioFormat.Builder().setSampleRate(CueWave.RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(pcm.size * 2).build()
                if (track.write(pcm, 0, pcm.size) != pcm.size) {
                    track.release()
                    onFailure()
                    return
                }
                tracks[cue] = track
            }
        } catch (_: RuntimeException) {
            onFailure()
        }
    }

    fun play(cue: Cue) {
        if (closing) return
        val track = tracks[cue] ?: return onFailure()
        try {
            handler.removeCallbacks(abandon)
            manager.requestAudioFocus(focus)
            if (track.playState != AudioTrack.PLAYSTATE_STOPPED) track.stop()
            check(track.reloadStaticData() == AudioTrack.SUCCESS)
            track.play()
            val duration = 1000L * track.bufferSizeInFrames / CueWave.RATE
            handler.postDelayed(abandon, duration + 120)
        } catch (_: RuntimeException) {
            manager.abandonAudioFocusRequest(focus)
            onFailure()
        }
    }

    fun preview() {
        handler.removeCallbacksAndMessages(null)
        prepare()
        listOf(Cue.TICK, Cue.GO, Cue.ARRIVAL, Cue.COMPLETE, Cue.GPS_LOST).forEachIndexed { index, cue ->
            handler.postDelayed({ play(cue) }, index * 1200L)
        }
    }

    fun release(letLastCueFinish: Boolean = false) {
        if (closing) return
        closing = true
        handler.removeCallbacksAndMessages(null)
        val dispose = Runnable {
            tracks.values.forEach { it.release() }
            tracks.clear()
            manager.abandonAudioFocusRequest(focus)
        }
        if (letLastCueFinish) handler.postDelayed(dispose, 1400) else dispose.run()
    }
}
