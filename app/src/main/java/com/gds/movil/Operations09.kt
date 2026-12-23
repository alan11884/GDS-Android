package com.gds.movil

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.google.gson.JsonObject
import java.util.UUID

data class OpChoice09(val value:String,val label:String)
data class OpField09(val key:String,val label:String,val value:String,val options:List<OpChoice09>,val required:Boolean,val multiple:Boolean=false)
data class OpAction09(val key:String,val label:String,val fields:List<OpField09>)
data class OpMenu09(val version:String,val actions:List<OpAction09>)
data class OpRequest09(val action:String,val version:String,val event_id:String,val fields:Map<String,String>)
data class OpReceipt09(val status:String,val id:Long)
internal val LocalOperationsVm = staticCompositionLocalOf<GdsViewModel?> { null }

// Existing screens retain their layouts. This button adds a contextual action dialog.
@Composable
internal fun Operations09(module:String,id:Long,label:String="Gestionar registro") {
    val vm=LocalOperationsVm.current ?: return
    val role=vm.user?.role ?: return
    val allowed=when(module){
        "reportes" -> role=="admin" || (id!=0L && role in listOf("admin_ventas","cotizadores"))
        "levantamientos" -> role in listOf("admin","admin_ventas","proyectistas","proyectista","soporte_tecnico")
        "cotizaciones" -> role in listOf("admin","proyectistas","proyectista")
        "notificaciones" -> true
        "usuarios" -> role=="admin"
        "fotograficos", "memorias" -> role in listOf("admin","proyectistas","proyectista")
        else -> false
    }
    if(!allowed)return
    if(role=="admin" && id>0L){
        if(module in listOf("reportes","levantamientos","fotograficos","memorias"))AdminWord11(module,id)
        if(module=="reportes")AdminExpenses11(id)
    }
    val localSurvey121=module=="levantamientos" && role in listOf("proyectistas","proyectista")
    val owner121="${vm.server}#${vm.user?.id}"
    val context121=androidx.compose.ui.platform.LocalContext.current
    val store121=remember(context121){SurveyLocal121(context121)}
    var draftSlot by remember(module,id,owner121) { mutableStateOf("") }
    var draftVersion121 by remember(module,id,owner121){mutableStateOf("")}
    var photos by remember(module,id,owner121) { mutableStateOf(emptyList<DraftPhoto>()) }
    var createdId by remember(module,id,owner121) { mutableStateOf<Long?>(null) }
    var recovered121 by remember(module,id,owner121){mutableStateOf(false)}
    var draftError121 by remember(module,id,owner121){mutableStateOf(false)}
    var opened by remember(module,id,owner121){mutableStateOf(false)}
    var menu by remember(module,id,owner121){mutableStateOf<OpMenu09?>(null)}
    var selected by remember(module,id,owner121){mutableStateOf<OpAction09?>(null)}
    var error by remember(module,id,owner121){mutableStateOf("")}
    var loading by remember(module,id,owner121){mutableStateOf(false)}
    var fields by remember(module,id,owner121){mutableStateOf<Map<String,String>>(emptyMap())}
    var event by remember(module,id,owner121){mutableStateOf("")}
    var attempted by remember(module,id,owner121){mutableStateOf(false)}
    var pendingUserPhoto by remember(module,id,owner121){mutableStateOf<android.graphics.Bitmap?>(null)}
    fun isSurvey121(option:OpAction09?)=localSurvey121&&option!=null&&option.key in listOf("p12_create","p12_edit")
    fun save121(option:OpAction09, next:Map<String,String>, sent:Boolean, images:List<DraftPhoto> = photos):Boolean{
        if(!isSurvey121(option))return true
        return try{
            val original=option.fields.associate{it.key to it.value}
            if(sent||images.isNotEmpty()||next!=original||draftVersion121!=menu?.version)
                store121.save(owner121,id,option.key,SurveyDraft121(draftVersion121,event,next,sent,images,createdId), draftSlot)
            else if(store121.draft(owner121,id,option.key,draftSlot)!=null)
                store121.clear(owner121,id,option.key,draftSlot)
            if(draftError121)error=""
            draftError121=false
            true
        }catch(e:Exception){
            draftError121=true
            error="No se pudo guardar el borrador cifrado. Conserva esta pantalla y vuelve a intentar."
            false
        }
    }
    fun load(){
        opened=true;menu=null;selected=null;error="";loading=true;attempted=false;draftError121=false
        if(localSurvey121&&!vm.online){
            menu=store121.cached(owner121,id);loading=false
            if(menu==null)error="Descarga primero el formulario con conexión."
            return
        }
        vm.loadOperations09(module,id){result->
            loading=false
            result.fold({m->
                menu=m
                if(localSurvey121)runCatching{store121.cache(owner121,id,m)}
            },{e->
                error=e.message.orEmpty()
                if(localSurvey121&&!vm.online)menu=store121.cached(owner121,id)
            })
        }
    }
    fun select121(option:OpAction09, resumeSlot: String? = null){
        error="";draftError121=false
        val newSurvey = isSurvey121(option) && id == 0L && option.key == "p12_create"
        draftSlot = if (newSurvey) SurveySlots.open(resumeSlot) else ""
        val previous=if(isSurvey121(option) && (!newSurvey || resumeSlot != null))try{
            store121.draft(owner121,id,option.key,draftSlot).also { if (newSurvey) requireNotNull(it) }
        }catch(e:Exception){
            error="No se pudo leer el borrador cifrado. No se sobrescribirá.";draftError121=true;return
        }else null
        photos = previous?.photos.orEmpty()
        createdId = previous?.serverId
        recovered121=previous!=null
        selected=option
        fields=previous?.fields?:option.fields.associate{it.key to it.value}
        event=previous?.event?:UUID.randomUUID().toString()
        draftVersion121=previous?.version?:menu?.version.orEmpty()
        attempted=previous?.attempted?:false
    }
    val available = (vm.online || (localSurvey121 && store121.cached(owner121,id)?.actions?.isNotEmpty()==true)) && !vm.busy
    if (localSurvey121) {
        SurveyAction(when {
            !vm.online && available -> "Abrir formulario sin conexión"
            id == 0L -> "Nuevo Site Survey"
            else -> "Editar y gestionar levantamiento"
        }, available) { load() }
    } else OutlinedButton(onClick={load()},enabled=available,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MaterialTheme.shapes.small){Text(label)}
    if (!opened) return
    val action = selected
    val survey121=isSurvey121(action)
    val creating = survey121 && id == 0L && action?.key == "p12_create"
    val conflict121=survey121&&createdId==null&&draftVersion121!=menu?.version
    val serverRequired = setOf("titulo_proyecto", "cliente_nombre", "fecha")
    val hasServerRequired = action != null && action.fields.all {
        (!it.required && !(creating && it.key in serverRequired)) || !fields[it.key].isNullOrBlank()
    }
    val canSubmit = action != null && !loading && !vm.busy && vm.online &&
        (createdId != null || hasServerRequired) &&
        (!survey121||(!draftError121&&(!conflict121||attempted)))
    fun submit(asDraft: Boolean = false) {
        if (action == null || !canSubmit) return
        val command=OpRequest09(action.key,if(survey121)draftVersion121 else requireNotNull(menu).version,event,fields)
        if(survey121&&!save121(action,fields,true))return
        attempted=true;loading=true;error=""
        val done: (Result<OpReceipt09>) -> Unit = { result ->
            loading=false
            result.fold({
                if(module=="usuarios" && action.key=="a11_user_create" && pendingUserPhoto!=null && it.id>0L){
                    runCatching {
                        val b64 = encodeUserAvatarForUpload(requireNotNull(pendingUserPhoto))
                        vm.uploadUserPhoto(it.id, b64, remove = false) {}
                    }
                    pendingUserPhoto = null
                }
                if(survey121)try{store121.clear(owner121,id,action.key,draftSlot)}catch(e:Exception){
                    error="Django confirmó la operación, pero no se pudo borrar el borrador. Reintenta la misma solicitud."
                    return@fold
                }
                if (module == "reportes" && action.key == "crear" && vm.user?.role == "admin") {
                    val folio = if (it.id > 0) " #${it.id}" else ""
                    android.widget.Toast.makeText(context121, "Servicio$folio guardado", android.widget.Toast.LENGTH_LONG).show()
                }
                if (module == "levantamientos") {
                    val folio = it.id.takeIf { number -> number > 0 }?.let { number -> " #$number" }.orEmpty()
                    val msg = if (asDraft) "Borrador$folio guardado en el servidor (visible para admin)"
                        else "Site Survey$folio guardado en el servidor"
                    android.widget.Toast.makeText(context121, msg, android.widget.Toast.LENGTH_LONG).show()
                }
                opened=false;selected=null;fields=emptyMap()
            },{failure->
                error=failure.message.orEmpty()
                if (createdId != null) {
                    error = "Levantamiento #$createdId guardado. Fotos pendientes: ${photos.size}. $error"
                } else if(error.startsWith("HTTP 400")){
                    attempted=false;event=UUID.randomUUID().toString()
                    if(survey121)save121(action,fields,false)
                }
            })
        }
        if (creating && (photos.isNotEmpty() || createdId != null)) {
            vm.createWithPhotos(owner121, store121, command, draftSlot, onCheckpoint = { saved ->
                createdId = saved.serverId
                photos = saved.photos.orEmpty()
            }, done = done)
        } else vm.executeOperations09(module, id, command, done)
    }
    if (module == "levantamientos" && action != null &&
        (id == 0L || survey121 || action.key == "a11_survey_edit")) {
        fun update121(next:Map<String,String>){
            if(loading||attempted)return
            fields=next
            if(survey121)save121(action,next,false)
        }
        fun close121(){
            if(loading)return
            if(!survey121||attempted||save121(action,fields,false))opened=false
        }
        SiteSurveyDialog(
            clients = CreationClients(vm::searchClients) { update121(fields + it) },
            schema = action.fields, values = fields, loading = loading, attempted = attempted,
            canSubmit = canSubmit, message = error,
            change = { key, value ->
                update121(if (id == 0L) fields.editCreationField(key, value) else fields + (key to value))
            },
            close = ::close121, submit = { submit() },
            saveLocal = if (creating && !attempted) ({
                if (vm.online && !vm.busy && !draftError121 && !conflict121 && hasServerRequired) {
                    submit(asDraft = true)
                } else if (save121(action, fields, false)) {
                    opened = false
                    val reason = when {
                        !vm.online -> "Sin conexión: borrador guardado solo en el teléfono"
                        !hasServerRequired -> "Completa título, cliente y fecha para enviarlo al admin. Guardado en el teléfono"
                        else -> "Borrador guardado en el teléfono"
                    }
                    android.widget.Toast.makeText(context121, reason, android.widget.Toast.LENGTH_LONG).show()
                }
            }) else null,
            hasChanges = photos.isNotEmpty() || fields != action.fields.associate { it.key to it.value },
            title121=if(id==0L)"Nuevo Site Survey" else "Editar Site Survey #$id",
            surveyId121=id, local121=survey121, online121=vm.online,
            conflict121=conflict121, draftError121=draftError121, recovered121=recovered121,
            evidence = if (creating) SurveyEvidenceDraft(
                photos, createdId,
                add = { bytes, description ->
                    check(!loading && !attempted)
                    val photo = DraftPhoto(UUID.randomUUID().toString(), description)
                    try {
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            store121.writePhoto(owner121, photo, bytes)
                        }
                        val next = photos + photo
                        check(save121(action, fields, false, next)) { "No se pudo guardar la evidencia." }
                        photos = next
                    } catch (e: Exception) {
                        store121.removePhoto(owner121, photo)
                        throw e
                    }
                },
                remove = { photo ->
                    val next = photos - photo
                    if (!loading && (!attempted || createdId != null)) {
                        if (createdId != null && next.isEmpty()) {
                            try {
                                store121.clear(owner121, id, action.key, draftSlot)
                                store121.removePhoto(owner121, photo)
                                opened = false
                                selected = null
                                photos = emptyList()
                                fields = emptyMap()
                                vm.sync()
                            } catch (e: Exception) {
                                error = "No se pudo retirar la copia local. Inténtalo nuevamente."
                            }
                        } else if (save121(action, fields, attempted, next)) {
                            photos = next
                            store121.removePhoto(owner121, photo)
                            if (createdId != null) error = "Levantamiento #$createdId guardado. Fotos pendientes: ${next.size}."
                        }
                    }
                },
                read = { store121.readPhoto(owner121, it) }
            ) else null,
            onAi121={suggestions->
                val allowedKeys=action.fields.map{it.key}.toSet()
                update121(fields+suggestions.filterKeys{it in allowedKeys})
            },
            onDiscard121={
                if(survey121&&!loading&&!attempted)try{
                    store121.clear(owner121,id,action.key,draftSlot)
                    photos.forEach { store121.removePhoto(owner121, it) }
                    photos = emptyList()
                    createdId = null
                    recovered121=false
                    fields=action.fields.associate{it.key to it.value}
                    event=UUID.randomUUID().toString()
                    attempted=false;draftVersion121=menu?.version.orEmpty();draftError121=false;error=""
                }catch(e:Exception){draftError121=true;error="No se pudo descartar el borrador local."}
            }
        )
        return
    }
    if (module == "reportes" && action != null && action.key == "datos_cliente") {
        ClientLocationDialog(
            searchClients = vm::searchClients,
            reportId = id,
            schema = action.fields,
            values = fields,
            loading = loading,
            attempted = attempted,
            canSubmit = canSubmit,
            error = error,
            onChange = { updates -> if (!loading && !attempted) fields = fields + updates },
            onDismiss = { if (!loading) opened = false },
            onSubmit = { submit() }
        )
        return
    }
    if (module == "reportes" && action != null && action.key in listOf("a11_report_edit", "crear")) {
        val isCreate = action.key == "crear"
        val otherReportActions = if (isCreate) emptyList() else menu?.actions.orEmpty().filter { it.key != "a11_report_edit" }
        FullReportFormDialog(
            clients = if (vm.user?.role == "admin" || (isCreate && vm.online)) CreationClients(vm::searchClients) {
                if (!loading && !attempted) fields = fields + it
            } else null,
            reportId = if (isCreate) 0L else id,
            title = if (isCreate) "Nuevo servicio" else if (id > 0L) "Editar reporte #$id" else "Editar reporte",
            subtitle = if (isCreate) "Formulario completo y asignación de visita" else "Datos, evidencias, firma y gestión completa",
            schema = action.fields,
            values = fields,
            otherActions = otherReportActions,
            loading = loading,
            attempted = attempted,
            canSubmit = canSubmit,
            error = error,
            onChange = { key, value ->
                if (!loading && !attempted) fields = if (isCreate) fields.editCreationField(key, value) else fields + (key to value)
            },
            onSelectOtherAction = { option -> select121(option) },
            onDismiss = { if (!loading) opened = false },
            onSubmit = { submit() }
        )
        return
    }
    if (module == "usuarios" && action != null && action.key in listOf("a11_user_edit", "a11_user_create")) {
        val isCreate = action.key == "a11_user_create"
        val otherUserActions = if (isCreate) emptyList() else menu?.actions.orEmpty().filter { it.key != "a11_user_edit" }
        UserFullFormDialog(
            userId = if (isCreate) 0L else id,
            isCreate = isCreate,
            schema = action.fields,
            values = fields,
            otherActions = otherUserActions,
            loading = loading,
            attempted = attempted,
            canSubmit = canSubmit,
            error = error,
            pendingPhoto = pendingUserPhoto,
            onPendingPhotoChange = { pendingUserPhoto = it },
            onChange = { key, value -> if (!loading && !attempted) fields = fields + (key to value) },
            onSelectOtherAction = { option -> select121(option) },
            onDismiss = { if (!loading) { pendingUserPhoto = null; opened = false } },
            onSubmit = { submit() }
        )
        return
    }
    if (module == "memorias" && action != null && action.key in listOf("a11_memory_create", "a11_memory_edit", "p12_memory_create", "p12_memory_edit")) {
        val isCreate = action.key in listOf("a11_memory_create", "p12_memory_create")
        val otherMemoryActions = if (isCreate) emptyList() else menu?.actions.orEmpty().filter {
            it.key !in listOf("a11_memory_edit", "p12_memory_edit")
        }
        MemoryFullFormDialog(
            memoryId = if (isCreate) 0L else id,
            isCreate = isCreate,
            schema = action.fields,
            values = fields,
            otherActions = otherMemoryActions,
            loading = loading,
            attempted = attempted,
            canSubmit = canSubmit,
            error = error,
            onChange = { key, value -> if (!loading && !attempted) fields = fields + (key to value) },
            onSelectOtherAction = { option -> select121(option) },
            onDismiss = { if (!loading) opened = false },
            onSubmit = { submit() }
        )
        return
    }
    AlertDialog(
        onDismissRequest={if(!loading)opened=false},
        title={SectionBar(selected?.label ?: if(id==0L)label else "Acciones · #$id")},
        text={Column(Modifier.fillMaxWidth().heightIn(max=440.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
            if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
            if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
            val current=selected
            if(current==null){
                menu?.actions?.forEach { option ->
                    if (localSurvey121 && id == 0L && option.key == "p12_create") {
                        SurveyDraftChoices(store121, owner121, option.key, !loading && !vm.busy) { slot ->
                            select121(option, slot)
                        }
                    } else OutlinedButton(onClick = { select121(option) }, enabled = !loading,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        shape = MaterialTheme.shapes.small) { Text(option.label) }
                }
                if(menu?.actions?.isEmpty()==true)Text("No hay acciones disponibles para este estado y tu rol.")
            }else{
                current.fields.forEach{f->
                    val value=fields[f.key].orEmpty()
                    val caption = if (f.required) "${f.label} *" else f.label
                    if(f.multiple){
                        ReportLabel(caption)
                        val selectedIds=value.split(',').filter{it.isNotBlank()}.toSet()
                        if(f.options.isEmpty())Text("Sin personal disponible.")
                        f.options.forEach{option->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Start){Checkbox(checked=option.value in selectedIds,onCheckedChange={checked->fields=fields+(f.key to (if(checked)selectedIds+option.value else selectedIds-option.value).joinToString(","))},enabled=!loading&&!attempted);Text(option.label,Modifier.padding(top=12.dp))}}
                    }else if(f.options.isNotEmpty()){
                        var show by remember(f.key){mutableStateOf(false)}
                        ReportLabel(caption)
                        Box{OutlinedButton(onClick={show=true},enabled=!loading&&!attempted,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MaterialTheme.shapes.small){Text(f.options.firstOrNull{it.value==value}?.label ?: "Seleccionar")}
                            DropdownMenu(expanded=show,onDismissRequest={show=false}){f.options.forEach{option->DropdownMenuItem(text={Text(option.label)},onClick={fields=fields+(f.key to option.value);show=false})}}}
                    } else ReportInput(caption, value, !loading && !attempted, maxLines = if (f.key == "password") 1 else 4, singleLine = f.key == "password", transform = if (f.key == "password") androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None) {
                        fields = fields + (f.key to it)
                    }
                }
                if(attempted&&!loading)Text("Si no hubo confirmación, reintenta la misma solicitud o actualiza el registro antes de crear otra.",style=MaterialTheme.typography.bodySmall)
            }
        }},
        confirmButton={if(action!=null)TextButton(enabled=canSubmit,onClick={ submit() }){Text(if(attempted)"Reintentar" else "Confirmar")}},
        dismissButton={TextButton(enabled=!loading,onClick={opened=false}){Text("Cerrar")}}
    )
}

@Composable
internal fun ModuleActions09(row:ModuleRow){
    Operations09(row.module,row.id,if(row.module=="notificaciones")"Gestionar lectura" else "Acciones")
    if(row.module=="levantamientos")QuoteUpload09(row)
    if(row.module=="cotizaciones")QuoteDownload09(row.id)
    if(row.module=="levantamientos")SurveyDetails10(row.id)
    if(LocalOperationsVm.current?.user?.role in listOf("proyectistas","proyectista")){
        if(row.module=="levantamientos")ProjectAttachments12(row.id)
        if(row.module in listOf("levantamientos","memorias","fotograficos"))AdminWord11(row.module,row.id)
        if(row.module=="visitas"){val v=com.google.gson.JsonParser.parseString(row.payload).asJsonObject;val report=v.get("reporte_id")?.takeUnless{it.isJsonNull}?.asLong;if(report!=null&&v.get("estado_documentacion")?.asString=="finalizada")AdminWord11("reportes",report,row.id)}
    }
    if(row.module=="fotograficos")TechnicianWord10(row.id)
}

// A bounded recent route, requested only when an authorized user opens the report.
@Composable
internal fun Monitor09(report:CachedReport){
    val vm=LocalOperationsVm.current ?: return
    if(vm.user?.role !in listOf("admin","admin_ventas","soporte_tecnico"))return
    val mapContext11=androidx.compose.ui.platform.LocalContext.current
    var opened by remember(report.id){mutableStateOf(false)}
    var data by remember(report.id){mutableStateOf<JsonObject?>(null)}
    var error by remember(report.id){mutableStateOf("")}
    var loading by remember(report.id){mutableStateOf(false)}
    fun refresh(){loading=true;error="";vm.loadMonitor09(report.id){result->loading=false;result.fold({data=it},{error=it.message.orEmpty()})}}
    OutlinedButton(onClick={opened=true;refresh()},enabled=vm.online&&!vm.busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MaterialTheme.shapes.small){Text("Consultar monitoreo y visitas")}
    LaunchedEffect(opened,report.id,vm.online){
        if(opened && vm.online)while(true){kotlinx.coroutines.delay(15_000);if(!vm.busy&&!loading)refresh()}
    }
    if(opened)AlertDialog(onDismissRequest={opened=false},title={SectionBar("Monitoreo · #${report.id}")},text={Column(Modifier.fillMaxWidth().heightIn(max=440.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        data?.let{d->
            fun value(o:JsonObject,k:String)=o.get(k)?.takeUnless{it.isJsonNull}?.asString.orEmpty()
            SectionBar("Datos de servicio", 1)
            DetailLine("Estado",adminLabel(value(d,"status")))
            DetailLine("Última actividad",value(d,"last_activity"))
            DetailLine("Personal",value(d,"personnel"))
            DetailLine("Entrega",value(d,"deadline"))
            SectionBar("Ubicación y recorrido", 2)
            val points=d.getAsJsonArray("points")
            if(points!=null&&points.size()>0){
                val p=points[points.size()-1].asJsonObject
                DetailLine("Última ubicación",value(p,"lat")+", "+value(p,"lng"))
                DetailLine("Captura",value(p,"captured_at").ifBlank{value(p,"created_at")})
                if(vm.user?.role=="admin")OutlinedButton(onClick={
                    val lat=value(p,"lat").toDoubleOrNull();val lng=value(p,"lng").toDoubleOrNull()
                    if(lat!=null&&lng!=null&&lat in -90.0..90.0&&lng in -180.0..180.0){
                        val intent=android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse("geo:$lat,$lng?q=$lat,$lng"))
                        try{mapContext11.startActivity(intent)}catch(e:android.content.ActivityNotFoundException){error="No hay una aplicación de mapas instalada."}
                    }
                },modifier=Modifier.fillMaxWidth()){Text("Abrir última ubicación en mapas")}
                DetailLine("Puntos recientes",points.size().toString())
                val coords=points.toList().mapNotNull{el->runCatching{val o=el.asJsonObject;Pair(o.get("lat").asDouble,o.get("lng").asDouble)}.getOrNull()}
                RoutePreview09(coords)
            }else Text("Sin coordenadas registradas.")
            SectionBar("Visitas", 3)
            d.getAsJsonArray("visits")?.toList()?.forEach{el->val v=el.asJsonObject;HorizontalDivider();Text("Visita #${value(v,"id")}");listOf("fecha" to "Fecha prevista","personal" to "Personal","hora_salida_oficina" to "Salida","hora_regreso_oficina" to "Regreso","estado_documentacion" to "Estado").forEach{(k,l)->DetailLine(l,value(v,k))};if(value(v,"hora_salida_oficina").isNotBlank())value(v,"id").toLongOrNull()?.let{VisitDocument09(report.id,it);if(value(v,"estado_documentacion")=="finalizada")AdminWord11("reportes",report.id,it)}}
        }
    }},confirmButton={TextButton(onClick={refresh()},enabled=vm.online&&!vm.busy&&!loading){Text("Actualizar")}},dismissButton={TextButton(onClick={opened=false}){Text("Cerrar")}})
}

@Composable
private fun RoutePreview09(points:List<Pair<Double,Double>>){
    if(points.isEmpty())return
    val color=MaterialTheme.colorScheme.primary
    val surface=MaterialTheme.colorScheme.surfaceVariant
    Text("Últimos puntos GPS del servicio (sin mapa base ni conexión entre visitas)",style=MaterialTheme.typography.bodySmall)
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(180.dp)){
        drawRect(surface)
        val minLat=points.minOf{it.first};val maxLat=points.maxOf{it.first};val minLng=points.minOf{it.second};val maxLng=points.maxOf{it.second}
        val latSpan=(maxLat-minLat).coerceAtLeast(0.00001);val lngSpan=(maxLng-minLng).coerceAtLeast(0.00001)
        val pad=12.dp.toPx();val w=(size.width-2*pad).coerceAtLeast(1f);val h=(size.height-2*pad).coerceAtLeast(1f)
        val scale=minOf(w/lngSpan,h/latSpan)
        fun pos(p:Pair<Double,Double>)=androidx.compose.ui.geometry.Offset((size.width/2+(p.second-(minLng+maxLng)/2)*scale).toFloat(),(size.height/2-(p.first-(minLat+maxLat)/2)*scale).toFloat())
        points.forEach{p->drawCircle(color,2.dp.toPx(),pos(p))}
        drawCircle(color,5.dp.toPx(),pos(points.last()))
    }
}
