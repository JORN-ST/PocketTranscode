package dev.jorn.pocket

import java.io.*
import java.net.URL
import org.junit.Assert.*
import org.junit.Test

class TransferTest {
    @Test fun exactCopyAndProgress(){
        val bytes=ByteArray(2_100_723){(it*31).toByte()}
        val out=ByteArrayOutputStream()
        val progress=mutableListOf<Int>()
        copyResult(bytes.inputStream(),out,bytes.size.toLong(),{false}){progress+=it}
        assertArrayEquals(bytes,out.toByteArray())
        assertEquals(99,progress.last())
        assertTrue(progress.zipWithNext().all{it.first<it.second})
    }
    @Test fun interruptedAndTruncated(){
        val data=ByteArray(600000)
        var stop=false
        val out=ByteArrayOutputStream()
        assertThrows(InterruptedIOException::class.java){
            copyResult(data.inputStream(),out,600000,{stop}){stop=true}
        }
        assertTrue(out.size()<data.size)
        assertThrows(IllegalStateException::class.java){
            copyResult(data.inputStream(),out,600001,{false}){}
        }
    }
    @Test fun driveDestination(){
        val path="/upload/drive/v3/files?uploadType=resumable"
        assertTrue(googleEndpoint(URL("https://www.googleapis.com$path")))
        for(base in listOf("http://www.googleapis.com","https://www.googleapis.com.example.org","https://example.org","https://www.googleapis.com:8181"))
            assertFalse(googleEndpoint(URL(base+path)))
    }
}
