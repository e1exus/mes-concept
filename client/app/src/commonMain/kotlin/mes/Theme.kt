package mes

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.selection.selectable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

internal val Paper = Color(0xFFF1F3F2)
internal val Canvas = Color(0xFFE9EBEA)
internal val Soft = Color(0xFFE5E8E6)
internal val Line = Color(0xFFBEC7C1)
internal val Ink = Color(0xFF202624)
internal val Muted = Color(0xFF4F5853)
internal val Olive = Color(0xFF48562E)
internal val Tint = Color(0xFFD6E5C5)
internal val Danger = Color(0xFF912F32)
internal val Gap = 12.dp
internal val Shape = RoundedCornerShape(22.dp)

internal fun Modifier.raised(radius: Int = 13, color: Color = Paper, large: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius.dp)
    val d = if (large) 8.dp else 4.dp
    return dropShadow(shape, Shadow(d * 2.4f, Color(0x2939463F), offset = DpOffset(d, d)))
        .dropShadow(shape, Shadow(d * 2, Color(0xB0FFFFFF), offset = DpOffset(-d, -d)))
        .clip(shape).background(color).border(1.dp, if (color == Paper || color == Color.White) Color(0xFFC9D2CC) else Ink.copy(alpha = .14f), shape)
}

internal fun Modifier.well(color: Color = Soft): Modifier {
    val shape = RoundedCornerShape(13.dp)
    return clip(shape).background(color).border(1.dp, Line.copy(alpha = .7f), shape)
        .innerShadow(shape, Shadow(7.dp, Color(0x23373737), offset = DpOffset(3.dp, 3.dp)))
        .innerShadow(shape, Shadow(8.dp, Color(0xB8FFFFFF), offset = DpOffset((-3).dp, (-3).dp)))
}

@Composable
internal fun Segments(left: String, right: String, second: Boolean, modifier: Modifier = Modifier, select: (Boolean) -> Unit) {
    Box(modifier.well().padding(4.dp)) {
        SlidingHighlight(if (second) 1 else 0, 2, Modifier.raised(10, Color.White))
        Row(Modifier.width(IntrinsicSize.Max)) {
            listOf(left, right).forEachIndexed { index, text ->
                val active = second == (index == 1)
                val color by animateColorAsState(if (active) Ink else Muted, tween(240))
                Box(Modifier.weight(1f).heightIn(min = 40.dp)
                    .selectable(active, interactionSource = null, indication = null, role = Role.RadioButton) { if (!active) select(index == 1) }
                    .padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Text(text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
                }
            }
        }
    }
}

@Composable
internal fun BoxScope.SlidingHighlight(index: Int, count: Int, surface: Modifier) {
    val position = animateFloatAsState(index.toFloat(), tween(340))
    Box(Modifier.matchParentSize()) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(1f / count)
            .graphicsLayer { translationX = size.width * position.value }.then(surface))
    }
}

@Composable
internal fun Initials(name: String, id: Long?, size: Int = 30) {
    val colors = listOf(Tint, Color(0xFFD6E4EB), Color(0xFFE8DFD1), Color(0xFFE5DEEC))
    Box(Modifier.size(size.dp).background(colors[((id ?: 1L) - 1).mod(4)], CircleShape)
        .border(1.dp, Paper, CircleShape), contentAlignment = Alignment.Center) {
        Text(name.split(' ').take(2).joinToString("") { it.take(1) }.uppercase(),
            color = Ink, fontSize = (size / 3).sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun Split(primary: @Composable () -> Unit, secondary: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= 580.dp) Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Column(Modifier.weight(1.7f), verticalArrangement = Arrangement.spacedBy(16.dp)) { primary() }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) { secondary() }
        } else Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { primary(); secondary() }
    }
}
