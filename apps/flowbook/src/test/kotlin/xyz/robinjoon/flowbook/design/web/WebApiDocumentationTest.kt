package xyz.robinjoon.flowbook.design.web

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInfo
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.MediaType
import org.springframework.restdocs.ManualRestDocumentation
import org.springframework.restdocs.headers.HeaderDocumentation.headerWithName
import org.springframework.restdocs.headers.HeaderDocumentation.requestHeaders
import org.springframework.restdocs.headers.HeaderDocumentation.responseHeaders
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.document
import org.springframework.restdocs.mockmvc.MockMvcRestDocumentation.documentationConfiguration
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.delete
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.get
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.patch
import org.springframework.restdocs.mockmvc.RestDocumentationRequestBuilders.post
import org.springframework.restdocs.operation.preprocess.ContentModifyingOperationPreprocessor
import org.springframework.restdocs.operation.preprocess.Preprocessors.modifyHeaders
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessRequest
import org.springframework.restdocs.operation.preprocess.Preprocessors.preprocessResponse
import org.springframework.restdocs.operation.preprocess.Preprocessors.prettyPrint
import org.springframework.restdocs.payload.JsonFieldType
import org.springframework.restdocs.payload.PayloadDocumentation.fieldWithPath
import org.springframework.restdocs.payload.PayloadDocumentation.relaxedResponseFields
import org.springframework.restdocs.payload.PayloadDocumentation.requestFields
import org.springframework.restdocs.payload.PayloadDocumentation.responseFields
import org.springframework.restdocs.payload.PayloadDocumentation.subsectionWithPath
import org.springframework.restdocs.request.RequestDocumentation.parameterWithName
import org.springframework.restdocs.request.RequestDocumentation.pathParameters
import org.springframework.restdocs.request.RequestDocumentation.queryParameters
import org.springframework.restdocs.snippet.Snippet
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultHandler
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.test.web.servlet.setup.StandaloneMockMvcBuilder
import tools.jackson.databind.JsonNode
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerKind
import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.application.model.CallerPrincipal
import xyz.robinjoon.flowbook.design.adapter.inbound.web.AssetController
import xyz.robinjoon.flowbook.design.adapter.inbound.web.BrowseController
import xyz.robinjoon.flowbook.design.adapter.inbound.web.DesignExceptionHandler
import xyz.robinjoon.flowbook.design.adapter.inbound.web.ThreadController
import xyz.robinjoon.flowbook.design.adapter.inbound.web.UploadController
import xyz.robinjoon.flowbook.support.McpTest
import xyz.robinjoon.flowbook.support.Pictures
import java.util.UUID

/** 웹 계약 문서의 예시와 필드 설명을 실제 저장소의 답으로 만든다. */
class WebApiDocumentationTest : McpTest() {
    @Autowired
    private lateinit var browsing: BrowseController

    @Autowired
    private lateinit var discussing: ThreadController

    @Autowired
    private lateinit var uploading: UploadController

    @Autowired
    private lateinit var showing: AssetController

    private val documentation = ManualRestDocumentation()
    private val owner = CallerPrincipal(Caller(CallerKind.HUMAN, "robinjoon", CallerPermission.EDIT))
    private val slug = "docs-${UUID.randomUUID().toString().take(8)}"

    private val mvc: MockMvc by lazy {
        MockMvcBuilders
            .standaloneSetup(browsing, discussing, uploading, showing)
            .setControllerAdvice(DesignExceptionHandler())
            .apply<StandaloneMockMvcBuilder>(
                documentationConfiguration(documentation)
                    .uris()
                    .withScheme("https")
                    .withHost("flow.example.com")
                    .withPort(443),
            ).build()
    }

    @BeforeEach
    fun startDocumentation(test: TestInfo) {
        documentation.beforeTest(javaClass, test.testMethod.orElseThrow().name)
        agent.ok("manage", "action" to "create_space", "name" to "메모", "slug" to slug, "remote" to "git@github.com:me/$slug.git")
        agent.ok("write", "kit" to slug, "base" to 0, "opId" to opId(), "ops" to smallKit)
    }

    @AfterEach
    fun finishDocumentation() = documentation.afterTest()

    @Test
    fun `스페이스와 디자인 시스템`() {
        flow(slug, screen("a", SCREEN_A))

        document("web-spaces", get("/api/spaces"), relaxedResponseFields(*spaceFields("[].")))
        document(
            "web-space",
            get("/api/spaces/{slug}", slug),
            pathParameters(parameterWithName("slug").description("스페이스의 slug")),
            relaxedResponseFields(
                fieldWithPath("remotes").description("이 스페이스에 이은 Git 원격 주소"),
                fieldWithPath("draftChanged").optional().type(JsonFieldType.BOOLEAN).description("마지막 발행 뒤에 초안이 바뀌었으면 참"),
                fieldWithPath("flows[].stage").description("`DESIGN`, `SCREENS`, `COMPLETE`. 저장할 때 계산한 값이다"),
                fieldWithPath("flows[].updatedAt").description("지금 버전을 저장한 시각"),
                subsectionWithPath("flows[].updatedBy").description("고친 사람. `client`가 있으면 에이전트다"),
                fieldWithPath("flows[].openThreads").description("열린 스레드 수"),
                fieldWithPath("flows[].answeredThreads").description("답변함인 스레드 수"),
            ),
        )
        document(
            "web-kit",
            get("/api/spaces/{slug}/kit", slug).param("version", "1"),
            queryParameters(parameterWithName("version").optional().description("발행한 번호나 `draft`. 생략하면 마지막 발행본, 발행한 적이 없으면 초안")),
            relaxedResponseFields(
                fieldWithPath("version").description("번호. 초안이면 `draft`"),
                subsectionWithPath("releases").description("발행 기록. 최신순 200개까지"),
                subsectionWithPath("tokens").description("토큰"),
                subsectionWithPath("parts").description("부품의 계약과 모양"),
            ),
        )
    }

    @Test
    fun `흐름과 버전 기록`() {
        val flow = flow(slug, screen("a", SCREEN_A))

        document(
            "web-flow",
            get("/api/flows/{id}", flow),
            pathParameters(parameterWithName("id").description("흐름 ID")),
            responseHeaders(headerWithName("ETag").description("다음 요청의 `If-None-Match`에 넣을 값")),
            relaxedResponseFields(
                fieldWithPath("version").description("보여 주는 버전. `?version=`으로 고른다"),
                fieldWithPath("latest").description("지금 버전"),
                fieldWithPath("release").description("그 버전이 쓰는 디자인 시스템 버전"),
                subsectionWithPath("gaps").optional().type(JsonFieldType.ARRAY).description("설계의 빈틈 `{rule, at, values}`. 없으면 생략한다"),
                subsectionWithPath("remaining").optional().type(JsonFieldType.ARRAY).description("완성까지 남은 일"),
                subsectionWithPath("violations").optional().type(JsonFieldType.ARRAY).description("규칙이 바뀌어 어긋난 점"),
                subsectionWithPath("warnings").optional().type(JsonFieldType.ARRAY).description("경고"),
                subsectionWithPath("nodes").description("그래프의 노드와 거기서 나가는 이동"),
                subsectionWithPath("bodies").description("노드 ID마다 그린 본문. `parts`와 `pieces`는 예외 비율이 센 수다"),
            ),
        )
        document("web-versions", get("/api/flows/{id}/versions", flow))
    }

    @Test
    fun `댓글`() {
        val flow = flow(slug, screen("a", SCREEN_A))
        val request = """{"node":"a","el":"title","body":"제목이 길어요","version":1}"""
        val opened =
            document(
                "web-thread-open",
                post("/api/flows/{id}/threads", flow).contentType(MediaType.APPLICATION_JSON).content(request),
                requestFields(
                    fieldWithPath("node").optional().description("대상 노드. 생략하면 흐름 전체"),
                    fieldWithPath("el").optional().description("대상 요소. 노드와 함께 적는다"),
                    fieldWithPath("body").description("5,000자까지"),
                    fieldWithPath("version").optional().description("보고 있던 버전. 생략하면 지금 버전"),
                ),
                relaxedResponseFields(
                    fieldWithPath("status").description("`OPEN`, `ANSWERED`, `RESOLVED`"),
                    fieldWithPath("target").description("댓글을 단 버전과 견준 대상. `SAME`, `CHANGED`, `DELETED`"),
                    fieldWithPath("answers").optional().type(JsonFieldType.ARRAY).description("이 스레드에 답해 저장한 흐름의 버전"),
                    fieldWithPath("comments[].by.client").optional().type(JsonFieldType.STRING).description("에이전트가 썼을 때만 있다"),
                    fieldWithPath("comments[].editedAt").optional().type(JsonFieldType.STRING).description("고친 시각"),
                ),
            )
        val thread = opened.path("id").asString()
        val comment =
            opened
                .path("comments")
                .path(0)
                .path("id")
                .asString()
        val body = """{"body":"두 줄로 나눠 주세요"}"""
        agent.ok("comment", "action" to "answered", "thread" to thread, "last" to comment, "opId" to opId())

        document("web-threads", get("/api/flows/{id}/threads", flow))
        document(
            "web-threads-latest",
            get("/api/threads").param("status", "ANSWERED"),
            queryParameters(parameterWithName("status").optional().description("`OPEN`, `ANSWERED`, `RESOLVED`. 생략하면 모두")),
        )
        document("web-comment-edit", patch("/api/comments/{id}", comment).contentType(MediaType.APPLICATION_JSON).content(body))
        document("web-comment-add", post("/api/threads/{id}/comments", thread).contentType(MediaType.APPLICATION_JSON).content(body))
        document("web-thread-resolve", post("/api/threads/{id}/resolve", thread))
        document("web-thread-reopen", post("/api/threads/{id}/reopen", thread))
        document("web-comment-delete", delete("/api/comments/{id}", comment))
    }

    @Test
    fun `이미지`() {
        val secret =
            agent
                .ok("upload", "space" to slug, "description" to "첫 화면")
                .path("run")
                .asString()
                .substringAfter("X-Upload-Token: ")
                .substringBefore("'")
        val asset =
            answered(
                post(
                    "/api/uploads",
                ).header("X-Upload-Token", secret).contentType(MediaType.APPLICATION_OCTET_STREAM).content(Pictures.noise(2)),
                document(
                    "web-upload",
                    preprocessRequest(withoutBytes, withoutSecret),
                    preprocessResponse(prettyPrint()),
                    requestHeaders(headerWithName("X-Upload-Token").description("`upload` 도구가 준 일회용 비밀")),
                    responseFields(
                        fieldWithPath("asset").description("화면이 가리킬 이미지 ID"),
                        fieldWithPath("type").description("내용으로 정한 형식. `png`, `jpeg`, `webp`, `gif`"),
                        fieldWithPath("width").description("너비 px"),
                        fieldWithPath("height").description("높이 px"),
                    ),
                ),
            )

        mvc
            .perform(get("/api/assets/{id}/content", asset.path("asset").asString()).principal(owner))
            .andExpect(status().isOk)
            .andExpect(header().string("Content-Type", "image/png"))
            .andDo(document("web-asset", preprocessResponse(withoutBytes)))
    }

    private fun spaceFields(prefix: String) =
        arrayOf(
            fieldWithPath("${prefix}flows").description("휴지통에 없는 흐름 수"),
            fieldWithPath("${prefix}release").optional().type(JsonFieldType.NUMBER).description("마지막에 발행한 디자인 시스템 버전"),
            fieldWithPath("${prefix}openThreads").description("열린 스레드 수"),
            fieldWithPath("${prefix}answeredThreads").description("답변함인 스레드 수"),
        )

    // 비밀과 이미지의 바이트는 예시에 싣지 않는다.
    private val withoutBytes = ContentModifyingOperationPreprocessor { _, _ -> "(이미지 파일의 바이트)".toByteArray() }
    private val withoutSecret = modifyHeaders().set("X-Upload-Token", "UPLOAD_TOKEN").set("Content-Length", "68")

    private fun document(
        name: String,
        request: MockHttpServletRequestBuilder,
        vararg snippets: Snippet,
    ): JsonNode = answered(request, document(name, preprocessRequest(prettyPrint()), preprocessResponse(prettyPrint()), *snippets))

    private fun answered(
        request: MockHttpServletRequestBuilder,
        documented: ResultHandler,
    ): JsonNode {
        val response =
            mvc
                .perform(request.principal(owner))
                .andExpect(status().isOk)
                .andDo(documented)
                .andReturn()
                .response
        return json(response.contentAsByteArray.decodeToString())
    }
}
