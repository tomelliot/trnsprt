// Generated from design/tokens.json by design/tools/tokens.mjs. Do not edit.
package app.abfahrt.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Immutable
class Palette(
    val ground: Color,
    val surface: Color,
    val surfaceSunk: Color,
    val hairline: Color,
    val ink: Color,
    val inkMuted: Color,
    val inkFaint: Color,
    val warn: Color,
    val warnGround: Color,
    val error: Color,
    val skeleton: Color,
    val shimmer: Color,
    val badgeEdge: Color,
)

val LightPalette = Palette(
    ground = Color(0xFFEEF0F3),
    surface = Color(0xFFFFFFFF),
    surfaceSunk = Color(0xFFE3E6EB),
    hairline = Color(0xFFD8DCE2),
    ink = Color(0xFF12161C),
    inkMuted = Color(0xFF505966),
    inkFaint = Color(0xFF616A77),
    warn = Color(0xFF8F4A00),
    warnGround = Color(0xFFF6E9D8),
    error = Color(0xFFA3262A),
    skeleton = Color(0xFFD0D6DE),
    shimmer = Color(0xFFE6E9EE),
    badgeEdge = Color(0x00000000),
)

val DarkPalette = Palette(
    ground = Color(0xFF0C0F13),
    surface = Color(0xFF171B21),
    surfaceSunk = Color(0xFF22272F),
    hairline = Color(0xFF2A3038),
    ink = Color(0xFFF2F4F7),
    inkMuted = Color(0xFFA9B1BD),
    inkFaint = Color(0xFF8A93A0),
    warn = Color(0xFFF0B768),
    warnGround = Color(0xFF33281A),
    error = Color(0xFFFF8D87),
    skeleton = Color(0xFF232931),
    shimmer = Color(0xFF3D4651),
    badgeEdge = Color(0x33FFFFFF),
)

object Type {
    val time = TextStyle(fontFamily = AppFont, fontSize = 32.sp, lineHeight = 32.sp, fontWeight = FontWeight(750), fontFeatureSettings = "tnum")
    val title = TextStyle(fontFamily = AppFont, fontSize = 21.sp, lineHeight = 26.sp, fontWeight = FontWeight(700), fontFeatureSettings = "tnum")
    val body = TextStyle(fontFamily = AppFont, fontSize = 17.sp, lineHeight = 22.sp, fontWeight = FontWeight(550), fontFeatureSettings = "tnum")
    val label = TextStyle(fontFamily = AppFont, fontSize = 15.sp, lineHeight = 18.sp, fontWeight = FontWeight(650), fontFeatureSettings = "tnum")
    val micro = TextStyle(fontFamily = AppFont, fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight(550), fontFeatureSettings = "tnum")
}

object Space {
    val xxs = 2.dp
    val xs = 4.dp
    val s = 8.dp
    val m = 12.dp
    val l = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
}

object Radius {
    val badge = 5.dp
    val control = 12.dp
    val surface = 16.dp
    val pill = 999.dp
}

object IconSize {
    val cue = 14.dp
    val inline = 18.dp
    val action = 24.dp
}

object Sizes {
    val touch = 48.dp
    val lane = 64.dp
    val laneGap = 10.dp
    val pip = 32.dp
    val pipLead = 38.dp
    val badgeWidth = 46.dp
    val badgeHeight = 24.dp
}

object Motion {
    const val enterMs = 200
    const val exitMs = 150
    const val reorderMs = 220
    const val departedMs = 180
    const val pulseMs = 1400
    const val spinMs = 1000
    /** The pull indicator turns at least this long, so a quick answer does not look like a flicker. */
    const val refreshMinMs = 600L
    const val shimmerMs = 1300
    val enterEasing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
    val exitEasing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
    val reorderEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
}

object Opacity {
    const val departed = 0.5f
    const val pulseMin = 0.35f
}
