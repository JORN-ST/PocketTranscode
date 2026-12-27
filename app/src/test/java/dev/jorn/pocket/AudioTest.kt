package dev.jorn.pocket

import java.io.File
import java.nio.file.Files
import java.util.UUID
import org.junit.Test
import org.junit.Assert.*

class AudioTest {
    @Test fun containerCompatibility() {
        for(f in 0..2) for(a in 0..4)
            assertEquals(Audio.allowed(f).contains(a), runCatching { Audio.flags(f,a) }.isSuccess)
    }
    @Test fun actualDesktopAudio() {
        val root=Files.createTempDirectory("pt-audio").toFile()
        fun run(vararg args:String):String {
            val p=ProcessBuilder(*args).directory(root).redirectErrorStream(true).start()
            val out=p.inputStream.bufferedReader().readText()
            assertEquals(out,0,p.waitFor())
            return out.trim()
        }
        try {
            for(f in 0..2) for(a in Audio.allowed(f)){
                val name="pocket-"+UUID.randomUUID()
                File(root,name).mkdir()
                run("/usr/bin/ffmpeg","-v","error","-f","lavfi","-i","testsrc2=s=160x96:r=10",
                    "-f","lavfi","-i","sine=frequency=440:sample_rate=44100","-t","0.5",
                    "-c:v","mpeg4","-c:a","aac","-f","mp4","$name/source")
                run("/bin/sh","-c",Desktop.command(name,3,854,2000,f,0,a))
                val details=run("/usr/bin/ffprobe","-v","error","-select_streams","a",
                    "-show_entries","stream=codec_name,sample_rate,channels","-of","csv=p=0","$name/output")
                assertEquals(listOf("aac,48000,2","mp3,48000,2","flac,48000,2","pcm_s16le,48000,2","")[a],details)
            }
        }finally{root.deleteRecursively()}
    }
}
