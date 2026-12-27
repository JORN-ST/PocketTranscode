package dev.jorn.pocket

import android.Manifest
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import kotlin.math.*

val extensions=listOf("mp4","mov","mkv")
val types=listOf("video/mp4","video/quicktime","video/x-matroska")
fun megabytes(bytes:Long)="%.1f MB".format(bytes/1e6)
private val mint=Color(0xFF80F2CB)
private val ink=Color(0xFF0B121B)
private val dim=Color(0xFFA9BAC9)
private val slate=Color(0xFF1F2C3B)
private val shape=RoundedCornerShape(14.dp)
private val effects=listOf("Brak","Mono","Sepia","Negatyw","Kontrast")
private val codecs=listOf("Auto","H.264","HEVC","CPU • MPEG-4")
private val sizes=listOf(854,1280,1920,16384)
private val palette=darkColorScheme(primary=mint,onPrimary=ink,background=ink,
    surface=slate,onSurface=Color.White,secondaryContainer=mint,
    onSecondaryContainer=ink,outline=Color(0xFF52676D))

private data class Clip(val name:String="",val bytes:Long=0,val w:Int=0,val h:Int=0,
    val seconds:Long=0,val image:ImageBitmap?=null) {
    fun dimensions(limit:Int):String {
        if(w<=0||h<=0) return "—"
        val scale=min(1.0,limit.toDouble()/max(w,h))
        fun side(n:Int)=max(2,2*(n*scale/2).roundToInt())
        return "${side(w)} × ${side(h)}"
    }
}

private fun tint(effect:Int):ColorFilter? {
    if(effect==0) return null
    val matrix=ColorMatrix()
    when(effect){
        1,2 -> {
            matrix.setToSaturation(0f)
            if(effect==2){ matrix[0,4]=32f; matrix[1,4]=-6f; matrix[2,4]=-44f }
        }
        3,4 -> for(i in 0..2){
            matrix[i,i]=if(effect==3) -1f else 1.25f
            matrix[i,4]=if(effect==3) 255f else -32f
        }
    }
    return ColorFilter.colorMatrix(matrix)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState:Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme(colorScheme=palette) { Converter() } }
    }
    private fun readClip(uri:Uri):Clip {
        var name="Film"
        var bytes=0L
        contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE),null,null,null)?.use {
            if(it.moveToFirst()){name=it.getString(0)?:"Film"; bytes=it.getLong(1)}
        }
        val m=MediaMetadataRetriever()
        try {
            m.setDataSource(this,uri)
            fun meta(key:Int)=m.extractMetadata(key)?.toIntOrNull()?:0
            val w=meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val h=meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val swap=meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)%180!=0
            val duration=meta(MediaMetadataRetriever.METADATA_KEY_DURATION)/1000L
            val preview=runCatching { m.getScaledFrameAtTime(-1,MediaMetadataRetriever.OPTION_CLOSEST_SYNC,960,640)?.asImageBitmap() }.getOrNull()
            return Clip(name,bytes,if(swap) h else w,if(swap) w else h,duration,preview)
        } finally { m.release() }
    }
    private fun play(uri:Uri){
        runCatching { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,contentResolver.getType(uri)?:"video/*")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure {
            Toast.makeText(this,"Brak odtwarzacza",Toast.LENGTH_SHORT).show()
        }
    }
    @Composable private fun Converter() {
        var input by rememberSaveable { mutableStateOf<Uri?>(null) }
        var mode by rememberSaveable { mutableIntStateOf(0) }
        var format by rememberSaveable { mutableIntStateOf(0) }
        var effect by rememberSaveable { mutableIntStateOf(0) }
        var size by rememberSaveable { mutableIntStateOf(1) }
        var rate by rememberSaveable { mutableFloatStateOf(3f) }
        var vk by rememberSaveable { mutableStateOf(false) }
        var advanced by rememberSaveable { mutableStateOf(false) }
        var menu by remember { mutableStateOf(false) }
        val clip by produceState(Clip(),input) {
            value=Clip()
            val uri=input?:return@produceState
            value=withContext(Dispatchers.IO){runCatching{readClip(uri)}.getOrDefault(Clip("Film"))}
        }
        var remote by rememberSaveable { mutableStateOf(false) }
        val preferences=remember{getSharedPreferences("desktop",MODE_PRIVATE)}
        var peer by remember { mutableStateOf(preferences.getString("host",null)?.let{Peer.read(it.byteInputStream())}) }
        var user by remember { mutableStateOf(preferences.getString("user","")?:"") }
        var password by remember { mutableStateOf("") }
        val pairing=rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if(uri!=null) runCatching{
                val imported=requireNotNull(contentResolver.openInputStream(uri)).use{Peer.read(it)}
                preferences.edit().putString("host",imported.entry).apply()
                peer=imported
                password=""
            }.onFailure{Toast.makeText(this,"Nieprawidłowy plik hosta SSH",Toast.LENGTH_LONG).show()}
        }
        val state by Native.state.collectAsState()
        val picker=rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if(uri!=null) {
                input=uri
                if(!state.busy) Native.state.value=Status()
            }
        }
        val notify=rememberLauncherForActivityResult(RequestPermission()) {}
        val enabled=!state.busy
        val estimate=if(clip.seconds>0) "  ·  ≈ "+megabytes(((rate+.128)*125000*clip.seconds).toLong()) else ""
        Column(Modifier.fillMaxSize().background(ink).safeDrawingPadding().imePadding().padding(horizontal=18.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical=12.dp),verticalAlignment=Alignment.CenterVertically) {
                Image(androidx.compose.ui.res.painterResource(R.drawable.brand),null,Modifier.size(34.dp))
                Text("  PocketTranscode",fontWeight=FontWeight.Bold,fontSize=21.sp,color=Color.White,modifier=Modifier.weight(1f))
                Text("STUDIO   /   0.6",color=mint,fontSize=11.sp,letterSpacing=1.sp)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement=Arrangement.spacedBy(12.dp)) {
                StudioPreview(clip.image,tint(effect),clip.seconds,input!=null,enabled){
                    input?.let{play(it)}?:picker.launch(arrayOf("video/*"))
                }
                if(input!=null) Row(verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text(clip.name,color=Color.White,maxLines=1,overflow=TextOverflow.Ellipsis,fontWeight=FontWeight.Bold)
                        Text(clip.dimensions(16384)+(if(clip.bytes>0)"  ·  "+megabytes(clip.bytes) else ""),color=dim,fontSize=14.sp)
                    }
                    TextButton({picker.launch(arrayOf("video/*"))},enabled=enabled){Text("Zmień")}
                }
                GooglePanel(state.result,state.busy)
                Options(listOf("Telefon","Komputer"),if(remote)1 else 0,enabled){ remote=it==1 }
                if(remote){
                    Text("Cały film zostanie wysłany przez SFTP. Wybierz zaufany klucz serwera.",color=dim)
                    OutlinedButton({pairing.launch(arrayOf("*/*"))},enabled=enabled){Text(peer?.ip?:"Wczytaj klucz hosta SSH")}
                    OutlinedTextField(user,{user=it},label={Text("Użytkownik SSH")},singleLine=true,enabled=enabled)
                    OutlinedTextField(password,{password=it},label={Text("Hasło SSH • jednorazowo")},singleLine=true,
                        visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),enabled=enabled)
                }
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    Label("Profil")
                    Text("Rozmiar i bitrate",color=dim,fontSize=12.sp)
                }
                Options(listOf("Mały","Balans","Jakość"),when {
                    size==0&&rate==1f -> 0
                    size==1&&rate==3f -> 1
                    size==2&&rate==8f -> 2
                    else -> -1
                },enabled){ size=it;rate=listOf(1f,3f,8f)[it] }
                Label("Format")
                Options(extensions.map{it.uppercase()},format,enabled){format=it}
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    Label("Kodek")
                    Box {
                        TextButton({menu=true},enabled=enabled){Text((if(remote && mode==3)"MPEG-4" else codecs[mode])+"  ⌄")}
                        DropdownMenu(menu,{menu=false}){
                            (if(remote)listOf("Auto • H.264","H.264","HEVC","MPEG-4") else codecs).forEachIndexed{i,name-> DropdownMenuItem({Text(name)},{mode=i;menu=false}) }
                        }
                    }
                }
                HorizontalDivider(color=slate)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    Label("Rozdzielczość")
                    Text(clip.dimensions(sizes[size]),color=mint,fontWeight=FontWeight.Bold)
                }
                Options(listOf("480p","720p","1080p","Oryginał"),size,enabled){size=it}
                Label("Filtry")
                Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){
                    effects.forEachIndexed{i,title->
                        Column(Modifier.weight(1f).clickable(enabled=enabled){effect=i},horizontalAlignment=Alignment.CenterHorizontally){
                            Box(Modifier.fillMaxWidth().aspectRatio(1.12f).clip(shape).background(slate)
                                .border(if(effect==i) 2.dp else 0.dp,if(effect==i) mint else slate,shape),contentAlignment=Alignment.Center){
                                clip.image?.let{Image(it,null,Modifier.fillMaxSize().padding(3.dp).clip(shape),
                                    contentScale=ContentScale.Crop,colorFilter=tint(i))}?:Text("◉",color=dim)
                            }
                            Text(title,fontSize=11.sp,color=if(effect==i) mint else dim)
                        }
                    }
                }
                HorizontalDivider(color=slate)
                Row(Modifier.fillMaxWidth().clickable{advanced=!advanced}.padding(vertical=8.dp),
                    horizontalArrangement=Arrangement.SpaceBetween){
                    Label("Zaawansowane");Text(if(advanced)"−" else "+",color=mint)
                }
                if(advanced){
                    Text("Bitrate · ${rate.toInt()} Mb/s",color=Color.White)
                    Slider(value=rate,onValueChange={rate=it},valueRange=1f..20f,steps=18,enabled=enabled)
                    if(!remote) Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("Skalowanie Vulkan • eksperymentalne",color=dim,modifier=Modifier.weight(1f))
                        Switch(vk,{vk=it},enabled=enabled)
                    }
                    Text(if(remote)"Komputer • FFmpeg, kodowanie CPU, dźwięk AAC stereo." else "Auto wybiera H.264, awaryjnie MPEG-4 na CPU. Dźwięk AAC stereo.",color=dim)
                }
                Spacer(Modifier.height(6.dp))
            }
            HorizontalDivider(color=slate)
            ExportStrip(if(remote)"KOMPUTER" else "TELEFON",
                extensions[format].uppercase()+"   /   "+clip.dimensions(sizes[size])+"   /   "+rate.toInt()+" Mb/s")
            if(state.busy) LinearProgressIndicator(progress={state.percent/100f},modifier=Modifier.fillMaxWidth())
            if(state.info.isNotBlank()) Text(state.info,color=if(state.info.startsWith("Błąd")) Color(0xFFFF9E94) else dim,fontSize=12.sp,maxLines=3)
            state.result?.let { uri ->
                TextButton({play(uri)}){Text("Odtwórz wynik • eksport do Dysku pod podglądem")}
            }
            Button(enabled=state.busy||(input!=null && (!remote || (peer!=null && user.matches(Regex("[a-zA-Z0-9_.-]+")) && password.isNotEmpty()))),shape=shape,modifier=Modifier.fillMaxWidth().padding(vertical=10.dp).height(54.dp),
                onClick={
                    val service=Intent(this@MainActivity,ConversionService::class.java)
                    if(state.busy) startService(service.setAction("cancel"))
                    else {
                        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=0)
                            notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        if(remote){
                            preferences.edit().putString("user",user).apply()
                            Desktop.pending.getAndSet(Login(requireNotNull(peer),user,password.toByteArray()))?.password?.fill(0)
                            password=""
                        }
                        startForegroundService(service.putExtra("remote",remote).setData(input).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            .putExtra("mode",mode).putExtra("size",sizes[size])
                            .putExtra("format",format).putExtra("effect",effect)
                            .putExtra("rate",rate.toInt()*1000).putExtra("vk",vk))
                    }
                }) { Text(if(state.busy) "Anuluj   ·   ${state.percent}%" else if(remote) "Wyślij • ${peer?.ip?:"SSH"}" else "Eksportuj$estimate",fontSize=17.sp,fontWeight=FontWeight.Bold) }
        }
    }
}

@Composable private fun Label(s:String){Text(s,color=Color.White,fontWeight=FontWeight.SemiBold,fontSize=17.sp)}
@Composable private fun Options(items:List<String>,selected:Int,enabled:Boolean,onPick:(Int)->Unit){
    Row(Modifier.fillMaxWidth().clip(shape).background(slate),horizontalArrangement=Arrangement.spacedBy(1.dp)){
        items.forEachIndexed{i,title->
            Box(Modifier.weight(1f).background(if(selected==i) mint else slate,shape)
                .clickable(enabled=enabled){onPick(i)}.heightIn(min=44.dp),contentAlignment=Alignment.Center){
                Text(title,color=if(selected==i) ink else Color.White,fontWeight=FontWeight.SemiBold,fontSize=14.sp)
            }
        }
    }
}
