package com.gds.movil

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.util.UUID
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun QuoteUpload09(row:ModuleRow){
    val vm=LocalOperationsVm.current ?: return
    val role=vm.user?.role ?: return
    if(row.module!="levantamientos"||role !in listOf("admin","cotizadores"))return
    val json=remember(row.payload){com.google.gson.JsonParser.parseString(row.payload).asJsonObject}
    if(json.get("status")?.asString!="apto")return
    if(role=="cotizadores"){
        val assigned=json.get("cotizador_asignado_id")?.takeUnless{it.isJsonNull}?.asLong
        val legacy=json.get("cotizador_nombre")?.takeUnless{it.isJsonNull}?.asString
        if(assigned!=vm.user?.id && !(assigned==null && legacy==vm.user?.name))return
    }
    var file by remember(row.id){mutableStateOf<Uri?>(null)}
    var comment by remember(row.id){mutableStateOf("")}
    var event by remember(row.id){mutableStateOf("")}
    var loading by remember(row.id){mutableStateOf(false)}
    var error by remember(row.id){mutableStateOf("")}
    var attempted by remember(row.id){mutableStateOf(false)}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){uri->if(uri!=null){file=uri;comment="";error="";attempted=false;event=UUID.randomUUID().toString()}}
    OutlinedButton(onClick={picker.launch("application/pdf")},enabled=vm.online&&!vm.busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MaterialTheme.shapes.small){Text("Subir cotización PDF")}
    if(file!=null)AlertDialog(onDismissRequest={if(!loading)file=null},title={SectionBar("Adjuntar cotización")},text={Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("PDF seleccionado · máximo 10 MB. Se registrará en el Site Survey #${row.id}.")
        ReportInput("Comentarios", comment, !loading && !attempted, lines = 2) { comment = it.take(2000) }
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
    }},confirmButton={TextButton(enabled=vm.online&&!vm.busy&&!loading,onClick={
        loading=true;attempted=true;error=""
        vm.uploadQuote09(row.id,requireNotNull(file),event,comment){result->loading=false;result.fold({file=null},{error=it.message.orEmpty()})}
    }){Text(if(attempted)"Reintentar" else "Subir")}},dismissButton={TextButton(enabled=!loading,onClick={file=null}){Text("Cancelar")}})
}

@Composable
internal fun QuoteDownload09(id:Long){
    val vm=LocalOperationsVm.current ?: return
    val role = vm.user?.role ?: return
    val canSave = role in listOf("admin","admin_ventas","proyectistas","proyectista","cotizadores")
    val isTech = role in listOf("tecnicos","tecnico")
    if(!canSave && !isTech) return

    val context = LocalContext.current
    var resultText by remember(id){mutableStateOf("")}
    var previewOpen by remember(id){mutableStateOf(false)}
    var previewLoading by remember(id){mutableStateOf(false)}
    var previewError by remember(id){mutableStateOf("")}
    var pdfFile by remember(id){mutableStateOf<File?>(null)}

    val picker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")){uri->
        if(uri!=null){
            resultText=""
            vm.downloadQuote09(id,uri){result->resultText=result.fold({"Archivo guardado."},{it.message.orEmpty()})}
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GdsButton(
            onClick = {
                previewOpen = true
                previewLoading = true
                previewError = ""
                pdfFile = null
                vm.previewQuote09(id, context.cacheDir) { res ->
                    previewLoading = false
                    res.fold({ f -> pdfFile = f }, { e -> previewError = e.message ?: "No se pudo cargar el PDF." })
                }
            },
            enabled = vm.online && !vm.busy
        ) {
            Text(
                if (isTech) "Ver cotización (sin precios)" else "Previsualizar PDF",
                fontWeight = FontWeight.Bold
            )
        }
        if (canSave) {
            OutlinedButton(
                onClick={picker.launch("cotizacion_$id.pdf")},
                enabled=vm.online&&!vm.busy,
                modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),
                shape=MaterialTheme.shapes.small
            ){ Text("Guardar PDF") }
        }
        if(resultText.isNotBlank()) Text(resultText,style=MaterialTheme.typography.bodySmall)
    }

    if (previewOpen) {
        QuotePdfPreviewDialog(
            quoteId = id,
            isTechnical = isTech,
            file = pdfFile,
            loading = previewLoading,
            error = previewError,
            onSave = if (canSave) ({ picker.launch("cotizacion_$id.pdf") }) else null,
            onDismiss = { previewOpen = false }
        )
    }
}

@Composable
private fun QuotePdfPreviewDialog(
    quoteId: Long,
    isTechnical: Boolean,
    file: File?,
    loading: Boolean,
    error: String,
    onSave: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var pages by remember(file) { mutableStateOf<List<Bitmap>>(emptyList()) }
    var renderError by remember(file) { mutableStateOf("") }
    var rendering by remember(file) { mutableStateOf(false) }

    LaunchedEffect(file) {
        if (file == null || !file.exists()) {
            pages = emptyList()
            return@LaunchedEffect
        }
        rendering = true
        renderError = ""
        try {
            val rendered = withContext(Dispatchers.IO) {
                val bitmaps = mutableListOf<Bitmap>()
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        val count = renderer.pageCount.coerceAtMost(40)
                        for (i in 0 until count) {
                            renderer.openPage(i).use { page ->
                                val targetW = 1100
                                val scale = targetW.toFloat() / page.width.coerceAtLeast(1)
                                val targetH = (page.height * scale).toInt().coerceAtLeast(1)
                                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bitmaps.add(bmp)
                            }
                        }
                    }
                }
                bitmaps
            }
            pages = rendered
        } catch (e: Exception) {
            renderError = "No se pudo renderizar el PDF: ${e.localizedMessage ?: "error desconocido"}"
        } finally {
            rendering = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = Night) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF0E1B2E))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color(0xFFF1F5F9))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (isTechnical) "Cotización #$quoteId · Sin precios" else "Cotización #$quoteId",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFF1F5F9)
                        )
                        Text(
                            when {
                                loading || rendering -> "Cargando documento..."
                                pages.isNotEmpty() -> "${pages.size} página(s)"
                                isTechnical -> "Vista técnica con importes ocultos"
                                else -> "Previsualización de PDF"
                            },
                            fontSize = 12.5.sp,
                            color = Color(0xFF8DA6C4)
                        )
                    }
                    if (onSave != null && file != null) {
                        TextButton(onClick = onSave) {
                            Text("Guardar", color = Sky, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

                if (loading || rendering) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }

                val err = error.ifBlank { renderError }
                if (err.isNotBlank()) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                } else if (pages.isEmpty() && !loading && !rendering) {
                    Box(Modifier.weight(1f).fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        Text("Sin páginas para mostrar.", color = Color(0xFF8DA6C4))
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        itemsIndexed(pages) { index, bmp ->
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.White)
                                    .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(10.dp))
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Página ${index + 1}",
                                    contentScale = ContentScale.FillWidth,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF0E1B2E))
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        "Página ${index + 1} de ${pages.size}",
                                        fontSize = 11.5.sp,
                                        color = Color(0xFF8DA6C4)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun VisitDocument09(report:Long,visit:Long){
    val vm=LocalOperationsVm.current ?: return
    var opened by remember(report,visit){mutableStateOf(false)}
    var doc by remember(report,visit){mutableStateOf<JsonObject?>(null)}
    var image by remember(report,visit){mutableStateOf<android.graphics.Bitmap?>(null)}
    var message by remember(report,visit){mutableStateOf("")}
    var loading by remember(report,visit){mutableStateOf(false)}
    fun load(){opened=true;loading=true;message="";image=null;doc=null;vm.loadVisit09(report,visit){res->loading=false;res.fold({doc=it},{message=it.message.orEmpty()})}}
    fun photo(id:Long){loading=true;message="";image=null;vm.loadVisitImage09(report,visit,id){res->loading=false;res.fold({image=it},{message=it.message.orEmpty()})}}
    OutlinedButton(onClick={load()},enabled=vm.online&&!vm.busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MaterialTheme.shapes.small){Text("Consultar informe y evidencias · visita #$visit")}
    if(opened)AlertDialog(onDismissRequest={opened=false;image=null;doc=null},title={SectionBar("Visita #$visit")},text={Column(Modifier.fillMaxWidth().heightIn(max=460.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(7.dp)){
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Text(message,color=MaterialTheme.colorScheme.error)
        image?.let{Image(it.asImageBitmap(),contentDescription="Evidencia de la visita",modifier=Modifier.fillMaxWidth().heightIn(max=250.dp));TextButton(onClick={image=null}){Text("Ocultar imagen")}}
        doc?.let{d->
            SectionBar("Informe técnico", 1)
            d.getAsJsonObject("fields")?.entrySet()?.toList()?.forEach{(k,v)->if(!v.isJsonNull&&v.asString.isNotBlank())DetailLine(recordFieldNames[k] ?: adminLabel(k),v.asString)}
            d.getAsJsonArray("materials")?.toList()?.forEach{el->val m=el.asJsonObject;Text("${m.get("cantidad").asString} × ${m.get("nombre").asString}")}
            SectionBar("Evidencias del servidor", 2)
            d.getAsJsonArray("photos")?.toList()?.forEach{el->val p=el.asJsonObject;val id=p.get("id").asLong;val desc=p.get("descripcion")?.takeUnless{it.isJsonNull}?.asString.orEmpty();OutlinedButton(onClick={photo(id)},enabled=!vm.busy&&!loading&&vm.online,modifier=Modifier.fillMaxWidth()){Text("Foto #$id · $desc")}}
            if(d.get("has_signature")?.asBoolean==true)OutlinedButton(onClick={photo(0L)},enabled=!vm.busy&&!loading&&vm.online,modifier=Modifier.fillMaxWidth()){Text("Ver firma registrada")}
        }
    }},confirmButton={TextButton(onClick={opened=false;image=null;doc=null}){Text("Cerrar")}})
}
