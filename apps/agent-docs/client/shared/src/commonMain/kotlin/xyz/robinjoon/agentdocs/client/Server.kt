package xyz.robinjoon.agentdocs.client

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.plugins.timeout
import io.ktor.client.request.prepareGet
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.parseServerSetCookieHeader
import io.ktor.util.date.GMTDate
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

internal class ExportIncomplete(val body: JsonObject) : Exception("첨부 원본이 없어 내보내기를 완료할 수 없습니다.")

internal class Server(private val client: HttpClient, address: String, testOrigin: String? = null) {
    internal val sessionIdentity = Any()
    val origin = address.trim().trimEnd('/')
    private val cookies = mutableMapOf<String, String>()

    init {
        require(
            (origin.matches(Regex("https://[a-zA-Z0-9.-]+(:[0-9]{1,5})?")) ||
                (origin == testOrigin && origin.matches(Regex("http://127[.]0[.]0[.]1:[0-9]{1,5}")))) &&
                Url(origin).port in 1..65535,
        ) { "경로 없는 HTTPS 서버 주소를 입력하세요." }
    }

    suspend fun prepareLogin() = checkStatus(request(HttpMethod.Get, "/api/app-login/csrf"))

    suspend fun beginLogin(data: JsonObject): String {
        val result = send("/api/app-login/start", data)
        check(result.value("issuer") == origin) { "인증 서버 주소가 다릅니다. 서버의 공개 주소를 사용하세요." }
        return result.required("requestId")
    }

    suspend fun exchange(data: JsonObject): RemoteWorkspace {
        val response = request(HttpMethod.Post, "/api/app-login/exchange", data)
        check(response.status.value == 204 && cookies[SESSION] != null) { "로그인 요청이 유효하지 않거나 만료됐습니다." }
        return identify()
    }

    fun saved(): String = SavedSession(origin, cookies[SESSION] ?: throw SessionExpired()).encode()

    private fun accept(session: SavedSession) {
        require(session.origin == origin && validCookie.matches(session.cookie)) { "저장된 로그인 정보가 잘못됐습니다." }
        cookies[SESSION] = session.cookie
    }

    suspend fun restore(session: SavedSession): RemoteWorkspace {
        accept(session)
        return identify()
    }

    suspend fun revoke(session: SavedSession) {
        checkStatus(request(HttpMethod.Get, "/api/app-login/csrf"))
        accept(session)
        logout()
    }

    private suspend fun identify(): RemoteWorkspace {
        val me = get("/api/me")
        if (cookies[CSRF] == null) checkStatus(request(HttpMethod.Get, "/api/app-login/csrf"))
        check(cookies[CSRF] != null) { "서버에서 요청 검증 쿠키를 받지 못했습니다." }
        check(me["agent"] == null || me["agent"] == JsonNull) { "사람 계정으로 로그인하세요." }
        return RemoteWorkspace(this, me.required("login"), me.required("owner").toBooleanStrict())
    }

    suspend fun logout() {
        try {
            val status = request(HttpMethod.Post, "/logout").status.value
            check(status in 200..303 || status == 401) { "기기에서 로그아웃했지만 서버 세션을 종료하지 못했습니다." }
        } finally {
            cookies.clear()
        }
    }

    suspend fun get(path: String) = parse(request(HttpMethod.Get, path)).jsonObject

    suspend fun list(path: String): List<JsonObject> {
        val seen = mutableSetOf<String>()
        val items = mutableListOf<JsonObject>()
        var url = path
        while (true) {
            val response = request(HttpMethod.Get, url)
            items.addAll(parse(response).jsonArray.map { it.jsonObject })
            val cursor = response.headers["X-Next-Cursor"] ?: return items
            check(seen.add(cursor)) { "목록 페이지를 불러오지 못했습니다." }
            url = path + (if ('?' in path) "&" else "?") + "cursor=" + cursor.encodeURLParameter()
        }
    }

    suspend fun requestJson(
        path: String,
        verb: HttpMethod = HttpMethod.Get,
        data: JsonElement? = null,
    ): JsonElement {
        val response = request(verb, path, data)
        checkStatus(response)
        val raw = response.bodyAsText()
        return if (raw.isBlank()) JsonNull else decode(raw)
    }

    suspend fun eventRequest(id: String) = client.prepareGet("$origin/api/documents/$id/events") {
        require(id.matches(Regex("[a-zA-Z0-9_-]+"))) { "문서 ID를 확인하세요." }
        header(HttpHeaders.Accept, "text/event-stream")
        header(HttpHeaders.Cookie, cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
        timeout {
            requestTimeoutMillis = 330_000
            socketTimeoutMillis = 45_000
        }
    }

    suspend fun download(path: String): ByteArray {
        val response = request(HttpMethod.Get, path)
        checkStatus(response)
        return response.body()
    }

    suspend fun upload(
        path: String,
        fileName: String,
        mediaType: String,
        bytes: ByteArray,
        fields: Map<String, String> = emptyMap(),
    ): JsonObject = uploadParts(path, formData {
        fields.forEach { (key, value) -> append(key, value) }
        append("file", bytes, fileHeaders(fileName, mediaType))
    })

    suspend fun uploadFolder(path: String, tool: String, files: List<DataFile>): JsonObject =
        uploadParts(path, formData {
            append("tool", tool)
            for (file in files) {
                append("paths", file.path)
                append("files", file.bytes, fileHeaders(file.path.substringAfterLast('/'), file.mediaType.ifBlank { "application/octet-stream" }))
            }
        })

    private fun fileHeaders(name: String, type: String): Headers {
        require(name.isNotBlank() && name.none { it.isISOControl() || it == '"' || it == '\\' }) { "파일 이름을 확인하세요." }
        return Headers.build {
            append(HttpHeaders.ContentType, ContentType.parse(type).toString())
            append(HttpHeaders.ContentDisposition, "filename=\"$name\"")
        }
    }

    private suspend fun uploadParts(path: String, parts: List<io.ktor.http.content.PartData>): JsonObject =
        parse(request(HttpMethod.Post, path, multipart = MultiPartFormDataContent(parts))).jsonObject

    suspend fun send(path: String, data: JsonObject? = null, verb: HttpMethod = HttpMethod.Post): JsonObject {
        val response = request(verb, path, data)
        checkStatus(response)
        val raw = response.bodyAsText()
        return if (raw.isBlank()) JsonObject(emptyMap()) else decode(raw).jsonObject
    }

    private suspend fun parse(response: HttpResponse): JsonElement {
        checkStatus(response)
        return decode(response.bodyAsText())
    }

    private fun decode(raw: String) = try {
        Json.parseToJsonElement(raw)
    } catch (_: IllegalArgumentException) {
        error("서버 응답 형식을 확인하세요.")
    }

    private suspend fun checkStatus(response: HttpResponse) {
        when (response.status.value) {
            in 200..299 -> return
            400, 422 -> error("입력한 경로와 내용을 확인하세요.")
            401 -> error("로그인 세션이 만료됐습니다. 다시 로그인하세요.")
            403 -> error("접근 권한이 없습니다.")
            404 -> error("대상을 찾을 수 없거나 서버에서 이 기능을 지원하지 않습니다.")
            409 -> {
                val raw = response.bodyAsText()
                val problem = if (raw.isBlank()) null else decode(raw) as? JsonObject
                problem?.value("membershipId")?.let { throw ClientConflict(it) }
                if (problem?.value("code") == "taken") error("이미 사용 중인 경로나 스페이스 주소입니다.")
                throw ClientConflict()
            }
            500 -> {
                val body = response.bodyAsText()
                val problem = if (body.trimStart().startsWith("{")) decode(body) as? JsonObject else null
                if (problem?.value("code") == "export_incomplete") throw ExportIncomplete(problem)
                error("서버 요청에 실패했습니다. (HTTP 500)")
            }
            429 -> error("잠시 후 다시 시도하세요.")
            else -> error("서버 요청에 실패했습니다. (HTTP ${response.status.value})")
        }
    }

    private suspend fun request(
        verb: HttpMethod,
        path: String,
        data: JsonElement? = null,
        multipart: MultiPartFormDataContent? = null,
    ): HttpResponse {
        require(path.startsWith("/") && !path.startsWith("//") && path.none { it.isISOControl() || it == '\\' }) {
            "서버 내부 경로만 사용할 수 있습니다."
        }
        val csrf = cookies[CSRF]
        check(verb == HttpMethod.Get || csrf != null) { "서버에서 요청 검증 쿠키를 받지 못했습니다." }
        val response = try {
            client.request(origin + path) {
                method = verb
                if (cookies.isNotEmpty()) header(HttpHeaders.Cookie, cookies.entries.joinToString("; ") { "${it.key}=${it.value}" })
                if (verb != HttpMethod.Get) header("X-XSRF-TOKEN", csrf)
                if (multipart != null) setBody(multipart)
                if (data != null) {
                    contentType(ContentType.Application.Json)
                    setBody(data.toString())
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            error("서버 연결에 실패했습니다. 변경 요청은 다시 보내기 전에 반영 여부를 확인하세요.")
        }
        if (path != "/logout" && response.status.value == 401) throw SessionExpired()
        if (path != "/logout" && (response.status.value in 200..299 || response.status.value == 403)) rememberCookies(response)
        return response
    }

    private fun rememberCookies(response: HttpResponse) {
        for (line in response.headers.getAll(HttpHeaders.SetCookie).orEmpty()) {
            val name = line.substringBefore('=')
            if (name != SESSION && name != CSRF) continue
            if (response.status.value !in 200..299 && name != SESSION) continue
            val cookie = try {
                parseServerSetCookieHeader(line)
            } catch (_: Exception) {
                error("잘못된 쿠키 응답입니다.")
            }
            val expired = cookie.maxAge?.let { it <= 0 } ?: (cookie.expires?.let { it <= GMTDate() } == true)
            if (expired || cookie.value.isEmpty()) {
                cookies.remove(name)
                if (name == SESSION) throw SessionExpired()
            } else if (response.status.value in 200..299) {
                require(validCookie.matches(cookie.value)) { "잘못된 쿠키 응답입니다." }
                cookies[name] = cookie.value
            }
        }
    }

    private companion object {
        val validCookie = Regex("[A-Za-z0-9_-]{1,256}")
        const val SESSION = "agent_docs_session"
        const val CSRF = "XSRF-TOKEN"
    }
}
