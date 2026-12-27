package com.gds.movil

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.content.FileProvider
import java.io.File
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.gson.Gson
import java.io.ByteArrayOutputStream
import java.util.UUID

data class EvidencePayload(val event_id:String,val visit_id:Long,val kind:String,val description:String,val image:String)
data class EvidenceReceipt(val status:String,val event_id:String,val visit_id:Long)
data class LocalEvidence(val owner:String,val reportId:Long,val payload:EvidencePayload,val problem:String="")
class EvidenceStore(context:Context) {
    private val prefs=context.getSharedPreferences("gds_evidence_05",Context.MODE_PRIVATE)
    private val gson=Gson()
    fun list(owner:String):List<LocalEvidence> = prefs.all.values.mapNotNull { value -> runCatching{gson.fromJson(value as String,LocalEvidence::class.java)}.getOrNull() }.filter{it.owner==owner}
    fun put(item:LocalEvidence){check(prefs.edit().putString(item.payload.event_id,gson.toJson(item)).commit()) {"No se pudo guardar la evidencia"}}
    fun remove(item:LocalEvidence){check(prefs.edit().remove(item.payload.event_id).commit())}
}
class DraftStore(context:Context) {
    private val prefs=context.getSharedPreferences("gds_drafts_05",Context.MODE_PRIVATE)
    private val gson=Gson()
    private fun key(owner:String,id:Long)="$owner/$id"
    fun load(owner:String,id:Long):ServiceCapture?=runCatching{prefs.getString(key(owner,id),null)?.let{gson.fromJson(it,ServiceCapture::class.java)}}.getOrNull()
    fun save(owner:String,id:Long,value:ServiceCapture){val k=key(owner,id);val text=gson.toJson(value);if(prefs.getString(k,null)!=text)check(prefs.edit().putString(k,text).commit())}
    fun remove(owner:String,id:Long){check(prefs.edit().remove(key(owner,id)).commit())}
}
private fun bitmapData(bitmap:Bitmap,signature:Boolean=false):String {
    val scale=minOf(1f,1200f/maxOf(bitmap.width,bitmap.height))
    val small=if(scale<1f)Bitmap.createScaledBitmap(bitmap,maxOf(1,(bitmap.width*scale).toInt()),maxOf(1,(bitmap.height*scale).toInt()),true) else bitmap
    val bytes=ByteArrayOutputStream(); check(small.compress(if(signature) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG,75,bytes)); val raw=bytes.toByteArray();require(raw.size<=900000){"Imagen demasiado grande"};return Base64.encodeToString(raw,Base64.NO_WRAP)
}
private fun readGallery(context:Context,uri:Uri):Bitmap {
    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    context.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,bounds)}
    require(bounds.outWidth>0&&bounds.outHeight>0)
    var sample=1;while(maxOf(bounds.outWidth,bounds.outHeight)/sample>1600)sample*=2
    return requireNotNull(context.contentResolver.openInputStream(uri)?.use{BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply{inSampleSize=sample})})
}
@Composable fun EvidenceEditor(vm:GdsViewModel,report:CachedReport,form:ServiceForm,editable:Boolean,visible:Boolean,
                               validation: @Composable () -> Unit) {
    val context=LocalContext.current
    var desc by remember(report.id){mutableStateOf("")};var preview by remember(report.id){mutableStateOf<Bitmap?>(null)};var message by remember(report.id){mutableStateOf("")}
    var cameraPath by rememberSaveable(report.owner,report.id){mutableStateOf<String?>(null)}
    val camera=rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()){ok->
        val file=cameraPath?.let{File(it)}
        try{if(ok && file!=null)preview=readGallery(context,Uri.fromFile(file))}catch(e:Exception){message="No se pudo leer la fotografía"}
        finally{file?.delete();cameraPath=null}
    }
    val gallery=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->if(uri!=null)try{preview=readGallery(context,uri)}catch(e:Exception){message="No se pudo leer la imagen"}}
    val strokes=remember(report.id){mutableStateListOf<List<Offset>>()}
    var canvasWidth by remember(report.id){mutableStateOf(1f)};var canvasHeight by remember(report.id){mutableStateOf(1f)}
    // Keep the preview, activity launchers and signature alive when switching tabs.
    if (!visible) return
    val pending=vm.evidencePending.filter{it.reportId==report.id && it.payload.visit_id==form.visit_id}
    val canEdit=editable&&form.visit_id!=null
    val photoCount = pending.count { it.payload.kind == "photo" }
    val signed = form.has_signature || pending.any { it.payload.kind == "signature" }
    form.visit_id?.let{VisitDocument09(report.id,it)}

    @Composable
    fun Photos() {
        FormGroup("Evidencia fotográfica", step = 7, fixed = true) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${form.photo_count} en servidor", Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (photoCount == 1) "1 pendiente" else "$photoCount pendientes", Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
                    color = if (photoCount > 0) Color(0xFFFFD458) else MaterialTheme.colorScheme.primary)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PhotoSource("Cámara", R.drawable.ic_evidence_camera, canEdit, true) {
                    try{val dir=File(context.cacheDir,"mobile_camera").apply{mkdirs()};val file=File.createTempFile("capture_",".jpg",dir);cameraPath=file.absolutePath;camera.launch(FileProvider.getUriForFile(context,context.packageName+".camera",file))}catch(e:Exception){cameraPath?.let{File(it).delete()};cameraPath=null;message="Cámara no disponible"}
                }
                PhotoSource("Galería", R.drawable.ic_evidence_gallery, canEdit, false) {
                    gallery.launch("image/*")
                }
            }
            preview?.let { image ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.width(84.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(bitmap = image.asImageBitmap(), contentDescription = "Fotografía seleccionada",
                            modifier = Modifier.size(84.dp).clip(MaterialTheme.shapes.small)
                                .background(Color(0xFF020812)))
                        Text("${image.width} × ${image.height}", fontSize = 12.sp,
                            lineHeight = 16.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ReportInput("Descripción", desc, canEdit, maxLines = 2) { desc = it.take(1000) }
                        GdsButton(onClick = {
                            try{vm.addEvidence(report,form,"photo",desc,bitmapData(requireNotNull(preview)));preview=null;desc=""}catch(e:Exception){message=e.localizedMessage.orEmpty()}
                        }, enabled = canEdit) { Text("Guardar foto") }
                    }
                }
            }
        }
    }

    @Composable
    fun Signature() {
        FormGroup("Cierre y logística", step = 8, fixed = true) {
            FieldHeading("Firma del cliente", Icons.Default.Edit)
            if (signed) {
                Text(if (form.has_signature) "Firma registrada en servidor" else "Firma guardada localmente",
                    color = Color(0xFF8FF0C4), style = MaterialTheme.typography.bodySmall)
            } else if (canEdit) {
                Canvas(Modifier.fillMaxWidth().height(180.dp)
                    .semantics { contentDescription = "Área de firma del cliente" }
                    .background(Color.White).border(2.dp,MaterialTheme.colorScheme.primary).onSizeChanged{canvasWidth=it.width.toFloat().coerceAtLeast(1f);canvasHeight=it.height.toFloat().coerceAtLeast(1f)}.pointerInput(report.id){
                    detectDragGestures(onDragStart={p->strokes.add(listOf(p))}){change,_->change.consume();if(strokes.isNotEmpty())strokes[strokes.lastIndex]=strokes.last()+change.position}
                }){
                    strokes.forEach{stroke->stroke.zipWithNext().forEach{(a,b)->drawLine(Color.Black,a,b,strokeWidth=4f)}}
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(modifier = Modifier.weight(0.8f).heightIn(min = 52.dp),
                        shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(6.dp),
                        onClick = { strokes.clear() }) { Text("Limpiar") }
                    GdsButton(modifier = Modifier.weight(1.2f), onClick = {
                        try {
                            val image=Bitmap.createBitmap(1000,400,Bitmap.Config.ARGB_8888);val c=android.graphics.Canvas(image);c.drawColor(android.graphics.Color.WHITE)
                            val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply{color=android.graphics.Color.BLACK;strokeWidth=4f;strokeCap=android.graphics.Paint.Cap.ROUND}
                            strokes.forEach{line->line.zipWithNext().forEach{(a,b)->c.drawLine(a.x/canvasWidth*1000,a.y/canvasHeight*400,b.x/canvasWidth*1000,b.y/canvasHeight*400,paint)}}
                            vm.addEvidence(report,form,"signature","",bitmapData(image,true));strokes.clear()
                        } catch(e:Exception) { message=e.localizedMessage.orEmpty() }
                    }, enabled = strokes.any { it.size > 1 }) { Text("Guardar firma") }
                }
            }
            validation()
        }
    }

    if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodySmall)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 620.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Box(Modifier.weight(1f)) { Photos() }
                Box(Modifier.weight(1f)) { Signature() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Photos()
                Signature()
            }
        }
    }
    if (pending.isNotEmpty()) {
        val pendingPhotos = pending.filter { it.payload.kind == "photo" }
        val pendingSigs = pending.filter { it.payload.kind != "photo" }
        CompactCard {
            pendingSigs.forEach { item ->
                Text("Firma · ${item.problem.ifBlank { "Pendiente de envío" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (item.problem.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFFFD458))
            }
            if (pendingPhotos.isNotEmpty()) {
                Text("Fotos pendientes de envío (${pendingPhotos.size})",
                    style = MaterialTheme.typography.labelLarge, color = Color(0xFFFFD458))
                pendingPhotos.forEach { item ->
                    val bmp = remember(item.payload.event_id) {
                        runCatching {
                            val bytes = Base64.decode(item.payload.image, Base64.DEFAULT)
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        }.getOrNull()
                    }
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = item.payload.description,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(8.dp))
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(item.payload.description.ifBlank { "Foto sin descripción" },
                                style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(item.problem.ifBlank { "Pendiente de envío" },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (item.problem.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFFFFD458))
                        }
                    }
                }
            }
        }
    }

    val serverPhotos = form.photos.orEmpty()
    var previewPhoto by remember { mutableStateOf<Pair<Bitmap, String>?>(null) }
    if (serverPhotos.isNotEmpty()) {
        FormGroup("Fotografías subidas (${serverPhotos.size})", step = 9, fixed = true) {
            serverPhotos.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { p ->
                        val cacheKey = "${report.id}:${p.id}"
                        LaunchedEffect(report.id, p.id, vm.online) {
                            if (vm.online && !vm.reportPhotoCache.containsKey(cacheKey)) {
                                vm.loadReportPhoto(report.id, p.id)
                            }
                        }
                        val bmp = vm.reportPhotoCache[cacheKey]
                        val caption = p.descripcion.ifBlank { "Foto #${p.id}" }
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.045f))
                                .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(10.dp))
                                .clickable(enabled = bmp != null) {
                                    if (bmp != null) previewPhoto = bmp to caption
                                }
                        ) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = caption,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxWidth().height(115.dp)
                                )
                            } else {
                                Box(
                                    Modifier.fillMaxWidth().height(115.dp).background(Color(0xFF07111F)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        if (vm.online) "Cargando..." else "Sin conexión",
                                        fontSize = 11.5.sp,
                                        color = Color(0xFF8DA6C4)
                                    )
                                }
                            }
                            Text(
                                caption,
                                modifier = Modifier.padding(8.dp),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
    previewPhoto?.let { (bmp, caption) ->
        FullPhotoPreviewDialog(bmp, caption) { previewPhoto = null }
    }
}

@Composable
private fun RowScope.PhotoSource(label: String, icon: Int, enabled: Boolean, primary: Boolean, click: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    OutlinedButton(onClick = click, enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 50.dp),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp), shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (primary) Color(0xFF1553BE) else colors.surface,
            contentColor = if (primary) Color.White else colors.primary)) {
        Icon(painterResource(icon), null, Modifier.size(20.dp))
        Spacer(Modifier.width(7.dp))
        Text(label)
    }
}
