package xyz.robinjoon.agentdocs.client.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * Colors and type come from the shared homelab design tokens (frontend styles/tokens.css, homelab@0.2.0)
 * so the app and the web read as one product. Only the values the web uses are mapped.
 */

/** Semantic colors Material3 has no slot for: save states, agent marks, search highlights. */
@Immutable
data class StatusColors(
    val ok: Color,
    val okContainer: Color,
    val warn: Color,
    val warnContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val agent: Color,
    val agentContainer: Color,
    val mark: Color,
    val line: Color,
)

private val LightStatus = StatusColors(
    ok = Color(0xFF226444),
    okContainer = Color(0xFFE3F4E8),
    warn = Color(0xFF8A4E00),
    warnContainer = Color(0xFFFDF1D8),
    danger = Color(0xFFB13521),
    dangerContainer = Color(0xFFFDF0EA),
    agent = Color(0xFF6441BB),
    agentContainer = Color(0xFFF1ECFF),
    mark = Color(0xFFFFE6A8),
    line = Color(0xFFDFE3DD),
)

private val DarkStatus = StatusColors(
    ok = Color(0xFF8AD4A2),
    okContainer = Color(0xFF15321F),
    warn = Color(0xFFFFBF71),
    warnContainer = Color(0xFF3A2D0F),
    danger = Color(0xFFFF9E89),
    dangerContainer = Color(0xFF422826),
    agent = Color(0xFFC6B1FF),
    agentContainer = Color(0xFF2B2342),
    mark = Color(0xFF614A18),
    line = Color(0xFF384343),
)

private val LightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF006358),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE4F1EA),
    onPrimaryContainer = Color(0xFF0B302D),
    secondary = Color(0xFF586564),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4F1EA),
    onSecondaryContainer = Color(0xFF192424),
    tertiary = Color(0xFF6441BB),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFF1ECFF),
    onTertiaryContainer = Color(0xFF2B2342),
    background = Color(0xFFFFFEFA),
    onBackground = Color(0xFF192424),
    surface = Color(0xFFFFFEFA),
    onSurface = Color(0xFF192424),
    surfaceVariant = Color(0xFFF5F5F0),
    onSurfaceVariant = Color(0xFF586564),
    surfaceContainerLowest = Color(0xFFFFFEFA),
    surfaceContainerLow = Color(0xFFFAFAF5),
    surfaceContainer = Color(0xFFF5F5F0),
    surfaceContainerHigh = Color(0xFFEFF0EA),
    surfaceContainerHighest = Color(0xFFE9EBE4),
    outline = Color(0xFF7B8783),
    outlineVariant = Color(0xFFDFE3DD),
    error = Color(0xFFB13521),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFDF0EA),
    onErrorContainer = Color(0xFF5C1609),
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFF76DFC7),
    onPrimary = Color(0xFF0B302D),
    primaryContainer = Color(0xFF203D39),
    onPrimaryContainer = Color(0xFFF1F3ED),
    secondary = Color(0xFFAAB9B7),
    onSecondary = Color(0xFF171B1D),
    secondaryContainer = Color(0xFF203D39),
    onSecondaryContainer = Color(0xFFF1F3ED),
    tertiary = Color(0xFFC6B1FF),
    onTertiary = Color(0xFF2B2342),
    tertiaryContainer = Color(0xFF2B2342),
    onTertiaryContainer = Color(0xFFF1ECFF),
    background = Color(0xFF171B1D),
    onBackground = Color(0xFFF1F3ED),
    surface = Color(0xFF171B1D),
    onSurface = Color(0xFFF1F3ED),
    surfaceVariant = Color(0xFF21282A),
    onSurfaceVariant = Color(0xFFAAB9B7),
    surfaceContainerLowest = Color(0xFF121517),
    surfaceContainerLow = Color(0xFF1C2123),
    surfaceContainer = Color(0xFF21282A),
    surfaceContainerHigh = Color(0xFF283032),
    surfaceContainerHighest = Color(0xFF30393B),
    outline = Color(0xFF82918F),
    outlineVariant = Color(0xFF384343),
    error = Color(0xFFFF9E89),
    onError = Color(0xFF422826),
    errorContainer = Color(0xFF422826),
    onErrorContainer = Color(0xFFFFDAD2),
)

/** The web's surfaces and lines by their token names, for screens that copy its layout one to one. */
@Immutable
data class WebColors(
    /** --hl-paper: page and document background. */
    val paper: Color,
    /** --hl-surface: sidebar, sunken fields, draft badge. */
    val surface: Color,
    val ink: Color,
    /** --hl-muted, also the web's "faint" text. */
    val muted: Color,
    val line: Color,
    /** --hl-edge: button and input borders. */
    val edge: Color,
    val action: Color,
    val onAction: Color,
    /** --hl-wash: hover and active rows. */
    val wash: Color,
    val focus: Color,
    val archived: Color,
    val archivedBg: Color,
    val ok: Color,
    val okBg: Color,
    val warn: Color,
    val warnBg: Color,
    val danger: Color,
    val dangerBg: Color,
    /** --hl-mark: quoted text of comment threads. */
    val mark: Color,
    val markActive: Color,
    val agent: Color,
    val agentBg: Color,
)

private val LightWeb = WebColors(
    paper = Color(0xFFFFFEFA), surface = Color(0xFFF5F5F0), ink = Color(0xFF192424), muted = Color(0xFF586564),
    line = Color(0xFFDFE3DD), edge = Color(0xFF7B8783), action = Color(0xFF006358), onAction = Color(0xFFFFFFFF),
    wash = Color(0xFFE4F1EA), focus = Color(0xFF2656C4), archived = Color(0xFF55606E), archivedBg = Color(0xFFE8ECF0),
    ok = Color(0xFF226444), okBg = Color(0xFFE3F4E8), warn = Color(0xFF8A4E00), warnBg = Color(0xFFFDF1D8),
    danger = Color(0xFFB13521), dangerBg = Color(0xFFFDF0EA), mark = Color(0xFFFFE6A8), markActive = Color(0xFFFFD84D),
    agent = Color(0xFF6441BB), agentBg = Color(0xFFF1ECFF),
)

private val DarkWeb = WebColors(
    paper = Color(0xFF171B1D), surface = Color(0xFF21282A), ink = Color(0xFFF1F3ED), muted = Color(0xFFAAB9B7),
    line = Color(0xFF384343), edge = Color(0xFF82918F), action = Color(0xFF76DFC7), onAction = Color(0xFF0B302D),
    wash = Color(0xFF203D39), focus = Color(0xFFA9C6FF), archived = Color(0xFFA8B4C2), archivedBg = Color(0xFF262D35),
    ok = Color(0xFF8AD4A2), okBg = Color(0xFF15321F), warn = Color(0xFFFFBF71), warnBg = Color(0xFF3A2D0F),
    danger = Color(0xFFFF9E89), dangerBg = Color(0xFF422826), mark = Color(0xFF614A18), markActive = Color(0xFF806714),
    agent = Color(0xFFC6B1FF), agentBg = Color(0xFF2B2342),
)

val LocalWebColors = staticCompositionLocalOf { LightWeb }

/*
 * Sizes are the web's computed ones: body 15/24, editor body 16/27.2, navigation and menus 14/22.4, document
 * section heading 23.2/30.16 bold, document title 38/49.4 bold, page title 30/39 bold.
 */
private fun appTypography(family: FontFamily) = Typography(
    displaySmall = TextStyle(fontFamily = family, fontSize = 44.sp, lineHeight = 54.sp, fontWeight = FontWeight.W700),
    headlineLarge = TextStyle(fontFamily = family, fontSize = 38.sp, lineHeight = 49.4.sp, fontWeight = FontWeight.W700),
    headlineMedium = TextStyle(fontFamily = family, fontSize = 30.sp, lineHeight = 39.sp, fontWeight = FontWeight.W700),
    headlineSmall = TextStyle(fontFamily = family, fontSize = 22.sp, lineHeight = 28.6.sp, fontWeight = FontWeight.W700),
    titleLarge = TextStyle(fontFamily = family, fontSize = 23.2.sp, lineHeight = 30.16.sp, fontWeight = FontWeight.W700),
    titleMedium = TextStyle(fontFamily = family, fontSize = 17.sp, lineHeight = 25.5.sp, fontWeight = FontWeight.W700),
    titleSmall = TextStyle(fontFamily = family, fontSize = 15.sp, lineHeight = 24.sp, fontWeight = FontWeight.W600),
    bodyLarge = TextStyle(fontFamily = family, fontSize = 16.sp, lineHeight = 27.2.sp, fontWeight = FontWeight.W400),
    bodyMedium = TextStyle(fontFamily = family, fontSize = 14.sp, lineHeight = 22.4.sp, fontWeight = FontWeight.W400),
    bodySmall = TextStyle(fontFamily = family, fontSize = 13.sp, lineHeight = 20.8.sp, fontWeight = FontWeight.W400),
    labelLarge = TextStyle(fontFamily = family, fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.W500),
    labelMedium = TextStyle(fontFamily = family, fontSize = 13.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.W500),
    labelSmall = TextStyle(fontFamily = family, fontSize = 12.sp, lineHeight = 20.sp, fontWeight = FontWeight.W600),
)

/** Monospace style for paths and code. */
val MonoStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 20.sp)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

val LocalStatusColors = staticCompositionLocalOf { LightStatus }

/** The web's Pretendard, bundled by the platform owner so both apps match the web text metrics. */
@Composable
private fun appFontFamily(): FontFamily = pretendardFontFamily()

/** User theme choice; SYSTEM follows the platform setting like the web default. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun AgentDocsTheme(mode: ThemeMode = ThemeMode.SYSTEM, content: @Composable () -> Unit) {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val family = appFontFamily()
    CompositionLocalProvider(
        LocalStatusColors provides if (dark) DarkStatus else LightStatus,
        LocalWebColors provides if (dark) DarkWeb else LightWeb,
    ) {
        MaterialTheme(
            colorScheme = if (dark) DarkColors else LightColors,
            typography = remember(family) { appTypography(family) },
            shapes = AppShapes,
        ) {
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium, content = content)
        }
    }
}
