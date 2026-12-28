package com.gds.movil

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

data class ParquePage(val trips: List<ParqueTrip>, val next_cursor: String?)
data class ParqueTrip(
    val id: Long, val trip_id: Long, val plates: String?, val departure: String?,
    val state: String?, val funds: String, val total: String, val balance: String,
    val difference: String, val expenses: List<ParqueExpense>
)
data class ParqueExpense(
    val concept: String, val category_label: String?, val expense_date: String,
    val payment: String?, val amount: String, val imported_report_id: Long?
)

@Composable
internal fun ParquePreview(id: Long) {
    val vm = LocalOperationsVm.current ?: return
    var open by remember(id, vm.server, vm.user?.id) { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, enabled = vm.online && !vm.busy,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) {
        Text("Ver gastos de Parque Vehicular")
    }
    if (!open) return
    var cursors by remember { mutableStateOf(listOf("0")) }
    var page by remember { mutableStateOf<ParquePage?>(null) }
    var failed by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val ready = vm.online && !vm.busy
    LaunchedEffect(cursors, attempt) {
        failed = false
        page = null
        vm.parquePreview(id, cursors.last()) { result ->
            failed = result.isFailure
            page = result.getOrNull()
        }
    }
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text("Parque Vehicular") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Vista previa · Reporte #$id · MXN", style = MaterialTheme.typography.titleSmall)
                Text("Se muestran todos los viajes disponibles. Consultarlos no agrega gastos al reporte.",
                    style = MaterialTheme.typography.bodySmall)
                val data = page
                when {
                    failed -> Text("No se pudo consultar Parque Vehicular. Revisa tu conexión y vuelve a intentar.",
                        color = MaterialTheme.colorScheme.error)
                    data == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    data.trips.isEmpty() -> Text("No hay comprobaciones disponibles.")
                    else -> key(cursors, attempt) {
                        LazyColumn(Modifier.weight(1f, fill = false), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(data.trips, key = { it.id }) { trip -> TripSummary(trip, id) }
                        }
                    }
                }
                if (data != null || failed) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        TextButton(enabled = ready && cursors.size > 1, onClick = { cursors = cursors.dropLast(1) }) {
                            Text("Anterior")
                        }
                        Text("Pág. ${cursors.size}")
                        TextButton(enabled = ready && data?.next_cursor != null,
                            onClick = { data?.next_cursor?.let { cursors = cursors + it } }) { Text("Ver más") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Cerrar") } },
        dismissButton = {
            TextButton(enabled = ready && (failed || page != null), onClick = { attempt++ }) {
                Text(if (failed) "Reintentar" else "Actualizar")
            }
        }
    )
}

@Composable
private fun TripSummary(trip: ParqueTrip, reportId: Long) {
    var expanded by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Viaje #${trip.trip_id} · ${trip.plates ?: "Sin placas"}", style = MaterialTheme.typography.titleSmall)
            Text(listOfNotNull("Comprobación #${trip.id}", trip.departure?.take(10), trip.state).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall)
            Text("Gastos $ ${trip.total}", color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleMedium)
            Text("Fondos $ ${trip.funds} · Saldo $ ${trip.balance}", style = MaterialTheme.typography.bodySmall)
            if (trip.difference.toBigDecimalOrNull()?.signum() != 0) {
                Text("Diferencia con el desglose $ ${trip.difference}", color = MaterialTheme.colorScheme.error)
            }
            if (trip.expenses.isEmpty()) Text("Sin gastos desglosados")
            else TextButton(onClick = { expanded = !expanded }) {
                Text(if (expanded) "Ocultar desglose" else "Ver desglose (${trip.expenses.size})")
            }
            if (expanded) trip.expenses.forEach { expense ->
                HorizontalDivider()
                Text("${expense.concept} · $ ${expense.amount}", style = MaterialTheme.typography.titleSmall)
                Text(listOfNotNull(expense.expense_date, expense.category_label, expense.payment).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall)
                expense.imported_report_id?.let { target ->
                    Text(if (target == reportId) "Importado en este reporte" else "Importado en reporte #$target",
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
