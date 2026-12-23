package com.gds.movil

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp

@Composable
internal fun ServiceTabs(page: Int, select: (Int) -> Unit) {
    val labels = listOf("Visita", "Informe", "Fotos y cierre")
    Row(Modifier.fillMaxWidth().selectableGroup()
        .background(sectionHeader, MaterialTheme.shapes.small)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.small)
        .padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { index, label ->
            val active = index == page
            val tint = MaterialTheme.colorScheme
            Box(Modifier.weight(if (index == 2) 1.5f else 1f)
                .heightIn(min = 48.dp)
                .clip(MaterialTheme.shapes.small)
                .then(if (active) Modifier.background(ActionBlue) else Modifier)
                .selectable(active, role = Role.Tab, onClick = { select(index) }),
                contentAlignment = Alignment.Center) {
                Text(label, style = MaterialTheme.typography.labelLarge, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    color = if (active) Color.White else tint.onSurfaceVariant)
            }
        }
    }
}

internal val sectionBorder = Color(0x477DBEFF)
internal val sectionFill = Brush.verticalGradient(listOf(Color(0xFF152030), Color(0xFF0F1828)))
internal val sectionHeader = Brush.linearGradient(listOf(Color(0xFF0F1F34), Color(0xFF0A1424), Color(0xFF153155)))

@Composable
internal fun SectionHeading(title: String, step: Int? = null, summary: String? = null,
                            modifier: Modifier = Modifier, muted: Boolean = false,
                            trailing: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().background(sectionHeader).then(modifier)
        .heightIn(min = 44.dp).padding(horizontal = 10.dp, vertical = if (trailing == null) 6.dp else 3.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        if (step != null) {
            val badge = MaterialTheme.shapes.extraSmall
            Box(Modifier.sizeIn(minWidth = 32.dp, minHeight = 32.dp).clip(badge)
                .then(if (muted) Modifier.background(Color(0x292F8CFF)) else Modifier.background(ActionBlue))
                .border(1.dp, sectionBorder, badge), contentAlignment = Alignment.Center) {
                Text(step.toString(), color = if (muted) Sky else Color.White, fontWeight = FontWeight.Black)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, Modifier.semantics { heading() }, fontWeight = FontWeight.ExtraBold,
                fontSize = 16.sp, lineHeight = 20.sp, color = Color(0xFFF8FBFF))
            if (!summary.isNullOrBlank()) {
                Text(summary, color = AdminMuted, fontSize = 13.sp, lineHeight = 17.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing?.invoke()
    }
}

@Composable
internal fun SectionBar(title: String, step: Int? = null, trailing: (@Composable () -> Unit)? = null) {
    val shape = MaterialTheme.shapes.small
    Box(Modifier.fillMaxWidth().clip(shape).border(1.dp, sectionBorder, shape)) {
        SectionHeading(title, step, trailing = trailing)
    }
}

@Composable
internal fun FormGroup(title: String, summary: String? = null, initiallyOpen: Boolean = false,
                       step: Int? = null, fixed: Boolean = false,
                       content: @Composable ColumnScope.() -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(initiallyOpen) }
    val open = fixed || expanded
    val shape = MaterialTheme.shapes.medium
    Column(Modifier.fillMaxWidth().clip(shape).background(sectionFill).border(1.dp, sectionBorder, shape)) {
        val toggle = if (fixed) Modifier else Modifier
            .semantics { stateDescription = if (open) "Expandido" else "Contraído" }
            .clickable(role = Role.Button) { expanded = !expanded }
        SectionHeading(title, step, if (!open || fixed) summary else null,
            toggle.heightIn(min = 50.dp), muted = step == 3 || step == 6 || step == 7) {
            if (!fixed) Icon(Icons.Default.KeyboardArrowDown, null,
                Modifier.rotate(if (open) 180f else 0f), tint = Sky)
        }
        if (open) {
            HorizontalDivider(color = sectionBorder)
            Column(Modifier.fillMaxWidth().padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
        }
    }
}

@Composable
internal fun ReportLabel(label: String) {
    Text(label.uppercase(), color = Color(0xFFBACDE5), fontSize = 12.sp, lineHeight = 16.sp,
        letterSpacing = .7.sp, fontWeight = FontWeight.Bold)
}

@Composable
internal fun ReportInput(label: String, value: String, enabled: Boolean, hint: String = "",
                         lines: Int = 1, maxLines: Int = Int.MAX_VALUE, singleLine: Boolean = false,
                         icon: ImageVector? = null, transform: VisualTransformation = VisualTransformation.None,
                         change: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ReportLabel(label)
        OutlinedTextField(value, change, enabled = enabled, minLines = lines, maxLines = maxLines,
            singleLine = singleLine, visualTransformation = transform,
            leadingIcon = icon?.let { image -> { Icon(image, null, tint = Sky) } },
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            shape = MaterialTheme.shapes.small, colors = fieldColors(),
            placeholder = { if (hint.isNotEmpty()) Text(hint, style = MaterialTheme.typography.bodySmall,
                color = AdminMuted) })
    }
}

@Composable
internal fun ServiceMode(value: String?, enabled: Boolean, select: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        ReportLabel("Tipo de servicio")
        Row(Modifier.fillMaxWidth().selectableGroup().background(Night, MaterialTheme.shapes.small)
            .border(1.dp, sectionBorder, MaterialTheme.shapes.small).padding(3.dp)) {
            listOf("Programado", "Falla").forEach { mode ->
                val active = value == mode
                Row(Modifier.weight(if (mode == "Programado") 1.35f else 1f)
                    .clip(MaterialTheme.shapes.extraSmall)
                    .then(if (active) Modifier.background(ActionBlue) else Modifier)
                    .selectable(active, enabled, Role.RadioButton) { select(mode) }
                    .heightIn(min = 48.dp).padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    if (active) Icon(Icons.Default.Check, null, Modifier.size(18.dp), tint = Color.White)
                    Text(mode, Modifier.padding(start = 3.dp), style = MaterialTheme.typography.labelLarge,
                        color = if (active) Color.White else AdminMuted)
                }
            }
        }
    }
}

@Composable
internal fun FieldPair(first: @Composable () -> Unit, second: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 300.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { first() }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) { second() }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { first(); second() }
        }
    }
}

@Composable
internal fun ReportDetails(report: CachedReport) {
    with(report) {
        DetailLine("Cliente", cliente ?: "Sin datos")
        if (!clienteContacto.isNullOrBlank()) DetailLine("Preguntar por", clienteContacto)
        if (!clienteTelefono.isNullOrBlank()) DetailLine("Teléfono", clienteTelefono)
        FieldPair({ DetailLine("Estado", status ?: "Sin datos") }, { DetailLine("Fecha", fecha ?: "Sin datos") })
        DetailLine("Servicio", tipoServicio ?: "Sin datos")
        if (!instDescripcion.isNullOrBlank()) DetailLine("Qué se realizará", instDescripcion)
        DetailLine("Dirección", direccion ?: "Sin datos")
        DetailLine("Ciudad", ciudad ?: "Sin datos")
        ReportLocationAndContactActions(report)
        DetailLine("Notas", notas ?: "Sin datos")
    }
}
