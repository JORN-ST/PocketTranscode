package dev.jorn.pocket

import com.jcraft.jsch.*
import java.io.*
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference

// Public OpenSSH known_hosts entry. No DNS or shell-provided connection names.
data class Peer(val ip:String,val entry:String) {
    companion object {
        fun read(input:InputStream):Peer {
            val buf=ByteArray(4096)
            val length=DataInputStream(input).run {
                var n=0
                while(n<buf.size) { val part=read(buf,n,buf.size-n); if(part<0) break; n+=part }
                n
            }
            require(length in 1 until buf.size)
            val fields=String(buf,0,length,Charsets.US_ASCII).trim().split(Regex("\\s+"))
            require(fields.size==3 && fields[1]=="ecdsa-sha2-nistp256")
            val ip=fields[0].split('.').map{it.toInt()}
            require(ip.size==4 && ip[0]==100 && ip[1] in 64..127 && ip.all{it in 0..255})
            require(ip.joinToString(".")==fields[0] && fields[2].matches(Regex("[A-Za-z0-9+/=]+")))
            return Peer(fields[0],fields.joinToString(" ")+"\n")
        }
    }
}

class Login(val peer:Peer,val user:String,val password:ByteArray)
object Desktop {
    val pending=AtomicReference<Login?>()
    @Volatile private var channel:Channel?=null
    fun abort() { channel?.disconnect() }
    fun command(id:String,mode:Int,size:Int,rate:Int,format:Int,effect:Int,audio:Int=0):String {
        require(id.matches(Regex("pocket-[a-f0-9-]{36}")))
        require(mode in 0..3 && size in listOf(854,1280,1920,16384) && rate in 1000..20000)
        val codec=listOf("libx264","libx264","libx265","mpeg4")[mode]
        val preset=if(mode==3) "" else "-preset veryfast "
        val mux=listOf("mp4","mov","matroska")[format]
        val fx=listOf("","hue=s=0,","hue=s=0,lutyuv=u=105:v=149,","negate,","eq=contrast=1.25,")[effect]
        val filter=fx+"scale=w='min(iw,$size)':h='min(ih,$size)':force_original_aspect_ratio=decrease:force_divisible_by=2,setsar=1,format=yuv420p"
        return "cd $id && /usr/bin/ffmpeg -nostdin -loglevel error -xerror -n -protocol_whitelist file "+
            "-format_whitelist mov,matroska,avi,mpegts,flv -i source -map 0:V:0 "+
            "-vf \"$filter\" -c:v $codec $preset-b:v ${rate}k ${Audio.flags(format,audio)} -f $mux output"
    }
    fun run(login:Login,input:InputStream,file:File,mode:Int,size:Int,rate:Int,format:Int,effect:Int,audio:Int,
            cancelled:()->Boolean,report:(Int,String)->Unit):String {
        val id="pocket-"+UUID.randomUUID()
        val js=JSch()
        js.setKnownHosts(login.peer.entry.byteInputStream())
        val session=js.getSession(login.user,login.peer.ip,22)
        session.setConfig("server_host_key","ecdsa-sha2-nistp256")
        session.setConfig("StrictHostKeyChecking","yes")
        session.setConfig("PreferredAuthentications","password")
        session.setPassword(login.password)
        var sftp:ChannelSftp?=null
        var created=false
        fun verify() { if(cancelled()) throw InterruptedIOException("Anulowano") }
        try {
            verify()
            report(1,"SSH • "+login.peer.ip)
            session.connect(15000)
            session.setServerAliveInterval(15000)
            session.setServerAliveCountMax(3)
            val fs=session.openChannel("sftp") as ChannelSftp
            sftp=fs
            fs.connect(10000)
            fs.mkdir(id)
            created=true
            fs.chmod(448,id)
            verify()
            report(8,"Wysyłanie • SFTP")
            channel=fs
            fs.put(input,"$id/source")
            verify()
            val exec=session.openChannel("exec") as ChannelExec
            channel=exec
            try {
                exec.setCommand(command(id,mode,size,rate,format,effect,audio))
                exec.setInputStream(null)
                exec.setOutputStream(null)
                exec.setErrStream(null)
                report(35,"Konwersja • "+login.peer.ip)
                exec.connect(15000)
                val start=System.nanoTime()
                while(!exec.isClosed){
                    verify()
                    check(System.nanoTime()-start<14_400_000_000_000L){"Limit 4 godzin"}
                    Thread.sleep(300)
                }
                check(exec.exitStatus==0){"FFmpeg na komputerze • kod ${exec.exitStatus}"}
            } finally { exec.disconnect() }
            verify()
            report(85,"Pobieranie • SFTP")
            channel=fs
            val bytes=fs.stat("$id/output").size
            file.outputStream().use{fs.get("$id/output",it)}
            check(file.length()==bytes && bytes>0){"Niepełny plik"}
            verify()
            return "FFmpeg • "+login.peer.ip
        } finally {
            channel=null
            login.password.fill(0)
            if(created && session.isConnected) runCatching {
                val clean=sftp?.takeIf{it.isConnected} ?: (session.openChannel("sftp") as ChannelSftp).apply {connect(5000)}
                for(name in listOf("source","output")) runCatching{clean.rm("$id/$name")}
                clean.rmdir(id)
            }
            session.disconnect()
        }
    }
}
