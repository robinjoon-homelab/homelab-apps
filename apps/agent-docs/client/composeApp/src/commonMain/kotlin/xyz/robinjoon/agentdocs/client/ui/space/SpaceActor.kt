package xyz.robinjoon.agentdocs.client.ui.space

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import xyz.robinjoon.agentdocs.client.activityAvatar
import xyz.robinjoon.agentdocs.client.editor.media.decodeMedia
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.common.ActorChip

internal data class AgentCredit(val label: String, val delegation: String?)

internal fun agentCredit(name: String, login: String): AgentCredit {
    val named = Regex("""(.+) \(([a-zA-Z0-9.-]+\.[a-zA-Z0-9-]+)\)""").matchEntire(name)
    val host = named?.groupValues?.get(2) ?: name.takeIf { it.matches(Regex("""[a-zA-Z0-9.-]+\.[a-zA-Z0-9-]+""")) }
    val label = named?.groupValues?.get(1) ?: when {
        host == null -> name.ifBlank { "에이전트" }
        listOf("chatgpt", "openai", "codex").any { host.contains(it, ignoreCase = true) } -> "Codex"
        listOf("claude", "anthropic").any { host.contains(it, ignoreCase = true) } -> "Claude"
        else -> name
    }
    val delegation = listOfNotNull(
        host?.takeIf { it != label },
        login.takeIf { it.isNotBlank() }?.let { "@$it 위임" },
    ).joinToString(" · ").ifBlank { null }
    return AgentCredit(label, delegation)
}

@Composable
internal fun SpaceActor(state: AppState, name: String, login: String, agent: Boolean, modifier: Modifier = Modifier) {
    if (agent) {
        val credit = agentCredit(name, login)
        ActorChip(login, modifier, credit.label, credit.delegation)
        return
    }
    val account = login.ifBlank { name }.removePrefix("@")
    key(state.session, account) {
        val avatar by produceState<ImageBitmap?>(null) {
            if (state.isLocal || login.isBlank()) return@produceState
            value = try {
                state.store.activityAvatar(account)?.let { withContext(Dispatchers.Default) { decodeMedia(it) } }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                null
            }
        }
        val bitmap = avatar
        if (bitmap == null) ActorChip(account, modifier)
        else Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Image(bitmap, null, Modifier.size(20.dp).clip(CircleShape))
            Text("@$account", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
