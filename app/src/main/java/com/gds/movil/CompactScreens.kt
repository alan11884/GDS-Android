package com.gds.movil

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonParser

@Composable
internal fun CompactGrid(modifier: Modifier, content: LazyGridScope.() -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(320.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
internal fun CompactTitle(title: String, count: Int? = null) {
    SectionBar(title) { if (count != null) CountBadge(count) }
}

@Composable
private fun CountBadge(count: Int) {
    Text(count.toString(), Modifier.background(MaterialTheme.colorScheme.primaryContainer,
        MaterialTheme.shapes.small).padding(9.dp, 2.dp), color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.labelLarge)
}

@Composable
internal fun CompactCard(header: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    RecordSurface {
        header?.invoke()
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp), content = content)
    }
}

@Composable
internal fun EmptyRecords(message: String) {
    CompactCard {
        Row(Modifier.heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(Icons.Default.Info, null, Modifier.size(23.dp), tint = Sky)
            Text(message, color = AdminMuted, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
internal fun RecordFields(fields: List<Pair<String, String>>, previewLines: Int = 3) {
    if (fields.isEmpty()) return
    var expanded by rememberSaveable { mutableStateOf(false) }
    var overflow by remember(fields, previewLines) { mutableStateOf(false) }
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val values = remember(fields, labelColor) {
        buildAnnotatedString {
            fields.forEachIndexed { i, (key, value) ->
                if (i > 0) append("\n")
                withStyle(SpanStyle(color = labelColor)) {
                    append(key.replace('_', ' ').replaceFirstChar { it.uppercase() })
                    append("  ")
                }
                withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(value) }
            }
        }
    }
    Text(values, Modifier.fillMaxWidth(), fontSize = 15.sp, lineHeight = 21.sp,
        maxLines = if (expanded) Int.MAX_VALUE else previewLines, overflow = TextOverflow.Ellipsis,
        onTextLayout = { if (!expanded) overflow = it.hasVisualOverflow })
    if (expanded || overflow) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .semantics { stateDescription = if (expanded) "Expandido" else "Contraído" }
            .clickable(role = Role.Button) { expanded = !expanded },
            verticalAlignment = Alignment.CenterVertically) {
            Text(if (expanded) "Ver menos" else "Ver detalles", Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(Icons.Default.ArrowDropDown, null, Modifier.rotate(if (expanded) 180f else 0f),
                tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
internal fun ModuleOverview(modifier: Modifier, names: Map<String, String>, module: String,
                            rows: List<ModuleRow>, select: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val records = remember(rows, module) { rows.filter { it.module == module } }
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp)) {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                shape = MaterialTheme.shapes.small) {
                Icon(Icons.Default.Menu, null, Modifier.size(20.dp))
                Text(names[module] ?: "Elegir módulo", Modifier.weight(1f).padding(horizontal = 10.dp),
                    style = MaterialTheme.typography.titleMedium)
                CountBadge(records.size)
                Icon(Icons.Default.ArrowDropDown, null)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                names.forEach { (key, label) ->
                    DropdownMenuItem(text = { Text(label) }, onClick = { select(key); expanded = false })
                }
            }
        }
        CompactGrid(Modifier.weight(1f)) {
            if (records.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyRecords("Sin registros disponibles para esta cuenta.")
            }
            items(records, key = { "${it.module}:${it.id}" }) { row ->
                val fields = remember(row.payload) {
                    JsonParser.parseString(row.payload).asJsonObject.entrySet().mapNotNull { (key, value) ->
                        if (value.isJsonNull) null else key to if (value.isJsonPrimitive) value.asString else value.toString()
                    }
                }
                CompactCard {
                    if (fields.isEmpty()) Text("#${row.id}") else RecordFields(fields)
                }
            }
        }
    }
}

@Composable
internal fun QueueAction(label: String, enabled: Boolean, click: () -> Unit) {
    OutlinedButton(onClick = click, enabled = enabled, shape = MaterialTheme.shapes.small,
        modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
        Text(label)
    }
}

@Composable
private fun ConnectionLine(icon: ImageVector, title: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, null, Modifier.size(34.dp).background(MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.shapes.extraSmall).padding(7.dp), tint = Sky)
        Column(Modifier.weight(1f)) { DetailLine(title, value) }
    }
}

@Composable
internal fun ConnectionOverview(server: String, lastSync: String, online: Boolean, busy: Boolean,
                                logout: () -> Unit) {
    FormGroup("Estado de la conexión", step = 1, fixed = true) {
        Text(if (online) "Última comprobación exitosa" else "Los datos locales pueden estar desactualizados",
            style = MaterialTheme.typography.labelLarge, color = if (online) Color(0xFF8FF0C4) else Color(0xFFFFD458))
        HorizontalDivider()
        ConnectionLine(Icons.Default.Settings, "Servidor", server)
        ConnectionLine(Icons.Default.Refresh, "Última descarga en esta ejecución", lastSync.ifBlank { "Sin registro" })
    }
    FormGroup("Sesión", step = 2, fixed = true) {
        Text("Puedes consultar datos sin conexión hasta 24 horas después de la última validación. Para cambiar de servidor, cierra sesión.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedButton(onClick = logout, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            shape = MaterialTheme.shapes.small) { Text("Cerrar sesión") }
    }
}
