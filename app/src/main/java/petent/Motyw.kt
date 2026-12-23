package petent

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.geometry.Rect

// Barlow ma rodowód w tablicach informacyjnych, a numerek z kolejki jest jedynym mocnym akcentem.
val Barlow = FontFamily(Font(R.font.barlow_regular), Font(R.font.barlow_medium, FontWeight.Medium), Font(R.font.barlow_semibold, FontWeight.SemiBold))
val Numerkowy = FontFamily(Font(R.font.barlowcondensed_semibold, FontWeight.SemiBold))

private val jasny = lightColorScheme(
    primary = Color(0xFF1E3A8A), onPrimary = Color.White, primaryContainer = Color(0xFFDCE4FA), onPrimaryContainer = Color(0xFF14285F),
    secondary = Color(0xFF3E5358), secondaryContainer = Color(0xFFD5E0E0), onSecondaryContainer = Color(0xFF14272B),
    background = Color(0xFFEEF1F0), onBackground = Color(0xFF162024), surface = Color(0xFFEEF1F0), onSurface = Color(0xFF162024),
    surfaceVariant = Color(0xFFDEE5E3), onSurfaceVariant = Color(0xFF47565A), surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFE4EAE8),
    surfaceContainerHigh = Color(0xFFFAFBFB), surfaceContainerHighest = Color(0xFFDEE5E3), outline = Color(0xFF6D7C80), outlineVariant = Color(0xFFC3CDCB),
    error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFFBE1DE), onErrorContainer = Color(0xFF5C120D),
)
private val ciemny = darkColorScheme(
    primary = Color(0xFFAFC2FF), onPrimary = Color(0xFF0E2059), primaryContainer = Color(0xFF263F86), onPrimaryContainer = Color(0xFFE0E7FF),
    secondary = Color(0xFFB4C8CA), secondaryContainer = Color(0xFF2C3D41), onSecondaryContainer = Color(0xFFD5E3E4),
    background = Color(0xFF12181A), onBackground = Color(0xFFE2E9E8), surface = Color(0xFF12181A), onSurface = Color(0xFFE2E9E8),
    surfaceVariant = Color(0xFF2B3538), onSurfaceVariant = Color(0xFFB3C0C1), surfaceContainerLowest = Color(0xFF1C2427), surfaceContainerLow = Color(0xFF1C2427), surfaceContainer = Color(0xFF1A2124),
    surfaceContainerHigh = Color(0xFF232C2F), surfaceContainerHighest = Color(0xFF2B3538), outline = Color(0xFF89989A), outlineVariant = Color(0xFF3A474A),
    error = Color(0xFFFFB4AB), onError = Color(0xFF5C120D), errorContainer = Color(0xFF7A1F18), onErrorContainer = Color(0xFFFFE2DE),
)

/** Kolory spoza schematu: numerek z kolejki i zieleń „aktualny”. */
data class Znaki(val numerek: Color, val naNumerku: Color, val dobrze: Color, val dobrzeTlo: Color, val uwagaTlo: Color, val uwaga: Color)
val LocalZnaki = staticCompositionLocalOf { Znaki(Color(0xFFFFCE3A), Color(0xFF2B2200), Color(0xFF0B6B43), Color(0xFFD5EDE1), Color(0xFFFFF0C2), Color(0xFF5A4300)) }
private val znakiCiemne = Znaki(Color(0xFFF2C230), Color(0xFF2B2200), Color(0xFF7FD8AE), Color(0xFF123D2A), Color(0xFF453712), Color(0xFFFFE29A))

private fun st(r: Int, w: Int, g: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = Barlow, fontWeight = g, fontSize = r.sp, lineHeight = w.sp)
private val pismo = Typography(
    headlineMedium = st(28, 33, FontWeight.SemiBold), headlineSmall = st(24, 29, FontWeight.SemiBold), titleLarge = st(21, 26, FontWeight.SemiBold), titleMedium = st(18, 23, FontWeight.SemiBold), titleSmall = st(16, 21, FontWeight.Medium),
    bodyLarge = st(17, 25), bodyMedium = st(16, 23), bodySmall = st(14, 20), labelLarge = st(16, 20, FontWeight.SemiBold), labelMedium = st(14, 18, FontWeight.Medium), labelSmall = st(13, 16, FontWeight.Medium),
)

@Composable fun MotywPetent(ciemnyTryb: Boolean = isSystemInDarkTheme(), tresc: @Composable () -> Unit) =
    CompositionLocalProvider(LocalZnaki provides if (ciemnyTryb) znakiCiemne else LocalZnaki.current) {
        MaterialTheme(if (ciemnyTryb) ciemny else jasny, shapes = Shapes(small = RoundedCornerShape(6.dp), medium = RoundedCornerShape(10.dp), large = RoundedCornerShape(14.dp)), typography = pismo, content = tresc)
    }

/** Kształt numerka: wycięcia na linii perforacji w odległości [odciecie] od lewej. */
class NumerekKsztalt(private val odciecie: Dp, private val r: Dp = 7.dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline = with(density) {
        val x = odciecie.toPx(); val p = r.toPx(); val rog = 6.dp.toPx()
        val karta = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(0f, 0f, size.width, size.height), rog, rog)) }
        val dziury = Path().apply { addOval(Rect(x - p, -p, x + p, p)); addOval(Rect(x - p, size.height - p, x + p, size.height + p)) }
        Outline.Generic(Path().apply { op(karta, dziury, PathOperation.Difference) })
    }
}
