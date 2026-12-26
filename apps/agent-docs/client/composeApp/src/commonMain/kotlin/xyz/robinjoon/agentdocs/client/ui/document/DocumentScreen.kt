package xyz.robinjoon.agentdocs.client.ui.document

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.Route
import xyz.robinjoon.agentdocs.client.ui.common.Load
import xyz.robinjoon.agentdocs.client.ui.common.LoadingBox
import xyz.robinjoon.agentdocs.client.ui.common.WebButton
import xyz.robinjoon.agentdocs.client.ui.common.WebEmptyState
import xyz.robinjoon.agentdocs.client.ui.common.WebPage
import xyz.robinjoon.agentdocs.client.ui.common.rememberLoad
import xyz.robinjoon.agentdocs.client.ui.common.userMessage

/** Finds the space of a document known only by its id, then opens its flow screen in this visit's place. */
@Composable
fun DocumentScreen(state: AppState, route: Route.Document) {
    val load = rememberLoad(route, state.session) { state.store.open(route.id) }
    val failure = load.state as? Load.Failed
    if (failure != null) {
        WebPage(title = null) {
            WebEmptyState(
                "문서를 열 수 없습니다",
                "지워졌거나 접근 권한이 없을 수 있습니다. ${failure.error.userMessage()}",
            ) { WebButton("다시 시도", load::reload) }
        }
        return
    }
    LoadingBox(Modifier.fillMaxSize())
    load.value?.let { document ->
        LaunchedEffect(document) { state.replace(state.flowRoute(document.summary.space, document.id, route.threadId)) }
    }
}
