package com.gds.movil

import android.content.Context
import com.google.gson.Gson

data class ClosePayload(val event_id:String,val visit_id:Long,val base_version:String,val captured_at:String)
data class CloseReceipt(val success:Boolean,val visit_id:Long,val status:String,val has_pending_visits:Boolean,val message:String)
data class PendingClose(val owner:String,val reportId:Long,val payload:ClosePayload,val rejected:Boolean=false,val formEventId:String?=null,val savedTimesUsable:Boolean=false,val problem:String?=null)
class CloseStore(context:Context){
    private val prefs=context.getSharedPreferences("gds_close_06",Context.MODE_PRIVATE)
    private val gson=Gson()
    fun list(owner:String):List<PendingClose> = prefs.all.values.mapNotNull{runCatching{gson.fromJson(it as String,PendingClose::class.java)}.getOrNull()}.filter{it.owner==owner}
    fun put(item:PendingClose){check(prefs.edit().putString(item.payload.event_id,gson.toJson(item)).commit())}
    fun remove(item:PendingClose){check(prefs.edit().remove(item.payload.event_id).commit())}
}
