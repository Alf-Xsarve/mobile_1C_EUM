package kg.euromashina.mobile.common.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val EuroColors = lightColorScheme(
    primary = Color(0xFF145A46), onPrimary = Color.White,
    primaryContainer = Color(0xFFCBE8DB), onPrimaryContainer = Color(0xFF06291E),
    secondary = Color(0xFF3B685B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3E7DE), onSecondaryContainer = Color(0xFF0F2A21),
    tertiary = Color(0xFF7A5600), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE6B0), onTertiaryContainer = Color(0xFF3D2A00),
    error = Color(0xFFB3261E), onError = Color.White,
    errorContainer = Color(0xFFFBDCD8), onErrorContainer = Color(0xFF5C0F0A),
    background = Color(0xFFF5F8F6), onBackground = Color(0xFF171D1A),
    surface = Color(0xFFF5F8F6), onSurface = Color(0xFF171D1A),
    surfaceVariant = Color(0xFFDFE5E1), onSurfaceVariant = Color(0xFF434A46),
    outline = Color(0xFF6B746F), outlineVariant = Color(0xFFC3CBC6),
    surfaceTint = Color(0xFF145A46),
    surfaceBright = Color(0xFFF5F8F6), surfaceDim = Color(0xFFD6DCD8),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEFF3F0),
    surfaceContainer = Color(0xFFE9EEEB), surfaceContainerHigh = Color(0xFFF9FBFA),
    surfaceContainerHighest = Color(0xFFDFE5E1),
)

private val EuroTypography = Typography().run {
    fun TextStyle.bold() = copy(fontWeight = FontWeight.Bold, letterSpacing = 0.sp)
    fun TextStyle.even() = copy(letterSpacing = 0.sp)
    copy(
        headlineLarge = headlineLarge.bold(), headlineMedium = headlineMedium.bold(), headlineSmall = headlineSmall.bold(),
        titleLarge = titleLarge.bold(),
        titleMedium = titleMedium.even().copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
        titleSmall = titleSmall.even().copy(fontWeight = FontWeight.SemiBold),
        bodyLarge = bodyLarge.even(), bodyMedium = bodyMedium.even().copy(fontSize = 15.sp, lineHeight = 21.sp),
        bodySmall = bodySmall.even().copy(fontSize = 13.sp, lineHeight = 18.sp),
        labelLarge = labelLarge.even().copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = labelMedium.even().copy(fontSize = 13.sp), labelSmall = labelSmall.even().copy(fontSize = 12.sp),
    )
}

private val EuroShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

/** Distances and sizes shared by all screens. */
object Dimens {
    val screen = 16.dp
    val gap = 12.dp
    val small = 8.dp
    val tiny = 4.dp
    val touch = 48.dp
    val mainButton = 56.dp
}

data class BadgeColors(val container: Color, val content: Color)

/** Colours of a work order state. They always go together with its label. */
object StatusColors {
    val working = BadgeColors(Color(0xFFD6E5F6), Color(0xFF0E3A66))
    val waiting = BadgeColors(Color(0xFFFFE6B0), Color(0xFF3D2A00))
    val done = BadgeColors(Color(0xFFCBE8DB), Color(0xFF06291E))
    val failed = BadgeColors(Color(0xFFFBDCD8), Color(0xFF5C0F0A))
}

/** Light only: the phone is mostly used in bright light. */
@Composable
fun EuroTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = EuroColors, typography = EuroTypography, shapes = EuroShapes, content = content)
