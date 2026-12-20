package xyz.robinjoon.agentdocs.client

import kotlinx.coroutines.test.runTest
import xyz.robinjoon.agentdocs.client.editor.EditorBlock
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LocalStoreTest {
    private fun testStore(body: suspend (ClientStore, String) -> Unit) = runTest {
        val root = Files.createTempDirectory("agent-docs-test").toFile()
        val store = ClientStore(root.absolutePath)
        try {
            body(store, root.absolutePath)
        } finally {
            store.close()
            root.deleteRecursively()
        }
    }

    private val block = EditorBlock(
        "sample0001", "paragraph",
        """{"id":"sample0001","type":"paragraph","text":"메모","extension":{"preserve":true}}""",
    )

    @Test
    fun persistenceConflictAndHistory() = testStore { store, directory ->
        val local = store.home().single()
        assertTrue(local.canEdit)
        assertTrue(store.documents(local.slug).isNotEmpty())
        val custom = store.createSpace("새 공간", "sample", "테스트")
        val first = store.create(custom.slug, "예제", "제목")
        val empty = EditorBlock("sample0002", "heading", """{"id":"sample0002","type":"heading","text":" "}""")
        val saved = store.save(first.copy(blocks = listOf(block, empty), tags = listOf("태그"), status = "confirmed"))
        val other = ClientStore(directory)
        try {
            assertEquals(saved, other.open(first.id))
            assertFailsWith<ClientConflict> { other.save(first) }
            assertEquals(listOf(block), store.open(first.id).blocks)
            val changed = store.save(saved.copy(summary = saved.summary.copy(title = "수정", path = "바뀐경로"), tags = emptyList()))
            assertEquals(3, store.history(first.id).size)
            assertFalse(store.snapshot(first.id, 2).canEdit)
            val restored = store.restore(changed, saved.revision)
            assertEquals("제목", restored.title)
            assertEquals("바뀐경로", restored.summary.path)
            assertEquals(listOf("태그"), restored.tags)
            assertEquals(restored, other.open(first.id))
        } finally {
            other.close()
        }
    }

    @Test
    fun treeAndNavigation() = testStore { store, _ ->
        val child = store.create("local", "상위/하위", "하위")
        val root = store.open(store.documents("local").single { it.path == "상위" }.id)
        store.recordView(child.id)
        store.favorite(root.id, true)
        store.save(root.copy(summary = root.summary.copy(path = "변경")))
        assertEquals("변경/하위", store.open(child.id).summary.path)
        store.trash(root.id)
        assertEquals(2, store.documents("local", true).size)
        assertTrue(store.recent().isEmpty())
        assertTrue(store.favorites().isEmpty())
        val collision = store.create("local", "변경", "새 문서")
        assertFails { store.untrash(root.id) }
        assertEquals(2, store.documents("local", true).size)
        store.save(collision.copy(summary = collision.summary.copy(path = "다른경로")))
        store.untrash(root.id)
        assertEquals(child.id, store.recent().single().id)
        assertTrue(store.isFavorite(root.id))
        assertFails { store.destroy(root.id) }
        store.trash(root.id)
        store.destroy(root.id)
        assertTrue(store.documents("local", true).isEmpty())
        assertFails { store.open(child.id) }
    }

    @Test
    fun commentsSearchAndDeletion() = testStore { store, _ ->
        val doc = store.create("local", "댓글", "댓글")
        store.save(doc.copy(blocks = listOf(block)))
        store.comment(doc.id, "질문", block.id)
        val thread = store.threads(doc.id).single()
        assertEquals("메모", store.search("메모").single { it.id == doc.id }.snippet.substringBefore(' '))
        assertEquals(thread.id, store.search("질문").single().threadId)
        assertEquals(block.id, thread.blockId)
        store.resolve(thread.id, true)
        store.reply(thread.id, "답변")
        assertEquals("open", store.threads(doc.id).single().status)
        val id = thread.comments.single().id
        store.editComment(id, "수정")
        assertTrue(store.search("질문").isEmpty())
        assertEquals("수정", store.search("수정").single().snippet)
        store.deleteComment(id)
        assertEquals("", store.threads(doc.id).single().comments.first().body)
        assertTrue(store.inbox(true).isEmpty())
    }

    @Test
    fun invalidEditsAndAccessDoNotOverwriteContent() = testStore { store, _ ->
        val doc = store.create("local", "권한", "권한")
        assertFalse(doc.copy(permission = "comment").canEdit)
        assertTrue(doc.copy(permission = "comment").canComment)
        assertFalse(doc.copy(permission = "read").canComment)
        assertFalse(doc.copy(summary = doc.summary.copy(type = "flow")).canEdit)
        assertFails { store.save(doc.copy(permission = "read", blocks = listOf(block))) }
        assertFails { store.save(doc.copy(blocks = listOf(block, block))) }
        assertFails { store.save(doc.copy(tags = listOf("두 단어"))) }
        assertFails { store.save(doc.copy(summary = doc.summary.copy(path = "권한/자식"))) }
        assertFails { store.save(doc.copy(blocks = listOf(block.copy(id = "bad")))) }
        assertFails { store.comment(doc.id, "  ") }
        assertTrue(store.threads(doc.id).isEmpty())
        assertEquals(doc, store.open(doc.id))
    }

    @Test
    fun corruptedWorkspaceIsNeverReplaced() = testStore { store, directory ->
        val file = java.io.File(directory, "workspace.json")
        file.writeText("{malformed")
        assertFails { store.home() }
        assertEquals("{malformed", file.readText())
    }
}
