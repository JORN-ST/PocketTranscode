package dev.jorn.pocket

internal object Audio {
    val labels = listOf("AAC · 128 kb/s", "MP3 · 192 kb/s", "FLAC · 16 bit", "PCM · 16 bit", "Bez dźwięku")
    fun allowed(format:Int):List<Int> = when(format) {
        0 -> listOf(0,1,4)
        1 -> listOf(0,1,3,4)
        2 -> labels.indices.toList()
        else -> error("Nieznany kontener")
    }
    fun flags(format:Int, audio:Int):String {
        require(audio in allowed(format))
        return when(audio) {
            0 -> "-map 0:a:0? -c:a aac -ac 2 -ar 48000 -b:a 128k"
            1 -> "-map 0:a:0? -c:a libmp3lame -ac 2 -ar 48000 -b:a 192k"
            2 -> "-map 0:a:0? -c:a flac -sample_fmt s16 -ac 2 -ar 48000"
            3 -> "-map 0:a:0? -c:a pcm_s16le -ac 2 -ar 48000"
            4 -> "-an"
            else -> error("Nieznany kodek")
        }
    }
}
