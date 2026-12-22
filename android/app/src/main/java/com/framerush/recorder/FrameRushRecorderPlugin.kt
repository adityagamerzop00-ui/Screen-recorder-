package com.framerush.recorder

import android.Manifest
import android.app.Activity
import android.content.Intent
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
        if (mode == "stream") {
            try { StreamDestination.endpoint(call.getString("server", "") ?: "", call.getString("key", "") ?: "") }
            catch (e: IllegalArgumentException) { call.reject(e.message ?: "Invalid stream destination"); return }
        }
        if (audio !in listOf("none", "game", "mic", "both")) { call.reject("Invalid audio source"); return }
        if (height !in 360..1440 || fps !in 24..60 || bitrate !in 1000000..30000000) { call.reject("Invalid recording settings"); return }
        if (!RecordingForegroundService.reserve()) { call.reject("A recording is already active or being prepared"); return }
        if (audio != "none" && getPermissionState("audio") != PermissionState.GRANTED) {
            requestPermissionForAlias("audio", call, "audioPermissionResult"); return
        }
        requestProjection(call)
    }
    @PermissionCallback private fun audioPermissionResult(call: PluginCall) {
        if (getPermissionState("audio") != PermissionState.GRANTED) {
            RecordingForegroundService.state = "IDLE"
            call.reject("Audio permission denied. Choose No audio or allow microphone permission for Android playback capture."); return
        }
        requestProjection(call)
    }
    private fun requestProjection(call: PluginCall) {
        try {
            val manager = context.getSystemService(MediaProjectionManager::class.java)
            startActivityForResult(call, manager.createScreenCaptureIntent(), "captureResult")
        } catch (e: Exception) { RecordingForegroundService.state = "ERROR"; call.reject("Cannot request screen capture", e) }
    }
    @ActivityCallback private fun captureResult(call: PluginCall?, result: ActivityResult) {
        if (call == null) { RecordingForegroundService.state = "IDLE"; return }
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            RecordingForegroundService.state = "IDLE"; call.reject("Screen capture permission cancelled"); return
        }
        try {
            RecordingForegroundService.state = "PREPARING"
            val service = Intent(context, RecordingForegroundService::class.java).apply {
                if (call.getString("mode", "record") == "stream")
                    putExtra("streamEndpoint", StreamDestination.endpoint(call.getString("server", "") ?: "", call.getString("key", "") ?: ""))
                putExtra("permission", result.data); putExtra("result", result.resultCode); putExtra("audio", call.getString("audio", "game") ?: "game")
                putExtra("height", call.getInt("height", 720) ?: 720); putExtra("fps", call.getInt("fps", 30) ?: 30); putExtra("bitrate", call.getInt("bitrate", 4000000) ?: 4000000)
            }
            ContextCompat.startForegroundService(context, service); call.resolve()
        } catch (e: Exception) { RecordingForegroundService.state = "ERROR"; call.reject("Could not start recording service", e) }
    }
    @PluginMethod fun stopRecording(call: PluginCall) {
        if (RecordingForegroundService.state != "RECORDING") { call.reject("No active recording to stop"); return }
        RecordingForegroundService.markStopping()
        context.startService(Intent(context, RecordingForegroundService::class.java).setAction(RecordingForegroundService.STOP)); call.resolve()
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
            val uri = android.content.ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
            val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            activity.startActivity(intent); call.resolve()
        } catch (e: Exception) { call.reject("No video player available", e) }
    }
}
