package com.gds.movil

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Sky = Color(0xFF89CCFF)
internal val Emerald = Color(0xFF5EE3B2)
internal val Gold = Color(0xFFFFD06F)
internal val Lavender = Color(0xFFB7A6FF)
internal val AdminMuted = Color(0xFFB4C7DE)

internal data class AdminSection(val key: String, val title: String, val icon: ImageVector,
                                 val color: Color, val short: String = title)

internal val adminSections = listOf(
    AdminSection("Inicio", "Inicio", Icons.Default.Home, Sky),
    AdminSection("levantamientos", "Site Surveys", Icons.Default.Place, Sky, "Surveys"),
    AdminSection("cotizaciones", "Cotizaciones", Icons.Default.ShoppingCart, Emerald, "Cotiz."),
    AdminSection("Reportes", "Reportes", Icons.AutoMirrored.Filled.List, Gold),
    AdminSection("Monitoreo", "Monitoreo", Icons.Default.LocationOn, Sky, "Monit."),
    AdminSection("visitas", "Visitas", Icons.Default.DateRange, Lavender),
    AdminSection("fotograficos", "Fotográficos", Icons.Default.Face, Sky),
    AdminSection("memorias", "Memorias", Icons.Default.Build, Lavender),
    AdminSection("notificaciones", "Notificaciones", Icons.Default.Notifications, Gold),
    AdminSection("usuarios", "Usuarios", Icons.Default.Person, Emerald),
    AdminSection("Cola", "Cola", Icons.Default.Refresh, Gold),
    AdminSection("Conexión", "Conexión", Icons.Default.Settings, Sky)
).associateBy { it.key }

internal val operationalSections = listOf("Inicio", "levantamientos", "cotizaciones", "Reportes",
    "Monitoreo", "visitas", "fotograficos", "memorias", "notificaciones", "Cola", "Conexión")
    .map { adminSections.getValue(it) }

@Composable
internal fun AdminAvatar(user: User, online: Boolean) {
    val vm = LocalOperationsVm.current
    val photo = vm?.userPhotoCache?.get(user.id)
    LaunchedEffect(user.id) {
        if (vm != null && user.id > 0L && !vm.userPhotoCache.containsKey(user.id)) {
            vm.loadUserPhoto(user.id)
        }
    }
    Box(
        Modifier
            .size(38.dp)
            .background(
                Brush.linearGradient(listOf(Color(0xFF3B82F6), Color(0xFF1250A8))),
                RoundedCornerShape(12.dp)
            ),
        contentAlignment = Alignment.Center
    ) {
        if (photo != null) {
            Image(
                bitmap = photo.asImageBitmap(),
                contentDescription = "Foto de perfil de ${user.name}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp))
            )
        } else {
            Text(
                user.name.ifBlank { user.username }.take(1).uppercase(),
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp
            )
        }
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(12.dp)
                .background(if (online) Emerald else Gold, CircleShape)
                .border(2.dp, Color(0xFF0B1527), CircleShape)
        )
    }
}

@Composable
internal fun PanelBar(user: User, report: CachedReport?, online: Boolean, busy: Boolean,
                      back: () -> Unit, sync: () -> Unit, notifications: () -> Unit, menu: () -> Unit) {
    Row(Modifier.fillMaxWidth()
        .then(if (report == null) Modifier.background(Color(0xFF0B192B)) else
            Modifier.background(Brush.horizontalGradient(listOf(Color(0xFF08111F), Color(0xFF0C182B), Color(0xFF102F52)))))
        .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (report != null) IconButton(onClick = back) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver a reportes")
        } else Image(painterResource(R.drawable.gds_header), null,
            Modifier.padding(horizontal = 5.dp).size(36.dp).clip(CircleShape).background(Color.White))
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(if (report == null) "GDS" else "Reporte #${report.id}",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (report == null) user.name else report.cliente ?: "Sin cliente",
                color = AdminMuted, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = sync, enabled = !busy) { Icon(Icons.Default.Refresh, "Actualizar y sincronizar", tint = if (busy) AdminMuted else Sky) }
        IconButton(onClick = notifications) { Icon(Icons.Default.Notifications, "Notificaciones") }
        Box(Modifier.size(48.dp).semantics { contentDescription = "Menú de perfil" }
            .clickable(role = Role.Button, onClick = menu), contentAlignment = Alignment.Center) {
            AdminAvatar(user, online)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PanelNavigation(current: String, user: User, online: Boolean, busy: Boolean,
                             menuOpen: Boolean, menu: (Boolean) -> Unit,
                             navigate: (String) -> Unit, logout: () -> Unit) {
    val sections = when (user.role) {
        "admin" -> adminSections.values.toList()
        "cotizadores", "cotizador", "soporte_tecnico", "admin_ventas", "tecnico", "tecnicos" -> operationalSections
        else -> projectSections
    }
    val main = sections.takeWhile { it.key != "visitas" }
    val more = AdminSection("Más", "Más", Icons.Default.Menu, Sky)
    val selected = if (main.any { it.key == current }) current else more.key
    BoxWithConstraints(Modifier.fillMaxWidth().background(sectionHeader)) {
        val width = maxOf(maxWidth / (main.size + 1), 64.dp * LocalDensity.current.fontScale)
        Row(Modifier.horizontalScroll(rememberScrollState()).selectableGroup()) {
            (main + more).forEach { section ->
                val active = section.key == selected
                Column(Modifier.width(width).padding(vertical = 2.dp).clip(MaterialTheme.shapes.small)
                    .selectable(active, role = Role.Tab) {
                        if (section == more) menu(true) else navigate(section.key)
                    }.padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(52.dp, 28.dp).clip(CircleShape)
                        .then(if (active) Modifier.background(ActionBlue) else Modifier),
                        contentAlignment = Alignment.Center) {
                        Icon(section.icon, null, tint = if (active) Color.White else AdminMuted,
                            modifier = Modifier.size(21.dp))
                    }
                    Text(section.short, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) Sky else AdminMuted)
                }
            }
        }
    }
    if (menuOpen) ModalBottomSheet(onDismissRequest = { menu(false) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Night) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                AdminAvatar(user, online)
                Column(Modifier.weight(1f)) {
                    Text(user.name, style = MaterialTheme.typography.titleMedium)
                    Text(user.email, color = AdminMuted, style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = { menu(false) }) { Icon(Icons.Default.Close, "Cerrar menú") }
            }
            SectionBar("Módulos del sistema")
            val columns = if (LocalDensity.current.fontScale > 1.3f) 1 else 2
            sections.chunked(columns).forEach { group ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    group.forEach { section ->
                        Row(Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                            .background(if (section.key == current) sectionHeader else sectionFill)
                            .border(1.dp, if (section.key == current) Sky else sectionBorder, MaterialTheme.shapes.small)
                            .clickable(role = Role.Button) { menu(false); navigate(section.key) }
                            .heightIn(min = 52.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            if (section.key == "fotograficos") Icon(painterResource(R.drawable.ic_evidence_gallery),
                                null, Modifier.size(20.dp), tint = section.color)
                            else Icon(section.icon, null, Modifier.size(20.dp), tint = section.color)
                            Text(section.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
            OutlinedButton(onClick = { menu(false); logout() }, enabled = !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.small) {
                Text("Cerrar sesión", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
