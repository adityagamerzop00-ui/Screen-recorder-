package com.framerush.recorder

import android.media.MediaCodec
import android.media.MediaFormat
import android.net.Uri
import com.pedro.common.ConnectChecker
import com.pedro.rtmp.rtmp.RtmpClient
import java.nio.ByteBuffer

/** One RTMP publisher per projection. The bounded sender drops packets on congestion. */
class RtmpSession(private val endpoint: String, private val audio: Boolean,
                  private val width: Int, private val height: Int, private val fps: Int,
                  private val onReady: () -> Unit, private val onError: () -> Unit) : ConnectChecker {
    private val client = RtmpClient(this)
    @Volatile private var closed = false
    @Volatile var state = "CONNECTING"; private set
    @Volatile var bitrate = 0L; private set
    private var originUs = -1L
    private val retryPolicy = ReconnectPolicy()
    private var retryPending = false
    private val maxRetries = 3
    val droppedVideo: Long get() = client.droppedVideoFrames
    val droppedAudio: Long get() = client.droppedAudioFrames
    fun start() {
        client.setLogs(false)
        client.setReTries(maxRetries)
        client.resizeCache(60)
        client.setVideoResolution(width, height); client.setFps(fps)
        client.setAudioInfo(48000, true)
        if (!audio) client.setOnlyVideo(true)
        client.connect(endpoint)
    }
    fun videoFormat(format: MediaFormat) {
        val sps = format.getByteBuffer("csd-0")?.duplicate() ?: error("Video encoder did not provide SPS")
        val pps = format.getByteBuffer("csd-1")?.duplicate() ?: error("Video encoder did not provide PPS")
        client.setVideoInfo(sps, pps, null)
    }
    @Synchronized private fun timestamp(info: MediaCodec.BufferInfo): MediaCodec.BufferInfo {
        if (originUs < 0) originUs = info.presentationTimeUs
        return MediaCodec.BufferInfo().apply { set(info.offset, info.size, (info.presentationTimeUs - originUs).coerceAtLeast(0), info.flags) }
    }
    fun video(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (state == "LIVE" && !closed) client.sendVideo(buffer.duplicate(), timestamp(info))
    }
    fun audio(buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (state == "LIVE" && !closed) client.sendAudio(buffer.duplicate(), timestamp(info))
    }
    fun close() { closed = true; state = "STOPPED"; client.disconnect() }
    @Synchronized override fun onConnectionStarted(url: String) {
        retryPending = false
    } // Never log or forward a stream key.
    @Synchronized override fun onConnectionSuccess() { if (!closed) { retryPending = false; state = "LIVE"; onReady() } }
    @Synchronized override fun onConnectionFailed(reason: String) {
        if (closed || retryPending || state == "ERROR") return
        val delayMs = if (client.shouldRetry(reason)) retryPolicy.nextDelay(reason) else null
        if (delayMs != null) {
            retryPending = true
            state = "RECONNECTING"
            client.reConnect(delayMs)
        } else { state = "ERROR"; onError() }
    }
    override fun onNewBitrate(bitrate: Long) { this.bitrate = bitrate }
    override fun onDisconnect() { if (!closed) { state = "ERROR"; onError() } }
    override fun onAuthError() { if (!closed) { state = "ERROR"; onError() } }
    override fun onAuthSuccess() = Unit
}

/** Validates destinations without including the key in an error or log. */
object StreamDestination {
    fun endpoint(server: String, key: String): String {
        require(server.length <= 2048 && key.length in 1..512) { "Enter a valid server and stream key" }
        val uri = Uri.parse(server.trim())
        require(uri.scheme in listOf("rtmp", "rtmps") && !uri.host.isNullOrBlank() && uri.userInfo == null && uri.query == null && uri.fragment == null && uri.path?.trim('/')?.isNotBlank() == true) { "Enter an RTMP or RTMPS server URL with an application path" }
        require(key.all { it.isLetterOrDigit() || it in "-_.~" }) { "Stream key contains unsupported characters" }
        return server.trim().trimEnd('/') + "/" + key
    }
}
