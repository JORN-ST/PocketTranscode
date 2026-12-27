package dev.jorn.pocket

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

data class Status(val busy: Boolean = false, val percent: Int = 0,
                  val info: String = "", val result: Uri? = null)

object Native {
    init { System.loadLibrary("pocket") }
    val state = MutableStateFlow(Status())
    @Volatile var report: ((Int, String) -> Unit)? = null
    fun progress(p: Int, info: String) { report?.invoke(p, info) }
    fun hardware(hevc:Boolean, encode:Boolean, w:Int, h:Int, fps:Double, rate:Int):String =
        Acceleration.find(hevc,encode,w,h,fps,rate)
    external fun convert(fd: Int, path: String, mode: Int, size: Int, kbps: Int, vk: Boolean, container: Int, effect: Int, audio:Int, threads:Int): String
    external fun reset()
    external fun stop()
}

class ConversionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private var running = false
    @Volatile private var aborted = false
    private fun notification(p: Int): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, ConversionService::class.java)
            .setAction("cancel"), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this,"video")
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("PocketTranscode · $p%").setContentIntent(open)
            .setProgress(100,p,p==0).setOnlyAlertOnce(true).setOngoing(true)
            .addAction(Notification.Action.Builder(null,"Anuluj",stop).build()).build()
    }
    private fun cancel() { aborted = true; Native.stop(); scope.launch { Desktop.abort(); DriveUpload.abort() } }
    override fun onBind(intent: Intent?) = null
    override fun onTimeout(startId: Int, fgsType: Int) { cancel(); stopSelf() }
    override fun onDestroy() { cancel(); scope.cancel(); super.onDestroy() }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if(intent?.action=="cancel") {
            if(running) cancel() else stopSelf()
            return START_NOT_STICKY
        }
        if(running) return START_NOT_STICKY
        val input = intent?.data ?: run { stopSelf(); return START_NOT_STICKY }
        manager.createNotificationChannel(NotificationChannel("video","Konwersja",NotificationManager.IMPORTANCE_LOW))
        val export=intent.action=="export"
        startForeground(12,notification(0),if(!export && Build.VERSION.SDK_INT>=35)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        running=true
        aborted=false
        Native.reset()
        Native.state.value=Status(true,0,if(export)"Eksport kopii…" else "Analiza filmu…")
        Native.report={ p, info ->
            Native.state.value=Status(true,p,info)
            if(p%5==0) manager.notify(12,notification(p))
        }
        scope.launch {
            var temp: File?=null
            try {
                if(export) {
                    exportCopy(input,intent.getStringExtra("destination")?.let(Uri::parse))
                    return@launch
                }
                val format=intent.getIntExtra("format",0)
                val file=File.createTempFile("pocket-", "."+extensions[format],cacheDir)
                temp=file
                val login=Desktop.pending.getAndSet(null)
                val route=if(intent.getBooleanExtra("remote",false)){
                    requireNotNull(login){"Brak danych połączenia"}
                    try {
                        requireNotNull(contentResolver.openInputStream(input)).use {
                            Desktop.run(login,it,file,intent.getIntExtra("mode",0),
                                intent.getIntExtra("size",1280),intent.getIntExtra("rate",3000),
                                format,intent.getIntExtra("effect",0),intent.getIntExtra("audio",0),{aborted}){p,s->Native.progress(p,s)}
                        }
                    } finally { login.password.fill(0) }
                } else requireNotNull(contentResolver.openFileDescriptor(input,"r")).use {
                    Native.convert(it.fd,file.absolutePath,intent.getIntExtra("mode",0),
                        intent.getIntExtra("size",1280),intent.getIntExtra("rate",3000),
                        intent.getBooleanExtra("vk",false),format,intent.getIntExtra("effect",0),intent.getIntExtra("audio",0),intent.getIntExtra("threads",0))
                }
                check(!aborted)
                Native.state.value=Status(true,99,"Zapisywanie do Filmów…")
                val uri=publish(file,format)
                Native.state.value=Status(false,100,"${extensions[format].uppercase()} • ${megabytes(file.length())} • Movies/PocketTranscode\n$route",uri)
            } catch(e: Exception) {
                Native.state.value=Status(info=if(aborted) "Anulowano" else if(export)
                    "Błąd eksportu • zachowano oryginał. Spróbuj ponownie." else "Błąd • ${e.message}",
                    result=if(export) input else null)
            } finally {
                temp?.delete()
                Native.report=null
                withContext(NonCancellable + Dispatchers.Main) {
                    running=false
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }
    private fun exportCopy(input:Uri,destination:Uri?) {
        val token=ExportSession.token.getAndSet(null)
        require(input!=destination)
        val length=contentResolver.openFileDescriptor(input,"r")?.use{it.statSize}?:-1L
        val mime=contentResolver.getType(input)?:"video/mp4"
        val ext=extensions.getOrNull(types.indexOf(mime))?:"mp4"
        requireNotNull(contentResolver.openInputStream(input)).use { stream ->
            if(destination!=null) {
                try {
                    requireNotNull(contentResolver.openOutputStream(destination,"w")).use { out ->
                        copyResult(stream,out,length,{aborted}){Native.progress(it,"Zapisywanie kopii")}
                    }
                } catch(e:Exception){
                    runCatching {android.provider.DocumentsContract.deleteDocument(contentResolver,destination)}
                    throw e
                }
            } else {
                DriveUpload.send(stream,length,"Pocket-${System.currentTimeMillis()}.$ext",mime,requireNotNull(token),
                    {aborted}){Native.progress(it,"Wysyłanie do Google Drive")}
            }
        }
        val text=if(destination==null)"Google Drive potwierdził zapis" else
            "Przekazano kopię do wybranej lokalizacji. Sprawdź synchronizację w Dysku."
        Native.state.value=Status(false,100,text,input)
    }
    private fun publish(file: File, format: Int): Uri {
        val values=ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME,"Pocket-${System.currentTimeMillis()}.${extensions[format]}")
            put(MediaStore.MediaColumns.RELATIVE_PATH,"Movies/PocketTranscode")
            put(MediaStore.MediaColumns.MIME_TYPE,types[format])
            put(MediaStore.MediaColumns.IS_PENDING,1)
        }
        val uri=requireNotNull(contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values))
        try {
            requireNotNull(contentResolver.openOutputStream(uri)).use { output ->
                file.inputStream().use { input ->
                    val bytes=ByteArray(256*1024)
                    while(true) {
                        check(!aborted)
                        val n=input.read(bytes)
                        if(n<0) break
                        output.write(bytes,0,n)
                    }
                }
            }
            check(!aborted)
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING,0)
            check(contentResolver.update(uri,values,null,null)==1)
            return uri
        } catch(e: Exception) {
            contentResolver.delete(uri,null,null)
            throw e
        }
    }
}
