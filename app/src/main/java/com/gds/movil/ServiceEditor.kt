package com.gds.movil

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.foundation.background
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.content.Intent
import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val serviceLabels = mapOf(
    "cliente" to "Nombre o razón social", "direccion" to "Dirección del sitio",
    "ciudad" to "Municipio / Ciudad", "cliente_telefono" to "Teléfono de contacto",
    "cliente_contacto" to "Contacto", "tipo_servicio" to "Tipo de servicio",
    "cotizacion_numero" to "Número de cotización", "inst_especificacion" to "Especificación",
    "inst_descripcion" to "Descripción del servicio programado", "falla_comun" to "Falla reportada",
    "falla_otro" to "Especificar falla personalizada", "solucion" to "Solución aplicada",
    "materiales_extras" to "Notas adicionales sobre insumos", "validado_por" to "Validado por",
    "validado_ref" to "Referencia / Puesto", "notas" to "Notas internas"
)

private val reportHints = mapOf(
    "inst_descripcion" to "Describe las tareas ejecutadas en sitio",
    "solucion" to "¿Cómo se solucionó el problema?",
    "materiales_extras" to "Herramientas especiales o consumibles no catalogados",
    "notas" to "Notas adicionales para uso interno"
)

@Composable fun ServiceEditor(vm:GdsViewModel, report:CachedReport, form:ServiceForm, modifier: Modifier, typing: Boolean, onHistorical:((Long)->Unit)?=null, onQueued:()->Unit={}) {
    val queued=vm.servicePending.firstOrNull{it.reportId==report.id}
    var draftReset by remember(report.owner,form.id){mutableStateOf(0)}
    val saved=remember(report.owner,form.id,form.base_version,queued?.eventId,draftReset){vm.drafts.load(report.owner,form.id)}
    val stale=saved!=null && (saved.base_version!=form.base_version || saved.visit_id!=form.visit_id)
    val capture=queued?.let{com.google.gson.Gson().fromJson(it.payload,ServiceCapture::class.java)}?.takeIf{it.visit_id==form.visit_id} ?: saved?.takeIf{it.visit_id==form.visit_id}
    val fields=remember(report.owner,form.id,form.base_version,queued?.eventId,draftReset){mutableStateMapOf<String,String>().apply{putAll(capture?.fields ?: form.fields)}}
    var materials by remember(report.owner,form.id,form.base_version,queued?.eventId,draftReset){mutableStateOf(capture?.materials ?: form.materials)}
    var date by remember(report.owner,form.id,form.base_version,queued?.eventId,draftReset){mutableStateOf(capture?.fecha_real ?: form.fecha_real.orEmpty())}
    var start by remember(report.owner,form.id,form.base_version,queued?.eventId,draftReset){mutableStateOf(capture?.hora_inicio_real ?: form.hora_inicio_real.orEmpty())}
    var end by remember(report.owner,form.id,form.base_version,queued?.eventId,draftReset){mutableStateOf(capture?.hora_fin_real ?: form.hora_fin_real.orEmpty())}
    var materialName by remember(form.id){mutableStateOf("")}; var qty by remember(form.id){mutableStateOf("1")}
    val closing=vm.closePending.any{it.reportId==report.id}
    var deadlineNow by remember(form.id,form.fecha_limite_entrega){mutableStateOf(java.time.Instant.now())}
    LaunchedEffect(form.id,form.fecha_limite_entrega){while(true){deadlineNow=java.time.Instant.now();kotlinx.coroutines.delay(1000)}}
    val editable=!closing && form.editable && form.documentWindowOpen(deadlineNow) && !stale && queued==null && !vm.busy && vm.pending.none{it.reportId==report.id}
    val draftId=remember(report.owner,form.id,form.base_version){java.util.UUID.randomUUID().toString()}
    var draftMessage by remember(form.id){mutableStateOf("")}
    val changed=fields.toMap()!=form.fields || materials!=form.materials || date!=form.fecha_real.orEmpty() || start!=form.hora_inicio_real.orEmpty() || end!=form.hora_fin_real.orEmpty()
    // Persist the editable snapshot, even if intermediate values are not valid for server submission.
    SideEffect {
        if(editable && changed && form.visit_id!=null) try {
            vm.drafts.save(report.owner,form.id,ServiceCapture(draftId,form.base_version,requireNotNull(form.visit_id),fields.toMap(),materials,date,start,end))
            if(draftMessage!="Borrador guardado en el teléfono") draftMessage="Borrador guardado en el teléfono"
        } catch(e:Exception){draftMessage="Error de autoguardado: conserva esta pantalla"}
        else if(editable && !changed && !stale && vm.drafts.load(report.owner,form.id)!=null) try { vm.drafts.remove(report.owner,form.id);draftMessage="Sin cambios pendientes" } catch(e:Exception){draftMessage="No se pudo limpiar el borrador"}
    }
    val context=LocalContext.current
    var trackingMessage by remember(form.id){mutableStateOf("")}
    val launchTracking = {
        val id=form.visit_id
        if(id!=null){
            try { ContextCompat.startForegroundService(context,Intent(context,TrackingService::class.java).putExtra("owner",report.owner).putExtra("report",report.id).putExtra("visit",id)); trackingMessage="Solicitud de seguimiento enviada. Comprueba la notificación de GDS." } catch(e:Exception){trackingMessage="No se pudo iniciar seguimiento: ${e.localizedMessage}"}
        }
    }
    val permissions=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){ result ->
        if(result[Manifest.permission.ACCESS_FINE_LOCATION]==true || result[Manifest.permission.ACCESS_COARSE_LOCATION]==true) launchTracking() else trackingMessage="Autoriza ubicación para iniciar el seguimiento."
    }
    var page by rememberSaveable { mutableIntStateOf(0) }
    val visitScroll = rememberScrollState()
    val formScroll = rememberScrollState()
    val photoScroll = rememberScrollState()
    val scroll = when (page) { 0 -> visitScroll; 1 -> formScroll; else -> photoScroll }
    val timeEditable = editable && !form.base_version.startsWith("closed:")
    val screen = androidx.compose.ui.platform.LocalConfiguration.current
    val shortScreen = screen.screenHeightDp < 500
    val saveBesideTabs = shortScreen && screen.screenWidthDp >= 560 && screen.fontScale <= 1.2f
    val showSave = !typing && page != 2

    @Composable
    fun Field(key: String) {
        val hint = reportHints[key]
        ReportInput(serviceLabels.getValue(key), fields[key].orEmpty(), editable, hint.orEmpty(),
            lines = if (hint == null) 1 else 3) { fields[key] = it }
    }

    @Composable
    fun SaveForm() {
        GdsButton(onClick = { vm.queueService(form, fields.toMap(), materials, date, start, end,onQueued) },
            enabled = editable) {
            Icon(Icons.Default.Check, null, Modifier.size(19.dp))
            Text("Guardar formulario", Modifier.padding(start = 6.dp))
        }
    }

    Column(modifier.fillMaxWidth()
        .background(Brush.verticalGradient(listOf(Color(0xFF0B1D33), Color(0xFF050B14))))
        .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { ServiceTabs(page) { page = it } }
            if (saveBesideTabs && showSave) Box(Modifier.width(208.dp)) { SaveForm() }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if(stale) {
                Text("El servidor cambió. Se conserva tu borrador anterior; no se sobrescribirá el reporte. Revisa el contenido antes de descartarlo.")
                var confirm by remember{mutableStateOf(false)}
                OutlinedButton(modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.small, onClick={confirm=true},enabled=!vm.busy&&queued==null&&!closing&&vm.startPending10.none{it.reportId==report.id}){Text("Descartar borrador anterior")}
                if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("¿Descartar borrador?")},text={Text("Se perderán los cambios locales del formulario. Las evidencias pendientes se conservarán.")},confirmButton={TextButton(onClick={try{vm.drafts.remove(report.owner,form.id);draftReset++;draftMessage="Borrador descartado"}catch(e:Exception){draftMessage="No se pudo descartar"};confirm=false}){Text("Descartar")}},dismissButton={TextButton(onClick={confirm=false}){Text("Cancelar")}})
            }
            if(queued!=null) Text(queued.problem.ifBlank{"Captura guardada en el teléfono, pendiente de confirmar."})
            if(!form.editable&&!form.can_start) Text("Formulario de consulta: no hay visita activa editable o el reporte está bloqueado.")
            if (page == 0) {
                if(form.can_start && !closing) GdsButton(onClick={vm.startService(report)},enabled=(vm.online||form.offline_start_visit_id!=null)&&!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Registrar salida e iniciar monitoreo")}
                if(form.can_start&&!vm.online) Text(if(form.offline_start_visit_id!=null) "Salida offline disponible para la visita programada descargada." else "Para iniciar esta visita se requiere conexión con Django.")
                vm.startPending10.firstOrNull{it.reportId==report.id}?.let{Text(it.problem.ifBlank{"Salida pendiente de confirmación. Activa el seguimiento para registrar tu ruta."})}
                FormGroup("Información del cliente", listOfNotNull(
                    fields["cliente"]?.takeIf { it.isNotBlank() } ?: report.cliente,
                    fields["direccion"]?.takeIf { it.isNotBlank() } ?: report.direccion
                ).joinToString(" · "),
                    step = 1) {
                    Field("cliente")
                    Field("direccion")
                    FieldPair({ Field("ciudad") }, { Field("cliente_telefono") })
                    Field("cliente_contacto")
                    FormGroup("Datos del reporte", report.tipoServicio) { ReportDetails(report) }
                }
                FormGroup("Registro de visitas", form.visit_id?.let { "Visita #$it" } ?: report.fecha,
                    initiallyOpen = true, step = 2) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(form.visit_id?.let { "Visita #$it" } ?: "Servicio en sitio",
                            Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                        AdminTag(adminLabel(form.status), adminStatusColor(form.status))
                    }
                    ReportInput("Fecha real", date, timeEditable, "AAAA-MM-DD") { date = it }
                    FieldPair({
                        ReportInput("Llegada al sitio", start, timeEditable, "HH:mm") { start = it }
                        OutlinedButton(onClick = {
                            date = java.time.LocalDate.now().toString()
                            start = java.time.LocalTime.now().withSecond(0).withNano(0).toString()
                        }, enabled = timeEditable, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(6.dp)) { Text("Inicio ahora") }
                    }, {
                        ReportInput("Salida del sitio", end, timeEditable, "HH:mm") { end = it }
                        OutlinedButton(onClick = {
                            end = java.time.LocalTime.now().withSecond(0).withNano(0).toString()
                        }, enabled = timeEditable, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            shape = MaterialTheme.shapes.small, contentPadding = PaddingValues(6.dp)) { Text("Fin ahora") }
                    })
                }
                if(!closing && form.operationalCloseAllowed()){
                    FormGroup("Ubicación GPS", "Monitoreo y seguimiento de la visita", step = 3) {
                            Text("El seguimiento registra tu ubicación durante esta visita, incluso con la pantalla bloqueada. Puedes detenerlo desde la notificación.")
                            GdsButton(modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.small, onClick={val requested=mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION);if(android.os.Build.VERSION.SDK_INT>=33)requested.add(Manifest.permission.POST_NOTIFICATIONS);permissions.launch(requested.toTypedArray())}){Text("Activar / recuperar seguimiento")}
                            OutlinedButton(modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.small, onClick={context.stopService(Intent(context,TrackingService::class.java));trackingMessage="Seguimiento detenido en este teléfono."}){Text("Detener seguimiento")}
                    }
                    if(trackingMessage.isNotBlank())Text(trackingMessage)
                }
                FormGroup("Personal asignado", "${form.visitas.size} visitas · Entrega ${form.fecha_limite_entrega ?: "sin límite"}", step = 4) {
                    FieldPair({ DetailLine("Técnicos en sitio", form.tecnicos.orEmpty()) },
                        { DetailLine("Proyectista", form.proyectista.orEmpty()) })
                    Text("Límite de entrega: ${form.fecha_limite_entrega ?: "Sin límite"}")
                    form.visitas.forEach { visit ->
                        Panel {
                            Text("Visita #${visit["id"]}",fontWeight=FontWeight.Bold)
                            listOf("fecha" to "Fecha prevista","hora_inicio" to "Inicio previsto","hora_fin" to "Fin previsto","personal" to "Personal","colaboradores_externos" to "Colaboradores","fecha_salida_oficina" to "Fecha de salida","hora_salida_oficina" to "Salida de oficina","estado_documentacion" to "Estado").forEach{(k,label)->val v=visit[k];if(v!=null&&!v.isJsonNull) Text("$label: ${v.asString}")}
                                if(visit["estado_documentacion"]?.asString=="finalizada")visit["id"]?.asLong?.let{ id ->
                                    VisitDocument09(report.id,id)
                                    TechnicianWord10(report.id,id)
                                    if(onHistorical!=null && id!=form.visit_id) OutlinedButton(onClick={onHistorical(id)},enabled=vm.online&&!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Abrir informe de visita #$id")}
                                }
                        }
                    }
                }
                if(closing) Text("Cierre pendiente de confirmación. Consulta Cola.")
                else if(form.operationalCloseAllowed()){
                    var confirmClose by remember(form.id){mutableStateOf(false)}
                    val ready=form.operationalCloseAllowed() && !vm.busy && !stale && vm.pending.none{it.reportId==report.id} && queued?.problem.isNullOrBlank() && OfflineClose082.validTimes(date,start,end)
                    OutlinedButton(modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.small, onClick={confirmClose=true},enabled=ready){Text("Registrar regreso y finalizar visita")}
                    if(!ready) Text("Para finalizar: registra horarios válidos y resuelve cualquier conflicto anterior. Los cambios y evidencias pendientes se conservarán.",style=MaterialTheme.typography.bodySmall)
                    if(!vm.online) Text("Sin conexión: el regreso se guardará en la cola hasta que Django lo confirme.")
                    if(confirmClose) AlertDialog(onDismissRequest={confirmClose=false},title={Text("¿Registrar regreso a oficina?")},text={Text("Se guardarán los cambios locales y el regreso a oficina. Se detendrá el seguimiento y Django confirmará el cierre al sincronizar. Las evidencias permanecerán en cola.")},confirmButton={TextButton(enabled=ready,onClick={confirmClose=false;vm.finishVisit(report,form,if(changed && queued==null) ServiceCapture(draftId,form.base_version,requireNotNull(form.visit_id),fields.toMap(),materials,date,start,end) else null)}){Text("Finalizar visita")}},dismissButton={TextButton(onClick={confirmClose=false}){Text("Cancelar")}})
                }
            }
            if (page == 1) {
                val mode = fields["tipo_servicio"]
                FormGroup("Tipo de servicio y descripción", mode, initiallyOpen = true, step = 5) {
                    ServiceMode(mode, editable) { fields["tipo_servicio"] = it }
                    val scheduled = mode == "Programado"
                    val fault = mode == "Falla"
                    if (!fault) Field("inst_descripcion")
                    if (!scheduled) {
                        Field("falla_comun")
                        Field("falla_otro")
                        Field("solucion")
                    }
                    FieldPair({ Field("cotizacion_numero") }, { Field("inst_especificacion") })
                    val other = when {
                        scheduled -> listOf("falla_comun", "falla_otro", "solucion")
                        fault -> listOf("inst_descripcion")
                        else -> emptyList()
                    }
                    val detail = other.firstNotNullOfOrNull { fields[it]?.takeIf(String::isNotBlank) }
                    FormGroup("Otros datos del servicio", detail ?: mode) {
                        Field("tipo_servicio")
                        other.forEach { Field(it) }
                    }
                }
                FormGroup("Materiales e insumos", "${materials.size} registrados", step = 6) {
                    materials.forEachIndexed { index, material ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AdminTag("× ${material.cantidad}", Sky)
                            Text(material.nombre, Modifier.weight(1f))
                            TextButton(onClick = { materials = materials.filterIndexed { i, _ -> i != index } },
                                enabled = editable) { Text("Quitar") }
                        }
                        HorizontalDivider()
                    }
                    FieldPair({
                        ReportInput("Material", materialName, editable) { materialName = it }
                    }, {
                        ReportInput("Cantidad", qty, editable) { qty = it }
                    })
                    OutlinedButton(modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), shape = MaterialTheme.shapes.small, onClick={materials=materials+ServiceMaterial(materialName.trim(),qty.toInt());materialName="";qty="1"},enabled=editable&&materialName.isNotBlank()&&materialName.length<=255&&(qty.toIntOrNull()?:0) in 1..1000000&&materials.size<200){Text("Agregar material")}
                    Field("materiales_extras")
                }
            }
            EvidenceEditor(vm, report, form, editable, visible = page == 2) {
                FormGroup("Validación y notas", fields["validado_por"]) {
                    FieldPair({ Field("validado_por") }, { Field("validado_ref") })
                    Field("notas")
                    Text("Guardar formulario envía los datos a la cola. La firma se guarda por separado.",
                        style = MaterialTheme.typography.bodySmall, color = AdminMuted)
                    if (!typing) SaveForm()
                    if (draftMessage.isNotBlank()) Text(draftMessage, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (page != 2) {
                if (shortScreen && draftMessage.isNotBlank()) Text(draftMessage, style = MaterialTheme.typography.bodySmall)
                if (shortScreen && !saveBesideTabs && showSave) SaveForm()
                Text("El borrador se conserva automáticamente. Se enviará al sincronizar fuera del editor o en segundo plano si es válido. Puedes guardarlo ahora.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!shortScreen && showSave) {
            if (draftMessage.isNotBlank()) Text(draftMessage, style = MaterialTheme.typography.bodySmall)
            SaveForm()
        }
    }
}
