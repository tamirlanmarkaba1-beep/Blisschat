package com.bliss.blisschat.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bliss.blisschat.data.economy.Shop
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A nickname in the style the user bought (colour / rainbow), followed by the verified, support and "видодел" badges. */
@Composable
fun StyledName(
    name: String, nick: String, maker: Boolean, modifier: Modifier = Modifier,
    verified: Boolean = false, support: Boolean = false,
    style: TextStyle = MaterialTheme.typography.titleMedium, color: Color = Color.Unspecified, badgeSize: Dp = 18.dp
) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val fixed = Shop.nickColor(nick)
        if (nick == Shop.RAINBOW) {
            val t by rememberInfiniteTransition(label = "rainbow").animateFloat(0f, 1f, infiniteRepeatable(tween(3500, easing = LinearEasing), RepeatMode.Restart), label = "r")
            val shift = t * 400f
            val brush = Brush.linearGradient(
                listOf(Color(0xFFFF4D5E), Color(0xFFFFC83D), Color(0xFF3DDC84), Color(0xFF22D3EE), Color(0xFFA77BFF), Color(0xFFFF4D5E)),
                start = Offset(shift, 0f), end = Offset(shift + 400f, 0f), tileMode = TileMode.Repeated
            )
            Text(name, style = style.copy(brush = brush), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        } else {
            Text(name, style = style, color = fixed ?: color, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        }
        if (verified) { Spacer(Modifier.width(4.dp)); VerifiedBadge(badgeSize) }
        if (support) { Spacer(Modifier.width(3.dp)); SupportBadge(badgeSize) }
        if (maker) { Spacer(Modifier.width(5.dp)); MakerBadge() }
    }
}

/** The "видодел" badge of Premium owners. */
@Composable
fun MakerBadge() {
    Box(
        Modifier.background(Brush.horizontalGradient(listOf(Color(0xFFFF8A00), Color(0xFFFF2D87))), CircleShape).padding(horizontal = 7.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) { Text("▶ видодел", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}

/** The animated profile header bought in the shop (id = hdr_*). */
@Composable
fun AnimatedHeader(id: String, modifier: Modifier = Modifier) {
    val t by rememberInfiniteTransition(label = "header").animateFloat(0f, 1f, infiniteRepeatable(tween(9000, easing = LinearEasing), RepeatMode.Restart), label = "h")
    val palette = when (id) {
        "hdr_fire" -> listOf(Color(0xFF3B0A0A), Color(0xFFE8431C), Color(0xFFFFB02E))
        "hdr_ocean" -> listOf(Color(0xFF062A4D), Color(0xFF1E88E5), Color(0xFF4DD0E1))
        "hdr_neon" -> listOf(Color(0xFF12002B), Color(0xFFFF2BD6), Color(0xFF00E5FF))
        "hdr_galaxy" -> listOf(Color(0xFF050514), Color(0xFF3B2A8F), Color(0xFFB06CFF))
        else -> listOf(Color(0xFF0B3D2E), Color(0xFF1FA67A), Color(0xFF7B5CFF))
    }
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(palette[0], palette[1].copy(alpha = 0.55f), palette[0])))
        val a = (t * 2 * PI).toFloat()
        // three soft moving glows
        for (i in 0 until 3) {
            val ph = a + i * 2.1f
            val cx = w * (0.5f + 0.42f * sin(ph * (1 + i * 0.35f)))
            val cy = h * (0.5f + 0.38f * cos(ph * (0.8f + i * 0.3f)))
            val r = h * (0.75f + 0.12f * i)
            val c = palette[(i + 1) % 3]
            drawCircle(Brush.radialGradient(listOf(c.copy(alpha = 0.75f), Color.Transparent), center = Offset(cx, cy), radius = r), radius = r, center = Offset(cx, cy))
        }
        if (id == "hdr_galaxy") {
            for (i in 0 until 40) {
                val x = ((i * 97) % 100) / 100f * w
                val y = ((i * 53) % 100) / 100f * h
                val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(a * 3 + i))
                drawCircle(Color.White.copy(alpha = tw), radius = (1 + (i % 3)).dp.toPx() * 0.7f, center = Offset(x, y))
            }
        }
    }
}
