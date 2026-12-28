package com.gds.movil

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

@Composable internal fun AdminWord11(module:String,id:Long,visit:Long=0L){
    val vm=LocalOperationsVm.current ?: return
    if(id==0L || (vm.user?.role!="admin" && !(vm.user?.role in listOf("proyectistas","proyectista") && (module=="reportes" || (module in listOf("levantamientos","memorias","fotograficos") && visit==0L)))))return
    var message by remember(module,id,visit){mutableStateOf("")}
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.wordprocessingml.document")){uri->
        if(uri!=null)vm.adminWord11(module,id,visit,uri){r->message=r.fold({"Documento guardado."},{it.message.orEmpty()})}
    }
    OutlinedButton(onClick={picker.launch("GDS_${module}_${id}${if(visit>0)"_Visita_$visit" else ""}.docx")},enabled=vm.online&&!vm.busy,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp), shape=MaterialTheme.shapes.small) {
        Text(when {
            visit > 0 -> "Descargar Word de visita"
            module == "levantamientos" -> "Exportar Word con evidencias"
            else -> "Descargar Word"
        })
    }
    if(message.isNotBlank())Text(message,style=MaterialTheme.typography.bodySmall)
}

@Composable internal fun AdminExpenses11(id:Long){
    val vm=LocalOperationsVm.current ?: return
    if(vm.user?.role!="admin" || id==0L)return
    var opened by remember(id){mutableStateOf(false)}
    var data by remember(id){mutableStateOf<JsonObject?>(null)}
    var error by remember(id){mutableStateOf("")}
    var loading by remember(id){mutableStateOf(false)}
    fun load(){loading=true;error="";vm.adminExpenses11(id){r->loading=false;r.fold({data=it},{error=it.message.orEmpty()})}}
    ParquePreview(id)
    OutlinedButton(onClick={opened=true;load()},enabled=vm.online&&!vm.busy,modifier=Modifier.fillMaxWidth()){Text("Consultar gastos administrativos")}
    if(opened)AlertDialog(onDismissRequest={opened=false},title={Text("Gastos · #$id")},text={Column(Modifier.fillMaxWidth().heightIn(max=420.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
        if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(error.isNotBlank())Text(error,color=MaterialTheme.colorScheme.error)
        data?.let{d->
            Text("Total MXN: ${d.get("total")?.asString.orEmpty()}")
            Text("${d.get("count")?.asString.orEmpty()} registros (hasta 100 visibles)")
            d.getAsJsonArray("rows")?.forEach{element->
                val row=element.asJsonObject
                HorizontalDivider()
                row.entrySet().filterNot{it.value.isJsonNull}.forEach{(k,v)->DetailLine(k.replace('_',' '),v.asString)}
            }
        }
        Text("Para registrar, editar o eliminar un gasto local, abre Gestionar registro. Los comprobantes y la importación externa siguen en la web.",style=MaterialTheme.typography.bodySmall)
    }},confirmButton={TextButton(enabled=!loading&&!vm.busy&&vm.online,onClick={load()}){Text("Actualizar")}},dismissButton={TextButton(onClick={opened=false}){Text("Cerrar")}})
}
