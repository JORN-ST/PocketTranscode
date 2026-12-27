package dev.jorn.pocket

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

private val ice=Color(0xFF82FAD4)

private val abyss=Color(0xFF0C121E)

@Composable
fun StudioPreview(image:ImageBitmap?,effect:ColorFilter?,duration:Long,selected:Boolean,
                  enabled:Boolean,click:()->Unit) {
    var position by remember(image){mutableFloatStateOf(.44f)}
    val colors=MaterialTheme.colorScheme
    val compare=effect!=null && image!=null
    val modifier=Modifier.fillMaxWidth().aspectRatio(if(selected)1.74f else 1.53f)
        .clip(RoundedCornerShape(24.dp))
        .background(Brush.linearGradient(listOf(colors.secondaryContainer,colors.surface,colors.primaryContainer)))
        .border(1.dp,colors.outlineVariant,RoundedCornerShape(24.dp))
    Box(modifier.then(if(compare) Modifier.pointerInput(image) {
        detectHorizontalDragGestures { event,_ ->
            event.consume()
            position=(event.position.x/size.width).coerceIn(0f,1f)
        }
    } else Modifier.clickable(enabled=enabled,onClick=click)),contentAlignment=Alignment.Center){
        if(image!=null){
            Image(image,"Klatka oryginału",Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
            if(compare) {
                Image(image,"Podgląd filtra",Modifier.fillMaxSize().drawWithContent {
                    clipRect(left=size.width*position) { this@drawWithContent.drawContent() }
                },colorFilter=effect,contentScale=ContentScale.Fit)
                Canvas(Modifier.matchParentSize()){
                    val x=size.width*position
                    drawLine(ice,Offset(x,0f),Offset(x,size.height),2.dp.toPx())
                    drawCircle(ice,15.dp.toPx(),Offset(x,size.height/2))
                    for(dx in listOf(-3,3)) drawLine(abyss,Offset(x+dx.dp.toPx(),size.height/2-5.dp.toPx()),
                        Offset(x+dx.dp.toPx(),size.height/2+5.dp.toPx()),2.dp.toPx())
                }
                BadgeText("PRZED",Modifier.align(Alignment.TopStart).padding(10.dp))
                BadgeText("PO",Modifier.align(Alignment.TopEnd).padding(10.dp))
            }
        }
        if(!selected){
            Canvas(Modifier.matchParentSize()){
                for(i in 0..5){
                    drawCircle(colors.secondary.copy(.15f),size.width*(.21f+i*.052f),Offset(0f,size.height),
                        style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                    drawCircle(colors.primary.copy(.13f),size.width*(.21f+i*.052f),Offset(size.width,0f),
                        style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                }
            }
            Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(10.dp)){
                Box(Modifier.size(58.dp).background(colors.primary,CircleShape),contentAlignment=Alignment.Center){
                    Text("+",fontSize=34.sp,color=colors.onPrimary)
                }
                Text("Wybierz film",fontWeight=FontWeight.Bold,color=colors.onSurface,fontSize=22.sp)
                Text("Oryginał pozostanie bez zmian",fontSize=13.sp,color=colors.onSurfaceVariant)
            }
        } else {
            if(!compare) Text("▶",fontSize=21.sp,color=Color.White,
                modifier=Modifier.background(abyss.copy(.72f),CircleShape).padding(18.dp))
            BadgeText("%02d:%02d".format(duration/60,duration%60),Modifier.align(Alignment.BottomEnd).padding(12.dp))
        }
    }
    if(compare) Row(verticalAlignment=Alignment.CenterVertically){
        Text("Porównaj",color=colors.primary,fontSize=13.sp)
        Slider(position,{position=it},Modifier.weight(1f).padding(horizontal=10.dp).semantics{contentDescription="Położenie podziału przed i po"})
        TextButton(onClick=click,enabled=enabled){ Text("Oryginał ▶") }
    }
}

@Composable private fun BadgeText(s:String,mod:Modifier) {
    Text(s,modifier=mod.background(abyss.copy(.76f),RoundedCornerShape(8.dp)).padding(horizontal=9.dp,vertical=5.dp),
        color=Color.White,fontWeight=FontWeight.Bold,fontSize=11.sp,letterSpacing=1.sp)
}

@Composable fun ExportStrip(target:String,summary:String) {
    Row(Modifier.fillMaxWidth().padding(top=10.dp),horizontalArrangement=Arrangement.SpaceBetween){
        Text(target,color=MaterialTheme.colorScheme.secondary,fontSize=12.sp,fontWeight=FontWeight.SemiBold)
        Text(summary,color=MaterialTheme.colorScheme.primary,fontSize=12.sp,fontWeight=FontWeight.Medium)
    }
}
