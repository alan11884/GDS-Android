package com.gds.movil

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Reuses the existing editor and keeps its visual components unchanged. */
@Composable
internal fun TechnicianService10(vm:GdsViewModel,report:CachedReport,form:ServiceForm,modifier:Modifier,typing:Boolean){
    var historical by remember(report.owner,report.id){mutableStateOf<ServiceForm?>(null)}
    var message by remember(report.owner,report.id){mutableStateOf("")}
    val epoch=vm.syncEpoch10
    DisposableEffect(vm){vm.editingService10=true;onDispose{vm.editingService10=false}}
    DisposableEffect(historical!=null){vm.historicalEditing10=historical!=null;onDispose{vm.historicalEditing10=false}}
    LaunchedEffect(epoch){if(historical!=null){historical=null;message="Consulta actualizada. Vuelve a abrir la visita histórica; los borradores se conservan."}}
    val selected=historical ?: form
    Column(modifier.fillMaxWidth()){
        if(historical!=null){
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.SpaceBetween){
                Text("Visita histórica #${selected.visit_id}",style=MaterialTheme.typography.titleSmall)
                TextButton(onClick={historical=null;message=""},enabled=!vm.busy){Text("Volver")}
            }
        }
        if(message.isNotBlank())Text(message,Modifier.padding(horizontal=12.dp),color=MaterialTheme.colorScheme.error)
        key(selected.visit_id, selected.base_version.startsWith("closed:")){
            ServiceEditor(vm,report,selected,Modifier.weight(1f),typing,
                onHistorical=if(historical==null) { { id:Long ->
                    message="";vm.loadHistorical10(report,id){result->result.fold({historical=it},{message=it.message.orEmpty()})}
                } } else null,
                onQueued={if(historical!=null)historical=null})
        }
    }
}
