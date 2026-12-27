package dev.jorn.pocket

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

private val mint=Color(0xFF90F2C2)
private val ink=Color(0xFF10191E)
private val dim=Color(0xFFB4C7CB)
private val palette=darkColorScheme(primary=mint,onPrimary=ink,background=ink,
    surface=Color(0xFF1C292F),onSurface=Color.White,secondaryContainer=mint,
    onSecondaryContainer=ink,outline=Color(0xFF52676D))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { MaterialTheme(colorScheme=palette) { Converter() } }
    }
    @Composable private fun Converter() {
        var input by rememberSaveable { mutableStateOf<Uri?>(null) }
        var name by rememberSaveable { mutableStateOf("") }
        var mode by rememberSaveable { mutableIntStateOf(0) }
        var size by rememberSaveable { mutableIntStateOf(2) }
        var rate by rememberSaveable { mutableFloatStateOf(3f) }
        var vk by rememberSaveable { mutableStateOf(false) }
        val state by Native.state.collectAsState()
        val sizes=listOf(640,854,1280,1920,3840)
        val picker=rememberLauncherForActivityResult(OpenDocument()) { uri ->
            if(uri!=null) {
                input=uri
                name=runCatching {
                    contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)
                        ?.use { if(it.moveToFirst()) it.getString(0) else null }
                }.getOrNull() ?: "Wybrany film"
                if(!state.busy) Native.state.value=Status()
            }
        }
        val notify=rememberLauncherForActivityResult(RequestPermission()) {}
        Column(Modifier.fillMaxSize().background(ink).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement=Arrangement.spacedBy(14.dp)) {
            Text("POCKET   /   TRANSCODE     0.2",color=mint,fontSize=12.sp,
                fontWeight=FontWeight.Bold,letterSpacing=2.sp)
            Text("Konwersja filmu",color=Color.White,fontWeight=FontWeight.Bold,fontSize=30.sp)
            Surface(shape=RoundedCornerShape(20.dp),modifier=Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(name.ifBlank{"Wybierz film z telefonu"},fontSize=18.sp,maxLines=2)
                    Text("Lokalnie   →   MP4  /  AAC stereo",color=dim)
                    OutlinedButton(onClick={picker.launch(arrayOf("video/*"))},enabled=!state.busy) {
                        Text(if(input==null) "Wybierz plik" else "Zmień plik")
                    }
                }
            }
            Choices("Kodowanie",listOf("Auto","H.264","HEVC","CPU"),mode,!state.busy){mode=it}
            Text(listOf("Najpierw H.264, awaryjnie MPEG-4 na CPU.",
                "H.264 przez Android MediaCodec.","HEVC przez Android MediaCodec.",
                "MPEG-4 Part 2 na CPU.")[mode],color=dim,fontSize=13.sp)
            Choices("Dłuższy bok • px",sizes.map{it.toString()},size,!state.busy){size=it}
            Text("Bitrate obrazu   ·   ${rate.toInt()} Mb/s",color=Color.White)
            Slider(value=rate,onValueChange={rate=it},valueRange=1f..20f,steps=18,enabled=!state.busy)
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Skalowanie Vulkan",color=Color.White)
                    Text("Eksperymentalne • z powrotem do CPU",color=dim,fontSize=12.sp)
                }
                Switch(checked=vk,onCheckedChange={vk=it},enabled=!state.busy)
            }
            if(state.busy) LinearProgressIndicator(progress={state.percent/100f},modifier=Modifier.fillMaxWidth())
            if(state.info.isNotBlank()) Text(state.info,color=dim)
            Button(enabled=state.busy||input!=null,modifier=Modifier.fillMaxWidth().height(56.dp),
                onClick={
                    val service=Intent(this@MainActivity,ConversionService::class.java)
                    if(state.busy) startService(service.setAction("cancel"))
                    else {
                        if(Build.VERSION.SDK_INT>=33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=0)
                            notify.launch(Manifest.permission.POST_NOTIFICATIONS)
                        startForegroundService(service.setData(input).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            .putExtra("mode",mode).putExtra("size",sizes[size])
                            .putExtra("rate",rate.toInt()*1000).putExtra("vk",vk))
                    }
                }) { Text(if(state.busy) "Anuluj   ·   ${state.percent}%" else "Konwertuj do MP4",fontSize=17.sp) }
            state.result?.let { uri ->
                TextButton(onClick={
                    runCatching { startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri,"video/mp4")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure {
                        Toast.makeText(this@MainActivity,"Brak odtwarzacza",Toast.LENGTH_SHORT).show()
                    }
                }) { Text("Odtwórz wynik") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Choices(label:String,items:List<String>,selected:Int,enabled:Boolean,onPick:(Int)->Unit) {
    Column {
        Text(label,color=Color.White,fontWeight=FontWeight.Medium)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            items.forEachIndexed { index,item ->
                FilterChip(selected==index,{onPick(index)},{Text(item)},enabled=enabled)
            }
        }
    }
}
