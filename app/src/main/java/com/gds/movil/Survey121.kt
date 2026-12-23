package com.gds.movil

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as NativeCanvas
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import kotlin.math.*

internal val surveyAiLabels = linkedMapOf("descripcion" to "Descripción",
    "materiales_sugeridos" to "Materiales", "servicios_propuestos" to "Servicios")

@Composable internal fun SurveyAi121(id:Long,fields:Map<String,String>,enabled:Boolean,target:String,onApply:(Map<String,String>)->Unit){
    val vm=LocalOperationsVm.current ?: return
    if(vm.user?.role !in listOf("proyectistas","proyectista"))return
    var mode by remember(id,target){mutableStateOf(if (target in surveyAiLabels) "refine" else "analyze")}
    var key by remember(id,target){mutableStateOf(target.ifBlank { "descripcion" })}
    var notes by remember(id){mutableStateOf("")}
    var response by remember(id){mutableStateOf<Map<String,String>?>(null)}
    var warning by remember(id){mutableStateOf("")}
    var loading by remember(id){mutableStateOf(false)}
    val editable = enabled && !loading
    val input = if (mode == "refine") fields[key].orEmpty() else notes.ifBlank { fields["descripcion"].orEmpty() }
    FormGroup("Propuesta técnica", step = 1, fixed = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("analyze" to "Generar", "refine" to "Refinar").forEach { (value, label) ->
                FilterChip(selected = mode == value, enabled = editable,
                    onClick = { mode = value; response = null },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp), label = { Text(label) })
            }
        }
        if (mode == "refine") {
            ReportLabel("Texto a refinar")
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                surveyAiLabels.forEach { (k, label) ->
                    FilterChip(selected = key == k, onClick = { key = k; response = null },
                        enabled = editable, label = { Text(label) })
                }
            }
            Text(input.ifBlank { "Completa este campo en el formulario para poder refinarlo." },
                Modifier.fillMaxWidth().heightIn(max = 140.dp).verticalScroll(rememberScrollState())
                    .background(Night, MaterialTheme.shapes.small).padding(12.dp),
                style = MaterialTheme.typography.bodyMedium, color = if (input.isBlank()) Gold else Color.White)
        } else {
            ReportInput("Observaciones de campo", notes, editable,
                hint = "Describe lo que viste en el sitio y lo que requiere el cliente.",
                lines = 4, maxLines = 6) { notes = it.take(8000) }
            Text(if (notes.isBlank() && input.isNotBlank()) "Se usará la descripción del formulario."
                else "${notes.length} / 8000 caracteres", style = MaterialTheme.typography.bodySmall, color = AdminMuted)
        }
        if (!vm.online) SurveyNotice("Sin conexión", "Conéctate para consultar el asistente.", Gold)
        GdsButton(onClick = {
        loading=true;warning="";response=null
        val requestedMode=mode;val requestedKey=key
        vm.surveyAi121(id,requestedMode,input){r->loading=false;r.fold({json->
            warning=json.get("warning")?.asString.orEmpty()
            val d=json.getAsJsonObject("data")
            response=if(requestedMode=="refine")mapOf(requestedKey to d.get("refined_text").asString) else mapOf("descripcion" to d.get("descripcion").asString,"materiales_sugeridos" to d.get("materiales").asString,"servicios_propuestos" to d.get("servicios").asString)
        },{warning=it.message.orEmpty()})}
        }, enabled = editable && vm.online && !vm.busy && input.isNotBlank() && input.length <= 8000) {
            Text(when {
                loading -> "Consultando…"
                mode == "refine" -> "Refinar texto"
                else -> "Generar propuesta"
            })
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (warning.isNotBlank()) Text(warning, color = Gold, style = MaterialTheme.typography.bodySmall)
    }
    response?.let { proposed ->
        if (proposed.isEmpty()) {
            SurveyNotice("Sugerencias aplicadas", "Revisa y guarda los cambios en el formulario.", Emerald)
        } else {
            SectionBar("Revisar sugerencias", 2)
            Text("Puedes editar cada sugerencia. Al aplicarla se reemplaza el texto del formulario. El envío al servidor se confirma aparte.",
                style = MaterialTheme.typography.bodySmall, color = AdminMuted)
            proposed.forEach { (k, value) ->
                key(k) {
                    val label = surveyAiLabels.getValue(k)
                    CompactCard {
                        ReportInput(label, value, editable, lines = 3, maxLines = 8) { response = response?.plus(k to it) }
                        Text("${value.length} / 4000 caracteres", style = MaterialTheme.typography.bodySmall,
                            color = if (value.length > 4000) Gold else AdminMuted)
                        SurveyAction("Aplicar ${label.lowercase()}", editable && value.length <= 4000) {
                            onApply(mapOf(k to value))
                            response = response?.minus(k)
                        }
                    }
                }
            }
            if (proposed.size > 1) GdsButton(onClick = { onApply(proposed); response = emptyMap() },
                enabled = editable && proposed.values.all { it.length <= 4000 }) { Text("Aplicar todas las sugerencias") }
        }
    }
}

private data class Mark121(val kind:String,val color:Int,val width:Float,val points:List<Offset>,val text:String="")
private fun paint121(canvas:NativeCanvas,m:Mark121,w:Float,h:Float){
    val p=Paint(Paint.ANTI_ALIAS_FLAG).apply{color=m.color;strokeWidth=m.width*w;strokeCap=Paint.Cap.ROUND;strokeJoin=Paint.Join.ROUND;style=Paint.Style.STROKE}
    val a=m.points.firstOrNull()?:return;val b=m.points.last()
    val x=a.x*w;val y=a.y*h;val X=b.x*w;val Y=b.y*h
    when(m.kind){
        "Rectángulo"->canvas.drawRect(min(x,X),min(y,Y),max(x,X),max(y,Y),p)
        "Círculo"->canvas.drawOval(min(x,X),min(y,Y),max(x,X),max(y,Y),p)
        "Línea","Flecha"->{canvas.drawLine(x,y,X,Y,p);if(m.kind=="Flecha"){
            val angle=atan2(Y-y,X-x);val len=max(w*.025f,p.strokeWidth*4);val d=.55f
            canvas.drawLine(X,Y,X-len*cos(angle-d),Y-len*sin(angle-d),p);canvas.drawLine(X,Y,X-len*cos(angle+d),Y-len*sin(angle+d),p)
        }}
        "Texto"->{p.style=Paint.Style.FILL;p.textSize=w*.035f;canvas.drawText(m.text,x,y,p)}
        else->{if(m.points.size==1)canvas.drawPoint(x,y,p);m.points.zipWithNext().forEach{(u,v)->canvas.drawLine(u.x*w,u.y*h,v.x*w,v.y*h,p)}}
    }
}
private fun render121(source:Bitmap,marks:List<Mark121>):Bitmap{
    val copy=requireNotNull(source.copy(Bitmap.Config.ARGB_8888,true))
    val c=NativeCanvas(copy);marks.forEach{paint121(c,it,copy.width.toFloat(),copy.height.toFloat())};return copy
}
internal fun readImageBytes121(stream:java.io.InputStream):ByteArray=java.io.ByteArrayOutputStream().use{out->
    val b=ByteArray(8192);while(true){val n=stream.read(b);if(n<0)break;require(out.size()+n<=8*1024*1024){"Imagen mayor de 8 MB"};out.write(b,0,n)};out.toByteArray()
}
internal fun decode121(bytes:ByteArray):Bitmap{
    require(bytes.size<=8*1024*1024)
    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true};BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
    require(bounds.outWidth>0&&bounds.outHeight>0&&bounds.outWidth.toLong()*bounds.outHeight<=40_000_000L)
    var sample=1;while(max(bounds.outWidth,bounds.outHeight)/sample>2000)sample*=2
    val bitmap=requireNotNull(BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply{inSampleSize=sample}))
    val orientation=runCatching{android.media.ExifInterface(java.io.ByteArrayInputStream(bytes)).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION,1)}.getOrDefault(1)
    val m=android.graphics.Matrix();when(orientation){2->m.setScale(-1f,1f);3->m.setRotate(180f);4->m.setScale(1f,-1f);5->{m.setRotate(90f);m.postScale(-1f,1f)};6->m.setRotate(90f);7->{m.setRotate(-90f);m.postScale(-1f,1f)};8->m.setRotate(-90f)}
    if(m.isIdentity)return bitmap
    return Bitmap.createBitmap(bitmap,0,0,bitmap.width,bitmap.height,m,true).also{if(it!==bitmap)bitmap.recycle()}
}
private class PhotoEdits {
    var marks by mutableStateOf<List<Mark121>>(emptyList())
    var active by mutableStateOf<Mark121?>(null)
}

private suspend fun annotatedJpeg(source: Bitmap, marks: List<Mark121>) = withContext(Dispatchers.Default) {
    val bitmap = render121(source, marks)
    try {
        java.io.ByteArrayOutputStream().use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) { "No se pudo preparar la imagen." }
            require(out.size() <= 8 * 1024 * 1024) { "La imagen supera los 8 MB." }
            out.toByteArray()
        }
    } finally {
        bitmap.recycle()
    }
}

@Composable
private fun Annotation121(source: Bitmap, enabled: Boolean, edits: PhotoEdits) {
    var tool by remember(source){mutableStateOf("Libre")};var color by remember(source){mutableStateOf(android.graphics.Color.RED)}
    var width by remember(source){mutableFloatStateOf(.006f)};var label by remember(source){mutableStateOf("")}
    var marks by edits::marks
    var redo by remember(source){mutableStateOf<List<Mark121>>(emptyList())}
    var active by edits::active
    ReportLabel("Herramientas de anotación")
    listOf(listOf("Libre","Línea","Flecha"),listOf("Rectángulo","Círculo","Texto")).forEach{tools->Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(4.dp)){tools.forEach{t->FilterChip(selected=tool==t,onClick={tool=t},enabled=enabled,label={Text(t)})}}}
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        listOf("Rojo" to android.graphics.Color.RED, "Amarillo" to android.graphics.Color.YELLOW,
            "Blanco" to android.graphics.Color.WHITE, "Azul" to android.graphics.Color.BLUE).forEach { (name, c) ->
            IconToggleButton(checked = color == c, onCheckedChange = { color = c }, enabled = enabled,
                modifier = Modifier.semantics { contentDescription = name }) {
                Box(Modifier.size(32.dp).border(2.dp, if (color == c) Sky else Edge, CircleShape)
                    .padding(5.dp).background(Color(c), CircleShape))
            }
        }
        Slider(value = width, onValueChange = { width = it }, valueRange = 0.002f..0.018f,
            enabled = enabled, modifier = Modifier.weight(1f).semantics { contentDescription = "Grosor del trazo" })
    }
    Text(if (tool == "Texto") "Escribe el texto y toca la foto para colocarlo." else "Arrastra sobre la foto para dibujar.",
        color = AdminMuted, style = MaterialTheme.typography.bodySmall)
    if(tool=="Texto")ReportInput("Texto de anotación",label,enabled){label=it.take(100)}
    Canvas(Modifier.fillMaxWidth().semantics { contentDescription = "Fotografía para anotar" }.aspectRatio(source.width.toFloat()/source.height)
        .pointerInput(source,tool,color,width,label,enabled){
            if(!enabled||tool=="Texto")return@pointerInput
            fun norm(p:Offset)=Offset((p.x/size.width).coerceIn(0f,1f),(p.y/size.height).coerceIn(0f,1f))
            detectDragGestures(onDragStart={if(marks.size<100)active=Mark121(tool,color,width,listOf(norm(it)))},onDragEnd={active?.let{marks=marks+it;redo=emptyList()};active=null},onDragCancel={active=null}){change,_->change.consume();active?.let{val p=norm(change.position);active=it.copy(points=if(it.kind=="Libre")(it.points+p).takeLast(3000) else listOf(it.points.first(),p))}}
        }.pointerInput(source,tool,color,width,label,enabled){
            if(enabled&&tool=="Texto")detectTapGestures{p->if(label.isNotBlank()&&marks.size<100){marks=marks+Mark121(tool,color,width,listOf(Offset((p.x/size.width).coerceIn(0f,1f),(p.y/size.height).coerceIn(0f,1f))),label);redo=emptyList()}}
        }){drawIntoCanvas{c->val n=c.nativeCanvas;n.drawBitmap(source,null,android.graphics.RectF(0f,0f,size.width,size.height),Paint(Paint.FILTER_BITMAP_FLAG));(marks+listOfNotNull(active)).forEach{paint121(n,it,size.width,size.height)}}}
    Row(Modifier.horizontalScroll(rememberScrollState())){TextButton(onClick={redo=redo+marks.last();marks=marks.dropLast(1)},enabled=enabled&&marks.isNotEmpty()){Text("Deshacer")};TextButton(onClick={marks=marks+redo.last();redo=redo.dropLast(1)},enabled=enabled&&redo.isNotEmpty()){Text("Rehacer")};TextButton(onClick={marks=emptyList();redo=emptyList()},enabled=enabled){Text("Limpiar")}}

}

@Composable internal fun SurveyPhoto121(id:Long,version:String,enabled:Boolean,photos:List<Pair<Long,String>>,
    stage: (suspend (ByteArray, String) -> Unit)? = null, onUploaded:()->Unit){
    val vm=LocalOperationsVm.current ?: return
    val ctx=androidx.compose.ui.platform.LocalContext.current
    val scope=rememberCoroutineScope()
    var source by remember(id){mutableStateOf<Bitmap?>(null)}
    var exportBytes by remember(id){mutableStateOf<ByteArray?>(null)}
    var prepared by remember(id){mutableStateOf<ByteArray?>(null)}
    var event by remember(id){mutableStateOf("")};var desc by remember(id){mutableStateOf("")}
    var attempted by remember(id){mutableStateOf(false)};var busy by remember(id){mutableStateOf(false)};var message by remember(id){mutableStateOf("")}
    var cameraPath by rememberSaveable(id){mutableStateOf<String?>(null)}
    fun loadImage(uri:android.net.Uri,cleanup:java.io.File?=null){
        busy=true;scope.launch{try{
            source=withContext(Dispatchers.IO){val bytes=requireNotNull(ctx.contentResolver.openInputStream(uri)).use{stream->readImageBytes121(stream)};decode121(bytes)}
            prepared=null;attempted=false;message=""
        }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){message=e.message?:"Imagen inválida"}finally{cleanup?.delete();busy=false}}
    }
    val pick=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()){uri->if(uri!=null)loadImage(uri)}
    val camera=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.TakePicture()){ok->
        val file=cameraPath?.let{java.io.File(it)};cameraPath=null
        if(ok&&file!=null)loadImage(android.net.Uri.fromFile(file),file) else file?.delete()
    }
    val export=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("image/jpeg")){uri->
        val bytes=exportBytes
        exportBytes=null
        if(uri!=null&&bytes!=null){busy=true;scope.launch{try{withContext(Dispatchers.IO){requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).use{it.write(bytes)}};message="Copia JPEG guardada en el dispositivo."}catch(e:kotlinx.coroutines.CancellationException){throw e}catch(e:Exception){message=e.message?:"No se pudo guardar la copia"}finally{busy=false}}}
    }
    var showPhotos by remember(id){mutableStateOf(false)}
    Text(if (stage == null) "La copia anotada se guarda como evidencia nueva. Se conserva la foto original."
        else "Elige una foto y pulsa Guardar imagen. Se enviará al guardar el levantamiento.",
        color = AdminMuted, style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
        OutlinedButton(onClick={pick.launch("image/*")},enabled=enabled&&!busy&&!attempted,modifier=Modifier.weight(1f).heightIn(min=50.dp),shape=MaterialTheme.shapes.small,contentPadding=PaddingValues(6.dp)){
            Icon(painterResource(R.drawable.ic_evidence_gallery), null, Modifier.size(19.dp))
            Text("Galería", Modifier.padding(start = 6.dp))
        }
        OutlinedButton(onClick={try{val dir=java.io.File(ctx.cacheDir,"mobile_camera").apply{mkdirs()};val f=java.io.File.createTempFile("survey121_",".jpg",dir);cameraPath=f.absolutePath;camera.launch(androidx.core.content.FileProvider.getUriForFile(ctx,ctx.packageName+".camera",f))}catch(e:Exception){cameraPath?.let{java.io.File(it).delete()};cameraPath=null;message="Cámara no disponible"}},enabled=enabled&&!busy&&!attempted,modifier=Modifier.weight(1f).heightIn(min=50.dp),shape=MaterialTheme.shapes.small,contentPadding=PaddingValues(6.dp)){
            Icon(painterResource(R.drawable.ic_evidence_camera), null, Modifier.size(19.dp))
            Text("Cámara", Modifier.padding(start = 6.dp))
        }
    }
    if(photos.isNotEmpty())Box{
        OutlinedButton(onClick={showPhotos=true},enabled=enabled&&!busy&&!attempted&&vm.online&&!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Anotar evidencia del servidor")}
        DropdownMenu(expanded=showPhotos,onDismissRequest={showPhotos=false}){photos.forEach{(photo,name)->DropdownMenuItem(text={Text(name)},onClick={showPhotos=false;busy=true;vm.surveyImage121(id,photo){r->busy=false;r.fold({source=it;prepared=null;attempted=false;message=""},{message=it.message.orEmpty()})}})}}
    }
    source?.let { bitmap ->
        val edits = remember(bitmap) { PhotoEdits() }
        var confirmExit by remember(bitmap) { mutableStateOf(false) }
        val editable = enabled && !busy && !attempted
        val canSave = enabled && !busy && edits.active == null && (stage != null || (vm.online && !vm.busy))
        val saveLabel = when {
            busy -> "Procesando…"
            attempted -> "Reintentar envío"
            else -> "Guardar imagen"
        }

        fun saveImage() {
            if (!canSave || busy) return
            confirmExit = false
            busy = true
            message = ""
            val snapshot = edits.marks
            scope.launch {
                try {
                    val bytes = prepared ?: annotatedJpeg(bitmap, snapshot)
                    if (stage != null) {
                        stage(bytes, desc)
                        busy = false
                    } else {
                        if (!attempted) {
                            event = UUID.randomUUID().toString()
                            prepared = bytes
                        }
                        if (!vm.online || vm.busy) {
                            if (!attempted) prepared = null
                            busy = false
                            message = "Espera a que termine la sincronización y comprueba la conexión."
                            return@launch
                        }
                        attempted = true
                        vm.surveyAnnotated121(id, bytes, desc, event, version) { result ->
                            busy = false
                            result.fold({
                                source = null
                                prepared = null
                                attempted = false
                                desc = ""
                                message = "Evidencia registrada"
                                onUploaded()
                            }, { message = it.message ?: "No se confirmó el envío." })
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    busy = false
                    message = e.message ?: "No se pudo guardar la imagen. Inténtalo de nuevo."
                }
            }
        }

        SurveyWorkspace(
            title = "Editar imagen",
            subtitle = if (stage != null) "Se añadirá al borrador del Site Survey" else "Se enviará como evidencia del Site Survey #$id",
            canClose = !busy, close = { confirmExit = true },
            footer = {
                HorizontalDivider(color = sectionBorder)
                Column(Modifier.fillMaxWidth().background(sectionHeader).padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (message.isNotBlank() || (stage == null && !vm.online)) {
                        Text(message.ifBlank { "Conéctate para guardar la evidencia en el servidor." },
                            Modifier.heightIn(max = 56.dp).verticalScroll(rememberScrollState()),
                            style = MaterialTheme.typography.bodySmall, color = Gold)
                    }
                    GdsButton(onClick = ::saveImage, enabled = canSave) { Text(saveLabel) }
                }
            }
        ) {
            Annotation121(bitmap, editable, edits)
            ReportInput("Descripción de evidencia (opcional)", desc, editable, maxLines = 4) { desc = it.take(4000) }
            OutlinedButton(onClick = {
                val snapshot = edits.marks
                busy = true
                scope.launch {
                    try {
                        exportBytes = prepared ?: annotatedJpeg(bitmap, snapshot)
                        export.launch("SiteSurvey_${id}_anotada.jpg")
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        exportBytes = null
                        message = e.message ?: "No se pudo exportar la copia."
                    } finally { busy = false }
                }
            }, enabled = !busy && edits.active == null, modifier = Modifier.fillMaxWidth()) {
                Text("Guardar copia JPEG en el teléfono")
            }
        }
        if (confirmExit) AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text(if (attempted) "Envío sin confirmar" else "¿Guardar la imagen antes de salir?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when {
                        attempted -> "Al cerrar perderás la copia del editor. Comprueba si la evidencia llegó al servidor."
                        stage != null -> "Guárdala para incluirla en el borrador del levantamiento."
                        else -> "Guárdala para enviarla como evidencia al servidor."
                    })
                    GdsButton(onClick = ::saveImage, enabled = canSave) { Text(saveLabel) }
                    OutlinedButton(onClick = { confirmExit = false }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (attempted) "Volver al editor" else "Seguir editando")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmExit = false
                    source = null
                    prepared = null
                    attempted = false
                    desc = ""
                    message = ""
                }) { Text("Salir sin guardar", color = MaterialTheme.colorScheme.error) }
            }
        )
    }
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    if(message.isNotBlank())Text(message)
}

internal fun surveyGroup121(key:String):Int=when(key){
    "titulo_proyecto","fecha","hora_inicio","hora_fin","area" -> 0
    "cliente_nombre","cliente_direccion","cliente_contacto","cliente_telefono","ciudad","lat","lng" -> 1
    "asistentes_levantamiento","personal_ejecucion" -> 2
    "descripcion","materiales_sugeridos","servicios_propuestos" -> 3
    else -> 4
}
internal fun surveyGroupLabel121(group:Int)=listOf("Datos del levantamiento","Cliente y ubicación","Personal de ejecución","Propuestas técnicas","Otros datos")[group]
internal data class DraftPhoto(val event: String, val description: String)
internal data class SurveyDraft121(val version:String,val event:String,val fields:Map<String,String>,val attempted:Boolean,
    val photos: List<DraftPhoto>? = null, val serverId: Long? = null)
/** Device-private encrypted snapshots. The original version/event are retained for server validation. */
internal class SurveyLocal121(context:android.content.Context){
    private val photoDir = java.io.File(context.noBackupFilesDir, "survey_photos")
    private val prefs=context.getSharedPreferences("gds_survey121",android.content.Context.MODE_PRIVATE)
    private val gson=com.google.gson.Gson()
    private fun key():javax.crypto.SecretKey{
        val alias="gds_survey121_aes"
        val ks=java.security.KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        (ks.getKey(alias,null) as? javax.crypto.SecretKey)?.let{return it}
        return javax.crypto.KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(android.security.keystore.KeyGenParameterSpec.Builder(alias,android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT).setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    private fun name(owner:String,id:Long,kind:String)=java.security.MessageDigest.getInstance("SHA-256").digest("$owner/$id/$kind".toByteArray()).joinToString(""){"%02x".format(it.toInt() and 255)}
    // Old single drafts use the unsuffixed key. Keep their AAD unchanged.
    private fun storageKey(owner: String, id: Long, kind: String, slot: String): String {
        return SurveySlots.key(name(owner, id, kind), slot)
    }
    fun creationDrafts(owner: String, action: String): List<Pair<String, SurveyDraft121>> {
        val base = name(owner, 0, action)
        return SurveySlots.list(base, prefs.all.keys).mapNotNull { slot ->
            draft(owner, 0, action, slot)?.let { slot to it }
        }.sortedByDescending { it.second.fields["fecha"] }
    }
    private fun read(owner:String,id:Long,kind:String,slot:String=""):String?{
        val n=storageKey(owner,id,kind,slot);val raw=prefs.getString(n,null)?:return null
        val bytes=android.util.Base64.decode(raw,android.util.Base64.NO_WRAP);require(bytes.size>12)
        val cipher=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").apply{init(javax.crypto.Cipher.DECRYPT_MODE,key(),javax.crypto.spec.GCMParameterSpec(128,bytes.copyOfRange(0,12)));updateAAD(n.toByteArray())}
        return String(cipher.doFinal(bytes.copyOfRange(12,bytes.size)),Charsets.UTF_8)
    }
    private fun write(owner:String,id:Long,kind:String,text:String,slot:String=""){
        val n=storageKey(owner,id,kind,slot);if(read(owner,id,kind,slot)==text)return
        val cipher=javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").apply{init(javax.crypto.Cipher.ENCRYPT_MODE,key());updateAAD(n.toByteArray())}
        check(cipher.iv.size==12)
        val bytes=cipher.iv+cipher.doFinal(text.toByteArray(Charsets.UTF_8));check(prefs.edit().putString(n,android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP)).commit())
    }
    // Keep JPEGs out of SharedPreferences. The encrypted draft holds only their event IDs and captions.
    private fun photoFile(owner: String, photo: DraftPhoto) =
        java.io.File(photoDir, name(owner, 0, "photo/${photo.event}"))

    fun writePhoto(owner: String, photo: DraftPhoto, bytes: ByteArray) {
        require(bytes.size in 1..8*1024*1024)
        check(photoDir.isDirectory || photoDir.mkdirs()) { "No se pudo abrir la carpeta de evidencias." }
        val file = photoFile(owner, photo)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(javax.crypto.Cipher.ENCRYPT_MODE, key())
            updateAAD(file.name.toByteArray())
        }
        check(cipher.iv.size == 12)
        try {
            file.outputStream().use { out ->
                out.write(cipher.iv)
                out.write(cipher.doFinal(bytes))
                out.fd.sync()
            }
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    fun readPhoto(owner: String, photo: DraftPhoto): ByteArray {
        val file = photoFile(owner, photo)
        check(file.length() in 29L..(8L*1024*1024+28)) { "No se encontró la copia anotada en el teléfono." }
        val data = file.readBytes()
        return javax.crypto.Cipher.getInstance("AES/GCM/NoPadding").run {
            init(javax.crypto.Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, data, 0, 12))
            updateAAD(file.name.toByteArray())
            doFinal(data, 12, data.size - 12)
        }
    }

    fun removePhoto(owner: String, photo: DraftPhoto) { photoFile(owner, photo).delete() }

    fun cached(owner:String,id:Long):OpMenu09?=runCatching{read(owner,id,"menu")?.let{gson.fromJson(it,OpMenu09::class.java)}}.getOrNull()
    fun cache(owner:String,id:Long,menu:OpMenu09){write(owner,id,"menu",gson.toJson(menu.copy(actions=menu.actions.filter{it.key in listOf("p12_create","p12_edit")})))}
    fun draft(owner:String,id:Long,action:String,slot:String=""):SurveyDraft121?=read(owner,id,action,slot)?.let{gson.fromJson(it,SurveyDraft121::class.java)}
    fun save(owner:String,id:Long,action:String,value:SurveyDraft121,slot:String=""){write(owner,id,action,gson.toJson(value),slot)}
    fun clear(owner:String,id:Long,action:String,slot:String=""){check(prefs.edit().remove(storageKey(owner,id,action,slot)).commit())}
}
