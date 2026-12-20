package xyz.robinjoon.agentdocs.client.ui.common

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import xyz.robinjoon.agentdocs.client.ui.theme.LocalWebColors
import xyz.robinjoon.agentdocs.client.ui.theme.WebColors

/*
 * Controls drawn from the web's global.css so the app and the web share spacing, borders and type.
 * Material components stay for menus and dialogs; these cover the visible chrome.
 */

val ControlShape = RoundedCornerShape(6.dp)
val GroupShape = RoundedCornerShape(10.dp)

/** The web's `.page`: 1040 wide at most, centered, 32/32/64 padding, 24 below 600. */
val PageMaxWidth = 1040.dp

/** PLAIN is the web's brand plain wa-button (편집 마치기): action-colored text without a border. */
enum class ButtonKind { DEFAULT, PRIMARY, GHOST, DANGER, PLAIN }

@Composable
fun WebButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.DEFAULT,
    small: Boolean = false,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    label: String? = null,
) {
    val web = LocalWebColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val border = when {
        !enabled -> web.line
        kind == ButtonKind.PRIMARY -> web.action
        kind == ButtonKind.DANGER -> web.danger
        kind == ButtonKind.GHOST || kind == ButtonKind.PLAIN -> Color.Transparent
        else -> web.edge
    }
    val background = when {
        !enabled -> if (kind == ButtonKind.GHOST || kind == ButtonKind.PLAIN) Color.Transparent else web.surface
        kind == ButtonKind.PRIMARY -> if (hovered) mix(web.action, web.ink, 0.15f) else web.action
        hovered -> web.wash
        kind == ButtonKind.GHOST || kind == ButtonKind.PLAIN -> Color.Transparent
        else -> web.paper
    }
    val content = when {
        !enabled -> web.muted
        kind == ButtonKind.PRIMARY -> web.onAction
        kind == ButtonKind.DANGER -> web.danger
        kind == ButtonKind.PLAIN -> web.action
        else -> web.ink
    }
    Row(
        modifier
            .heightIn(min = if (small) 32.dp else 36.dp)
            .clip(ControlShape)
            .background(background)
            .border(1.dp, border, ControlShape)
            .hoverable(interaction)
            .clickable(enabled = enabled, role = Role.Button, interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = if (small) 8.dp else 12.dp)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
        Text(
            text,
            color = content,
            maxLines = 1,
            style = TextStyle(
                fontSize = if (small) 13.sp else 14.sp,
                lineHeight = if (small) 19.5.sp else 21.sp,
                fontWeight = if (kind == ButtonKind.PRIMARY || kind == ButtonKind.PLAIN) FontWeight.W600 else FontWeight.W500,
            ),
        )
    }
}

/** The web's `.icon-btn`: 32 square, muted until hovered. */
@Composable
fun WebIconButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 32.dp,
    iconSize: Dp = 16.dp,
    tint: Color? = null,
    pressed: Boolean? = null,
) {
    val web = LocalWebColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Box(
        modifier
            .size(size)
            .clip(ControlShape)
            .background(if (hovered && enabled) web.wash else Color.Transparent)
            .hoverable(interaction)
            .clickable(enabled = enabled, role = Role.Button, interactionSource = interaction, indication = null, onClick = onClick)
            .semantics {
                contentDescription = label
                if (pressed != null) selected = pressed
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = tint ?: if (hovered && enabled) web.ink else web.muted,
            modifier = Modifier.size(iconSize),
        )
    }
}

/** Status and notice pills, the web's `.badge-*`. */
enum class BadgeTone { DRAFT, REVIEW, CONFIRMED, ARCHIVED, WARNING, DANGER, NEUTRAL, AGENT }

fun badgeToneForStatus(status: String): BadgeTone = when (status) {
    "in_review" -> BadgeTone.REVIEW
    "confirmed" -> BadgeTone.CONFIRMED
    "archived" -> BadgeTone.ARCHIVED
    else -> BadgeTone.DRAFT
}

private fun WebColors.badge(tone: BadgeTone): Pair<Color, Color> = when (tone) {
    BadgeTone.DRAFT -> surface to muted
    BadgeTone.REVIEW, BadgeTone.WARNING -> warnBg to warn
    BadgeTone.CONFIRMED -> okBg to ok
    BadgeTone.ARCHIVED -> archivedBg to archived
    BadgeTone.DANGER -> dangerBg to danger
    BadgeTone.NEUTRAL -> wash to muted
    BadgeTone.AGENT -> agentBg to agent
}

@Composable
fun WebBadge(text: String, tone: BadgeTone, modifier: Modifier = Modifier) {
    val (background, content) = LocalWebColors.current.badge(tone)
    Text(
        text,
        color = content,
        maxLines = 1,
        style = TextStyle(fontSize = 12.sp, lineHeight = 20.sp, fontWeight = FontWeight.W600),
        modifier = modifier.background(background, CircleShape).padding(horizontal = 8.dp, vertical = 1.dp),
    )
}

/** The web's `.segmented`: pressed option on paper with an action underline. */
@Composable
fun <T> WebSegmented(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    /** Options share the width equally, like the comment rail's filter. */
    fill: Boolean = false,
) {
    val web = LocalWebColors.current
    Row(
        modifier
            .clip(ControlShape)
            .background(web.surface)
            .border(1.dp, web.line, ControlShape)
            .padding(2.dp),
    ) {
        options.forEach { (value, text) ->
            val on = value == selected
            Text(
                text,
                color = if (on) web.action else web.muted,
                maxLines = 1,
                textAlign = TextAlign.Center,
                style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp, fontWeight = if (on) FontWeight.W600 else FontWeight.W400),
                modifier = Modifier
                    // The web's buttons are 26 high inside the 2 padding and border, 32 in all.
                    .then(if (fill) Modifier.weight(1f).heightIn(min = 32.dp).wrapContentHeight() else Modifier.heightIn(min = 26.dp).wrapContentHeight())
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (on) web.paper else Color.Transparent)
                    .drawBehind {
                        if (on) drawLine(web.action, Offset(0f, size.height - 1.dp.toPx()), Offset(size.width, size.height - 1.dp.toPx()), 2.dp.toPx())
                    }
                    .clickable(role = Role.Tab) { onSelect(value) }
                    .semantics { this.selected = on }
                    .padding(horizontal = if (fill) 4.dp else 10.dp, vertical = if (fill) 4.dp else 3.dp),
            )
        }
    }
}

/**
 * The web's `.page` with its `.page-header`: h1 at 30, actions on the right, then the content. It scrolls
 * itself so every screen gets the same frame without a top app bar.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebPage(
    title: String?,
    modifier: Modifier = Modifier,
    maxWidth: Dp = PageMaxWidth,
    scroll: Boolean = true,
    crumbs: (@Composable () -> Unit)? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val web = LocalWebColors.current
    Box(
        modifier.fillMaxSize().background(web.paper).then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = maxWidth)
                .fillMaxWidth()
                .padding(PaddingValues(start = 32.dp, end = 32.dp, top = 32.dp, bottom = 64.dp)),
        ) {
            CompositionLocalProvider(LocalContentColor provides web.ink) {
                crumbs?.let {
                    Box(Modifier.padding(bottom = 8.dp)) { it() }
                }
                if (title != null || actions != null) {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (title != null) {
                            Text(
                                title,
                                color = web.ink,
                                style = TextStyle(fontSize = 30.sp, lineHeight = 39.sp, fontWeight = FontWeight.W700),
                                modifier = Modifier.semantics { heading() },
                            )
                        }
                        if (actions != null) {
                            Row(
                                Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                                verticalAlignment = Alignment.CenterVertically,
                                content = actions,
                            )
                        }
                    }
                }
                content()
            }
        }
    }
}

/** The web's `.section-title`: 13 bold muted label above a group. */
@Composable
fun WebSectionTitle(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            color = LocalWebColors.current.muted,
            style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.W700, letterSpacing = 0.26.sp),
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

/** The web's `.card`: 16 padding, line border, 10 radius. */
@Composable
fun WebCard(modifier: Modifier = Modifier, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    val web = LocalWebColors.current
    Column(
        modifier.clip(GroupShape).background(web.paper).border(1.dp, web.line, GroupShape).padding(padding),
        content = content,
    )
}

/** A bordered group of `.list-row`s; rows draw their own bottom line except the last. */
@Composable
fun WebList(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val web = LocalWebColors.current
    Column(modifier.fillMaxWidth().clip(GroupShape).border(1.dp, web.line, GroupShape), content = content)
}

/** The web's `.list-row`: 44 high, 8/10 padding, a line under it; hover washes it when it is a link. */
@Composable
fun WebListRow(
    modifier: Modifier = Modifier,
    last: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val web = LocalWebColors.current
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(if (hovered && onClick != null) web.wash else Color.Transparent)
            .hoverable(interaction)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, interactionSource = interaction, indication = null, onClick = onClick)
                } else Modifier,
            )
            .drawBehind {
                if (!last) drawLine(web.line, Offset(0f, size.height - 0.5.dp.toPx()), Offset(size.width, size.height - 0.5.dp.toPx()), 1.dp.toPx())
            }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** The web's `.empty-state`: dashed edge, 48/16 padding, centered muted text with actions below. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebEmptyState(title: String, body: String? = null, modifier: Modifier = Modifier, actions: (@Composable RowScope.() -> Unit)? = null) {
    val web = LocalWebColors.current
    Column(
        modifier
            .fillMaxWidth()
            .drawBehind {
                val stroke = 1.dp.toPx()
                drawRoundRect(
                    color = web.edge,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(10.dp.toPx()),
                    style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
                )
            }
            .padding(horizontal = 16.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, color = web.muted, textAlign = TextAlign.Center, style = TextStyle(fontSize = 15.sp, lineHeight = 24.sp))
        if (body != null) {
            Text(body, color = web.muted, textAlign = TextAlign.Center, style = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp))
        }
        if (actions != null) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) { actions() }
        }
    }
}

/**
 * Where [ActorChip] gets a person's GitHub avatar. The shell provides one per account; without one, as in tests
 * and the local sample, chips show the initial.
 */
fun interface AvatarSource {
    /** The decoded avatar, or null to keep the initial. Called once per chip that enters the screen. */
    suspend fun avatar(login: String): ImageBitmap?
}

val LocalAvatarSource = staticCompositionLocalOf<AvatarSource?> { null }

/** How long a missing avatar waits before it is asked for again. */
const val AVATAR_RETRY_MILLIS = 30_000L

/**
 * The web's `.actor`: a person's GitHub avatar (the initial until it loads or when there is none), an agent's
 * square mark, then @login or the agent name and its delegation.
 */
@Composable
fun ActorChip(login: String, modifier: Modifier = Modifier, agent: String? = null, delegation: String? = null, size: Dp = 20.dp) {
    val web = LocalWebColors.current
    val account = login.trimStart('@')
    val source = LocalAvatarSource.current
    // Keyed on the source too: the shell makes a new one per account, so a switch never shows the old avatar.
    val avatar = if (agent == null && source != null && account.isNotBlank()) {
        produceState<ImageBitmap?>(null, source, account) {
            suspend fun ask() = try {
                source.avatar(account)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
            value = ask()
            // One more try for a chip that stays on screen, in case the miss was a passing network error.
            if (value == null) {
                delay(AVATAR_RETRY_MILLIS)
                value = ask()
            }
        }.value
    } else null
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (avatar != null) {
            Image(avatar, contentDescription = null, modifier = Modifier.size(size).clip(CircleShape))
        } else {
            val glyph = when {
                agent == null -> account.take(1).uppercase()
                "codex" in agent.lowercase() -> "X"
                "claude" in agent.lowercase() -> "C"
                else -> "A"
            }
            val tone = when {
                agent == null -> web.wash
                "codex" in agent.lowercase() -> Color(0xFF10A37F)
                "claude" in agent.lowercase() -> Color(0xFFC96442)
                else -> Color(0xFF5F6B7A)
            }
            Box(
                Modifier.size(size).background(tone, if (agent == null) CircleShape else RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    glyph,
                    color = if (agent == null) web.action else Color.White,
                    style = TextStyle(fontSize = (size.value * 0.55f).sp, lineHeight = size.value.sp, fontWeight = FontWeight.W700),
                )
            }
        }
        Text(
            agent ?: "@$account",
            color = web.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp, fontWeight = FontWeight.W600),
            modifier = Modifier.weight(1f, fill = false),
        )
        if (delegation != null) {
            Text(delegation, color = web.muted, maxLines = 1, style = TextStyle(fontSize = 13.sp, lineHeight = 19.5.sp))
        }
    }
}

/** Muted 13px helper text, the web's `.muted.small`. */
@Composable
fun MutedSmall(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text,
        color = LocalWebColors.current.muted,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(fontSize = 13.sp, lineHeight = 20.8.sp),
        modifier = modifier,
    )
}

/** Toolbar of filters above lists, wrapped like the web's flex-wrap rows. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebFilterRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    FlowRow(
        modifier.fillMaxWidth().padding(bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) { content() }
}

fun mix(a: Color, b: Color, amount: Float): Color = Color(
    red = a.red + (b.red - a.red) * amount,
    green = a.green + (b.green - a.green) * amount,
    blue = a.blue + (b.blue - a.blue) * amount,
    alpha = a.alpha + (b.alpha - a.alpha) * amount,
)

/** Thin outline used where the web draws `border: 1px solid var(--border)`. */
@Composable
fun lineBorder(): BorderStroke = BorderStroke(1.dp, LocalWebColors.current.line)

/** The web's `.loading`: "불러오는 중…" in faint text with 24 padding, instead of a spinner. */
@Composable
fun WebLoading(modifier: Modifier = Modifier, label: String = "불러오는 중…") {
    Text(
        label,
        color = LocalWebColors.current.muted,
        style = TextStyle(fontSize = 16.sp, lineHeight = 27.2.sp),
        modifier = modifier.padding(24.dp),
    )
}

/** The web's `.error-box`: the message in danger colors with an inline small 다시 시도. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebErrorBox(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    val web = LocalWebColors.current
    FlowRow(
        modifier
            .fillMaxWidth()
            .clip(ControlShape)
            .background(web.dangerBg)
            .border(1.dp, web.danger, ControlShape)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(message, color = web.danger, style = TextStyle(fontSize = 14.sp, lineHeight = 22.4.sp))
        if (onRetry != null) WebButton("다시 시도", onRetry, small = true)
    }
}
