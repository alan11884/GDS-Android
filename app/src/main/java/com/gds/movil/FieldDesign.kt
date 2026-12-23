package com.gds.movil

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val Ink = Color(0xFFF6F9FF)
private val Blue = Sky
private val Muted = AdminMuted
private val BlueTint = Color(0xFF153860)
private val Amber = Color(0xFFFFD458)
private val Sand = Color(0xFF392D12)
private val Green = Color(0xFF8FF0C4)
private val Mint = Color(0xFF0D302B)

@Composable
fun GdsTheme(content: @Composable () -> Unit) {
    val type = Typography()
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Blue, onPrimary = Color(0xFF060F1B), primaryContainer = BlueTint, onPrimaryContainer = Blue,
            secondary = Emerald, onSecondary = Night, tertiary = Lavender, onTertiary = Night, secondaryContainer = BlueTint, onSecondaryContainer = Ink,
            background = Night, onBackground = Ink, surface = Deck,
            surfaceContainerLowest = Color(0xFF060F1B), surfaceContainerLow = Deck,
            surfaceContainer = Color(0xFF162B43), surfaceContainerHigh = Color(0xFF162B43),
            surfaceContainerHighest = Color(0xFF162844), surfaceVariant = Color(0xFF162B43),
            onSurface = Ink, onSurfaceVariant = Muted, outline = Color(0xFF6484A4),
            outlineVariant = Edge, error = Color(0xFFFF9C9C)
        ),
        typography = type.copy(
            headlineSmall = type.headlineSmall.copy(fontWeight = FontWeight.Bold),
            titleLarge = type.titleLarge.copy(fontSize = 21.sp, lineHeight = 25.sp, letterSpacing = (-0.35).sp, fontWeight = FontWeight.Bold),
            titleMedium = type.titleMedium.copy(fontSize = 17.sp, lineHeight = 21.sp, letterSpacing = 0.sp, fontWeight = FontWeight.Bold),
            labelLarge = type.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
            bodyLarge = type.bodyLarge.copy(letterSpacing = 0.sp, lineHeight = 22.sp),
            bodyMedium = type.bodyMedium.copy(fontSize = 15.sp, lineHeight = 20.sp, letterSpacing = 0.sp),
            bodySmall = type.bodySmall.copy(fontSize = 14.sp, lineHeight = 19.sp, letterSpacing = 0.sp)
        ),
        shapes = Shapes(extraSmall = RoundedCornerShape(9.dp), small = RoundedCornerShape(13.dp), medium = RoundedCornerShape(17.dp)),
        content = content
    )
}

@Composable
fun BrandBar(userName: String, busy: Boolean, report: CachedReport?, back: () -> Unit, onSync: () -> Unit) {
    Surface(color = Color(0xFF060F1B), contentColor = Ink) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (report != null) IconButton(onClick = back) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver a reportes")
            } else Image(painterResource(R.drawable.gds_header), null,
                Modifier.size(40.dp).clip(CircleShape).background(Color.White))
            Column(Modifier.weight(1f)) {
                Text(if (report == null) "GDS" else "Reporte #${report.id}", style = MaterialTheme.typography.titleMedium, letterSpacing = 1.sp)
                Text(if (report == null) userName else report.cliente ?: "Sin cliente", color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            FilledTonalButton(onClick = onSync, enabled = !busy,
                    modifier = Modifier.heightIn(min = 48.dp), shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = BlueTint, contentColor = Ink),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                    Icon(Icons.Default.Refresh, "Actualizar y sincronizar")
                    if (report == null && LocalDensity.current.fontScale <= 1.2f) Text("Sincronizar", Modifier.padding(start = 6.dp))
                }
        }
    }
}

@Composable
fun ConnectionStrip(online: Boolean) {
    val ink = if (online) Green else Amber
    Surface(color = if (online) Mint else Sand, contentColor = ink) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically) {
            SignalDot(ink)
            Text(if (online) "Servidor disponible" else "Modo sin conexión",
                Modifier.padding(start = 7.dp), fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun FieldNavigation(current: String, select: (String) -> Unit) {
    val tabs = listOf("Inicio" to Icons.Default.Home, "Reportes" to Icons.AutoMirrored.Filled.List,
        "Módulos" to Icons.Default.Menu, "Cola" to Icons.Default.DateRange, "Conexión" to Icons.Default.Settings)
    Surface(color = Color(0xFF060F1B), shadowElevation = 6.dp) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = maxOf(maxWidth / tabs.size, 64.dp * LocalDensity.current.fontScale)
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                tabs.forEach { (name, icon) ->
                    val active = current == name
                    TextButton(onClick = { select(name) },
                        modifier = Modifier.width(width).padding(2.dp).heightIn(min = 60.dp)
                            .then(if (active) Modifier.background(BlueTint, MaterialTheme.shapes.small)
                                .border(1.dp, Color(0x428EC5FF), MaterialTheme.shapes.small) else Modifier).semantics { selected = active },
                        contentPadding = PaddingValues(vertical = 6.dp), shape = MaterialTheme.shapes.small) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.padding(vertical = 3.dp)) {
                                Icon(icon, null, tint = Blue)
                            }
                            Text(name, color = if (active) Ink else Color(0xFF8DA9CB), fontSize = 13.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Panel(content: @Composable ColumnScope.() -> Unit) {
    RecordSurface() {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable
fun SectionTitle(title: String) {
    SectionBar(title)
}

@Composable
fun DetailLine(label: String, value: String) {
    Column {
        ReportLabel(label)
        Text(value, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun ReportCard(r: CachedReport, open: () -> Unit) {
    val (label, background, ink) = when (r.status) {
        "asignado" -> Triple("Asignado", MaterialTheme.colorScheme.secondaryContainer, Ink)
        "en_progreso" -> Triple("En progreso", Sand, Amber)
        "completado" -> Triple("Completado", Mint, Green)
        else -> Triple(r.status ?: "Sin estado", MaterialTheme.colorScheme.surfaceVariant, Muted)
    }
    RecordSurface(open) {
        BoxWithConstraints(Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(12.dp, 8.dp)) {
            val stacked = maxWidth < 270.dp * LocalDensity.current.fontScale || label.length > 14
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(r.cliente ?: "Sin cliente", Modifier.weight(1f), color = Ink,
                        fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 21.sp,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (!stacked) StatusLabel(label, background, ink)
                }
                Row(verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("#${r.id}", color = Blue, fontWeight = FontWeight.Bold,
                        fontSize = 13.sp, lineHeight = 18.sp)
                    Text(r.tipoServicio ?: "Servicio", Modifier.weight(1f), color = Muted,
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, "Abrir servicio", Modifier.size(18.dp), tint = Blue)
                }
                if (stacked) StatusLabel(label, background, ink)
            }
        }
    }
}

@Composable
private fun StatusLabel(label: String, background: Color, ink: Color) {
    Text(label, Modifier.background(background, RoundedCornerShape(7.dp)).padding(8.dp, 3.dp),
        color = ink, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold)
}
