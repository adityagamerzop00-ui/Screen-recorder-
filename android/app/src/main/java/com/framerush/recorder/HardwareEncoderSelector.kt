package com.framerush.recorder

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import kotlin.math.roundToInt

data class EncoderChoice(val name: String, val width: Int, val height: Int, val fps: Int, val bitrate: Int)

object HardwareEncoderSelector {
    fun choose(sourceWidth: Int, sourceHeight: Int, shortSide: Int, fps: Int, bitrate: Int): EncoderChoice {
        require(shortSide in 360..1440 && fps in 24..60 && bitrate in 1_000_000..30_000_000) { "Invalid recording configuration" }
        val codecs = MediaCodecList(MediaCodecList.ALL_CODECS).codecInfos.filter {
            it.isEncoder && it.isHardwareAccelerated && !it.isSoftwareOnly && it.supportedTypes.any { type -> type.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) }
        }
        // Prefer the requested configuration before reducing rate or resolution.
        for (height in listOf(shortSide, 720, 480, 360).distinct().filter { it <= shortSide }) {
            for (rate in listOf(fps, 30, 24).distinct().filter { it <= fps }) {
                for (codec in codecs) {
                    try {
                        val caps = codec.getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                        if (!caps.colorFormats.contains(MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)) continue
                        val video = caps.videoCapabilities
                        val scale = height.toDouble() / minOf(sourceWidth, sourceHeight)
                        fun align(n: Int, a: Int): Int = ((n / a).coerceAtLeast(1)) * a
                        val w = align((sourceWidth * scale).roundToInt(), video.widthAlignment)
                        val h = align((sourceHeight * scale).roundToInt(), video.heightAlignment)
                        if (!video.areSizeAndRateSupported(w, h, rate.toDouble())) continue
                        val b = video.bitrateRange.clamp(bitrate)
                        return EncoderChoice(codec.name, w, h, rate, b)
                    } catch (_: IllegalArgumentException) { continue }
                }
            }
        }
        throw IllegalStateException("No compatible hardware H.264 surface encoder found")
    }
}
