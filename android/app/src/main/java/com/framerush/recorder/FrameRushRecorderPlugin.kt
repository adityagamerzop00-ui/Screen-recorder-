package com.framerush.recorder

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.content.ContentUris
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import androidx.activity.result.ActivityResult
import androidx.core.content.ContextCompat
import com.getcapacitor.JSArray
import com.getcapacitor.JSObject
import com.getcapacitor.Plugin
import com.getcapacitor.PluginCall
import com.getcapacitor.PluginMethod
import com.getcapacitor.PermissionState
import com.getcapacitor.annotation.Permission
import com.getcapacitor.annotation.PermissionCallback
import com.getcapacitor.annotation.ActivityCallback
import com.getcapacitor.annotation.CapacitorPlugin

@CapacitorPlugin(name = "FrameRushRecorder", permissions = [Permission(alias = "audio", strings = [Manifest.permission.RECORD_AUDIO])])
class FrameRushRecorderPlugin : Plugin() {
    @PluginMethod fun getRecordingState(call: PluginCall) {
        val state = RecordingForegroundService.state
        val result = JSObject().put("state", state).put("elapsedMs", if (state == "RECORDING" || state == "STOPPING") (SystemClock.elapsedRealtime() - RecordingForegroundService.startedAt).coerceAtLeast(0) else 0)
        RecordingForegroundService.stream?.let {
            result.put("streamState", it.state).put("streamBitrate", it.bitrate)
                .put("droppedVideo", it.droppedVideo).put("droppedAudio", it.droppedAudio)
        }
        result.put("outputMode", RecordingForegroundService.outputMode).put("destination", RecordingForegroundService.destination)
        RecordingForegroundService.chosenEncoder?.let { choice ->
            result.put("width", choice.width).put("height", choice.height).put("fps", choice.fps).put("configuredBitrate", choice.bitrate)
        }
        result.put("gameMuted", RecordingForegroundService.gameMuted).put("micMuted", RecordingForegroundService.micMuted).put("outputMuted", RecordingForegroundService.outputMuted)
        result.put("thermal", context.getSystemService(PowerManager::class.java).currentThermalStatus)
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let { battery ->
            val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
            if (level >= 0 && scale > 0) result.put("batteryPercent", level * 100 / scale)
        }
        RecordingForegroundService.message?.let { result.put("message", it) }
        call.resolve(result)
    }
    @PluginMethod fun startRecording(call: PluginCall) {
        val height = call.getInt("height", 720) ?: 720
        val fps = call.getInt("fps", 30) ?: 30
        val bitrate = call.getInt("bitrate", 4000000) ?: 4000000
        val audio = call.getString("audio", "game") ?: "game"
        val mode = call.getString("mode", "record") ?: "record"
        if (mode !in listOf("record", "stream")) { call.reject("Invalid output mode"); return }
        var endpoint: String? = null
        if (mode == "stream") {
            try { endpoint = StreamDestination.endpoint(call.getString("server", "") ?: "", call.getString("key", "") ?: "") }
            catch (e: IllegalArgumentException) { call.reject(e.message ?: "Invalid stream destination"); return }
        }
        if (audio !in listOf("none", "game", "mic", "both")) { call.reject("Invalid audio source"); return }
        if (height !in 360..1440 || fps !in 24..60 || bitrate !in 1000000..30000000) { call.reject("Invalid recording settings"); return }
        if (!RecordingForegroundService.reserve()) { call.reject("A recording is already active or being prepared"); return }
        RecordingForegroundService.pendingEndpoint = endpoint
        // Capacitor may persist a pending permission call in Activity saved state. Remove secrets first.
        call.data.remove("key")
        call.data.remove("server")
        if (audio != "none" && getPermissionState("audio") != PermissionState.GRANTED) {
            try { requestPermissionForAlias("audio", call, "audioPermissionResult") }
            catch (e: Exception) { RecordingForegroundService.state = "ERROR"; RecordingForegroundService.pendingEndpoint = null; call.reject("Could not request audio permission") }
            return
        }
        requestProjection(call)
    }
    @PermissionCallback private fun audioPermissionResult(call: PluginCall) {
        if (getPermissionState("audio") != PermissionState.GRANTED) {
            RecordingForegroundService.state = "IDLE"; RecordingForegroundService.pendingEndpoint = null
            call.reject("Audio permission denied. Choose No audio or allow microphone permission for Android playback capture."); return
        }
        requestProjection(call)
    }
    private fun requestProjection(call: PluginCall) {
        try {
            val manager = context.getSystemService(MediaProjectionManager::class.java)
            startActivityForResult(call, manager.createScreenCaptureIntent(), "captureResult")
        } catch (e: Exception) { RecordingForegroundService.state = "ERROR"; RecordingForegroundService.pendingEndpoint = null; call.reject("Cannot request screen capture") }
    }
    @ActivityCallback private fun captureResult(call: PluginCall?, result: ActivityResult) {
        if (call == null) { RecordingForegroundService.state = "IDLE"; RecordingForegroundService.pendingEndpoint = null; return }
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            RecordingForegroundService.state = "IDLE"; RecordingForegroundService.pendingEndpoint = null; call.reject("Screen capture permission cancelled"); return
        }
        try {
            RecordingForegroundService.state = "PREPARING"
            val service = Intent(context, RecordingForegroundService::class.java).apply {
                if (call.getString("mode", "record") == "stream")
                    putExtra("streamEndpoint", RecordingForegroundService.pendingEndpoint ?: error("Stream setup expired; enter the stream key again"))
                putExtra("provider", call.getString("provider", "Custom") ?: "Custom")
                putExtra("permission", result.data); putExtra("result", result.resultCode); putExtra("audio", call.getString("audio", "game") ?: "game")
                putExtra("height", call.getInt("height", 720) ?: 720); putExtra("fps", call.getInt("fps", 30) ?: 30); putExtra("bitrate", call.getInt("bitrate", 4000000) ?: 4000000)
            }
            ContextCompat.startForegroundService(context, service); RecordingForegroundService.pendingEndpoint = null; call.resolve()
        } catch (e: Exception) { RecordingForegroundService.state = "ERROR"; RecordingForegroundService.pendingEndpoint = null; call.reject("Could not start recording service; enter the stream key again") }
    }
    @PluginMethod fun stopRecording(call: PluginCall) {
        if (RecordingForegroundService.state != "RECORDING") { call.reject("No active recording to stop"); return }
        RecordingForegroundService.markStopping()
        context.startService(Intent(context, RecordingForegroundService::class.java).setAction(RecordingForegroundService.STOP)); call.resolve()
    }
    @PluginMethod fun setStreamMute(call: PluginCall) {
        if (RecordingForegroundService.state != "RECORDING" || RecordingForegroundService.outputMode != "stream") { call.reject("No active stream"); return }
        val service = RecordingForegroundService.instance ?: run { call.reject("Stream service unavailable"); return }
        service.setAudioMute(call.getBoolean("game", false) ?: false, call.getBoolean("mic", false) ?: false, call.getBoolean("output", false) ?: false)
        call.resolve()
    }
    @PluginMethod fun getSupportedPresets(call: PluginCall) {
        try {
            val metrics = context.resources.displayMetrics
            val configs = arrayOf(Triple(480, 30, 2500000), Triple(720, 30, 4000000), Triple(720, 60, 6000000), Triple(1080, 30, 8000000), Triple(1080, 60, 12000000))
            val supported = JSArray()
            configs.forEach { (height, fps, bitrate) ->
                val choice = try { HardwareEncoderSelector.choose(metrics.widthPixels, metrics.heightPixels, height, fps, bitrate) } catch (_: Exception) { null }
                supported.put(choice != null && choice.fps == fps && minOf(choice.width, choice.height) >= height - 32 && choice.bitrate == bitrate)
            }
            call.resolve(JSObject().put("supported", supported))
        } catch (e: Exception) { call.reject("Unable to query encoder capabilities") }
    }
    private fun recordingUri(call: PluginCall): Uri {
        val id = call.getString("id")?.toLongOrNull() ?: throw IllegalArgumentException("Invalid recording ID")
        val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
        val found = context.contentResolver.query(uri, arrayOf(MediaStore.Video.Media._ID),
            "${MediaStore.Video.Media.RELATIVE_PATH} = ? AND ${MediaStore.Video.Media.IS_PENDING} = 0", arrayOf("Movies/FrameRush/"), null)?.use { it.moveToFirst() } ?: false
        require(found) { "Recording not found" }
        return uri
    }
    @PluginMethod fun shareRecording(call: PluginCall) {
        try {
            val intent = Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, recordingUri(call)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(Intent.createChooser(intent, "Share recording")); call.resolve()
        } catch (e: Exception) { call.reject("Unable to share recording") }
    }
    @PluginMethod fun deleteRecording(call: PluginCall) {
        try {
            val deleted = context.contentResolver.delete(recordingUri(call), null, null)
            if (deleted != 1) { call.reject("Recording could not be deleted"); return }
            call.resolve()
        } catch (e: Exception) { call.reject("Unable to delete recording; Android may restrict access") }
    }
    @PluginMethod fun getRecordings(call: PluginCall) {
        try {
            val list = JSArray()
            val cols = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.SIZE)
            context.contentResolver.query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cols,
                "${MediaStore.Video.Media.RELATIVE_PATH} = ? AND ${MediaStore.Video.Media.IS_PENDING} = 0", arrayOf("Movies/FrameRush/"), "${MediaStore.Video.Media.DATE_ADDED} DESC")?.use { cursor ->
                while (list.length() < 100 && cursor.moveToNext()) list.put(JSObject().put("id", cursor.getLong(0).toString()).put("name", cursor.getString(1)).put("size", cursor.getLong(2)))
            }
            call.resolve(JSObject().put("recordings", list))
        } catch (e: Exception) { call.reject("Unable to read recordings", e) }
    }
    @PluginMethod fun playRecording(call: PluginCall) {
        val id = call.getString("id")?.toLongOrNull()
        if (id == null) { call.reject("Invalid recording ID"); return }
        try {
            val uri = recordingUri(call)
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(intent); call.resolve()
        } catch (e: Exception) { call.reject("No video player available", e) }
    }
}
