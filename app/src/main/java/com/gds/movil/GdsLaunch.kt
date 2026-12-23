package com.gds.movil

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun GdsLaunch(firstLaunch: Boolean, content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(firstLaunch && ValueAnimator.areAnimatorsEnabled()) }
    Box(Modifier.fillMaxSize()) {
        // Start loading the session underneath the animation.
        Box(if (visible) Modifier.clearAndSetSemantics {} else Modifier) { content() }
        if (visible) {
            val clock = remember { Animatable(0f) }
            LaunchedEffect(Unit) {
                clock.animateTo(1f, tween(1550, easing = LinearEasing))
                visible = false
            }
            LaunchArtwork { clock.value }
        }
    }
}

@Composable
private fun LaunchArtwork(time: () -> Float) {
    fun phase(start: Float, end: Float) = ((time() - start) / (end - start)).coerceIn(0f, 1f)
    fun reveal() = FastOutSlowInEasing.transform(phase(0.08f, 0.54f))
    fun caption() = LinearOutSlowInEasing.transform(phase(0.31f, 0.66f))
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = 1f - FastOutSlowInEasing.transform(phase(0.79f, 1f)) }
            .background(Color(0xFF050B14))
            .pointerInput(Unit) {
                awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val light = reveal()
            drawRect(Brush.radialGradient(
                listOf(Color(0xFF1558A1), Color(0xFF0B2952), Color(0x000B2952)),
                center = Offset(size.width * (0.30f + 0.2f * light), center.y - 50.dp.toPx()),
                radius = size.minDimension * 1.15f
            ), alpha = 0.76f * light)
            val span = size.maxDimension
            val shift = (1f - light) * 80.dp.toPx()
            listOf(-156f, 165f).forEach { y ->
                val mid = center.y + y.dp.toPx() + shift
                drawLine(Color(0xFF59BCFF), Offset(center.x - span, mid + span * 0.61f),
                    Offset(center.x + span, mid - span * 0.61f), 36.dp.toPx(), alpha = 0.045f * light)
            }
        }
        Image(
            painterResource(R.drawable.gds_icon_foreground), "GDS",
            Modifier.size(288.dp).graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
                val scale = 1f + 0.32f * reveal()
                scaleX = scale
                scaleY = scale
                translationY = -16.dp.toPx() * reveal()
            }.drawWithContent {
                drawContent()
                val x = size.width * (0.05f + 0.9f * phase(0.18f, 0.68f))
                val band = size.width * 0.16f
                drawRect(Brush.linearGradient(
                    listOf(Color.Transparent, Color(0xFF75D9FF), Color.White, Color.Transparent),
                    start = Offset(x - band, center.y), end = Offset(x + band, center.y + band * 0.8f)
                ), blendMode = BlendMode.SrcAtop)
            }
        )
        Row(Modifier.graphicsLayer {
            alpha = caption()
            translationY = (44f - 10f * caption()).dp.toPx()
        }, verticalAlignment = Alignment.CenterVertically) {
            fun bar(left: Boolean) = Modifier.width(38.dp).height(1.dp).graphicsLayer {
                scaleX = caption()
                transformOrigin = TransformOrigin(if (left) 1f else 0f, 0.5f)
            }.background(Brush.horizontalGradient(
                listOf(Color.Transparent, Color(0xFF68D4FF)).let { if (left) it else it.reversed() }
            ))
            Spacer(bar(true))
            Text("MÓVIL", Modifier.padding(start = 14.dp, end = 9.dp), color = Color(0xFFB6E9FF),
                fontSize = 13.sp, letterSpacing = 5.sp, fontWeight = FontWeight.SemiBold)
            Spacer(bar(false))
        }
    }
}
