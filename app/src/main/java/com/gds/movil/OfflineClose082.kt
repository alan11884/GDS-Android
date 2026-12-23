package com.gds.movil

import com.google.gson.Gson

/** Documentary deadline is independent of the operational state. Server reauthorizes. */
internal fun ServiceForm.operationalCloseAllowed(): Boolean =
    status == "en_progreso" && visit_id != null && !base_version.startsWith("closed:")

internal object OfflineClose082 {
    fun validTimes(date:String?,start:String?,end:String?):Boolean = runCatching {
        java.time.LocalDate.parse(requireNotNull(date))
        java.time.LocalTime.parse(requireNotNull(end)) >= java.time.LocalTime.parse(requireNotNull(start))
    }.getOrDefault(false)

    fun errorText(e:retrofit2.HttpException):String {
        val code=runCatching { com.google.gson.JsonParser.parseString(e.response()?.errorBody()?.string().orEmpty()).asJsonObject.get("error").asString }.getOrDefault("sin_codigo")
        return "HTTP ${e.code()} [$code]"
    }

    // Persist the new version before acknowledging/removing the dependent form.
    // Only a receipt for the exact linked event and visit may advance the version.
    fun acknowledgeForm(closes:CloseStore,item:PendingService,capture:ServiceCapture,receipt:NoteReceipt) {
        require(receipt.status=="ok" && receipt.event_id==item.eventId && capture.event_id==item.eventId)
        val close=closes.list(item.owner).firstOrNull { it.reportId==item.reportId } ?: return
        if(close.formEventId==null) return // already advanced, or an unrelated legacy close
        require(close.formEventId==item.eventId && close.payload.visit_id==capture.visit_id && receipt.visit_id==capture.visit_id && close.payload.base_version==capture.base_version) { "La captura no corresponde al cierre pendiente." }
        require(runCatching { java.time.OffsetDateTime.parse(receipt.updated_at) }.isSuccess) { "Django no devolvió una versión activa válida." }
        closes.put(close.copy(payload=close.payload.copy(base_version=receipt.updated_at),formEventId=null,problem=null))
    }

    // A rejected document must never be overwritten. Only when the original
    // operational times were already saved and unchanged may the server attempt
    // the independent close using the ORIGINAL version (server reauthorizes).
    fun readyForClose(item:PendingClose,forms:List<PendingService>,hasDraft:Boolean,hasNote:Boolean):Boolean {
        if(hasDraft || hasNote) return false
        val pending=forms.filter { it.reportId==item.reportId && it.owner==item.owner }
        if(item.formEventId==null) return pending.isEmpty()
        val form=pending.singleOrNull() ?: return false
        if(!item.savedTimesUsable || form.eventId!=item.formEventId || !form.problem.startsWith("HTTP 403 [report_locked]")) return false
        val capture=runCatching { Gson().fromJson(form.payload,ServiceCapture::class.java) }.getOrNull() ?: return false
        return capture.event_id==form.eventId && capture.visit_id==item.payload.visit_id && capture.base_version==item.payload.base_version
    }

    suspend fun send(session:Session,item:PendingClose,route:RouteDao):CloseReceipt {
        require(session.owner()==item.owner && session.tokens.user.role in listOf("tecnico","tecnicos"))
        val remote=api(session.server)
        // Exact visit, original timestamps and stable event IDs. No heartbeat after closure.
        while(true) {
            val batch=route.batch(item.owner,item.reportId,item.payload.visit_id)
            if(batch.isEmpty()) break
            val receipt=remote.track(session.bearer(),item.reportId,TrackRequest(item.payload.visit_id,batch.map{TrackPoint(it.event,it.captured,it.lat,it.lng,it.accuracy)}))
            require(receipt.status=="ok" && receipt.accepted.toSet()==batch.map{it.event}.toSet())
            route.ack(item.owner,receipt.accepted)
        }
        val result=remote.closeVisit(session.bearer(),item.reportId,item.payload)
        require(result.success && result.visit_id==item.payload.visit_id && result.status in listOf("asignado","completado"))
        return result
    }
    suspend fun invalidate(extra:ExtendedDao,session:Session,item:PendingClose,result:CloseReceipt) {
        val row=extra.rows(session.owner()).firstOrNull{it.module=="service_forms" && it.id==item.reportId} ?: return
        val old=Gson().fromJson(row.payload,ServiceForm::class.java)
        // Do not replace a newer active visit cached by another refresh.
        if(old.visit_id==item.payload.visit_id && old.status=="en_progreso") {
            extra.putRows(listOf(row.copy(payload=Gson().toJson(old.copy(editable=false,can_start=false,status=result.status)))))
        }
    }
}
