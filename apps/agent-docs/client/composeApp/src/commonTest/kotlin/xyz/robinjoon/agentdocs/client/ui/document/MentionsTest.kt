package xyz.robinjoon.agentdocs.client.ui.document

import androidx.compose.ui.text.TextRange
import xyz.robinjoon.agentdocs.client.ClientBlockChange
import xyz.robinjoon.agentdocs.client.ClientComment
import xyz.robinjoon.agentdocs.client.ClientDocument
import xyz.robinjoon.agentdocs.client.ClientSummary
import xyz.robinjoon.agentdocs.client.ClientThread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The same cases as the web's common/mentions.test.ts, plus the insertion the editor does on choosing. */
class MentionsTest {
    @Test
    fun `matches login prefixes without case sensitivity and keeps the first eight candidates`() {
        val logins = listOf("Robin", "rob", "other") + List(9) { "ro-$it" }
        assertEquals(
            listOf("Robin", "rob", "ro-0", "ro-1", "ro-2", "ro-3", "ro-4", "ro-5"),
            filterMentionLogins(logins, "RO"),
        )
        assertEquals(emptyList(), filterMentionLogins(logins, "missing"))
        assertEquals(logins.take(8), filterMentionLogins(logins, ""))
    }

    @Test
    fun `finds the mention at the cursor and includes the rest of its login in the replacement`() {
        assertEquals(MentionQuery(6, 12, "ro"), mentionAtCursor("Hello @robin, thanks", 9, 9))
        assertEquals(MentionQuery(3, 4, ""), mentionAtCursor("Hi\n@", 4, 4))
        assertEquals(MentionQuery(0, 7, "ro-bin"), mentionAtCursor("@ro-bin", 7, 7))
        // JavaScript's \s counts these spaces too, so a mention after them opens the list like on the web.
        assertEquals(MentionQuery(3, 6, "ro"), mentionAtCursor("안녕\u3000@ro", 6, 6))
        assertEquals(MentionQuery(3, 4, ""), mentionAtCursor("hi\u00A0@", 4, 4))
    }

    @Test
    fun `does not complete email addresses, selected text, or text after a finished mention`() {
        assertNull(mentionAtCursor("me@robin", 8, 8))
        assertNull(mentionAtCursor("@robin", 1, 6))
        assertNull(mentionAtCursor("@robin ", 7, 7))
        assertNull(mentionAtCursor("@robin\n", 7, 7), "a line break ends the mention like the web's regex")
    }

    @Test
    fun `choosing replaces the whole login and puts the cursor after the inserted space`() {
        val body = "Hello @ro, thanks"
        val mention = mentionAtCursor(body, 9, 9)!!
        val inserted = insertMention(body, mention, "robin")
        assertEquals("Hello @robin , thanks", inserted.text)
        assertEquals(TextRange(13), inserted.selection)

        val middle = mentionAtCursor("cc @rob-old end", 6, 6)!!
        assertEquals("cc @sample-x  end", insertMention("cc @rob-old end", middle, "sample-x").text)
    }

    @Test
    fun `candidates are the viewer, the assignee, authors and editors, an agent as the person it acted for`() {
        val document = ClientDocument(
            ClientSummary("d1", "space", "p", "문서"), 1, 1, "edit", emptyList(),
            assignee = "assignee",
            blockChanges = listOf(
                ClientBlockChange("b1", "Codex (chatgpt.com)", agent = true, revision = 2, at = "", actorLogin = "delegator"),
                ClientBlockChange("b2", "editor", agent = false, revision = 1, at = "", actorLogin = "editor"),
                ClientBlockChange("b3", "Claude", agent = true, revision = 1, at = ""),
            ),
        )
        val thread = ClientThread(
            "t1",
            listOf(
                ClientComment("Claude Code (claude.ai)", "에이전트 댓글", "c1", agent = true, authorLogin = "agent-owner"),
                ClientComment("person", "사람 댓글", "c2", authorLogin = "person"),
                ClientComment("local-name", "로그인 모름", "c3"),
                ClientComment("viewer", "다시", "c4", authorLogin = "viewer"),
            ),
            "open",
        )
        assertEquals(
            listOf("viewer", "assignee", "agent-owner", "person", "local-name", "delegator", "editor"),
            mentionCandidates("viewer", document, listOf(thread)),
        )
    }
}
