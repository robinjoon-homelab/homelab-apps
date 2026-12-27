package xyz.robinjoon.flowbook.design.web

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import xyz.robinjoon.flowbook.access.flow.Browser
import xyz.robinjoon.flowbook.access.flow.rawRequest
import xyz.robinjoon.flowbook.application.model.CallerPermission
import xyz.robinjoon.flowbook.design.adapter.inbound.web.UploadController
import xyz.robinjoon.flowbook.design.application.model.Requester
import xyz.robinjoon.flowbook.design.application.port.input.AssetUseCase
import xyz.robinjoon.flowbook.design.application.port.input.NotFoundException
import xyz.robinjoon.flowbook.design.domain.SpaceId
import xyz.robinjoon.flowbook.support.McpClient
import xyz.robinjoon.flowbook.support.Pictures
import java.net.http.HttpRequest
import java.time.Duration
import java.time.Instant
import java.util.UUID
import javax.sql.DataSource

class UploadTest : WebTest() {
    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var assets: AssetUseCase

    private val kit =
        smallKit.dropLast(1) +
            mapOf(
                "part" to
                    mapOf(
                        "id" to "photo",
                        "role" to "media",
                        "name" to "사진",
                        "use" to "사진을 보일 때",
                        "avoid" to "아이콘일 때",
                        "inputs" to listOf(mapOf("name" to "src", "type" to "image")),
                        "look" to mapOf("html" to """<img src="{{src}}" alt="">"""),
                    ),
            ) + smallKit.last()

    @Test
    fun `도구가 준 명령으로 올린 그림을 화면에 쓴다`() {
        val space = space(kit)
        val ticket = agent.ok("upload", "space" to space, "description" to "첫 화면 사진")

        assertThat(ticket.path("run").asString())
            .matches(
                "curl -sS -H 'X-Upload-Token: [\\w-]{43}' -H 'Content-Type: application/octet-stream' --data-binary @FILE \\S+/api/uploads",
            )
        assertThat(
            Duration.between(Instant.now(), Instant.parse(ticket.path("expires").asString())),
        ).isBetween(Duration.ofMinutes(9), Duration.ofMinutes(10))
        val sent = send(secret(space), Pictures.noise(20))
        assertThat(sent.statusCode()).isEqualTo(200)
        val asset = json(sent.body())
        assertThat(listOf("type", "width", "height").map { asset.path(it).asString() }).containsExactly("png", "20", "20")
        val flow = flow(space, screen("a", """<photo src="${asset.path("asset").asString()}"/><button go="next">다음</button>"""))
        assertThat(version(flow)).isEqualTo(1)
    }

    @Test
    fun `그 스페이스에 없는 그림은 자리와 함께 거절한다`() {
        val space = space(kit)
        val elsewhere = asset(space(kit), Pictures.noise(21))
        val mine = asset(space, Pictures.noise(22))
        val flow = flow(space)

        fun missing(vararg ops: Map<String, Any?>) =
            write(
                flow,
                1,
                *ops,
            ).path("findings").values().map { "${it.path("op")} ${it.path("rule").asString()} ${it.path("at").asString()}" }
        val drawn = """<photo el="photo" src="$mine"/><button go="next">다음</button>${"<label>칸</label>".repeat(9)}"""

        for (wrong in listOf(elsewhere, UUID.randomUUID().toString(), "https://example.com/a.png")) {
            assertThat(
                missing(screen("b", SCREEN_B), screen("a", drawn.replace(mine, wrong))),
            ).containsExactly("1 ASSET_MISSING a/photo/src")
            assertThat(missing(screen("a", """$drawn<exception el="art" reason="그림" tried="photo"><image src="$wrong"/></exception>""")))
                .containsExactly("0 ASSET_MISSING a/art")
            assertThat(missing(screen("a", drawn), mapOf("set" to "a/photo", "inputs" to mapOf("src" to wrong))))
                .containsExactly(" ASSET_MISSING a/photo/src")
        }
        assertThat(write(flow, 1, screen("a", drawn)).path("version").intValue()).isEqualTo(2)
    }

    @Test
    fun `허가는 파일 하나에만 쓰고 비밀은 저장하지 않는다`() {
        val secret = secret(space())
        val stored = rows("SELECT secret_hash FROM upload_grants")

        assertThat(stored).noneMatch { secret in it }
        assertThat(send(secret, "<svg/>".toByteArray()).statusCode()).isEqualTo(422)
        assertThat(send(secret, Pictures.noise(5)).statusCode()).isEqualTo(200)
        assertThat(send(secret, Pictures.noise(6)).statusCode()).isEqualTo(403)
        assertThat(send("x".repeat(43), Pictures.noise(6)).statusCode()).isEqualTo(403)
        assertThat(send(HttpRequest.BodyPublishers.ofByteArray(Pictures.noise(6)), binary).statusCode()).isEqualTo(400)
    }

    @Test
    fun `같은 허가로 동시에 올려도 하나만 받는다`() {
        val secret = secret(space())

        val answers = together(List(4) { { json("{\"status\":${send(secret, Pictures.noise(30, seed = it)).statusCode()}}") } })

        assertThat(answers.map { it.path("status").intValue() }).containsExactlyInAnyOrder(200, 403, 403, 403)
    }

    @Test
    fun `허가를 받은 뒤에 연결을 회수하면 올릴 수 없다`() {
        val space = space()
        val revoked = McpClient(port)
        val ticket = revoked.ok("upload", "space" to space, "description" to "그림").path("run").asString()
        val secret = ticket.substringAfter("X-Upload-Token: ").substringBefore("'")

        revoked.revoke()

        assertThat(send(secret, Pictures.noise(5)).statusCode()).isEqualTo(403)
        assertThat(rows("SELECT id::text FROM assets a WHERE a.space_id = (SELECT id FROM spaces WHERE slug = '$space')")).isEmpty()
    }

    @Test
    fun `시간이 지난 허가는 쓸 수 없고 다음 허가를 낼 때 치운다`() {
        val space = space()
        val secret = secret(space)
        execute("UPDATE upload_grants SET expires_at = now() - interval '1 second'")

        assertThat(send(secret, Pictures.noise(5)).statusCode()).isEqualTo(403)
        secret(space)
        assertThat(rows("SELECT secret_hash FROM upload_grants WHERE expires_at < now()")).isEmpty()
    }

    @Test
    fun `업로드 주소만 5MB까지 받고 비밀이 틀리면 읽지 않는다`() {
        val space = space()
        val large = Pictures.noise(1_250)
        val over = ByteArray(UploadController.MAX_BYTES + 1)
        assertThat(large.size).isBetween(4_000_000, UploadController.MAX_BYTES)

        assertThat(send(secret(space), large).statusCode()).isEqualTo(200)
        // 받지 않을 본문은 읽지 않고 끊으므로, 보내는 도중이 아니라 머리만 보고 답하는지 본다.
        val declared = "X-Upload-Token: ${secret(space)}\r\nContent-Type: application/octet-stream\r\nContent-Length: ${over.size}"
        assertThat(rawRequest(port, "POST /api/uploads", declared)).startsWith("HTTP/1.1 413")
        val chunked = HttpRequest.BodyPublishers.ofInputStream { over.inputStream() }
        assertThat(send(chunked, "X-Upload-Token" to secret(space), binary).statusCode()).isEqualTo(413)
        assertThat(
            send(
                HttpRequest.BodyPublishers.ofByteArray(large),
                "X-Upload-Token" to secret(space),
                "Content-Type" to "multipart/form-data; boundary=x",
            ).statusCode(),
        ).isEqualTo(415)
        // 본문을 다 보내지 않는다. 비밀을 보기 전에 읽으면 응답이 오지 않아 시간 초과로 실패한다.
        val headers = "X-Upload-Token: wrong\r\nContent-Type: application/octet-stream\r\nContent-Length: 4000000"
        assertThat(rawRequest(port, "POST /api/uploads", headers, "x")).startsWith("HTTP/1.1 403")
        assertThat(
            rawRequest(port, "POST /oauth/register", "Content-Type: application/json\r\nContent-Length: 4000000", "{"),
        ).startsWith("HTTP/1.1 413")
    }

    @Test
    fun `같은 그림은 스페이스마다 한 번, 내용은 통틀어 한 번만 저장한다`() {
        val bytes = Pictures.noise(40, seed = 77)
        val (first, second) = List(2) { space() }

        val ids = listOf(first, first, second).map { asset(it, bytes) }

        assertThat(ids[0]).isEqualTo(ids[1]).isNotEqualTo(ids[2])
        assertThat(
            rows("SELECT c.sha256 FROM asset_contents c JOIN assets a USING (sha256) WHERE a.id IN ('${ids[0]}', '${ids[2]}') GROUP BY 1"),
        ).hasSize(1)
    }

    @Test
    fun `고칠 수 있는 스페이스에만 허가를 준다`() {
        val space = space()
        val stranger = McpClient(port, spaces = setOf(UUID.randomUUID()))
        val commenter = McpClient(port, CallerPermission.COMMENT)

        assertThat(
            stranger.call("upload", "space" to space, "description" to "x"),
        ).isEqualTo(json("""{"error":"not_found","at":"space"}"""))
        assertThat(commenter.call("upload", "space" to space, "description" to "x")).isEqualTo(json("""{"error":"forbidden"}"""))
        assertThat(agent.call("upload", "space" to space, "description" to " ").path("at").asString()).isEqualTo("description")
    }

    @Test
    fun `내려줄 때 형식을 정하고 화면의 보안 정책을 함께 보낸다`() {
        val bytes = Pictures.noise(33)
        val id = asset(space(), bytes)

        val image = owner.get("/api/assets/$id/content")

        val headers = image.headers()
        assertThat(image.statusCode()).isEqualTo(200)
        assertThat(headers.firstValue("Content-Type")).hasValue("image/png")
        assertThat(headers.firstValue("Content-Length")).hasValue(bytes.size.toString())
        assertThat(headers.allValues("X-Content-Type-Options")).containsExactly("nosniff")
        assertThat(headers.allValues("Cache-Control")).containsExactly("max-age=31536000, private, immutable")
        assertThat(
            headers.allValues("Content-Security-Policy").single(),
        ).startsWith("default-src 'none'; script-src 'self'").contains("img-src 'self'")
        val etag = headers.firstValue("ETag").orElseThrow()
        assertThat(
            statements.during { assertThat(owner.get("/api/assets/$id/content", "If-None-Match" to etag).statusCode()).isEqualTo(304) },
        ).isLessThanOrEqualTo(2)
    }

    @Test
    fun `로그인하지 않으면 그림을 볼 수 없고 없는 그림은 404다`() {
        val id = asset(space(), Pictures.noise(34))

        assertThat(Browser(port).get("/api/assets/$id/content").statusCode()).isEqualTo(401)
        for (missing in listOf(UUID.randomUUID().toString(), "not-an-id")) {
            assertThat(owner.get("/api/assets/$missing/content").statusCode()).isEqualTo(404)
        }
    }

    @Test
    fun `스페이스를 고른 요청자는 다른 스페이스의 그림을 볼 수 없다`() {
        val id = UUID.fromString(asset(space(), Pictures.noise(35)))
        val stranger = Requester("owner", "codex", commenter = true, editor = true, spaces = setOf(SpaceId(UUID.randomUUID())))

        assertThat(assets.load(stranger.copy(spaces = null), id).asset.id).isEqualTo(id)
        assertThatThrownBy { assets.find(stranger, id) }.isInstanceOf(NotFoundException::class.java)
        assertThatThrownBy { assets.load(stranger, id) }.isInstanceOf(NotFoundException::class.java)
    }

    private fun rows(sql: String): List<String> =
        dataSource.connection.use { connection ->
            connection.createStatement().executeQuery(sql).use { rows ->
                generateSequence { if (rows.next()) rows.getString(1) else null }.toList()
            }
        }

    private fun execute(sql: String) {
        dataSource.connection.use { it.createStatement().execute(sql) }
    }
}
