package dev.jorn.pocket

import java.io.*
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import org.json.JSONObject

internal fun copyResult(input: InputStream, output: OutputStream, size:Long,
                        stopped:()->Boolean, progress:(Int)->Unit) {
    val buffer=ByteArray(256*1024)
    var done=0L
    var prev=0
    while(true) {
        if(stopped()) throw InterruptedIOException("Anulowano")
        val n=input.read(buffer)
        if(n<0) break
        output.write(buffer,0,n)
        done+=n
        val percent=if(size>0)(done*99/size).coerceIn(0,99).toInt() else 0
        if(percent!=prev){progress(percent); prev=percent}
    }
    check(done>0 && (size<=0 || size==done)){"Niepełna kopia"}
}

internal fun googleEndpoint(url:URL):Boolean =
    url.protocol=="https" && url.host=="www.googleapis.com" && url.port in listOf(-1,443) &&
        url.userInfo==null && url.path.startsWith("/upload/drive/v3/files")

internal object DriveUpload {
    @Volatile private var current:HttpsURLConnection?=null
    fun abort() { current?.disconnect() }

    // Use the Drive resumable endpoint and bounded requests, never buffer the entire movie.
    fun send(input:InputStream, length:Long, name:String, mime:String, token:String,
             stopped:()->Boolean, progress:(Int)->Unit) {
        require(length>0)
        fun connect(url:URL,method:String):HttpsURLConnection {
            require(googleEndpoint(url))
            if(stopped()) throw InterruptedIOException("Anulowano")
            return (url.openConnection() as HttpsURLConnection).apply {
                current=this
                requestMethod=method
                instanceFollowRedirects=false
                connectTimeout=20000
                readTimeout=90000
                doOutput=true
                setRequestProperty("Authorization","Bearer $token")
            }
        }
        val init=connect(URL("https://www.googleapis.com/upload/drive/v3/files?uploadType=resumable&fields=id,size"),"POST")
        val location=try {
            init.setRequestProperty("Content-Type","application/json; charset=UTF-8")
            init.setRequestProperty("X-Upload-Content-Type",mime)
            init.setRequestProperty("X-Upload-Content-Length",length.toString())
            val meta=JSONObject().put("name",name).put("mimeType",mime).toString().toByteArray()
            init.setFixedLengthStreamingMode(meta.size)
            init.outputStream.use{it.write(meta)}
            check(init.responseCode in 200..299){"Drive HTTP ${init.responseCode}"}
            URL(requireNotNull(init.getHeaderField("Location")))
        } finally {current=null;init.disconnect()}
        var offset=0L
        val buffer=ByteArray(1024*1024)
        val data=DataInputStream(input)
        while(offset<length) {
            val count=minOf(buffer.size.toLong(),length-offset).toInt()
            data.readFully(buffer,0,count)
            val end=offset+count-1
            val conn=connect(location,"PUT")
            try {
                conn.setRequestProperty("Content-Type",mime)
                conn.setRequestProperty("Content-Range","bytes $offset-$end/$length")
                conn.setFixedLengthStreamingMode(count)
                conn.outputStream.use { it.write(buffer,0,count) }
                val status=conn.responseCode
                if(end+1==length) {
                    check(status==200||status==201){"Drive HTTP $status"}
                    val info=JSONObject(conn.inputStream.bufferedReader().use{it.readText()})
                    check(info.getString("id").isNotBlank() && info.getLong("size")==length){"Niepotwierdzony zapis"}
                } else {
                    check(status==308 && conn.getHeaderField("Range")=="bytes=0-$end"){"Drive HTTP $status • przerwano"}
                }
                offset=end+1
                progress((99*offset/length).toInt())
            } finally {current=null;conn.disconnect()}
        }
    }
}
