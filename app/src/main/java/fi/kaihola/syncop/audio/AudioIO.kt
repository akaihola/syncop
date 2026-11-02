package fi.kaihola.syncop.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.MediaRecorder
import fi.kaihola.syncop.model.SAMPLE_RATE
import kotlin.math.max

/** A timestamp on the monotonic clock. */
data class StreamTime(val nanos: Long, val frame: Long)

/** Reads must return at once, including when no input is available. */
interface AudioInput {
    fun start()
    fun read(data: ShortArray): Int
    fun timestamp(): StreamTime?
    fun stop()
    fun release()
}

/** Writes must return at once. A positive result is the accepted frame count. */
interface AudioOutput {
    fun start()
    fun write(data: ShortArray, offset: Int, count: Int): Int
    fun timestamp(): StreamTime?
    val head: Long
    fun stop()
    fun release()
}

internal object AndroidAudio {
    @SuppressLint("MissingPermission")
    fun input(): AudioInput {
        val minimum = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(minimum > 0) { "Microphone buffer is unavailable ($minimum)" }
        val record = AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.UNPROCESSED)
            .setAudioFormat(format(AudioFormat.CHANNEL_IN_MONO))
            .setBufferSizeInBytes(max(minimum, SAMPLE_RATE / 5 * 2)).build()
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            error("Microphone is unavailable")
        }
        return object : AudioInput {
            override fun start() {
                record.startRecording()
                check(record.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "Microphone did not start" }
            }
            override fun read(data: ShortArray) = record.read(data, 0, data.size, AudioRecord.READ_NON_BLOCKING)
            override fun timestamp(): StreamTime? {
                val time = AudioTimestamp()
                return if (record.getTimestamp(time, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS)
                    StreamTime(time.nanoTime, time.framePosition) else null
            }
            override fun stop() = record.stop()
            override fun release() = record.release()
        }
    }

    fun output(recording: Boolean): AudioOutput {
        val minimum = AudioTrack.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        check(minimum > 0) { "Speaker buffer is unavailable ($minimum)" }
        val frames = max(minimum / 2, SAMPLE_RATE / if (recording) 20 else 10)
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(if (recording) AudioAttributes.CONTENT_TYPE_SONIFICATION else AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(format(AudioFormat.CHANNEL_OUT_MONO)).setBufferSizeInBytes(frames * 4)
            .setPerformanceMode(if (recording) AudioTrack.PERFORMANCE_MODE_LOW_LATENCY else AudioTrack.PERFORMANCE_MODE_NONE)
            .build()
        if (track.state != AudioTrack.STATE_INITIALIZED) {
            track.release()
            error("Speaker is unavailable")
        }
        return object : AudioOutput {
            override fun start() {
                track.play()
                check(track.playState == AudioTrack.PLAYSTATE_PLAYING) { "Speaker did not start" }
            }
            override fun write(data: ShortArray, offset: Int, count: Int) = track.write(data, offset, count, AudioTrack.WRITE_NON_BLOCKING)
            override fun timestamp(): StreamTime? {
                val time = AudioTimestamp()
                return if (track.getTimestamp(time) && time.framePosition > 0)
                    StreamTime(time.nanoTime, time.framePosition) else null
            }
            override val head get() = track.playbackHeadPosition.toLong() and 0xffffffffL
            override fun stop() = track.stop()
            override fun release() = track.release()
        }
    }

    private fun format(channel: Int) = AudioFormat.Builder().setSampleRate(SAMPLE_RATE)
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(channel).build()
}
