package xyz.robinjoon.agentdocs.client.editor

import androidx.compose.runtime.Immutable

/**
 * What the screen around [DocumentEditor] provides, all optional: comment threads and their highlights,
 * links to other documents, `[[` search and `@` logins. A null callback hides the matching control, the
 * same way the web hides comment actions when the viewer cannot comment.
 */
@Immutable
class EditorHost(
    /** Open threads; their anchors are highlighted in the text (web threadMarks). */
    val threads: List<ThreadMark> = emptyList(),
    /** The thread whose highlight is strong; its anchor scrolls into view when this changes. */
    val activeThreadId: String? = null,
    /** 댓글 on the selection, 블록에 댓글 and 셀에 댓글. Null hides them (web documentActions). */
    val onComment: ((CommentAnchor) -> Unit)? = null,
    /** A click on highlighted text opens its thread. */
    val onActivateThread: (String) -> Unit = {},
    /** 블록 링크 복사 in the block menu; null hides it. */
    val onCopyBlockLink: ((String) -> Unit)? = null,
    /** While a detached thread is re-anchored the selection toolbar shows 여기에 다시 달기 instead of 댓글. */
    val reanchoring: Boolean = false,
    val onReanchor: (CommentAnchor) -> Unit = {},
    /** Opens `doc:ID` links; the id comes without the prefix. */
    val onOpenDocument: (String) -> Unit = {},
    /** Title search for `[[` links, at most 8 shown; null keeps that menu closed. Return an empty list on failure instead of throwing. */
    val searchDocuments: (suspend (String) -> List<DocLinkSuggestion>)? = null,
    /** Logins offered after `@`. */
    val mentionLogins: List<String> = emptyList(),
    /**
     * Blocks an agent changed recently, with the web's label ("이름 · 3분 전 · rev 12"): a bar in the agent
     * color left of each, shown for 5 seconds and again at half strength on hover.
     */
    val agentChanges: Map<String, String> = emptyMap(),
    /** Scrolls this block into view whenever the value changes, for example from the comment panel. */
    val scrollToBlock: String? = null,
    /** Short notices such as 「댓글을 달 텍스트를 선택하세요.」. */
    val onMessage: (String) -> Unit = {},
) {
    companion object {
        /** No threads, links or search: the editor's default. */
        val None = EditorHost()
    }
}
