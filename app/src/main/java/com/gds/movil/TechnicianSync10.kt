package com.gds.movil

import android.content.Context
import com.google.gson.Gson
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import retrofit2.HttpException

data class StartOffer10(val visit_id:Long,val visit_version:String,val report_version:String,val fields:Map<String,String>,val materials:List<ServiceMaterial>,val photo_count:Int,val has_signature:Boolean)
data class StartPayload10(val event_id:String,val visit_id:Long,val base_version:String,val visit_version:String,val captured_at:String)
data class StartReceipt10(val status:String,val event_id:String,val visit_id:Long,val original_version:String,val original_visit_version:String,val form:ServiceForm)
data class PendingStart10(val owner:String,val reportId:Long,val payload:StartPayload10,val provisional:ServiceForm,val problem:String="")
internal class StartStore10(context:Context){
    private val prefs=context.getSharedPreferences("gds_start_10",Context.MODE_PRIVATE)
    private val gson=Gson()
    fun list(owner:String):List<PendingStart10> = prefs.all.values.mapNotNull{runCatching{gson.fromJson(it as String,PendingStart10::class.java)}.getOrNull()}.filter{it.owner==owner}
    fun put(item:PendingStart10){check(prefs.edit().putString(item.payload.event_id,gson.toJson(item)).commit())}
    fun remove(item:PendingStart10){check(prefs.edit().remove(item.payload.event_id).commit())}
}
internal object TechnicianSync10 {
    private val gson=Gson()
    fun create(owner:String,form:ServiceForm):PendingStart10 {
        require(form.status=="asignado" && form.can_start && form.documentWindowOpen())
        val offer=requireNotNull(form.offline_start_offer){"Descarga una visita programada antes de salir sin conexión."}
        val visit=offer.visit_id
        require(form.offline_start_visit_id==visit)
        val event=UUID.randomUUID().toString()
        val payload=StartPayload10(event,visit,offer.report_version,offer.visit_version,Instant.now().toString())
        val captured=java.time.OffsetDateTime.ofInstant(Instant.parse(payload.captured_at),java.time.ZoneId.systemDefault())
        val visits=form.visitas.map{v->if(v["id"]?.asLong==visit)v+mapOf("fecha_salida_oficina" to com.google.gson.JsonPrimitive(captured.toLocalDate().toString()),"hora_salida_oficina" to com.google.gson.JsonPrimitive(captured.toLocalTime().withNano(0).toString()),"estado_documentacion" to com.google.gson.JsonPrimitive("en_progreso")) else v}
        val local=form.copy(visitas=visits,fields=offer.fields,materials=offer.materials,photo_count=offer.photo_count,has_signature=offer.has_signature,status="en_progreso",base_version="offline-start:$event",editable=true,can_start=false,visit_id=visit,fecha_real=null,hora_inicio_real=null,hora_fin_real=null,offline_start_visit_id=null,offline_start_offer=null)
        return PendingStart10(owner,form.id,payload,local)
    }
    fun overlay(rows:List<ModuleRow>,starts:List<PendingStart10>):List<ModuleRow> = rows.filterNot{r->r.module=="service_forms" && starts.any{it.reportId==r.id}} + starts.map{ModuleRow(it.owner,"service_forms",it.reportId,gson.toJson(it.provisional))}
    fun overlayReports(rows:List<CachedReport>,starts:List<PendingStart10>):List<CachedReport> = rows.map{r->if(starts.any{it.reportId==r.id})r.copy(status="en_progreso") else r}
    suspend fun drainStarts(session:Session,store:StartStore10,extra:ExtendedDao,forms:ServiceDao,drafts:DraftStore,closes:CloseStore){
        if(session.tokens.user.role !in listOf("tecnico","tecnicos"))return
        val owner=session.owner()
        for(item in store.list(owner).filter{it.problem.isBlank()}){
            val receipt=try{api(session.server).startOffline10(session.bearer(),item.reportId,item.payload)}catch(e:HttpException){
                if(e.code() in listOf(400,403,404,409)){store.put(item.copy(problem=OfflineClose082.errorText(e)));continue}else throw e
            }
            val fresh=receipt.form;val previous=item.provisional.base_version;val version=fresh.base_version
            require(receipt.status=="ok" && receipt.event_id==item.payload.event_id && receipt.visit_id==item.payload.visit_id && receipt.original_version==item.payload.base_version && receipt.original_visit_version==item.payload.visit_version && fresh.id==item.reportId && fresh.visit_id==receipt.visit_id && fresh.status=="en_progreso")
            require(runCatching{java.time.OffsetDateTime.parse(version)}.isSuccess)
            // Rebase only the provisional version that this exact departure established. No blind refresh.
            drafts.load(owner,item.reportId)?.let{d->require(d.visit_id==receipt.visit_id && d.base_version in listOf(previous,version));if(d.base_version==previous)drafts.save(owner,item.reportId,d.copy(base_version=version))}
            forms.list(owner).singleOrNull{it.reportId==item.reportId}?.let{p->val c=gson.fromJson(p.payload,ServiceCapture::class.java);require(c.visit_id==receipt.visit_id && c.base_version in listOf(previous,version));if(c.base_version==previous)forms.update(p.copy(payload=gson.toJson(c.copy(base_version=version))))}
            closes.list(owner).singleOrNull{it.reportId==item.reportId}?.let{c->require(c.payload.visit_id==receipt.visit_id && c.payload.base_version in listOf(previous,version));if(c.payload.base_version==previous)closes.put(c.copy(payload=c.payload.copy(base_version=version)))}
            extra.putRows(listOf(ModuleRow(owner,"service_forms",item.reportId,gson.toJson(fresh))))
            store.remove(item)
        }
    }
    // Only promote drafts whose exact server snapshot is still locally authorized.
    // Server still enforces the deadline and optimistic version at submission.
    suspend fun promoteDrafts(session:Session,extra:ExtendedDao,forms:ServiceDao,drafts:DraftStore,closes:CloseStore,starts:StartStore10){
        if(session.tokens.user.role !in listOf("tecnico","tecnicos"))return
        val owner=session.owner()
        val blocked=closes.list(owner).map{it.reportId}.toSet()+starts.list(owner).map{it.reportId}+extra.notes(owner).map{it.reportId}
        for(row in extra.rows(owner).filter{it.module=="service_forms" && it.id !in blocked}){
            val d=drafts.load(owner,row.id) ?: continue
            var f=runCatching{gson.fromJson(row.payload,ServiceForm::class.java)}.getOrNull() ?: continue
            if(d.base_version.startsWith("closed:") && (f.visit_id!=d.visit_id || f.base_version!=d.base_version)){
                f=try{api(session.server).historicalForm10(session.bearer(),row.id,d.visit_id)}catch(e:HttpException){if(e.code() in listOf(400,403,404,409))continue else throw e}
            }
            if(f.id!=row.id || !f.editable || !f.documentWindowOpen() || f.visit_id!=d.visit_id || f.base_version!=d.base_version || f.fields.keys!=d.fields.keys)continue
            val date=d.fecha_real.orEmpty();val start=d.hora_inicio_real.orEmpty();val end=d.hora_fin_real.orEmpty()
            if(date.isNotBlank() && runCatching{LocalDate.parse(date)}.isFailure)continue
            if(listOf(start,end).any{it.isNotBlank()&&runCatching{LocalTime.parse(it)}.isFailure})continue
            if((start.isNotBlank()||end.isNotBlank())&&date.isBlank())continue
            if(end.isNotBlank()&&(start.isBlank()||LocalTime.parse(end)<LocalTime.parse(start)))continue
            if(d.materials.size>200||d.materials.any{it.nombre.isBlank()||it.nombre.length>255||it.cantidad !in 1..1000000})continue
            val normalized=d.copy(fecha_real=date.ifBlank{null},hora_inicio_real=start.ifBlank{null},hora_fin_real=end.ifBlank{null})
            val existing=forms.list(owner).singleOrNull{it.reportId==row.id}
            if(existing!=null){if(existing.eventId==d.event_id&&runCatching{gson.fromJson(existing.payload,ServiceCapture::class.java)==normalized}.getOrDefault(false))drafts.remove(owner,row.id);continue}
            forms.add(PendingService(owner,row.id,d.event_id,gson.toJson(normalized)))
            drafts.remove(owner,row.id)
        }
    }
}
