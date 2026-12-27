package dev.jorn.pocket

import android.media.MediaCodecList

internal object Acceleration {
    private val codecs by lazy { MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos }

    fun find(hevc:Boolean, encode:Boolean, w:Int, h:Int, fps:Double, rate:Int):String {
        val mime = if (hevc) "video/hevc" else "video/avc"
        val available = runCatching { codecs }.getOrNull() ?: return ""
        for (info in available) {
            val matches = runCatching {
                if (info.isAlias || !info.isHardwareAccelerated || info.isEncoder != encode)
                    return@runCatching false
                val caps = info.getCapabilitiesForType(mime).videoCapabilities ?: return@runCatching false
                caps.areSizeAndRateSupported(w,h,fps) && (!encode || caps.bitrateRange.contains(rate))
            }.getOrDefault(false)
            if (matches) return info.name
        }
        return ""
    }
}
