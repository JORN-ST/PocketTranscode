package dev.jorn.pocket

import java.io.File
import java.util.UUID
import java.nio.file.Files
import org.junit.Test
import org.junit.Assert.*

class DesktopTest {
    @Test fun invalidSettings() {
        for(host in listOf("127.0.0.1","100.128.1.1","100.63.1.1","100.64.1.999","localhost")) {
            assertTrue(runCatching {Peer.read("$host ecdsa-sha2-nistp256 AAAA".byteInputStream())}.isFailure)
        }
        assertTrue(runCatching {Desktop.command("films",1,854,2000,0,0)}.isFailure)
    }
    @Test fun actualPackage() {
        val root=Files.createTempDirectory("pt-junit").toFile()
        fun run(vararg args:String):String {
            val p=ProcessBuilder(*args).directory(root).redirectErrorStream(true).start()
            val out=p.inputStream.bufferedReader().readText()
            assertEquals(out,0,p.waitFor())
            return out
        }
        try {
            for(i in 0..4){
                val name="pocket-"+UUID.randomUUID()
                File(root,name).mkdir()
                run("/usr/bin/ffmpeg","-v","error","-f","lavfi","-i","testsrc2=s=960x540:r=10",
                    "-t","0.5","-c:v","libx264","-f","mp4","$name/source")
                val command=Desktop.command(name,i%4,854,2000,i%3,i)
                run("/bin/sh","-c",command)
                val details=run("/usr/bin/ffprobe","-v","error","-count_frames","-select_streams","v",
                    "-show_entries","stream=width,height,nb_read_frames","-of","csv=p=0","$name/output")
                assertEquals("854,480,5",details.trim())
            }
        }finally{root.deleteRecursively()}
    }
}
