package com.gds.movil

import android.app.Application
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import retrofit2.HttpException
import java.io.IOException
import javax.net.ssl.SSLException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody

class MainActivity : ComponentActivity() {
    private val gdsVm: GdsViewModel by lazy { androidx.lifecycle.ViewModelProvider(this)[GdsViewModel::class.java] }
    override fun onStart() {
        super.onStart()
        SyncGate.foreground = true
        gdsVm.updateCheck++
        if (gdsVm.user != null) gdsVm.sync()
    }
    override fun onStop() {
        SyncGate.foreground = false
        super.onStop()
        BackgroundSync.kick(applicationContext)
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        BackgroundSync.schedule(applicationContext)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val firstLaunch = savedInstanceState == null
        setContent { GdsTheme { GdsLaunch(firstLaunch) { GdsScreen(gdsVm) } } }
    }
}
class GdsViewModel(app: Application) : AndroidViewModel(app) {
    private val evidenceStore=EvidenceStore(app)
    private val closeStore=CloseStore(app)
    private val startStore10=StartStore10(app)
    var startPending10 by mutableStateOf<List<PendingStart10>>(emptyList()); private set
    var syncEpoch10 by mutableStateOf(0); private set
    internal var editingService10=false
    internal var historicalEditing10=false
    private suspend fun refreshStartOverlay10(owner:String){
        startPending10=if(session?.tokens?.user?.role in listOf("tecnico","tecnicos"))startStore10.list(owner) else emptyList()
        rows=TechnicianSync10.overlayReports(dao.list(owner),startPending10)
        moduleRows=TechnicianSync10.overlay(extra.rows(owner),startPending10)
    }
    fun retryStart10(item:PendingStart10)=runTask {
        val current=requireNotNull(session);require(current.owner()==item.owner)
        val stored=startStore10.list(current.owner()).firstOrNull{it.payload.event_id==item.payload.event_id} ?: return@runTask
        startStore10.put(stored.copy(problem=""));refreshStartOverlay10(current.owner())
        if(online)synchronize() else BackgroundSync.kick(getApplication<Application>())
    }
    private val routeDb=Room.databaseBuilder(app,RouteDb::class.java,"gds_routes.db").build()
    var closePending by mutableStateOf<List<PendingClose>>(emptyList()); private set
    fun finishVisit(report:CachedReport,form:ServiceForm,localCapture:ServiceCapture?=null)=runTask {
        val current=requireNotNull(session)
        val owner=current.owner()
        require(report.id==form.id && report.owner==owner && current.offlineAllowed() && current.tokens.user.role in listOf("tecnico","tecnicos") && form.operationalCloseAllowed())
        require(closeStore.list(owner).none{it.reportId==report.id}) { "Ya existe un cierre pendiente. Reintenta desde Cola." }
        require(extra.notes(owner).none{it.reportId==report.id}) { "Resuelve la nota pendiente antes de cerrar." }
        val visit=requireNotNull(form.visit_id)
        val existing=serviceDao.list(owner).singleOrNull{it.reportId==report.id}
        val draft=drafts.load(owner,report.id)
        val gson=com.google.gson.Gson()
        val existingCapture=existing?.let{gson.fromJson(it.payload,ServiceCapture::class.java)}
        val capture=existingCapture ?: localCapture ?: draft
        if(capture!=null) {
            require(capture.visit_id==visit && capture.base_version==form.base_version) { "La captura pertenece a otra versión o visita. Se conserva en el teléfono." }
            require(existing==null || existing.problem.isBlank()) { "Resuelve la captura rechazada antes de cerrar." }
            require(existing==null || localCapture==null) { "Ya existe una captura en cola." }
            require(draft==null || draft.copy(event_id=capture.event_id)==capture) { "El borrador y la captura no coinciden. No se perdió información." }
            require(form.editable || draft!=null || existing!=null) { "El informe no permite nuevas capturas." }
            require(OfflineClose082.validTimes(capture.fecha_real,capture.hora_inicio_real,capture.hora_fin_real)) { "Registra fecha y horarios válidos." }
        } else require(OfflineClose082.validTimes(form.fecha_real,form.hora_inicio_real,form.hora_fin_real)) { "Faltan los horarios de ejecución." }
        // Persist a snapshot before removing the draft. The same event is reused on retries.
        if(capture!=null && existing==null) {
            serviceDao.add(PendingService(owner,report.id,capture.event_id,gson.toJson(capture)))
        }
        if(draft!=null) drafts.remove(owner,report.id)
        servicePending=serviceDao.list(owner)
        val savedTimesUsable=OfflineClose082.validTimes(form.fecha_real,form.hora_inicio_real,form.hora_fin_real) &&
            (capture==null || (capture.fecha_real==form.fecha_real && capture.hora_inicio_real==form.hora_inicio_real && capture.hora_fin_real==form.hora_fin_real))
        val captured=java.time.Instant.now().toString()
        TrackingService.pauseForClose(owner,report.id,visit)
        val item=PendingClose(owner,report.id,ClosePayload(java.util.UUID.randomUUID().toString(),visit,form.base_version,captured),formEventId=capture?.event_id,savedTimesUsable=savedTimesUsable)
        closeStore.put(item);closePending=closeStore.list(owner)
        BackgroundSync.kick(getApplication<Application>())
        message="Regreso guardado localmente; pendiente de confirmación de Django."
        if(online) synchronize()
    }
    fun retryClose(item:PendingClose)=runTask {
        val current=requireNotNull(session)
        require(current.owner()==item.owner)
        val stored=closeStore.list(current.owner()).firstOrNull{it.payload.event_id==item.payload.event_id} ?: return@runTask
        closeStore.put(stored.copy(rejected=false,problem=null))
        closePending=closeStore.list(current.owner())
        if(online) synchronize() else BackgroundSync.kick(getApplication<Application>())
    }
    fun cancelClose(item:PendingClose)=runTask {
        val current=requireNotNull(session);require(current.owner()==item.owner && online && item.rejected)
        // Never silently clear a receipt after an ambiguous network failure: confirm current state first.
        synchronize()
        require(online)
        val fresh=moduleRows.firstOrNull{it.module=="service_forms"&&it.id==item.reportId}?.let{com.google.gson.Gson().fromJson(it.payload,ServiceForm::class.java)}
        require(fresh!=null && fresh.visit_id==item.payload.visit_id && fresh.operationalCloseAllowed()) { "El estado cambió. Reintenta el cierre para recuperar el recibo." }
        closeStore.remove(item);closePending=closeStore.list(current.owner());message="Solicitud local descartada. Revisa y reactiva el seguimiento si procede."
    }
    val drafts=DraftStore(app)
    var evidencePending by mutableStateOf<List<LocalEvidence>>(emptyList()); private set
    fun addEvidence(report:CachedReport,form:ServiceForm,kind:String,description:String,image:String){
        val current=requireNotNull(session)
        require(!busy && current.owner()==report.owner && form.editable && form.documentWindowOpen() && form.visit_id!=null && current.tokens.user.role in listOf("tecnico","tecnicos"))
        require(evidenceStore.list(current.owner()).size<50){"Sincroniza las evidencias pendientes antes de agregar más."}
        require(kind!="signature" || (!form.has_signature && evidenceStore.list(current.owner()).none{it.reportId==report.id && it.payload.visit_id==form.visit_id && it.payload.kind=="signature"}))
        evidenceStore.put(LocalEvidence(current.owner(),report.id,EvidencePayload(java.util.UUID.randomUUID().toString(),requireNotNull(form.visit_id),kind,description,image)))
        evidencePending=evidenceStore.list(current.owner())
        BackgroundSync.kick(getApplication<Application>())
    }
    private val serviceDao = Room.databaseBuilder(app, ServiceDb::class.java, "gds_service_queue.db").build().queue()
    var servicePending by mutableStateOf<List<PendingService>>(emptyList()); private set
    fun startService(report:CachedReport) = runTask {
        val current=session ?: return@runTask
        require(report.owner==current.owner() && current.offlineAllowed() && current.tokens.user.role in listOf("tecnico","tecnicos"))
        require(drafts.load(current.owner(),report.id)==null && serviceDao.list(current.owner()).none{it.reportId==report.id} && evidenceStore.list(current.owner()).none{it.reportId==report.id} && closeStore.list(current.owner()).none{it.reportId==report.id} && extra.notes(current.owner()).none{it.reportId==report.id}) { "Sincroniza los cambios de la visita anterior antes de iniciar otra." }
        require(startStore10.list(current.owner()).none{it.reportId==report.id || it.problem.isBlank()}){"Ya existe una salida pendiente de confirmar. Revisa Cola."}
        require(!TrackingService.hasOtherActive(current.owner(),report.id)){"Detén el seguimiento de la otra visita antes de iniciar."}
        val cached=extra.rows(current.owner()).firstOrNull{it.module=="service_forms"&&it.id==report.id} ?: error("Descarga la visita antes de salir.")
        val form=com.google.gson.Gson().fromJson(cached.payload,ServiceForm::class.java)
        if(form.offline_start_visit_id!=null){
            val item=TechnicianSync10.create(current.owner(),form)
            startStore10.put(item);refreshStartOverlay10(current.owner())
            BackgroundSync.kick(getApplication<Application>())
            message="Salida guardada localmente. Pendiente de confirmación."
            activateTracking10(current.owner(),report.id,item.payload.visit_id)
            if(online)synchronize()
            return@runTask
        }
        require(online){"Esta visita requiere conexión con Django."}
        val result=api(current.server).startService(current.bearer(),report.id)
        extra.putRows(listOf(ModuleRow(current.owner(),"service_forms",report.id,com.google.gson.Gson().toJson(result))))
        moduleRows=extra.rows(current.owner())
        result.visit_id?.takeIf{result.status=="en_progreso"}?.let{activateTracking10(current.owner(),report.id,it)}
        synchronize()
    }
    private fun activateTracking10(owner:String,report:Long,visit:Long){
        val app=getApplication<Application>()
        val granted=listOf(android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION).any{androidx.core.content.ContextCompat.checkSelfPermission(app,it)==android.content.pm.PackageManager.PERMISSION_GRANTED}
        if(!granted){message="Salida registrada. Autoriza ubicación desde Monitoreo y ubicación.";return}
        try{androidx.core.content.ContextCompat.startForegroundService(app,android.content.Intent(app,TrackingService::class.java).putExtra("owner",owner).putExtra("report",report).putExtra("visit",visit))}
        catch(e:Exception){message="Salida registrada; activa el seguimiento manualmente: ${e.localizedMessage}"}
    }
    fun queueService(form:ServiceForm, fields:Map<String,String>, materials:List<ServiceMaterial>, date:String, start:String, end:String, onQueued:()->Unit={}) = runTask {
        val current=session ?: return@runTask
        require(current.tokens.user.role in listOf("tecnico","tecnicos") && form.editable && form.documentWindowOpen() && form.visit_id!=null) { "Informe no editable o plazo de entrega vencido. Se conserva el borrador local." }
        require(closeStore.list(current.owner()).none{it.reportId==form.id} && serviceDao.list(current.owner()).none{it.reportId==form.id} && extra.notes(current.owner()).none{it.reportId==form.id}) { "Ya existe una operación pendiente para este servicio." }
        require(date.isBlank() || runCatching{java.time.LocalDate.parse(date)}.isSuccess) { "Fecha inválida (AAAA-MM-DD)." }
        require(listOf(start,end).all{it.isBlank() || runCatching{java.time.LocalTime.parse(it)}.isSuccess}) { "Hora inválida (HH:mm)." }
        require((start.isBlank() && end.isBlank()) || date.isNotBlank()) { "Indica la fecha real." }
        require(end.isBlank() || (start.isNotBlank() && java.time.LocalTime.parse(end)>=java.time.LocalTime.parse(start))) { "La hora final no puede preceder a la inicial." }
        val capture=ServiceCapture(java.util.UUID.randomUUID().toString(),form.base_version,requireNotNull(form.visit_id),fields,materials,date.ifBlank{null},start.ifBlank{null},end.ifBlank{null})
        serviceDao.add(PendingService(current.owner(),form.id,capture.event_id,com.google.gson.Gson().toJson(capture)))
        drafts.remove(current.owner(),form.id)
        servicePending=serviceDao.list(current.owner()); message="Formulario guardado localmente. Pendiente de envío."; onQueued()
        BackgroundSync.kick(getApplication<Application>())
        if(online) synchronize()
    }
    fun restoreRejected10(item:PendingService)=runTask {
        val current=requireNotNull(session);require(current.owner()==item.owner && item.problem.isNotBlank())
        require(closeStore.list(item.owner).none{it.reportId==item.reportId} && startStore10.list(item.owner).none{it.reportId==item.reportId}){"La captura está vinculada a una salida o cierre; no se puede separar."}
        val stored=serviceDao.list(item.owner).singleOrNull{it.reportId==item.reportId&&it.eventId==item.eventId} ?: error("Captura no disponible.")
        val d=com.google.gson.Gson().fromJson(stored.payload,ServiceCapture::class.java)
        require(drafts.load(item.owner,item.reportId)?.let{it==d}!=false){"Ya existe otro borrador. Consérvalo antes de recuperar la captura."}
        drafts.save(item.owner,item.reportId,d);serviceDao.remove(item.owner,item.reportId,item.eventId)
        servicePending=serviceDao.list(item.owner);message="Captura recuperada como borrador. Se conserva su versión original; no se sobrescribió Django."
    }
    fun discardService(item:PendingService) = runTask {
        val current=session ?: return@runTask
        require(item.owner==current.owner()); require(closeStore.list(current.owner()).none{it.reportId==item.reportId} && startStore10.list(current.owner()).none{it.reportId==item.reportId}) { "Revisa primero la salida o cierre pendiente; la captura está vinculada." }; serviceDao.remove(item.owner,item.reportId,item.eventId); servicePending=serviceDao.list(current.owner())
    }
    private val vault = Vault(app)
    private val dao = Room.databaseBuilder(app, LocalDb::class.java, "gds_local.db")
        .fallbackToDestructiveMigration()
        .build().reports()
    private val extra = Room.databaseBuilder(app, ExtendedDb::class.java, "gds_extended.db").build().extended()
    var moduleRows by mutableStateOf<List<ModuleRow>>(emptyList()); private set
    var pending by mutableStateOf<List<PendingNote>>(emptyList()); private set
    fun queueNote(report:CachedReport, note:String) = runTask {
        val current = session ?: return@runTask
        require(user?.role.orEmpty() in listOf("admin","tecnicos","tecnico","soporte_tecnico") && report.owner == current.owner())
        require(note.length <= 1500 && report.updatedAt != null)
        require(extra.notes(current.owner()).none { it.reportId == report.id }) { "Ya hay una nota pendiente." }
        extra.putNote(PendingNote(current.owner(),report.id,java.util.UUID.randomUUID().toString(),note,requireNotNull(report.updatedAt)))
        pending=extra.notes(current.owner()); message="Nota guardada en el dispositivo. Pendiente de envío."
        BackgroundSync.kick(getApplication<Application>())
        if(online) synchronize()
    }
    fun discardNote(note:PendingNote) = runTask {
        val current=session ?: return@runTask
        require(note.owner==current.owner())
        extra.removeNote(note.owner,note.reportId,note.eventId); pending=extra.notes(current.owner())
    }
    var server by mutableStateOf(vault.server()); private set
    var user by mutableStateOf<User?>(null); private set
    var rows by mutableStateOf<List<CachedReport>>(emptyList()); private set
    var busy by mutableStateOf(false); private set
    var online by mutableStateOf(false); private set
    var message by mutableStateOf(""); private set
    var lastSync by mutableStateOf(""); private set
    private var session: Session? = null
    var updateCheck by mutableIntStateOf(0)
    suspend fun <T> sessionRequest(call: suspend (Session) -> T): T = SyncGate.mutex.withLock {
        val current = requireNotNull(session)
        val saved = withContext(Dispatchers.IO) { vault.load() }
        if (saved != null && saved.owner() == current.owner()) session = saved
        connected09(call)
    }
    init { runTask {
        session = withContext(Dispatchers.IO) { vault.load() }
        session?.let { saved ->
            if (saved.server == server) synchronize() else clearLocal()
        }
    } }
    fun editServer(value: String) { if (!busy && user == null) server = value }
    private fun runTask(block: suspend () -> Unit) {
        if (busy) return
        busy = true; message = ""
        viewModelScope.launch {
            try {
                SyncGate.mutex.lock()
                try {
                    // A worker may have rotated the refresh token while this screen was inactive.
                    val old = session
                    if (old != null) {
                        val latest = withContext(Dispatchers.IO) { vault.load() }
                        if (latest != null && latest.owner() == old.owner()) session = latest
                    }
                    block()
                } finally { SyncGate.mutex.unlock() }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                online = false; message = when(e) {
                    is SSLException -> "No se pudo verificar el certificado HTTPS."
                    is HttpException -> when(e.code()) { 401 -> "Credenciales o sesión no válidas."; 403 -> "Acceso rechazado. Revisa HTTPS y permisos."; 429 -> "Demasiados intentos. Intenta más tarde."; else -> "El servidor respondió HTTP ${e.code()}." }
                    is IOException -> "No se pudo alcanzar Django. Revisa red, VPN y dirección."
                    else -> e.localizedMessage ?: "No se pudo completar la operación."
                }
            } finally { busy = false }
        }
    }
    fun checkServer() = runTask {
        val base = normalizeServer(server)
        online = api(base).health().status == "ok"
        message = if (online) "Django disponible." else "Servidor no disponible."
    }
    fun login(username: String, password: String) = runTask {
        require(username.isNotBlank() && password.isNotEmpty()) { "Introduce usuario y contraseña." }
        val base = normalizeServer(server)
        val tokens = api(base).login(Login(username.trim(), password))
        clearLocal()
        server = base
        withContext(Dispatchers.IO) { vault.server(base) }
        val fresh = Session(base, tokens, System.currentTimeMillis())
        persist(fresh)
        user = tokens.user; online = true
        synchronize()
    }
    private suspend fun persist(value: Session) {
        withContext(Dispatchers.IO) { vault.save(value) }
        session = value
    }
    private suspend fun clearLocal() {
        getApplication<Application>().stopService(android.content.Intent(getApplication<Application>(),TrackingService::class.java))
        session = null; user = null; rows = emptyList(); moduleRows = emptyList(); pending = emptyList(); servicePending = emptyList(); evidencePending=emptyList(); closePending=emptyList(); startPending10=emptyList(); lastSync = ""
        withContext(Dispatchers.IO) { vault.clear(); dao.clear(); extra.clearRows() }
    }
    suspend fun searchClients(field: String, query: String): List<Map<String, String>> =
        connected09 { s ->
            api(s.server).clientMatches(s.bearer(), mapOf("field" to field, "query" to query)).items
        }

    private suspend fun <T> connected09(call:suspend (Session)->T):T {
        var current=requireNotNull(session)
        return try { call(current) } catch(e:HttpException) {
            if(e.code()!=401)throw e
            val renewed=api(current.server).refresh(Refresh(current.tokens.refresh_token))
            require(renewed.user.id==current.tokens.user.id && renewed.user.role==current.tokens.user.role) { "La identidad o los permisos cambiaron. Actualiza la sesión." }
            current=current.copy(tokens=renewed,validatedAt=System.currentTimeMillis());persist(current)
            call(current)
        }
    }
    private fun <T> request09(call:suspend (Session)->T,done:(Result<T>)->Unit,refresh:Boolean=false)=runTask {
        val value=try { connected09(call) } catch(e:CancellationException){throw e} catch(e:Exception){
            if(e is IOException)online=false
            val detail=if(e is HttpException) OfflineClose082.errorText(e) else e.localizedMessage ?: "No se confirmó la operación"
            done(Result.failure(IllegalStateException(detail)));return@runTask
        }
        done(Result.success(value))
        if(refresh)synchronize()
    }
    fun createSurvey10(data:Map<String,String>,done:(Result<OpReceipt09>)->Unit)=request09({s->api(s.server).createSurvey10(s.bearer(),data).also{require(it.status=="ok")}},done,true)
    fun loadSurvey10(id:Long,done:(Result<com.google.gson.JsonObject>)->Unit)=request09({s->api(s.server).surveyDetail10(s.bearer(),id)},done)
    fun uploadMaterial10(id:Long,uri:android.net.Uri,event:String,version:String,done:(Result<OpReceipt09>)->Unit)=request09({s->
        val bytes=withContext(Dispatchers.IO){requireNotNull(getApplication<Application>().contentResolver.openInputStream(uri)).use{stream->
            val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192);while(true){val n=stream.read(buffer);if(n<0)break;require(out.size()+n<=8*1024*1024){"Imagen mayor de 8 MB."};out.write(buffer,0,n)};out.toByteArray()
        }}
        require(bytes.isNotEmpty())
        val file=okhttp3.MultipartBody.Part.createFormData("archivo","hoja_materiales",bytes.toRequestBody("application/octet-stream".toMediaType()))
        api(s.server).materialSheet10(s.bearer(),id,file,event.toRequestBody("text/plain".toMediaType()),version.toRequestBody("text/plain".toMediaType())).also{require(it.status=="ok")}
    },done,true)
    fun downloadWord10(id:Long,visit:Long?,uri:android.net.Uri,done:(Result<Unit>)->Unit)=request09({s->
        val response=if(visit==null)api(s.server).photoWord10(s.bearer(),id) else api(s.server).visitWord10(s.bearer(),id,visit)
        val bytes=response.use{body->withContext(Dispatchers.IO){val max=32*1024*1024;require(body.contentLength()<=max);body.byteStream().use{stream->val out=java.io.ByteArrayOutputStream();val b=ByteArray(8192);while(true){val n=stream.read(b);if(n<0)break;require(out.size()+n<=max){"Documento mayor de 32 MB."};out.write(b,0,n)};out.toByteArray()}}}
        require(bytes.size>=4 && bytes[0]==0x50.toByte() && bytes[1]==0x4b.toByte() && bytes[2]==3.toByte() && bytes[3]==4.toByte()){"El servidor no entregó un DOCX válido."}
        withContext(Dispatchers.IO){requireNotNull(getApplication<Application>().contentResolver.openOutputStream(uri,"wt")).use{it.write(bytes)}}
    },done)
    fun loadHistorical10(report:CachedReport,visit:Long,done:(Result<ServiceForm>)->Unit)=request09({s->
        require(s.owner()==report.owner && s.tokens.user.role in listOf("tecnico","tecnicos"))
        require(startStore10.list(s.owner()).none{it.reportId==report.id} && closeStore.list(s.owner()).none{it.reportId==report.id} && serviceDao.list(s.owner()).none{it.reportId==report.id} && extra.notes(s.owner()).none{it.reportId==report.id} && evidenceStore.list(s.owner()).none{it.reportId==report.id}){"Resuelve primero la cola del servicio."}
        require(drafts.load(s.owner(),report.id)?.let{it.visit_id==visit}!=false){"Hay un borrador de otra visita. Guárdalo primero."}
        api(s.server).historicalForm10(s.bearer(),report.id,visit).also{require(it.id==report.id && it.visit_id==visit && it.base_version.startsWith("closed:"))}.copy(can_start=false)
    },done)
    fun importParque(id: Long, selection: ParqueSelection, done: (Result<ParqueImportResult>) -> Unit) =
        request09({ s -> api(s.server).importParque(s.bearer(), id, selection) }, done)
    fun parquePreview(id: Long, cursor: String, done: (Result<ParquePage>) -> Unit) =
        request09({ s -> api(s.server).parquePreview(s.bearer(), id, cursor) }, done)
    fun adminExpenses11(id:Long,done:(Result<com.google.gson.JsonObject>)->Unit)=request09({s->api(s.server).adminExpenses11(s.bearer(),id)},done)
    fun adminWord11(module:String,id:Long,visit:Long,uri:android.net.Uri,done:(Result<Unit>)->Unit)=request09({s->
        val bytes=api(s.server).adminWord11(s.bearer(),module,id,visit).use{body->withContext(Dispatchers.IO){val max=32*1024*1024;require(body.contentLength()<=max);body.byteStream().use{stream->val out=java.io.ByteArrayOutputStream();val b=ByteArray(8192);while(true){val n=stream.read(b);if(n<0)break;require(out.size()+n<=max){"Documento mayor de 32 MB."};out.write(b,0,n)};out.toByteArray()}}}
        require(bytes.size>=4 && bytes[0]==0x50.toByte() && bytes[1]==0x4b.toByte() && bytes[2]==3.toByte() && bytes[3]==4.toByte()){"El servidor no entregó un DOCX válido."}
        withContext(Dispatchers.IO){requireNotNull(getApplication<Application>().contentResolver.openOutputStream(uri,"wt")).use{it.write(bytes)}}
    },done)
    fun surveyAi121(id:Long,mode:String,text:String,done:(Result<com.google.gson.JsonObject>)->Unit)=request09({s->api(s.server,210).surveyAi121(s.bearer(),id,mapOf("mode" to mode,"text" to text)).also{require(it.get("success").asBoolean)}},done)
    fun surveyImage121(id:Long,photo:Long,done:(Result<android.graphics.Bitmap>)->Unit)=request09({s->
        api(s.server).projectDownload12(s.bearer(),id,"photo",photo).use{body->withContext(Dispatchers.IO){require(body.contentLength()<=8*1024*1024);body.byteStream().use{decode121(readImageBytes121(it))}}}
    },done)
    fun surveyAnnotated121(id:Long,bytes:ByteArray,description:String,event:String,version:String,done:(Result<OpReceipt09>)->Unit)=
        request09({ s -> uploadAnnotated(s, id, bytes, description, event, version) }, done, true)

    private suspend fun uploadAnnotated(s: Session, id: Long, bytes: ByteArray, description: String,
                                        event: String, version: String): OpReceipt09 {
        require(bytes.size in 1..8*1024*1024)
        fun part(v:String)=v.toRequestBody("text/plain".toMediaType())
        val file=okhttp3.MultipartBody.Part.createFormData("archivo","evidencia_anotada.jpg",bytes.toRequestBody("image/jpeg".toMediaType()))
        return api(s.server).projectUpload12(s.bearer(),id,part("photo"),part(description),part(event),part(version),file).also{require(it.status=="ok")}
    }

    internal fun createWithPhotos(
        owner: String, store: SurveyLocal121, command: OpRequest09, slot: String,
        onCheckpoint: (SurveyDraft121) -> Unit, done: (Result<OpReceipt09>) -> Unit
    ) = request09({ s ->
        require(command.action == "p12_create" && owner == "$server#${s.tokens.user.id}" &&
            s.tokens.user.role in listOf("proyectista", "proyectistas"))
        val draft = requireNotNull(store.draft(owner, 0L, command.action, slot))
        require(draft.attempted && draft.event == command.event_id)
        val client = api(s.server)
        sendSurveyPhotos(draft,
            create = {
                client.execute09(s.bearer(), "levantamientos", 0L, command)
                    .also { require(it.status == "ok" && it.id > 0) }.id
            },
            send = { id, photo ->
                val info = client.projectAttachments12(s.bearer(), id)
                check(info.get("editable").asBoolean) { "El levantamiento ya no permite adjuntar evidencias." }
                val bytes = withContext(Dispatchers.IO) { store.readPhoto(owner, photo) }
                uploadAnnotated(s, id, bytes, photo.description, photo.event, info.get("version").asString)
            },
            checkpoint = { next ->
                store.save(owner, 0L, command.action, next, slot)
                onCheckpoint(next)
            },
            remove = { store.removePhoto(owner, it) }
        )
    }, done, true)
    fun projectAttachments12(id:Long,done:(Result<com.google.gson.JsonObject>)->Unit)=request09({s->api(s.server).projectAttachments12(s.bearer(),id)},done)
    fun projectUpload12(id:Long,uri:android.net.Uri,kind:String,description:String,event:String,version:String,done:(Result<OpReceipt09>)->Unit)=request09({s->
        val bytes=withContext(Dispatchers.IO){requireNotNull(getApplication<Application>().contentResolver.openInputStream(uri)).use{stream->val out=java.io.ByteArrayOutputStream();val b=ByteArray(8192);while(true){val n=stream.read(b);if(n<0)break;require(out.size()+n<=8*1024*1024){"Archivo mayor de 8 MB."};out.write(b,0,n)};out.toByteArray()}}
        fun part(v:String)=v.toRequestBody("text/plain".toMediaType())
        val file=okhttp3.MultipartBody.Part.createFormData("archivo","adjunto",bytes.toRequestBody("application/octet-stream".toMediaType()))
        api(s.server).projectUpload12(s.bearer(),id,part(kind),part(description),part(event),part(version),file).also{require(it.status=="ok")}
    },done,true)
    fun projectDownload12(id:Long,kind:String,attachment:Long,uri:android.net.Uri,done:(Result<Unit>)->Unit)=request09({s->
        val bytes=api(s.server).projectDownload12(s.bearer(),id,kind,attachment).use{body->withContext(Dispatchers.IO){val max=32*1024*1024;require(body.contentLength()<=max);body.byteStream().use{stream->val out=java.io.ByteArrayOutputStream();val b=ByteArray(8192);while(true){val n=stream.read(b);if(n<0)break;require(out.size()+n<=max);out.write(b,0,n)};out.toByteArray()}}}
        withContext(Dispatchers.IO){requireNotNull(getApplication<Application>().contentResolver.openOutputStream(uri,"wt")).use{it.write(bytes)}}
    },done)
    fun loadOperations09(module:String,id:Long,done:(Result<OpMenu09>)->Unit)=request09({s->api(s.server).operations09(s.bearer(),module,id)},done)
    fun executeOperations09(module:String,id:Long,command:OpRequest09,done:(Result<OpReceipt09>)->Unit)=request09({s->api(s.server).execute09(s.bearer(),module,id,command).also{require(it.status=="ok")}},done,true)
    val userPhotoCache = mutableStateMapOf<Long, android.graphics.Bitmap?>()
    fun loadUserPhoto(userId:Long, force:Boolean=false, done:(android.graphics.Bitmap?)->Unit={}) {
        if (!force && userPhotoCache.containsKey(userId)) { done(userPhotoCache[userId]); return }
        request09({ s ->
            val bytes = api(s.server).userPhoto(s.bearer(), userId).use { body ->
                withContext(Dispatchers.IO) {
                    val max = 2 * 1024 * 1024
                    require(body.contentLength() <= max)
                    body.bytes()
                }
            }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }, { res ->
            val bmp = res.getOrNull()
            if (bmp != null) userPhotoCache[userId] = bmp
            done(bmp)
        })
    }
    fun uploadUserPhoto(userId:Long, imageBase64:String?, remove:Boolean=false, done:(Result<UserPhotoReceipt>)->Unit) = request09({ s ->
        api(s.server).uploadUserPhoto(s.bearer(), userId, UserPhotoPayload(image = imageBase64, remove = remove)).also {
            require(it.status == "ok")
        }
    }, { res ->
        if (res.isSuccess) {
            if (remove) userPhotoCache.remove(userId) else loadUserPhoto(userId, force = true)
        }
        done(res)
    }, refresh = true)
    fun uploadMemoryPhoto(memoryId:Long, imageBase64:String, description:String, section:String, done:(Result<MemoryPhotoReceipt>)->Unit) = request09({ s ->
        api(s.server).uploadMemoryPhoto(s.bearer(), memoryId, MemoryPhotoPayload(imageBase64, description, section)).also {
            require(it.status == "ok")
        }
    }, done, refresh = true)
    fun memoryAi(memoryId:Long, input:Map<String,String>, done:(Result<com.google.gson.JsonObject>)->Unit) = request09({ s ->
        api(s.server).memoryAi(s.bearer(), memoryId, input)
    }, done)
    fun uploadAdminEvidence(reportId:Long,kind:String,description:String,image:String,done:(Result<EvidenceReceipt>)->Unit)=request09({s->
        val payload=EvidencePayload(java.util.UUID.randomUUID().toString(),0L,kind,description,image)
        api(s.server).uploadEvidence(s.bearer(),reportId,payload).also{require(it.status=="ok")}
    },done,true)
    fun loadMonitor09(id:Long,done:(Result<com.google.gson.JsonObject>)->Unit)=request09({s->api(s.server).monitor09(s.bearer(),id)},done)
    fun loadLiveMonitorList(done:(Result<com.google.gson.JsonObject>)->Unit)=request09({s->api(s.server).monitorList(s.bearer())},done)
    val reportPhotoCache = mutableStateMapOf<String, android.graphics.Bitmap?>()
    fun loadReportPhoto(reportId:Long, photoId:Long, force:Boolean=false, done:(android.graphics.Bitmap?)->Unit={}) {
        val key = "$reportId:$photoId"
        if (!force && reportPhotoCache.containsKey(key)) { done(reportPhotoCache[key]); return }
        request09({ s ->
            val bytes = api(s.server).reportPhoto(s.bearer(), reportId, photoId).use { body ->
                withContext(Dispatchers.IO) {
                    val max = 4 * 1024 * 1024
                    require(body.contentLength() <= max)
                    body.bytes()
                }
            }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }, { res ->
            val bmp = res.getOrNull()
            if (bmp != null) reportPhotoCache[key] = bmp
            done(bmp)
        })
    }
    fun uploadQuote09(id:Long,uri:android.net.Uri,event:String,comment:String,done:(Result<OpReceipt09>)->Unit)=request09({s->
        val resolver=getApplication<Application>().contentResolver
        val file=withContext(Dispatchers.IO){
            val name=resolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{c->if(c.moveToFirst())c.getString(0) else null} ?: "cotizacion.pdf"
            require(name.endsWith(".pdf",ignoreCase=true)){"Selecciona un PDF."}
            val max=10*1024*1024
            val bytes=requireNotNull(resolver.openInputStream(uri)).use{stream->val buffer=ByteArray(8192);val out=java.io.ByteArrayOutputStream();while(true){val n=stream.read(buffer);if(n<0)break;require(out.size()+n<=max){"PDF superior a 10 MB."};out.write(buffer,0,n)};out.toByteArray()}
            require(bytes.size>=5 && String(bytes,0,5,Charsets.US_ASCII)=="%PDF-"){ "Archivo PDF inválido." }
            okhttp3.MultipartBody.Part.createFormData("archivo",name,bytes.toRequestBody("application/pdf".toMediaType()))
        }
        api(s.server).uploadQuote09(s.bearer(),id,event.toRequestBody("text/plain".toMediaType()),comment.toRequestBody("text/plain".toMediaType()),file).also{require(it.status=="ok")}
    },done,true)
    fun downloadQuote09(id:Long,uri:android.net.Uri,done:(Result<Unit>)->Unit)=request09({s->
        // Validate entire bounded response before opening the chosen output document.
        val bytes=api(s.server).downloadQuote09(s.bearer(),id).use{body->withContext(Dispatchers.IO){
            val max=10*1024*1024;require(body.contentLength()<=max)
            body.byteStream().use{stream->val buffer=ByteArray(8192);val out=java.io.ByteArrayOutputStream();while(true){val n=stream.read(buffer);if(n<0)break;require(out.size()+n<=max);out.write(buffer,0,n)};out.toByteArray()}
        }}
        require(bytes.size>=5 && String(bytes,0,5,Charsets.US_ASCII)=="%PDF-"){ "El servidor no entregó un PDF válido." }
        withContext(Dispatchers.IO){requireNotNull(getApplication<Application>().contentResolver.openOutputStream(uri,"wt")).use{it.write(bytes)}}
    },done)
    fun previewQuote09(id:Long,cacheDir:java.io.File,done:(Result<java.io.File>)->Unit)=request09({s->
        val bytes=api(s.server).downloadQuote09(s.bearer(),id).use{body->withContext(Dispatchers.IO){
            val max=10*1024*1024;require(body.contentLength()<=max)
            body.byteStream().use{stream->val buffer=ByteArray(8192);val out=java.io.ByteArrayOutputStream();while(true){val n=stream.read(buffer);if(n<0)break;require(out.size()+n<=max);out.write(buffer,0,n)};out.toByteArray()}
        }}
        require(bytes.size>=5 && String(bytes,0,5,Charsets.US_ASCII)=="%PDF-"){ "El servidor no entregó un PDF válido." }
        withContext(Dispatchers.IO){
            val dir=java.io.File(cacheDir,"quote_previews").apply{mkdirs()}
            val outFile=java.io.File(dir,"quote_$id.pdf")
            outFile.writeBytes(bytes)
            outFile
        }
    },done)
    fun loadVisit09(id:Long,visit:Long,done:(Result<com.google.gson.JsonObject>)->Unit)=request09({s->api(s.server).visitDocument09(s.bearer(),id,visit)},done)
    fun loadVisitImage09(id:Long,visit:Long,photo:Long,done:(Result<android.graphics.Bitmap>)->Unit)=request09({s->
        val payload=api(s.server).visitImage09(s.bearer(),id,visit,photo).get("image").asString
        withContext(Dispatchers.Default){require(payload.length<=4_000_000);val bytes=android.util.Base64.decode(payload,android.util.Base64.DEFAULT);requireNotNull(android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.size))}
    },done)
    fun sync() = runTask { synchronize() }
    private suspend fun synchronize() {
        var current = session ?: return
        val originalRole = current.tokens.user.role
        val remote = api(current.server)
        try {
            val profile = try { remote.profile(current.bearer()) } catch (e: HttpException) {
                if (e.code() != 401) throw e
                val tokens = remote.refresh(Refresh(current.tokens.refresh_token))
                require(tokens.user.id == current.tokens.user.id) { "La identidad de la sesión cambió." }
                if (tokens.user.role != originalRole) { dao.delete(current.owner()); extra.deleteRows(current.owner()); rows = emptyList(); moduleRows = emptyList() }
                current = current.copy(tokens = tokens, validatedAt = System.currentTimeMillis())
                persist(current)
                remote.profile(current.bearer())
            }
            require(profile.user.id == current.tokens.user.id) { "La identidad de la sesión cambió." }
            if (profile.user.role != originalRole) { dao.delete(current.owner()); extra.deleteRows(current.owner()); rows = emptyList(); moduleRows = emptyList() }
            current = current.copy(tokens = current.tokens.copy(user = profile.user), validatedAt = System.currentTimeMillis())
            persist(current); user = profile.user; online = true
            if (profile.user.role == "almacen") {
                syncEpoch10++
                return
            }
            android.util.Log.i("GDS_AUTH", "Perfil validado; rol=${profile.user.role}")
            TechnicianSync10.drainStarts(current,startStore10,extra,serviceDao,drafts,closeStore)
            if(!editingService10)TechnicianSync10.promoteDrafts(current,extra,serviceDao,drafts,closeStore,startStore10)
            refreshStartOverlay10(current.owner())
            closePending=closeStore.list(current.owner())
            pending=extra.notes(current.owner())
            for (note in pending) {
                if(note.problem.isNotEmpty() || startStore10.list(current.owner()).any{it.reportId==note.reportId} || closeStore.list(current.owner()).any{it.reportId==note.reportId}) continue
                try {
                    val receipt=remote.saveNote(current.bearer(),note.reportId,NoteRequest(note.eventId,note.note,note.version))
                    require(receipt.status=="ok" && receipt.event_id==note.eventId)
                    extra.removeNote(note.owner,note.reportId,note.eventId)
                } catch(e:HttpException) {
                    if(e.code() in listOf(400,403,404,409)) extra.putNote(note.copy(problem="HTTP ${e.code()}: revisar o descartar; no se sobrescribió el servidor.")) else throw e
                }
            }
            pending=extra.notes(current.owner())
            servicePending=serviceDao.list(current.owner())
            for (item in servicePending) {
                if(item.problem.isNotEmpty() || startStore10.list(current.owner()).any{it.reportId==item.reportId} || pending.any{it.reportId==item.reportId}) continue
                try {
                    val capture=com.google.gson.Gson().fromJson(item.payload,ServiceCapture::class.java)
                    val receipt=remote.saveService(current.bearer(),item.reportId,capture)
                    require(receipt.status=="ok" && receipt.event_id==item.eventId)
                    OfflineClose082.acknowledgeForm(closeStore,item,capture,receipt)
                    serviceDao.remove(item.owner,item.reportId,item.eventId)
                } catch(e:HttpException) {
                    if(e.code() in listOf(400,403,404,409)) serviceDao.update(item.copy(problem="${OfflineClose082.errorText(e)}: captura conservada. Revisa el servidor antes de descartar.")) else throw e
                }
            }
            servicePending=serviceDao.list(current.owner())
            for (item in closeStore.list(current.owner()).filter { !it.rejected && startStore10.list(current.owner()).none{s->s.reportId==it.reportId} }) {
                if (!OfflineClose082.readyForClose(item,serviceDao.list(current.owner()),drafts.load(current.owner(),item.reportId)!=null,extra.notes(current.owner()).any{it.reportId==item.reportId})) {
                    val blockedForm=serviceDao.list(current.owner()).firstOrNull{it.reportId==item.reportId && it.problem.isNotBlank()}
                    if(blockedForm!=null) closeStore.put(item.copy(rejected=true,problem="Cierre pendiente: ${blockedForm.problem}"))
                    continue
                }
                try {
                    val receipt=OfflineClose082.send(current,item,routeDb.route())
                    OfflineClose082.invalidate(extra,current,item,receipt)
                    closeStore.remove(item)
                } catch(e:HttpException) {
                    if(e.code() in listOf(400,403,404,409)) closeStore.put(item.copy(rejected=true,problem=OfflineClose082.errorText(e))) else throw e
                }
            }
            closePending=closeStore.list(current.owner())
            evidencePending=evidenceStore.list(current.owner())
            for(item in evidencePending.sortedBy{if(it.payload.kind=="signature")1 else 0}){
                if(item.problem.isNotBlank() || startStore10.list(current.owner()).any{it.reportId==item.reportId} || closePending.any{it.reportId==item.reportId} || servicePending.any{it.reportId==item.reportId} || pending.any{it.reportId==item.reportId}) continue
                // Do not invalidate the base version of an unsent draft by uploading its signature.
                if(drafts.load(current.owner(),item.reportId)!=null) continue
                try {
                    val receipt=remote.uploadEvidence(current.bearer(),item.reportId,item.payload)
                    require(receipt.status=="ok" && receipt.event_id==item.payload.event_id && receipt.visit_id==item.payload.visit_id)
                    evidenceStore.remove(item)
                } catch(e:HttpException){
                    if(e.code() in listOf(400,403,404,409)) evidenceStore.put(item.copy(problem="HTTP ${e.code()}: evidencia conservada")) else throw e
                }
            }
            evidencePending=evidenceStore.list(current.owner())
            val all = mutableListOf<CachedReport>()
            var after = 0L
            do {
                val page = remote.reports(current.bearer(), after)
                all.addAll(page.results.map { r -> CachedReport(
                    current.owner(), r.id, r.status, r.fecha, r.cliente, r.direccion, r.ciudad,
                    r.cliente_telefono, r.cliente_contacto, r.inst_descripcion, r.lat, r.lng,
                    r.tipo_servicio, r.notas, r.updated_at
                ) })
                val next = page.next_after_id
                require(next == null || next > after) { "Paginación inválida." }
                if (next == null) break
                after = next
            } while (true)
            dao.replace(current.owner(), all)
            rows = dao.list(current.owner()); lastSync = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm"))
            val moreRows=mutableListOf<ModuleRow>()
            for (key in remote.modules(current.bearer()).modules) {
                var cursor=0L
                while(true) {
                    val page=remote.moduleRows(current.bearer(),key,cursor)
                    moreRows.addAll(page.results.map { ModuleRow(current.owner(),key,requireNotNull(it["id"]).asLong,com.google.gson.Gson().toJson(it)) })
                    val next=page.next_after_id ?: break
                    require(next>cursor); cursor=next
                }
            }
            extra.replace(current.owner(),moreRows); refreshStartOverlay10(current.owner()); syncEpoch10++
            require(session?.owner() == current.owner()) { "La sesión cambió durante la consulta." }
            user = profile.user
            val surveys = moduleRows.count { it.module == "levantamientos" }
            val quotes = moduleRows.count { it.module == "cotizaciones" }
            message = when (profile.user.role) {
                "proyectista", "proyectistas" -> "Consulta actualizada: $surveys levantamientos, $quotes cotizaciones."
                "cotizador", "cotizadores" -> "Consulta actualizada: $surveys levantamientos, $quotes cotizaciones."
                else -> "Consulta actualizada: ${rows.size} reportes."
            }
            android.util.Log.i("GDS_AUTH", "Consulta completa; rol=${user?.role}; reportes=${rows.size}; modulos=${moduleRows.size}")
        } catch (e: HttpException) {
            if (e.code() == 401 || e.code() == 403) { clearLocal(); online = false; throw e }
            if (e.code() >= 500 || e.code() == 429) { offline(current); return }
            throw e
        } catch (e: SSLException) { online = false; user = null; rows = emptyList(); throw e }
        catch (e: IOException) { offline(current) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { user = null; rows = emptyList(); throw e }
    }
    private suspend fun offline(current: Session) {
        online = false
        if (current.offlineAllowed()) {
            user = current.tokens.user; refreshStartOverlay10(current.owner()); pending=extra.notes(current.owner()); servicePending=serviceDao.list(current.owner()); evidencePending=evidenceStore.list(current.owner()); closePending=closeStore.list(current.owner())
            message = "Sin acceso al servidor. Mostrando datos locales (sesión previamente validada)."
        } else { user = null; rows = emptyList(); message = "Necesitas conectarte para validar nuevamente la sesión." }
    }
    fun logout() = runTask {
        val current = session
        var revoked = false
        if (current != null) {
            try {
                val remote = api(current.server)
                try { remote.logout(current.bearer()) } catch (e: HttpException) {
                    if (e.code() != 401) throw e
                    val refreshed = remote.refresh(Refresh(current.tokens.refresh_token))
                    remote.logout("Bearer ${refreshed.access_token}")
                }
                revoked = true
            } catch (e: CancellationException) { throw e } catch (_: Exception) { }
        }
        clearLocal(); online = false
        message = if (revoked) "Sesión cerrada y revocada." else "Sesión local cerrada. No se confirmó revocación remota."
    }
}

@Composable fun GdsScreen(vm: GdsViewModel = viewModel()) {
    // GDS 0.9.2: identidad de la composición por sesión y rol
    val authenticated = vm.user
    key(authenticated?.id, authenticated?.role) {
        CompositionLocalProvider(LocalOperationsVm provides vm) { GdsScreenContent(vm) }
        if (authenticated != null) key(vm.server) { UpdatePrompt(vm) }
    }
}
@Composable private fun GdsScreenContent(vm: GdsViewModel) {
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("Inicio") }
    var module by remember { mutableStateOf("levantamientos") }; var selectedId by remember { mutableStateOf<Long?>(null) }
    val selected = vm.rows.firstOrNull { it.id == selectedId }
    val user = vm.user
    val notifContext = androidx.compose.ui.platform.LocalContext.current
    val notifPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) {}
    LaunchedEffect(user?.id) {
        if (user != null) {
            NotificationsHelper.ensureChannel(notifContext)
            if (android.os.Build.VERSION.SDK_INT >= 33 && !NotificationsHelper.hasPermission(notifContext)) {
                notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            while (true) {
                if (vm.online) {
                    NotificationsHelper.pollAndNotify(notifContext)
                }
                kotlinx.coroutines.delay(15_000)
            }
        }
    }
    LaunchedEffect(user?.id, user?.role) {
        android.util.Log.i("GDS_AUTH", "Pantalla; autenticado=${user != null}; rol=${user?.role ?: "ninguno"}")
    }
    val admin = user?.role == "admin"
    val project = user?.role == "proyectista" || user?.role == "proyectistas"
    val quoting = user?.role == "cotizadores" || user?.role == "cotizador"
    val support = user?.role == "soporte_tecnico"
    val sales = user?.role == "admin_ventas"
    val executivePanel = admin || sales
    val technician = user?.role == "tecnico" || user?.role == "tecnicos"
    val listStates = key(user?.id, user?.role) { androidx.compose.runtime.saveable.rememberSaveableStateHolder() }
    val panelNavigation = executivePanel || project || quoting || support || technician
    var menuOpen by remember(user?.id) { mutableStateOf(false) }
    val panelPage = if (tab == "Módulos") module else tab
    val navigatePanel: (String) -> Unit = { destination ->
        selectedId = null
        if (destination in listOf("Inicio", "Reportes", "Cola", "Conexión")) tab = destination
        else { module = destination; tab = "Módulos" }
    }
    LaunchedEffect(user?.id) {
        if (user != null) while (true) { delay(60_000); if(!vm.historicalEditing10)vm.sync() }
    }
    Surface(color = MaterialTheme.colorScheme.background, modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            val typing = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
            val shortReport = selected != null && androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 500
            if (user != null && panelNavigation && !typing) {
                PanelBar(user, selected, vm.online, vm.busy, back = { selectedId = null },
                    sync = { selectedId = null; vm.sync() },
                    notifications = { navigatePanel("notificaciones") }, menu = { menuOpen = true })
            } else if (user != null && !typing) BrandBar(user.name, vm.busy, selected, { selectedId = null }) { selectedId = null; vm.sync() }
            if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (user == null) {
                LaunchedEffect(Unit) { android.util.Log.i("GDS_AUTH", "Rama visible: LOGIN") }
                LoginPanel(vm.server, username, password, vm.busy, vm.online, vm.message,
                    vm::editServer, vm::checkServer, { username = it }, { password = it }) {
                    vm.login(username, password); password = ""; tab = "Inicio"; selectedId = null
                }
            } else if (user.role == "almacen") {
                WarehousePanel(vm)
            } else {
                LaunchedEffect(user.id, user.role) { android.util.Log.i("GDS_AUTH", "Rama visible: PANEL; rol=${user.role}") }
                Column(Modifier.fillMaxWidth().heightIn(max = 100.dp).verticalScroll(rememberScrollState())) {
                    if (!typing) ConnectionStrip(vm.online)
                    if (vm.message.isNotEmpty()) Text(vm.message, Modifier.padding(16.dp, 6.dp), style = MaterialTheme.typography.bodySmall)
                }
                val queue = if (tab == "Cola" && panelNavigation && !technician) rememberQueueResults(vm) else null
                val visibleEvents = remember(queue?.matches, queue?.expanded) {
                    queue?.let { visibleEntries(it.matches, it.expanded).map { entry -> entry.record }.toSet() }
                }
                if ((technician || support || quoting || project) && selected == null &&
                    tab in listOf("Inicio", "Módulos", "Reportes")) {
                    listStates.SaveableStateProvider(panelPage) {
                        if (technician) {
                            TechnicianPanel(Modifier.weight(1f), panelPage, vm.moduleRows, vm.rows, navigatePanel) {
                                tab = "Reportes"
                                selectedId = it.id
                            }
                        } else if (support) {
                            SupportPanel(Modifier.weight(1f), panelPage, vm.moduleRows, vm.rows,
                                vm.pending.size + vm.servicePending.size + vm.evidencePending.size + vm.closePending.size,
                                navigatePanel) {
                                tab = "Reportes"
                                selectedId = it.id
                            }
                        } else if (quoting) {
                            LaunchedEffect(Unit) { android.util.Log.i("GDS_AUTH", "Panel compuesto: cotizadores") }
                            QuotePanel(Modifier.weight(1f), panelPage, vm.moduleRows, vm.rows, navigatePanel) {
                                tab = "Reportes"
                                selectedId = it.id
                            }
                        } else if (project) {
                            LaunchedEffect(Unit) { android.util.Log.i("GDS_AUTH", "Panel compuesto: proyectistas") }
                            ProjectPanel(Modifier.weight(1f), panelPage, vm.moduleRows, vm.rows, navigatePanel) {
                                tab = "Reportes"
                                selectedId = it.id
                            }
                        }
                    }
                } else when (tab) {
                    "Inicio" -> if (executivePanel) AdminDashboard(
                        Modifier.weight(1f), user, vm.online, vm.rows, vm.moduleRows,
                        vm.pending.size + vm.servicePending.size + vm.evidencePending.size + vm.closePending.size,
                        navigatePanel
                    ) { tab = "Reportes"; selectedId = it.id } else HomeOverview(
                        modifier = Modifier.weight(1f),
                        user = user, reports = vm.rows, busy = vm.busy,
                        pending = vm.pending.size + vm.servicePending.size + vm.evidencePending.size + vm.closePending.size,
                        showReports = { tab = "Reportes" },
                        openReport = { tab = "Reportes"; selectedId = it.id },
                        logout = vm::logout
                    )
                    "Reportes" -> if (selected != null) {
                        val r = selected
                        if ((technician || admin) && !typing) MaterialButton(vm, r.id)
                        val raw = if (technician) vm.moduleRows.firstOrNull { it.module == "service_forms" && it.id == r.id } else null
                        val form = raw?.let { com.google.gson.Gson().fromJson(it.payload, ServiceForm::class.java) }
                        if (form != null) {
                            key(r.id) { TechnicianService10(vm, r, form, Modifier.weight(1f), typing) }
                        } else Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (project || quoting || support || technician) {
                                val heading = r.cliente ?: "Reporte técnico"
                                val subtitle = "#${r.id}  ·  ${adminLabel(r.status)}"
                                when {
                                    technician -> DashboardHeader(heading, subtitle)
                                    support -> SupportHero(heading, subtitle)
                                    quoting -> QuoteHero(heading, subtitle)
                                    else -> ProjectBanner(heading, subtitle)
                                }
                                FormGroup("Datos del reporte", step = 1, fixed = true) {
                                    DetailLine("Servicio", r.tipoServicio ?: "Sin datos")
                                    DetailLine("Fecha", r.fecha ?: "Sin datos")
                                    if (!r.clienteContacto.isNullOrBlank()) DetailLine("Preguntar por", r.clienteContacto)
                                    if (!r.clienteTelefono.isNullOrBlank()) DetailLine("Teléfono", r.clienteTelefono)
                                    DetailLine("Dirección", r.direccion ?: "Sin datos")
                                    DetailLine("Ciudad", r.ciudad ?: "Sin datos")
                                    if (!r.instDescripcion.isNullOrBlank()) DetailLine("Qué se realizará", r.instDescripcion)
                                    ReportLocationAndContactActions(r)
                                    HorizontalDivider()
                                    DetailLine("Notas", r.notas ?: "Sin datos")
                                }
                            } else if (executivePanel) AdminReportDetails(r) else Panel { ReportDetails(r) }
                            if (project) AdminWord11("reportes",r.id)
                            if (executivePanel || support || quoting) {
                                FormGroup(if (quoting) "Datos del cliente y ubicación" else "Gestión y monitoreo", step = 2, fixed = true) {
                                    Operations09("reportes", r.id)
                                    if (executivePanel || support) Monitor09(r)
                                }
                            }
                            if (technician) Text("Descarga el formulario conectado al servidor.")
                            if(user.role in listOf("admin","soporte_tecnico") && r.status !in listOf("completado","cancelado")) {
                                var note by remember(r.id,r.updatedAt) { mutableStateOf(r.notas.orEmpty()) }
                                val queued=vm.pending.firstOrNull { it.reportId==r.id }
                                FormGroup(if (support) "Seguimiento técnico" else "Seguimiento del reporte",
                                    step = 3, fixed = true) {
                                    ReportInput("Editar notas", note, queued == null, lines = 2) { note = it }
                                    Text("${note.length} / 1500", Modifier.align(androidx.compose.ui.Alignment.End),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (note.length > 1500) MaterialTheme.colorScheme.error else AdminMuted)
                                    if (queued != null) Text("Pendiente: ${queued.note}")
                                    GdsButton(onClick = { vm.queueNote(r, note) },
                                        enabled = !vm.busy && queued == null && note.length <= 1500 && r.updatedAt != null) {
                                        Text("Guardar nota")
                                    }
                                }
                            }
                        }
                    } else if (executivePanel) listStates.SaveableStateProvider(panelPage) {
                        AdminRecords(Modifier.weight(1f), "Reportes", vm.moduleRows, vm.rows) { selectedId = it.id }
                    } else ReportList(vm.rows, Modifier.weight(1f)) { selectedId = it.id }
                    "Módulos" -> if (module == "Monitoreo" && (executivePanel || support)) {
                        LiveMonitorPanel(Modifier.weight(1f)) { rId ->
                            tab = "Reportes"; selectedId = rId
                        }
                    } else if (sales && module == "cotizaciones") {
                        SalesQuotes(Modifier.weight(1f), vm.moduleRows)
                    } else if (admin || (sales && operationalSections.any { it.key == module })) {
                        AdminRecords(Modifier.weight(1f), module, vm.moduleRows, vm.rows) {
                            tab = "Reportes"; selectedId = it.id
                        }
                    } else {
                        val names=linkedMapOf("levantamientos" to "Site Survey","cotizaciones" to "Cotizaciones","visitas" to "Visitas","fotograficos" to "Fotográficos","memorias" to "Memorias","notificaciones" to "Notificaciones")
                        ModuleOverview(Modifier.weight(1f), names, module, vm.moduleRows) { module = it }
                    }
                    "Cola" -> CompactGrid(Modifier.weight(1f)) {
                        val count = vm.pending.size + vm.servicePending.size + vm.evidencePending.size + vm.closePending.size + vm.startPending10.size
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            if (executivePanel) AdminHero("Cola de sincronización", "$count operaciones pendientes", Gold)
                            else if (technician) DashboardHeader("Cola de sincronización",
                                if (count == 1) "1 operación pendiente" else "$count operaciones pendientes")
                            else if (project) ProjectBanner("Cola de sincronización", "Operaciones pendientes", count)
                            else if (quoting) QuoteHero("Cola de sincronización", "$count operaciones pendientes")
                            else if (support) SupportHero("Cola de sincronización",
                                if (count == 1) "1 operación pendiente" else "$count operaciones pendientes")
                            else CompactTitle("Cola", count)
                        }
                        if (queue != null) fieldControls("queue", queue, "Sin operaciones pendientes.")
                        else if (count == 0) item(span = { GridItemSpan(maxLineSpan) }) {
                            EmptyRecords("Sin operaciones pendientes.")
                        }
                        items(vm.startPending10, key={it.payload.event_id}) { item ->
                            CompactCard {
                                RecordHeader("Salida pendiente #${item.reportId}", Gold)
                                Text(
                                     item.problem.ifBlank {
                                     "Esperando confirmación de la visita #${item.payload.visit_id}."
                                     },
                                     style = MaterialTheme.typography.bodySmall,
                                     color = Gold
                                )
                                GdsButton(onClick={vm.retryStart10(item)},enabled=vm.online&&!vm.busy){Text("Reintentar salida")}
                                if(item.problem.isNotBlank())Text("Se conservan formulario, ruta y cierre. No inicies otra visita hasta resolver el conflicto.")
                            }
                        }
                        items(vm.closePending.filter { visibleEvents == null || it.payload.event_id in visibleEvents }, key = { it.payload.event_id }) { item ->
                            var confirmCancel by remember { mutableStateOf(false) }
                            CompactCard(header = { RecordHeader("Cierre pendiente #${item.reportId}", Gold) }) {
                                Text(item.problem ?: "Falta la confirmación de Django para finalizar el servicio.", style = MaterialTheme.typography.bodySmall, color = Gold)
                                GdsButton(onClick = { vm.retryClose(item) }, enabled = vm.online && !vm.busy) {
                                    Text("Reintentar cierre")
                                }
                                QueueAction("Revisar y descartar solicitud", vm.online && !vm.busy && item.rejected) { confirmCancel = true }
                            }
                            if(confirmCancel) AlertDialog(onDismissRequest={confirmCancel=false},title={Text("¿Descartar la solicitud local?")},text={Text("Solo se permite si Django confirma que esta visita sigue abierta. No elimina el reporte ni sus evidencias.")},confirmButton={TextButton(onClick={confirmCancel=false;vm.cancelClose(item)}){Text("Confirmar")}},dismissButton={TextButton(onClick={confirmCancel=false}){Text("Cancelar")}})
                        }
                        items(vm.evidencePending.filter { visibleEvents == null || it.payload.event_id in visibleEvents }, key = { it.payload.event_id }) { item ->
                            CompactCard(header = { RecordHeader("Evidencia #${item.reportId}", Gold) }) {
                                Text(item.problem.ifBlank { "Pendiente de envío" }, style = MaterialTheme.typography.bodySmall, color = Gold)
                                RecordFields(listOf(item.payload.kind to item.payload.description), previewLines = 2)
                            }
                        }
                        items(vm.servicePending.filter { visibleEvents == null || it.eventId in visibleEvents }, key = { it.eventId }) { item ->
                            CompactCard(header = { RecordHeader("Formulario #${item.reportId}", Gold) }) {
                                Text(item.problem.ifBlank { "Pendiente de confirmación" }, style = MaterialTheme.typography.bodySmall, color = Gold)
                                val fields = remember(item.payload) {
                                    com.google.gson.Gson().fromJson(item.payload, ServiceCapture::class.java)
                                        .fields.filterValues { it.isNotBlank() }.toList()
                                }
                                RecordFields(fields, previewLines = 2)
                                var confirm by remember { mutableStateOf(false) }
                                if(item.problem.isNotBlank())GdsButton(onClick={vm.restoreRejected10(item)},enabled=!vm.busy&&vm.closePending.none{it.reportId==item.reportId}&&vm.startPending10.none{it.reportId==item.reportId}){Text("Recuperar como borrador")}
                                QueueAction("Descartar captura", !vm.busy && vm.closePending.none{it.reportId==item.reportId} && vm.startPending10.none{it.reportId==item.reportId}) { confirm = true }
                                if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("¿Descartar captura local?")},text={Text("No se deshacen operaciones ya recibidas por Django.")},confirmButton={TextButton(onClick={confirm=false;vm.discardService(item)}){Text("Descartar")}},dismissButton={TextButton(onClick={confirm=false}){Text("Cancelar")}})
                            }
                        }
                        items(vm.pending.filter { visibleEvents == null || it.eventId in visibleEvents }, key = { it.eventId }) { note ->
                            CompactCard(header = { RecordHeader("Reporte #${note.reportId}", Gold) }) {
                                Text(note.problem.ifEmpty { "Pendiente de confirmación" }, style = MaterialTheme.typography.bodySmall, color = Gold)
                                RecordFields(listOf("Nota" to note.note), previewLines = 2)
                                var confirm by remember { mutableStateOf(false) }
                                QueueAction("Descartar nota local", !vm.busy) { confirm = true }
                                if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("¿Descartar nota?")},text={Text("Se perderá esta captura local. No se deshacen cambios ya recibidos por Django.")},confirmButton={TextButton(onClick={confirm=false;vm.discardNote(note)}){Text("Descartar")}},dismissButton={TextButton(onClick={confirm=false}){Text("Cancelar")}})
                            }
                        }
                        if (queue != null) fieldToggle("queue", queue)
                    }
                    else -> Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            executivePanel -> AdminHero("Conexión", "Servidor y sincronización")
                            technician -> DashboardHeader("Conexión", "Servidor y sincronización")
                            project -> ProjectBanner("Conexión", "Servidor y sincronización")
                            quoting -> QuoteHero("Conexión", "Servidor y sincronización")
                            support -> SupportHero("Conexión", "Servidor y sincronización")
                            else -> CompactTitle("Conexión")
                        }
                        ConnectionOverview(vm.server, vm.lastSync, vm.online, vm.busy) { selectedId = null; vm.logout() }
                    }
                }
                if (!typing && !shortReport && panelNavigation) {
                    PanelNavigation(panelPage, user, vm.online, vm.busy, menuOpen, { menuOpen = it },
                        navigatePanel, logout = { selectedId = null; vm.logout() })
                } else if (!typing && !shortReport) FieldNavigation(tab) { tab = it; selectedId = null }
            }
        }
    }
}
