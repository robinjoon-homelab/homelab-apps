package xyz.robinjoon.notionblog.blog.application.model

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.notionblog.blog.domain.post.block.media.MediaKey
import xyz.robinjoon.notionblog.blog.domain.post.block.media.SourceMediaKey
import xyz.robinjoon.notionblog.support.fixture.PostFixtures

class RevisionMediaTest {
    private val revision = PostFixtures.revisionId(1)
    private val source = PostFixtures.hosted("cover.png")
    private val sourceKey = SourceMediaKey.of(source.url)
    private val original = MediaKey("a".repeat(64))
    private val replacement = MediaKey("b".repeat(64))

    @Test
    fun `links keep the reviewed file even when a later revision reuses the source name`() {
        val files = mutableMapOf(sourceKey to original)
        val bindings = mutableMapOf(revision to files)
        val media = RevisionMedia(bindings)
        val copy = RevisionMedia.empty.copy(byRevision = bindings)
        val later = PostFixtures.revisionId(2)
        val combined = media + RevisionMedia(mapOf(later to mapOf(sourceKey to replacement)))

        files[sourceKey] = replacement
        bindings.clear()

        assertThat(media.keyFor(revision, source)).isEqualTo(original)
        assertThat(copy.keyFor(revision, source)).isEqualTo(original)
        assertThat(combined.keyFor(revision, source)).isEqualTo(original)
        assertThat(combined.keyFor(later, source)).isEqualTo(replacement)
    }

    @Test
    fun `files captured for a new revision and for repairs stay with their intended revisions`() {
        val first = FetchedMedia(sourceKey, original, "image/png", byteArrayOf(1))
        val second = FetchedMedia(sourceKey, replacement, "image/png", byteArrayOf(2))
        val draft = mutableListOf(second)
        val files = mutableListOf(first)
        val repairs = mutableMapOf(revision to files)
        val captured = CapturedMedia(draft, repairs)
        val copied = CapturedMedia.empty.copy(newRevision = draft, repairs = repairs)

        draft.clear()
        files.clear()
        repairs.clear()

        for (media in listOf(captured, copied)) {
            assertThat(media.newRevision).containsExactly(second)
            assertThat(media.repairs.getValue(revision)).containsExactly(first)
            assertThat(media.all).containsExactly(second, first)
        }
    }
}
