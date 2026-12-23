package com.gds.movil

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.gson.JsonObject
import java.util.UUID

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable internal fun ProjectAttachments12(id:Long){
    val vm=LocalOperationsVm.current ?: return
    if(vm.user?.role !in listOf("proyectistas","proyectista"))return
    val context=androidx.compose.ui.platform.LocalContext.current
    var opened by remember(id){mutableStateOf(false)}
    var data by remember(id){mutableStateOf<JsonObject?>(null)}
    var loading by remember(id){mutableStateOf(false)}
    var needsReload by remember(id){mutableStateOf(false)}
    var message by remember(id){mutableStateOf("")}
    var kind by remember(id){mutableStateOf("photo")}
    var description by remember(id){mutableStateOf("")}
    var file by remember(id){mutableStateOf<Uri?>(null)}
    var fileName by remember(id){mutableStateOf("")}
    var event by remember(id){mutableStateOf("")}
    var attempted by remember(id){mutableStateOf(false)}
    var download by remember(id){mutableStateOf<Pair<String,Long>?>(null)}
    var listFilter by remember(id){mutableStateOf("all")}
    var showAllFiles by remember(id){mutableStateOf(false)}
    val labels=linkedMapOf("photo" to "Fotografía", "gds" to "Plano GDS", "cliente" to "Plano del cliente")
    fun resolveName(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment.orEmpty().ifBlank { "Archivo seleccionado" }
    fun selectUri(u: Uri?) {
        if (u != null) {
            file = u
            fileName = resolveName(u)
            event = UUID.randomUUID().toString()
            attempted = false
            message = "Listo para subir como ${labels[kind] ?: kind}: $fileName"
        }
    }
    fun load(feedback: String = ""){
        loading=true
        vm.projectAttachments12(id){r->
            loading=false
            r.fold({
                data=it
                if(feedback.isNotBlank())message=feedback
            },{
                message=if(feedback.isNotBlank())"$feedback (${it.message.orEmpty()})" else it.message.orEmpty()
            })
        }
    }
    val pickImage=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){selectUri(it)}
    val pickPlan=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){selectUri(it)}
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")){u->
        val selected=download
        if(u!=null&&selected!=null){loading=true;vm.projectDownload12(id,selected.first,selected.second,u){r->loading=false;message=r.fold({"Archivo guardado."},{it.message.orEmpty()})}}
    }
    fun openPickerFor(targetKind: String) {
        kind = targetKind
        if (targetKind in listOf("gds", "cliente")) {
            pickPlan.launch(arrayOf("application/pdf", "image/jpeg", "image/png", "image/webp"))
        } else {
            pickImage.launch("image/*")
        }
    }
    LaunchedEffect(needsReload, vm.busy, vm.online) {
        if (needsReload && !vm.busy && vm.online) {
            needsReload = false
            load(message)
        }
    }
    SurveyAction("Seguimiento, archivos y evidencias", vm.online && !vm.busy) {
        opened = true
        message = ""
        load()
    }
    if (!opened) return
    val scope = rememberCoroutineScope()
    val anchors = remember(id) { List(4) { BringIntoViewRequester() } }
    @Composable
    fun Heading(index: Int, name: String) {
        Box(Modifier.bringIntoViewRequester(anchors[index])) { SectionBar(name, index + 1) }
    }
    SurveyWorkspace("Site Survey #$id", "Seguimiento y evidencias del servidor",
        close = { opened = false }, canClose = !loading,
        toolbar = {
            data?.let { survey ->
                val tabs = if (survey.get("editable").asBoolean)
                    listOf("Seguimiento", "Archivos", "Anotar foto", "Adjuntar") else listOf("Seguimiento", "Archivos")
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                    tabs.forEachIndexed { index, title ->
                        TextButton(onClick = { scope.launch { anchors[index].bringIntoView() } }) { Text(title) }
                    }
                }
            }
        }) {
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Text(message)
        data?.let{d->
            Heading(0, "Seguimiento")
            CompactCard {
            DetailLine("Estado",adminLabel(d.get("status").asString))
            DetailLine("Validación técnica",adminLabel(d.get("support_status").asString))
            if(d.get("support_notes").asString.isNotBlank())DetailLine("Observaciones de soporte",d.get("support_notes").asString)
            if(d.get("admin_notes").asString.isNotBlank())DetailLine("Observaciones administrativas",d.get("admin_notes").asString)
            d.getAsJsonArray("options")?.forEach{e->val o=e.asJsonObject;DetailLine("Opción ${o.get("option").asString} · #${o.get("id").asLong}",adminLabel(o.get("status").asString))}
            d.getAsJsonArray("quotes")?.forEach{e->val q=e.asJsonObject;DetailLine("Cotización #${q.get("id").asLong}",adminLabel(q.get("status").asString))}
            d.getAsJsonArray("reports")?.forEach{e->val r=e.asJsonObject;DetailLine("Reporte #${r.get("id").asLong}",adminLabel(r.get("status").asString))}
            }
            Heading(1, "Archivos y documentos")
            AdminWord11("levantamientos", id)
            val allRows = d.getAsJsonArray("rows")?.map { it.asJsonObject }.orEmpty()
            fun rowCategory(r: JsonObject): String {
                val k = r.get("kind").asString
                val o = r.get("origin")?.takeUnless { it.isJsonNull }?.asString.orEmpty()
                return when {
                    k == "photo" -> "photo"
                    k == "sheet" -> "sheet"
                    k == "diagram" && o == "gds" -> "gds"
                    k == "diagram" && o == "cliente" -> "cliente"
                    else -> k
                }
            }
            if (allRows.isEmpty()) {
                Text("Sin archivos cargados todavía.", style = MaterialTheme.typography.bodySmall, color = AdminMuted)
            } else {
                val counts = allRows.groupingBy(::rowCategory).eachCount()
                val filterOptions = listOf(
                    "all" to "Todos (${allRows.size})",
                    "photo" to "Fotos (${counts["photo"] ?: 0})",
                    "gds" to "GDS (${counts["gds"] ?: 0})",
                    "cliente" to "Cliente (${counts["cliente"] ?: 0})",
                    "sheet" to "Materiales (${counts["sheet"] ?: 0})"
                ).filter { (k, _) -> k == "all" || (counts[k] ?: 0) > 0 }
                if (filterOptions.size > 2) {
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        filterOptions.forEach { (key, title) ->
                            FilterChip(
                                selected = listFilter == key,
                                onClick = { listFilter = key; showAllFiles = false },
                                label = { Text(title, maxLines = 1) }
                            )
                        }
                    }
                }
                val filtered = if (listFilter == "all") allRows else allRows.filter { rowCategory(it) == listFilter }
                val limit = 4
                val visible = if (showAllFiles) filtered else filtered.take(limit)
                CompactCard {
                    visible.forEachIndexed { idx, r ->
                        val rowKind = r.get("kind").asString
                        val cat = rowCategory(r)
                        val (typeLabel, tint) = when (cat) {
                            "photo" -> "Foto" to Sky
                            "sheet" -> "Materiales" to Lavender
                            "gds" -> "Plano GDS" to Emerald
                            "cliente" -> "Cliente" to Gold
                            "diagram" -> "Plano" to Emerald
                            else -> adminLabel(rowKind) to Sky
                        }
                        val rawName = r.get("name").asString
                        val desc = r.get("description")?.takeUnless { it.isJsonNull }?.asString.orEmpty().trim()
                        val ext = rawName.substringAfterLast('.', "").uppercase().takeIf { it.isNotBlank() && it.length <= 5 }
                        val shortName = if (rawName.length > 26) rawName.take(12) + "…" + rawName.takeLast(10) else rawName
                        if (idx > 0) HorizontalDivider(color = sectionBorder)
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    AdminTag(typeLabel, tint)
                                    if (ext != null) Text(ext, style = MaterialTheme.typography.bodySmall, color = AdminMuted)
                                }
                                Text(
                                    text = desc.ifBlank { shortName },
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                                if (desc.isNotBlank()) {
                                    Text(
                                        text = shortName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = AdminMuted,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    download = rowKind to r.get("id").asLong
                                    save.launch(rawName.substringAfterLast('/').substringAfterLast('\\'))
                                },
                                enabled = !loading && !vm.busy && vm.online,
                                shape = MaterialTheme.shapes.small,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier.heightIn(min = 38.dp)
                            ) { Text("Descargar", style = MaterialTheme.typography.labelMedium) }
                        }
                    }
                    if (filtered.size > limit) {
                        HorizontalDivider(color = sectionBorder)
                        TextButton(
                            onClick = { showAllFiles = !showAllFiles },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (showAllFiles) "Mostrar menos" else "Ver todos (${filtered.size})")
                        }
                    }
                }
            }
            if(d.get("editable").asBoolean){
                Heading(2, "Anotar evidencia")
                SurveyPhoto121(id,d.get("version").asString,!loading&&!attempted&&file==null,d.getAsJsonArray("rows")?.mapNotNull{e->val r=e.asJsonObject;if(r.get("kind").asString=="photo")r.get("id").asLong to r.get("name").asString else null}.orEmpty()){message="Evidencia registrada.";needsReload=true}
                Heading(3, "Adjuntar archivo")
                ReportLabel("Selecciona qué deseas subir")
                val currentLabel = labels[kind] ?: kind
                val pickEnabled = file == null && !loading && !vm.busy
                labels.forEach { (k, label) ->
                    val hint = if (k == "photo") "Imagen (JPEG, PNG o WEBP)" else "PDF o imagen (máx. 8 MB)"
                    OutlinedButton(
                        onClick = { openPickerFor(k) },
                        enabled = pickEnabled,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            Text("Cargar $label", style = MaterialTheme.typography.labelLarge)
                            Text(hint, style = MaterialTheme.typography.bodySmall, color = AdminMuted)
                        }
                    }
                }
                Text(
                    "La hoja de materiales la sube el técnico desde su panel; puedes consultarla y descargarla en «Archivos y documentos».",
                    style = MaterialTheme.typography.bodySmall, color = AdminMuted
                )
                ReportInput("Descripción",description,!loading&&!attempted,maxLines=4){description=it.take(4000)}
                if(file!=null){
                    CompactCard {
                        DetailLine("Tipo", currentLabel)
                        DetailLine("Archivo", fileName)
                    }
                    GdsButton(onClick={loading=true;attempted=true;vm.projectUpload12(id,requireNotNull(file),kind,description,event,d.get("version").asString){r->loading=false;r.fold({file=null;fileName="";attempted=false;description="";message="$currentLabel registrado.";needsReload=true},{message=it.message.orEmpty()})}},enabled=!loading&&!vm.busy&&vm.online){Text(if(attempted)"Reintentar envío" else "Enviar $currentLabel")}
                    if(!attempted)TextButton(onClick={file=null;fileName="";message=""}){Text("Cambiar archivo")}
                }
            }else Text("Consulta: el levantamiento no está en estado editable.")
        }
    }
}
