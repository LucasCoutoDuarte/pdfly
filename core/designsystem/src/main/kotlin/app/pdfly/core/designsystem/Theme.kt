package app.pdfly.core.designsystem

import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalTextApi::class)
private fun face(weight: Int) = Font(R.font.figtree, FontWeight(weight), variationSettings = FontVariation.Settings(FontVariation.weight(weight)))
private val Figtree = FontFamily(face(400), face(500), face(600), face(700), face(800))

private val type = Typography().run {
    fun TextStyle.of(weight: Int, tight: Boolean = false) = copy(fontFamily = Figtree, fontWeight = FontWeight(weight), letterSpacing = if (tight) (-0.02).em else 0.em)
    copy(
        displaySmall = displaySmall.of(700, true), headlineLarge = headlineLarge.of(700, true), headlineMedium = headlineMedium.of(700, true).copy(lineHeight = 34.sp),
        headlineSmall = headlineSmall.of(700, true), titleLarge = titleLarge.of(700, true), titleMedium = titleMedium.of(600), titleSmall = titleSmall.of(600),
        bodyLarge = bodyLarge.of(400), bodyMedium = bodyMedium.of(400), bodySmall = bodySmall.of(400),
        labelLarge = labelLarge.of(600), labelMedium = labelMedium.of(600), labelSmall = labelSmall.of(600),
    )
}

/** Petrol ink on cool paper, with a highlighter for what matters most on each screen. */
private val light = lightColorScheme(
    primary = Color(0xFF0B5D48), onPrimary = Color.White, primaryContainer = Color(0xFFDDF45B), onPrimaryContainer = Color(0xFF1C2600),
    secondary = Color(0xFF3F5A50), onSecondary = Color.White, secondaryContainer = Color(0xFFD3E8DD), onSecondaryContainer = Color(0xFF0C2A20),
    tertiary = Color(0xFF7A2A12), onTertiary = Color.White, tertiaryContainer = Color(0xFFFFD9CC), onTertiaryContainer = Color(0xFF3D1003),
    background = Color(0xFFF3F6F2), onBackground = Color(0xFF12211C), surface = Color(0xFFF3F6F2), onSurface = Color(0xFF12211C),
    surfaceVariant = Color(0xFFDCE4DE), onSurfaceVariant = Color(0xFF43524B), outline = Color(0xFF6F7F77), outlineVariant = Color(0xFFC2CDC6),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFBFDFA), surfaceContainer = Color(0xFFE9EEE9), surfaceContainerHigh = Color(0xFFE2E9E3), surfaceContainerHighest = Color(0xFFDBE3DD),
)
/** Neutral graphite on true black. Actions are the navy of the logo turned light, so red stays for the brand and for errors. */
private val dark = darkColorScheme(
    primary = Color(0xFFB3C3FF), onPrimary = Color(0xFF101A38), primaryContainer = Color(0xFFC9D5FF), onPrimaryContainer = Color(0xFF101A38),
    secondary = Color(0xFFC2C7D9), onSecondary = Color(0xFF23283A), secondaryContainer = Color(0xFF29324F), onSecondaryContainer = Color(0xFFDDE4FF),
    tertiary = Color(0xFFFFB2B7), onTertiary = Color(0xFF5A0C17), tertiaryContainer = Color(0xFF4A1A22), onTertiaryContainer = Color(0xFFFFDADC),
    error = Color(0xFFFFB3B0), onError = Color(0xFF5C0B12), errorContainer = Color(0xFF4D151B), onErrorContainer = Color(0xFFFFDAD9),
    background = Color.Black, onBackground = Color(0xFFF1F2F7), surface = Color.Black, onSurface = Color(0xFFF1F2F7),
    surfaceVariant = Color(0xFF2B2D36), onSurfaceVariant = Color(0xFFB6B9C6), outline = Color(0xFF858997), outlineVariant = Color(0xFF353842),
    surfaceDim = Color.Black, surfaceBright = Color(0xFF33353F), surfaceTint = Color(0xFFB3C3FF),
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF101116), surfaceContainer = Color(0xFF15161C), surfaceContainerHigh = Color(0xFF1D1F26), surfaceContainerHighest = Color(0xFF282A33),
)

/** Each group of tools has a sheet color, so a tool is recognized before its name is read. [accent] marks what the tool changes. */
@Immutable data class Tint(val container: Color, val ink: Color, val accent: Color = Color(0xFFDDF45B))
/** On black, large dark colors turn to mud: the sheet stays graphite and only the drawing carries the color of the group. */
private fun glow(accent: Color) = Tint(lerp(Color(0xFF17181E), accent, .09f), lerp(Color.White, accent, .14f), accent)
private val glows = mapOf(
    ToolGroup.ASSEMBLE to glow(Color(0xFFFF6F69)), ToolGroup.PAGES to glow(Color(0xFF6FA8FF)), ToolGroup.CONTENT to glow(Color(0xFFFFC24B)),
    ToolGroup.CONVERT to glow(Color(0xFF4FD6A5)), ToolGroup.SECURE to glow(Color(0xFFAE93FF)),
)
@Composable fun ToolGroup.tint(): Tint = if (LocalDark.current) glows.getValue(this) else when (this) {
    ToolGroup.ASSEMBLE -> Tint(Color(0xFFFFCDBB), Color(0xFF5E1D09)); ToolGroup.PAGES -> Tint(Color(0xFFBFDFFF), Color(0xFF0A3557))
    ToolGroup.CONTENT -> Tint(Color(0xFFFFE08A), Color(0xFF4A3600)); ToolGroup.CONVERT -> Tint(Color(0xFFB5E6CF), Color(0xFF053D2B)); ToolGroup.SECURE -> Tint(Color(0xFFDACFFF), Color(0xFF32216E))
}

val LocalDark = staticCompositionLocalOf { false }
/** False when the person turned animations off in Android. */
val LocalMotion = staticCompositionLocalOf { true }

@Composable
fun PdflyTheme(darkTheme: Boolean = isSystemInDarkTheme(), wallpaperColors: Boolean = false, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colors = when {
        wallpaperColors && Build.VERSION.SDK_INT >= 31 -> if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> dark
        else -> light
    }
    val motion = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f }
    CompositionLocalProvider(LocalDark provides darkTheme, LocalMotion provides motion) {
        MaterialTheme(colors, Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp), extraLarge = RoundedCornerShape(32.dp)), type, content)
    }
}
