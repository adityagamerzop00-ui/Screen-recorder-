package com.framerush.recorder

import android.content.ContentValues
import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.Surface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.nio.ByteBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** All codec and muxer operations are serialized on the codec handler. No raw frames enter the app. */
class ZeroCopyRecorder(private val context: Context, private val projection: MediaProjection,
                       private val choice: EncoderChoice, private val density: Int, private val audioMode: String,
                       private val streamEndpoint: String? = null,
                       private val onFinished: (String?) -> Unit) {
    private val thread = HandlerThread("FrameRushCodec").apply { start() }
    private val handler = Handler(thread.looper)
    private var encoder: MediaCodec? = null
    private var surface: Surface? = null
    private var display: VirtualDisplay? = null
    private var fd: ParcelFileDescriptor? = null
    private var muxer: MediaMuxer? = null
    private var uri: android.net.Uri? = null
    private var muxerStarted = false
    private var track = -1
    private var audioTrack = -1
    private var audio: AudioCaptureEngine? = null
    private var stream: RtmpSession? = null
    private var audioEnded = audioMode == "none"
    private var videoEnded = false
    private data class PendingVideo(val codec: MediaCodec, val index: Int, val info: MediaCodec.BufferInfo)
    private val pendingVideo = ArrayList<PendingVideo>()
    private var pendingAudio: (() -> Unit)? = null
    private var lastPts = -1L
    private var stopping = false
    private var finished = false
    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() { handler.post { stopInternal() } }
    }
    fun start() = handler.post {
        try {
            if (streamEndpoint == null) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "FrameRush_${SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(Date())}.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/FrameRush")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: error("Cannot create recording")
            fd = context.contentResolver.openFileDescriptor(uri!!, "w") ?: error("Cannot open recording")
            muxer = MediaMuxer(fd!!.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            } else {
                stream = RtmpSession(streamEndpoint, audioMode != "none", choice.width, choice.height, choice.fps,
                    { handler.post { try { encoder?.setParameters(android.os.Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) }) } catch (_: Exception) {} } },
                    { handler.post { finish("Stream connection failed. Check the server, stream key and network.") } })
                RecordingForegroundService.stream = stream
                stream!!.start()
            }
            val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, choice.width, choice.height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, choice.bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, choice.fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
                setFloat(MediaFormat.KEY_MAX_FPS_TO_ENCODER, choice.fps.toFloat())
            }
            encoder = MediaCodec.createByCodecName(choice.name).also { codec ->
                codec.setCallback(object : MediaCodec.Callback() {
                    override fun onInputBufferAvailable(c: MediaCodec, index: Int) {}
                    override fun onOutputFormatChanged(c: MediaCodec, f: MediaFormat) {
                        if (finished || track >= 0) return
                        try { if (stream != null) { stream!!.videoFormat(f); track = 0; muxerStarted = true } else { track = muxer!!.addTrack(f); maybeStartMuxer() } }
                        catch (e: Exception) { finish("Muxer initialization failed: ${e.message}") }
                    }
                    override fun onOutputBufferAvailable(c: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
                        if (finished) return
                        try {
                            if (!muxerStarted) {
                                if (pendingVideo.size >= 16) error("Audio/video tracks did not become ready")
                                val copy = MediaCodec.BufferInfo().apply { set(info.offset, info.size, info.presentationTimeUs, info.flags) }
                                pendingVideo.add(PendingVideo(c, index, copy))
                            } else writeVideo(c, index, info)
                        } catch (e: Exception) { finish("Recording write failed: ${e.message}") }
                    }
                    override fun onError(c: MediaCodec, e: MediaCodec.CodecException) { finish("Encoder failed: ${e.message}") }
                }, handler)
                codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                surface = codec.createInputSurface()
                codec.start()
            }
            projection.registerCallback(projectionCallback, handler)
            if (audioMode != "none") {
                audio = AudioCaptureEngine(projection, audioMode,
                    { format -> handler.post {
                        if (!finished) try { if (stream != null) audioTrack = 1 else { audioTrack = muxer!!.addTrack(format); maybeStartMuxer() } }
                        catch (e: Exception) { finish("Audio track initialization failed: ${e.message}") }
                    } },
                    { buffer, info -> writeAudioFromWorker(buffer, info) },
                    { error -> handler.post {
                        audioEnded = true
                        if (error != null) finish(error) else maybeFinish()
                    } }).also { it.start() }
            }
            display = projection.createVirtualDisplay("FrameRush", choice.width, choice.height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, surface, null, handler)
            RecordingForegroundService.markRecording()
        } catch (e: Exception) { finish(if (streamEndpoint != null) "Could not start stream capture" else "Could not start recording: ${e.message}") }
    }
    fun stop() { handler.post { stopInternal() } }
    fun setAudioMute(game: Boolean, mic: Boolean, output: Boolean) {
        audio?.let { it.muteGame = game; it.muteMic = mic; it.muteOutput = output }
    }
    private fun maybeStartMuxer() {
        if (muxerStarted || track < 0 || (audioMode != "none" && audioTrack < 0)) return
        muxer!!.start(); muxerStarted = true
        val queued = pendingVideo.toList(); pendingVideo.clear()
        for (sample in queued) {
            if (finished) break
            writeVideo(sample.codec, sample.index, sample.info)
        }
        val waiting = pendingAudio; pendingAudio = null; waiting?.invoke()
    }
    private fun writeVideo(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
        val data = codec.getOutputBuffer(index)
        if (data != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0 && info.presentationTimeUs > lastPts) {
            data.position(info.offset); data.limit(info.offset + info.size)
            if (stream != null) stream!!.video(data, info) else muxer!!.writeSampleData(track, data, info); lastPts = info.presentationTimeUs
        }
        val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
        codec.releaseOutputBuffer(index, false)
        if (eos) { videoEnded = true; maybeFinish() }
    }
    private fun writeAudioFromWorker(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (stream != null) { stream?.audio(buffer, info); return }
        val done = CountDownLatch(1)
        val accepted = handler.post {
            val write = {
                try {
                    if (!finished && muxerStarted) {
                        buffer.position(info.offset); buffer.limit(info.offset + info.size)
                        muxer!!.writeSampleData(audioTrack, buffer, info)
                    }
                } catch (e: Exception) { finish("Audio muxing failed: ${e.message}") }
                finally { done.countDown() }
            }
            if (finished || muxerStarted) write() else pendingAudio = write
        }
        if (!accepted || !done.await(15, TimeUnit.SECONDS)) error("Audio muxer did not become ready")
    }
    private fun maybeFinish() {
        if (stopping && videoEnded && audioEnded) finish(null)
    }
    private fun stopInternal() {
        if (stopping || finished) return
        stopping = true
        RecordingForegroundService.markStopping()
        try {
            display?.release(); display = null
            audio?.stop()
            encoder?.signalEndOfInputStream() ?: run { finish("Encoder was not started"); return }
            // A broken vendor encoder must not leave the service alive forever.
            handler.postDelayed({ if (!finished) finish("Encoder did not finish draining") }, 10000)
        } catch (e: Exception) { finish("Could not stop recording: ${e.message}") }
    }
    private fun finish(error: String?) {
        if (finished) return
        finished = true
        audio?.stop()
        stream?.close(); RecordingForegroundService.stream = null
        pendingAudio?.invoke(); pendingAudio = null
        var failure = error
        try { display?.release() } catch (_: Exception) {}
        try { if (streamEndpoint == null) { if (muxerStarted) muxer?.stop() else if (failure == null) failure = "No video frames were recorded" } } catch (e: Exception) { failure = "Could not finalize MP4: ${e.message}" }
        try { muxer?.release() } catch (_: Exception) {}
        try { encoder?.stop() } catch (_: Exception) {}
        try { encoder?.release() } catch (_: Exception) {}
        try { surface?.release() } catch (_: Exception) {}
        try { fd?.close() } catch (_: Exception) {}
        try { projection.unregisterCallback(projectionCallback); projection.stop() } catch (_: Exception) {}
        try {
            uri?.let { if (failure == null) context.contentResolver.update(it, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null) else context.contentResolver.delete(it, null, null) }
        } catch (e: Exception) { failure = "Could not publish recording: ${e.message}" }
        onFinished(failure)
        thread.quitSafely()
    }
}
