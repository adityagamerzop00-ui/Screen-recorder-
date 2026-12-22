package com.framerush.recorder

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

/** Dedicated audio worker; codec buffers are not released until the muxer callback returns. */
class AudioCaptureEngine(
    private val projection: MediaProjection,
    private val mode: String,
    private val onFormat: (MediaFormat) -> Unit,
    private val onSample: (ByteBuffer, MediaCodec.BufferInfo) -> Unit,
    private val onEnd: (String?) -> Unit
) {
    companion object { private const val RATE = 48000; private const val FRAMES = 1024 }
    @Volatile private var stopping = false
    @Volatile var muteGame = false
    @Volatile var muteMic = false
    @Volatile var muteOutput = false
    @Volatile private var game: AudioRecord? = null
    @Volatile private var mic: AudioRecord? = null
    fun start() { thread(name = "FrameRushAudio") { runCapture() } }
    fun stop() {
        stopping = true
        try { game?.stop() } catch (_: Exception) {}
        try { mic?.stop() } catch (_: Exception) {}
    }
    @SuppressLint("MissingPermission")
    private fun runCapture() {
        var codec: MediaCodec? = null
        var failure: String? = null
        try {
            val gameEnabled = mode == "game" || mode == "both"
            val micEnabled = mode == "mic" || mode == "both"
            val stereo = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
            val mono = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
            val stereoMin = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
            val monoMin = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if ((gameEnabled && stereoMin <= 0) || (micEnabled && monoMin <= 0)) error("48 kHz audio capture is not supported")
            if (gameEnabled) {
                val playback = AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN).build()
                game = AudioRecord.Builder().setAudioFormat(stereo).setBufferSizeInBytes(maxOf(stereoMin, FRAMES * 4 * 4))
                    .setAudioPlaybackCaptureConfig(playback).build()
                if (game?.state != AudioRecord.STATE_INITIALIZED) error("Game audio capture could not start")
            }
            if (micEnabled) {
                mic = AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.MIC).setAudioFormat(mono)
                    .setBufferSizeInBytes(maxOf(monoMin, FRAMES * 2 * 4)).build()
                if (mic?.state != AudioRecord.STATE_INITIALIZED) error("Microphone capture could not start")
            }
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, RATE, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, 128000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAMES * 4)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            game?.startRecording(); mic?.startRecording()
            val gameBuffer = ShortArray(FRAMES * 2)
            val micBuffer = ShortArray(FRAMES)
            val info = MediaCodec.BufferInfo()
            val timestamp = AudioTimestamp()
            var frames = 0L
            var baseUs = -1L
            var inputEos = false
            var outputEos = false
            while (!outputEos) {
                if (!inputEos) {
                    val input = codec.dequeueInputBuffer(10_000)
                    if (input >= 0) {
                        val target = codec.getInputBuffer(input) ?: error("Missing audio encoder buffer")
                        target.clear(); target.order(ByteOrder.LITTLE_ENDIAN)
                        if (stopping) {
                            codec.queueInputBuffer(input, 0, 0, if (baseUs < 0) System.nanoTime() / 1000 else baseUs + frames * 1_000_000 / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputEos = true
                        } else {
                            val gameRead = if (gameEnabled) game!!.read(gameBuffer, 0, gameBuffer.size, AudioRecord.READ_BLOCKING) else 0
                            val micRead = if (micEnabled) mic!!.read(micBuffer, 0, micBuffer.size, AudioRecord.READ_BLOCKING) else 0
                            if (stopping) { codec.queueInputBuffer(input, 0, 0, if (baseUs < 0) System.nanoTime() / 1000 else baseUs + frames * 1_000_000 / RATE, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputEos = true }
                            else {
                                if ((gameEnabled && gameRead <= 0) || (micEnabled && micRead <= 0)) error("Audio capture was interrupted")
                                val count = if (gameEnabled) gameRead / 2 else micRead
                                if (count <= 0 || target.remaining() < count * 4) error("Invalid audio capture buffer")
                                if (baseUs < 0) {
                                    val source = game ?: mic!!
                                    baseUs = if (source.getTimestamp(timestamp, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS)
                                        timestamp.nanoTime / 1000 - timestamp.framePosition * 1_000_000 / RATE
                                    else System.nanoTime() / 1000 - count.toLong() * 1_000_000 / RATE
                                }
                                val captureGame = gameEnabled && !muteGame && !muteOutput
                                val captureMic = micEnabled && !muteMic && !muteOutput
                                for (i in 0 until count) {
                                    val voice = if (captureMic && i < micRead) micBuffer[i].toInt() else 0
                                    val left = if (captureGame) gameBuffer[i * 2].toInt() else 0
                                    val right = if (captureGame) gameBuffer[i * 2 + 1].toInt() else 0
                                    target.putShort(AudioMixer.mix(left, voice, gameEnabled, micEnabled))
                                    target.putShort(AudioMixer.mix(right, voice, gameEnabled, micEnabled))
                                }
                                codec.queueInputBuffer(input, 0, count * 4, baseUs + frames * 1_000_000 / RATE, 0)
                                frames += count
                            }
                        }
                    }
                }
                when (val out = codec.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> onFormat(codec.outputFormat)
                    else -> if (out >= 0) {
                        val buffer = codec.getOutputBuffer(out)
                        if (buffer != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) onSample(buffer, info)
                        outputEos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                        codec.releaseOutputBuffer(out, false)
                    }
                }
            }
        } catch (e: Exception) { if (!stopping) failure = "Audio recording failed: ${e.message}" }
        finally {
            try { game?.stop() } catch (_: Exception) {}
            try { mic?.stop() } catch (_: Exception) {}
            game?.release(); mic?.release()
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            onEnd(failure)
        }
    }
}
