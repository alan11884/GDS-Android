package com.gds.movil

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Night = Color(0xFF07111E)
internal val Deck = Color(0xFF102136)
internal val Edge = Color(0xFF29415A)
internal val ActionBlue = Brush.horizontalGradient(listOf(Color(0xFF1553BE), Color(0xFF1067B5)))

// Contornos de levantamiento en el margen derecho, detrás del contenido.
internal fun Modifier.surveyLines(accent: Color) = drawWithCache {
    val unit = 1.dp.toPx()
    val cx = size.width - 28 * unit
    val cy = 28 * unit
    val ink = Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = .22f)),
        size.width * .52f, size.width)
    val lines = Path().apply {
        repeat(13) { i ->
            val r = (15f + i * 10f) * unit
            moveTo(cx - r, cy)
            cubicTo(cx - r, cy - .8f*r, cx + .4f*r, cy - 1.4f*r, cx + r, cy)
            cubicTo(cx + 1.4f*r, cy + r, cx - .7f*r, cy + 1.5f*r, cx - r, cy)
            close()
        }
    }
    val stroke = Stroke(.9f * unit)
    onDrawBehind {
        drawPath(lines, ink, style = stroke)
        drawCircle(accent.copy(alpha = .5f), 3 * unit, Offset(cx, cy))
    }
}

@Composable
internal fun GdsHeader(title: String, subtitle: String?, accent: Color = Sky,
                       role: String? = null, leading: (@Composable () -> Unit)? = null,
                       trailing: (@Composable () -> Unit)? = null,
                       content: (@Composable () -> Unit)? = null) {
    val shape = MaterialTheme.shapes.medium
    Column(Modifier.fillMaxWidth().clip(shape)
        .background(sectionHeader).border(1.dp, sectionBorder, shape)
        .drawWithCache {
            val width = 4.dp.toPx()
            onDrawBehind { drawRect(accent, size = size.copy(width = width)) }
        }
        .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            leading?.invoke()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (role != null) Text(role.uppercase(), color = accent, fontSize = 11.sp,
                    lineHeight = 15.sp, letterSpacing = 1.3.sp, fontWeight = FontWeight.Bold)
                Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White)
                if (!subtitle.isNullOrBlank()) Text(subtitle, color = Color(0xFFD1E3F6),
                    style = MaterialTheme.typography.bodySmall)
            }
            trailing?.invoke()
        }
        content?.invoke()
    }
}

@Composable
internal fun MetricTile(label: String, count: Int, icon: ImageVector, accent: Color,
                        modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val shape = MaterialTheme.shapes.small
    Column(modifier.clip(shape).background(sectionFill).border(1.dp, sectionBorder, shape)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .padding(horizontal = 10.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(icon, null, Modifier.size(28.dp).background(accent.copy(alpha = .14f),
                MaterialTheme.shapes.extraSmall).padding(5.dp), tint = accent)
            Text(count.toString(), Modifier.weight(1f), fontWeight = FontWeight.Bold,
                fontSize = 22.sp, lineHeight = 26.sp)
            if (onClick != null) Icon(Icons.AutoMirrored.Filled.ArrowForward, null,
                Modifier.size(16.dp), tint = AdminMuted)
        }
        Text(label, color = Color(0xFFD0DEEE), fontSize = 13.sp,
            lineHeight = 17.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun SignalDot(tint: Color) {
    Box(Modifier.size(14.dp).background(tint.copy(alpha = .16f), CircleShape),
        contentAlignment = Alignment.Center) {
        Box(Modifier.size(7.dp).background(tint, CircleShape))
    }
}

@Composable
internal fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = Color(0xFF0D2038), unfocusedContainerColor = Color(0xFF091829),
    disabledContainerColor = Night, disabledTextColor = AdminMuted,
    disabledLabelColor = AdminMuted, disabledBorderColor = Edge,
    unfocusedLabelColor = Color(0xFFC5D7ED), focusedBorderColor = Sky,
    unfocusedBorderColor = Color(0xFF57718F)
)

@Composable
internal fun RecordSurface(onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Column(Modifier.fillMaxWidth().clip(shape).background(sectionFill)
        .border(1.dp, sectionBorder, shape)
        .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClick = onClick)),
        content = content)
}

@Composable
internal fun RecordHeader(title: String, tint: Color = Sky, status: (@Composable () -> Unit)? = null) {
    val band = Modifier.fillMaxWidth().background(sectionHeader).padding(horizontal = 12.dp, vertical = 6.dp)
    if (status != null && LocalDensity.current.fontScale > 1.25f) {
        Column(band, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = tint)
            status()
        }
    } else {
        Row(band, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = tint)
            status?.invoke()
        }
    }
    HorizontalDivider(color = sectionBorder)
}
