package xyz.robinjoon.notionblog.blog.adapter.inbound.web

import homelab.thymeleaf.pageMockMvc
import homelab.thymeleaf.renderedPage
import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.junit.jupiter.api.Test
import xyz.robinjoon.notionblog.blog.application.model.ContentReferences
import xyz.robinjoon.notionblog.blog.application.model.PostListEntry
import xyz.robinjoon.notionblog.blog.application.model.PostListLookupResult
import xyz.robinjoon.notionblog.blog.application.model.PostListPage
import xyz.robinjoon.notionblog.blog.application.model.RevisionMedia
import xyz.robinjoon.notionblog.blog.application.port.input.GetPostListUseCase
import xyz.robinjoon.notionblog.blog.domain.category.CategoryId
import xyz.robinjoon.notionblog.blog.domain.home.HomeConfiguration
import xyz.robinjoon.notionblog.blog.domain.home.HomeLayout
import xyz.robinjoon.notionblog.blog.domain.home.HomePostDetails
import xyz.robinjoon.notionblog.blog.domain.home.HomePostOrder
import xyz.robinjoon.notionblog.blog.domain.post.PostProperties
import xyz.robinjoon.notionblog.blog.domain.post.PostRevisionId
import xyz.robinjoon.notionblog.blog.domain.post.block.media.MediaKey
import xyz.robinjoon.notionblog.blog.domain.post.block.media.MediaSource
import xyz.robinjoon.notionblog.blog.domain.post.block.media.SourceMediaKey
import java.net.URI
import java.time.Clock
import java.time.ZoneOffset
import java.util.UUID

class HomeLayoutRenderingTest {
    private val lists = mockk<GetPostListUseCase>()
    private val pages = PostPageViewAssembler(Clock.fixed(WebFixtures.capturedAt, ZoneOffset.UTC))
    private val mvc = pageMockMvc(BlogController(lists, mockk(), pages, HomePageViewAssembler(pages)))
    private val cover = MediaSource.SourceHosted(URI("https://files.notion.so/cover?signature=private"), null)
    private val key = MediaKey("b".repeat(64))

    @Test
    fun `the opening page uses one site illustration and aligned text for posts without stored covers`() {
        val entries = (1..10).map { entry(it, if (it == 1) cover else null) }
        val page = home(entries).copy(references = ContentReferences(emptyMap(), RevisionMedia.empty))

        val html = render(page, "public-no-covers")

        assertThat(html.select(".nb-wordmark").text()).isEqualTo("Blog")
        assertThat(html.select(".nb-wordmark svg")).hasSize(1)
        assertThat(html.select("img").eachAttr("src")).containsExactly("/app/han-river.webp")
        assertThat(html.select(".nb-home-post img")).isEmpty()
        assertThat(html.select(".nb-post-title").eachText()).containsExactlyElementsOf(entries.map { it.properties.title })
        assertThat(html.select(".nb-post-meta").eachText()).containsOnly("Oct 5, 2026").hasSize(10)
        assertThat(html.html()).doesNotContain("files.notion.so", "private", "default-post-thumbnail")
    }

    @Test
    fun `a custom header takes the place of the bird and landscape without moving a later cover`() {
        val page = home(listOf(entry(1), entry(2, cover))).copy(chrome = WebFixtures.chrome(header = WebFixtures.revision()))

        val html = render(page, "public-custom-header")

        assertThat(html.select(".notion-page-header")).hasSize(1)
        assertThat(html.select(".nb-bird, .nb-landscape, .nb-feature")).isEmpty()
        assertThat(html.select(".nb-home-post:first-child img")).isEmpty()
        assertThat(html.select(".nb-home-post:last-child img").attr("src")).isEqualTo("/media/${key.value}")
    }

    @Test
    fun `only the unfiltered newest first thumbnail page opens with the first stored cover`() {
        val entries = listOf(entry(1, cover), entry(2))
        val first = home(entries)
        val html = render(first, "public-first-cover")
        assertThat(html.select(".nb-feature img").attr("src")).isEqualTo("/media/${key.value}")
        assertThat(html.select(".nb-post-title").eachText()).containsExactlyElementsOf(entries.map { it.properties.title })
        assertThat(html.html()).doesNotContain("han-river", "files.notion.so", "private")
        val later = first.copy(entries = first.entries.copy(number = 2, totalItems = 12))
        val oldest = home(entries, HomePostOrder.OLDEST_FIRST)
        val results = first.copy(search = "한국어")
        listOf(
            render(later, "public-next-page", "/?page=2"),
            render(oldest, "public-oldest"),
            render(results, "public-search", "/?q=한국어"),
        ).forEach {
            assertThat(it.select(".nb-landscape, .nb-feature")).isEmpty()
            assertThat(it.select(".nb-home-post:first-child img").attr("src")).isEqualTo("/media/${key.value}")
        }
    }

    @Test
    fun `search results keep the selected tag in the GET form and when clearing just the query`() {
        val category = CategoryId(UUID.randomUUID())
        val path = "/?tag=${category.value}"
        val results = home(listOf(entry(1, cover))).copy(search = "한국어", selectedCategoryId = category)

        val html = render(results, "public-tag-search", "$path&q=한국어")

        val form = html.select("details[open] form[role=search][action=/][method=get]")
        assertThat(form).hasSize(1)
        assertThat(form.select("input[name=q]").attr("value")).isEqualTo("한국어")
        assertThat(form.select("input[name=tag]").attr("value")).isEqualTo(category.value.toString())
        assertThat(html.select("a:contains(검색어 지우기)").attr("href")).isEqualTo(path)
        assertThat(html.select(".nb-feature, .nb-landscape")).isEmpty()
    }

    private fun entry(
        index: Int,
        source: MediaSource? = null,
    ) = PostListEntry(
        WebFixtures.seriesPostId(index),
        PostRevisionId(UUID.nameUUIDFromBytes("revision-$index".toByteArray())),
        PostProperties("한국어 제목 $index", null, emptyList(), source),
        WebFixtures.capturedAt,
    )

    private fun home(
        entries: List<PostListEntry>,
        order: HomePostOrder = HomePostOrder.NEWEST_FIRST,
    ): PostListPage {
        val media =
            RevisionMedia(
                entries.filter { it.properties.cover != null }.associate { it.revisionId to mapOf(SourceMediaKey.of(cover.url) to key) },
            )
        return WebFixtures.listPage(entries).copy(
            configuration = HomeConfiguration.create(HomeLayout.THUMBNAIL_LIST, order, 10, HomePostDetails()),
            references = ContentReferences(emptyMap(), media),
        )
    }

    private fun render(
        page: PostListPage,
        name: String,
        path: String = "/",
    ): Document {
        every { lists.get(any()) } returns PostListLookupResult.Found(page)
        return Jsoup.parse(mvc.renderedPage(path, name))
    }
}
