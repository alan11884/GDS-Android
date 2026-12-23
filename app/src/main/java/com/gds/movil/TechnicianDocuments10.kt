package com.gds.movil

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.gson.JsonObject
import java.util.UUID

private val surveyFields10 = listOf(
    OpField09("titulo_proyecto", "Título del proyecto", "", emptyList(), true),
    OpField09("cliente_nombre", "Nombre del cliente", "", emptyList(), true),
    OpField09("cliente_direccion", "Dirección", "", emptyList(), false),
    OpField09("cliente_telefono", "Teléfono", "", emptyList(), false),
    OpField09("cliente_contacto", "Contacto", "", emptyList(), false),
    OpField09("ciudad", "Ciudad", "", emptyList(), false),
    OpField09("fecha", "Fecha", "", emptyList(), true),
    OpField09("hora_inicio", "Hora inicio", "", emptyList(), false),
    OpField09("hora_fin", "Hora fin", "", emptyList(), false),
    OpField09("descripcion", "Descripción técnica del levantamiento", "", emptyList(), true),
    OpField09("materiales_sugeridos", "Materiales sugeridos", "", emptyList(), false),
    OpField09("servicios_propuestos", "Servicios propuestos", "", emptyList(), false)
)
private fun surveyLimit10(key: String) = when (key) {
    "fecha" -> 10
    "hora_inicio", "hora_fin" -> 5
    "cliente_direccion", "materiales_sugeridos", "servicios_propuestos" -> 1000
    "descripcion" -> 2000
    else -> 255
}

@Composable internal fun CreateSurvey10(){
    val vm=LocalOperationsVm.current ?: return
    if(vm.user?.role !in listOf("tecnico","tecnicos"))return
    val context = androidx.compose.ui.platform.LocalContext.current
    val owner = "${vm.server}#${vm.user?.id}"
    val store = remember(context) { SurveyLocal121(context) }
    val action = "tech_create"
    var choosing by remember(owner) { mutableStateOf(false) }
    var opened by remember(owner) { mutableStateOf(false) }
    var fields by remember(owner) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var defaults by remember(owner) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var event by remember(owner) { mutableStateOf("") }
    var slot by remember(owner) { mutableStateOf("") }
    var attempted by remember(owner) { mutableStateOf(false) }
    var loading by remember(owner) { mutableStateOf(false) }
    var message by remember(owner) { mutableStateOf("") }

    fun persist(sent: Boolean): Boolean = try {
        store.save(owner, 0L, action, SurveyDraft121("", event, fields, sent), slot)
        true
    } catch (e: Exception) {
        message = "No se pudo guardar el borrador. Reintenta antes de salir."
        false
    }

    GdsButton(onClick = { message = ""; choosing = true }, enabled = !vm.busy) { Text("Nuevo Site Survey") }
    if (message.isNotBlank() && !opened && !choosing) Text(message, style = MaterialTheme.typography.bodySmall)
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { SectionBar("Nuevo Site Survey") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (message.isNotBlank()) Text(message, color = Gold)
                SurveyDraftChoices(store, owner, action, !vm.busy) { key ->
                    try {
                        val previous = key?.let { requireNotNull(store.draft(owner, 0L, action, it)) }
                        defaults = mapOf("fecha" to java.time.LocalDate.now().toString())
                        slot = SurveySlots.open(key)
                        fields = previous?.fields ?: defaults
                        event = previous?.event ?: UUID.randomUUID().toString()
                        attempted = previous?.attempted ?: false
                        message = ""
                        choosing = false
                        opened = true
                    } catch (e: Exception) {
                        message = "No se pudo recuperar el borrador."
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { choosing = false }) { Text("Cerrar") } }
    )
    if (opened) SiteSurveyDialog(
        clients = CreationClients(vm::searchClients) { selected ->
            if (!loading && !attempted) fields = fields + selected.mapValues { (key, value) -> value.take(surveyLimit10(key)) }
        },
        schema = surveyFields10, values = fields, loading = loading, attempted = attempted,
        canSubmit = !loading && !vm.busy && vm.online &&
            surveyFields10.all { !it.required || !fields[it.key].isNullOrBlank() },
        message = message, draft = true, title121 = "Nuevo Site Survey", online121 = vm.online,
        change = { key, value -> fields = fields.editCreationField(key, value.take(surveyLimit10(key))) },
        close = { opened = false },
        hasChanges = fields != defaults,
        saveLocal = if (attempted) null else ({
            if (persist(false)) {
                message = "Borrador guardado en el teléfono."
                opened = false
            }
        }),
        submit = {
            if (persist(true)) {
                loading = true
                attempted = true
                message = ""
                vm.createSurvey10(fields + ("event_id" to event)) { result ->
                    loading = false
                    result.fold({ receipt ->
                        try {
                            store.clear(owner, 0L, action, slot)
                            message = "Site Survey #${receipt.id} registrado como borrador en el servidor."
                            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                            opened = false
                            fields = emptyMap()
                        } catch (e: Exception) {
                            message = "El servidor confirmó el registro, pero no se pudo limpiar la copia local."
                        }
                    }, {
                        message = it.message.orEmpty()
                        if (message.startsWith("HTTP 400")) {
                            attempted = false
                            persist(false)
                        }
                    })
                }
            }
        }
    )
}

@Composable internal fun SurveyDetails10(id:Long){
    val vm=LocalOperationsVm.current ?: return
    if(vm.user?.role !in listOf("tecnico","tecnicos"))return
    var opened by remember(id){mutableStateOf(false)}
    var data by remember(id){mutableStateOf<JsonObject?>(null)}
    var uri by remember(id){mutableStateOf<Uri?>(null)}
    var event by remember(id){mutableStateOf("")}
    var loading by remember(id){mutableStateOf(false)}
    var message by remember(id){mutableStateOf("")}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()){u->if(u!=null){uri=u;event=UUID.randomUUID().toString();message="Imagen seleccionada."}}
    OutlinedButton(onClick={opened=true;loading=true;message="";vm.loadSurvey10(id){r->loading=false;r.fold({data=it},{message=it.message.orEmpty()})}},enabled=vm.online&&!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Consultar levantamiento")}
    if(opened)AlertDialog(onDismissRequest={if(!loading)opened=false},title={Text("Site Survey #$id")},text={Column(Modifier.fillMaxWidth().heightIn(max=460.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(message.isNotBlank())Text(message)
        data?.let{d->
            d.getAsJsonObject("fields")?.entrySet()?.forEach{(k,v)->if(!v.isJsonNull&&v.asString.isNotBlank())DetailLine(recordFieldNames[k] ?: adminLabel(k),v.asString)}
            Text(if(d.get("has_sheet")?.asBoolean==true)"Hoja de materiales registrada" else "Sin hoja de materiales")
            if(d.get("can_upload_sheet")?.asBoolean==true){
                OutlinedButton(onClick={picker.launch("image/*")},enabled=!loading&&!vm.busy&&uri==null,modifier=Modifier.fillMaxWidth()){Text("Seleccionar hoja de materiales")}
                if(uri!=null)GdsButton(onClick={loading=true;message="";vm.uploadMaterial10(id,requireNotNull(uri),event,d.get("base_version").asString){r->loading=false;r.fold({uri=null;message="Hoja guardada.";opened=false},{message=it.message.orEmpty()})}},enabled=vm.online&&!vm.busy&&!loading){Text("Enviar hoja de materiales")}
            }
        }
    }},confirmButton={TextButton(onClick={opened=false},enabled=!loading){Text("Cerrar")}})
}

@Composable internal fun TechnicianWord10(id:Long,visit:Long?=null){
    val vm=LocalOperationsVm.current ?: return
    if(vm.user?.role !in listOf("tecnico","tecnicos"))return
    var message by remember(id,visit){mutableStateOf("")}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document")){uri->if(uri!=null){vm.downloadWord10(id,visit,uri){r->message=r.fold({"Documento guardado."},{it.message.orEmpty()})}}}
    OutlinedButton(onClick={picker.launch(if(visit==null)"Fotografico_$id.docx" else "Reporte_${id}_Visita_$visit.docx")},enabled=vm.online&&!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Guardar informe Word")}
    if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
}
