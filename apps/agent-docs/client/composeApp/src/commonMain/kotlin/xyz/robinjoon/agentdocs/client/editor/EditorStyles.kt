package xyz.robinjoon.agentdocs.client.editor

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors

/**
 * The web editor's look (editor.css and tokens.css) in one place: colors by their web token names and
 * the type scale of `.doc-editor`, 16px with line height 1.7.
 */
@Immutable
internal class EditorStyles(
    val family: FontFamily?,
    val paper: Color,
    /** --bg-sunken: code blocks, callouts, the table header row. */
    val sunken: Color,
    val ink: Color,
    val muted: Color,
    /** --border. */
    val line: Color,
    /** --border-strong: quote bar, divider, table cells. */
    val edge: Color,
    /** --link. */
    val action: Color,
    /** --bg-hover: inline code, hovered menu items and buttons. */
    val wash: Color,
    val focus: Color,
    val mark: Color,
    val markActive: Color,
    val warn: Color,
    val ok: Color,
    val danger: Color,
    val agent: Color,
) {
    private val centered = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

    val body = TextStyle(
        fontFamily = family,
        fontSize = 16.sp,
        lineHeight = 27.2.sp,
        fontWeight = FontWeight.W400,
        color = ink,
        lineHeightStyle = centered,
    )

    /** h1 1.85em, h2 1.45em, h3 1.2em, h4 1.1em, h5 and h6 1em; all bold with line height 1.3. */
    fun heading(level: Int): TextStyle {
        val size = 16f * when (level) {
            1 -> 1.85f
            2 -> 1.45f
            3 -> 1.2f
            4 -> 1.1f
            else -> 1f
        }
        return body.copy(fontSize = size.sp, lineHeight = (size * 1.3f).sp, fontWeight = FontWeight.W700)
    }

    /** Margin above a heading, in its own em: 1.4, 1.2, 1, 0.8, 0.8. */
    fun headingMargin(level: Int): Dp {
        val size = heading(level).fontSize.value
        return (size * when (level) {
            1 -> 1.4f
            2 -> 1.2f
            3 -> 1f
            else -> 0.8f
        }).dp
    }

    /** `.code-block pre`: 13.5px, line height 1.55. */
    val code = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 13.5.sp,
        lineHeight = (13.5f * 1.55f).sp,
        color = ink,
        lineHeightStyle = centered,
    )

    /** `.doc-table`: 14.5px. */
    val cell = body.copy(fontSize = 14.5.sp, lineHeight = (14.5f * 1.7f).sp)

    /** `.code-block-bar`, toolbar labels and menu hints: 12px. */
    val small = TextStyle(fontFamily = family, fontSize = 12.sp, lineHeight = 18.sp, color = muted)

    /** `.toolbar-btn`: 13px, weight 600. */
    val button = TextStyle(fontFamily = family, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.W600, color = ink)

    /** `.menu-item`: 14px. */
    val menu = TextStyle(fontFamily = family, fontSize = 14.sp, lineHeight = 22.4.sp, color = ink)

    /** `.callout-kind`: 12px bold, letter spacing 0.04em. */
    val calloutKind = TextStyle(fontFamily = family, fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.W700, letterSpacing = 0.04.em, color = muted)

    /** Inline code is 0.88em of the text around it. */
    fun inlineCodeSize(around: TextUnit): TextUnit = (around.value * 0.88f).sp

    fun calloutColor(kind: String): Color = when (kind) {
        "tip" -> ok
        "important" -> agent
        "warning" -> warn
        "caution" -> danger
        else -> edge
    }
}

@Composable
internal fun rememberEditorStyles(): EditorStyles {
    val web = LocalWebColors.current
    val family = MaterialTheme.typography.bodyLarge.fontFamily
    return remember(web, family) {
        EditorStyles(
            family = family,
            paper = web.paper,
            sunken = web.surface,
            ink = web.ink,
            muted = web.muted,
            line = web.line,
            edge = web.edge,
            action = web.action,
            wash = web.wash,
            focus = web.focus,
            mark = web.mark,
            markActive = web.markActive,
            warn = web.warn,
            ok = web.ok,
            danger = web.danger,
            agent = web.agent,
        )
    }
}

/**
 * `.doc-main` gutters and the block handle by viewport width, as the web's media queries do: 88 left from
 * 1280, 72 from 768, 16 below; the handle sits 86 left of the text with its + button from 1101, 60 left
 * without + from 768, and is hidden below.
 */
@Immutable
internal data class EditorGutters(val start: Dp, val end: Dp, val top: Dp, val bottom: Dp, val handle: Dp?, val plus: Boolean)

@Composable
internal fun rememberEditorGutters(): EditorGutters {
    val width = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.width.toDp() }
    return remember(width) {
        val wide = width >= 1024.dp
        EditorGutters(
            start = when {
                width >= 1280.dp -> 88.dp
                width >= 768.dp -> 72.dp
                else -> 16.dp
            },
            end = if (wide) 32.dp else 16.dp,
            top = if (wide) 32.dp else 16.dp,
            bottom = if (wide) 64.dp else 80.dp,
            handle = when {
                width > 1100.dp -> 86.dp
                width >= 768.dp -> 60.dp
                else -> null
            },
            plus = width > 1100.dp,
        )
    }
}
