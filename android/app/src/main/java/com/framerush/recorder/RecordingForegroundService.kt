package com.framerush.recorder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat

class RecordingForegroundService : Service() {
    companion object {
        const val STOP = "com.framerush.recorder.STOP"
        @Volatile var state = "IDLE"
        @Volatile var message: String? = null
        @Volatile var startedAt = 0L
        @Volatile var stream: RtmpSession? = null
        // Kept only until the system permission activities return; never persisted in PluginCall.
        @Volatile var pendingEndpoint: String? = null
        @Volatile var outputMode = "record"
        @Volatile var destination = ""
        @Volatile var chosenEncoder: EncoderChoice? = null
        @Volatile var instance: RecordingForegroundService? = null
        @Volatile var gameMuted = false
        @Volatile var micMuted = false
        @Volatile var outputMuted = false
        @Synchronized fun reserve(): Boolean {
            if (state !in listOf("IDLE", "ERROR", "COMPLETED")) return false
            state = "REQUESTING_PERMISSION"; message = null; startedAt = 0; chosenEncoder = null
            gameMuted = false; micMuted = false; outputMuted = false; return true
        }
        @Synchronized fun markRecording() { state = "RECORDING"; startedAt = SystemClock.elapsedRealtime() }
        @Synchronized fun markStopping() { state = "STOPPING" }
    }
    private var recorder: ZeroCopyRecorder? = null
    override fun onCreate() { super.onCreate(); instance = this }
    fun setAudioMute(game: Boolean, mic: Boolean, output: Boolean) {
        gameMuted = game; micMuted = mic; outputMuted = output
        recorder?.setAudioMute(game, mic, output)
    }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { recorder?.stop(); return START_NOT_STICKY }
        if (recorder != null || intent == null) return START_NOT_STICKY
        try {
            val channel = NotificationChannel("capture", "Screen recording", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
            val stopIntent = Intent(this, RecordingForegroundService::class.java).setAction(STOP)
            val pendingStop = PendingIntent.getService(this, 1, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val openIntent = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val streaming = intent.hasExtra("streamEndpoint")
            outputMode = if (streaming) "stream" else "record"
            destination = intent.getStringExtra("provider") ?: ""
            val notification = NotificationCompat.Builder(this, "capture")
                .setSmallIcon(android.R.drawable.presence_video_online).setContentTitle(if (streaming) "FrameRush is streaming" else "FrameRush is recording")
                .setContentText(if (streaming) "Tap Stop to end your stream" else "Tap Stop to finish and save your recording").setOngoing(true)
                .setContentIntent(openIntent).addAction(0, "Stop", pendingStop).build()
            val audio = intent.getStringExtra("audio") ?: "game"
            val foregroundTypes = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION or
                (if (audio == "mic" || audio == "both") ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, notification, foregroundTypes)
            else startForeground(1, notification)
            state = "PREPARING"
            if (!streaming && android.os.StatFs(android.os.Environment.getExternalStorageDirectory().path).availableBytes < 500L * 1024 * 1024) error("At least 500 MB of free storage is required")
            @Suppress("DEPRECATION") val permission = intent.getParcelableExtra<Intent>("permission") ?: error("Missing capture permission")
            val projection = getSystemService(MediaProjectionManager::class.java).getMediaProjection(intent.getIntExtra("result", 0), permission) ?: error("Projection permission expired")
            @Suppress("DEPRECATION") val metrics = resources.displayMetrics
            val choice = try { HardwareEncoderSelector.choose(metrics.widthPixels, metrics.heightPixels, intent.getIntExtra("height", 720), intent.getIntExtra("fps", 30), intent.getIntExtra("bitrate", 4000000)) }
                catch (e: Exception) { projection.stop(); throw e }
            chosenEncoder = choice
            recorder = ZeroCopyRecorder(this, projection, choice, metrics.densityDpi, audio, intent.getStringExtra("streamEndpoint")) { failure ->
                message = failure
                state = if (failure == null) "COMPLETED" else "ERROR"
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }.also { it.start() }
        } catch (e: Exception) {
            pendingEndpoint = null
            message = e.message ?: "Could not start foreground recording"; state = "ERROR"
            stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
        }
        return START_NOT_STICKY
    }
    override fun onDestroy() {
        if (state == "RECORDING" || state == "PREPARING") recorder?.stop()
        instance = null
        super.onDestroy()
    }
}
