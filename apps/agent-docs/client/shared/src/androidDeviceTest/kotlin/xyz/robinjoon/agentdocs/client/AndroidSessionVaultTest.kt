package xyz.robinjoon.agentdocs.client

import androidx.test.platform.app.InstrumentationRegistry
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AndroidSessionVaultTest {
    private val directory get() = InstrumentationRegistry.getInstrumentation().targetContext.noBackupFilesDir
    private val sample = "가상 세션".repeat(5)

    @Test
    fun isolatedEncryptedReplacementAndTamperDetection() {
        val root = Files.createTempDirectory(directory.toPath(), "vault-").toFile()
        val vault = platformSessionVault(root.path)
        try {
            assertNull(vault.read())
            vault.write(sample)
            val file = root.listFiles()!!.single()
            val first = file.readBytes()
            assertFalse(first.decodeToString().contains(sample))
            vault.write(sample)
            assertFalse(first.contentEquals(file.readBytes()))
            assertTrue(platformSessionVault(root.path).read() == sample)
            assertNull(platformSessionVault(File(root, "other").path).read())
            val damaged = file.readBytes()
            damaged[damaged.lastIndex] = (damaged.last().toInt() xor 1).toByte()
            file.writeBytes(damaged)
            assertFails { vault.read() }
            vault.clear()
            assertNull(vault.read())
            file.writeBytes(first)
            assertFails { vault.read() }
        } finally {
            vault.clear()
            root.deleteRecursively()
        }
    }

    @Test
    fun storeRestoresUserAndWritesUntilExplicitLogout() = runBlocking {
        val root = Files.createTempDirectory(directory.toPath(), "store-").toFile()
        val redirect = "xyz.robinjoon.agentdocs.client://oauth/callback"
        try {
            withStore(root) {
                val login = startLogin("https://vault.example", redirect)
                completeLogin(login, "$redirect?code=${"c".repeat(43)}&state=${login.state}")
            }
            withStore(root) {
                assertEquals(SessionRestore.RESTORED, restoreSession())
                assertEquals("android-fixture", login)
                assertEquals("https://vault.example", server)
                assertEquals("remote-doc", create("demo", "note", "note").id)
                logout()
                assertNull(login)
            }
            withStore(root) {
                assertEquals(SessionRestore.NONE, restoreSession())
                assertNull(login)
            }
        } finally {
            platformSessionVault(root.path).clear()
            root.deleteRecursively()
        }
        Unit
    }

    private suspend fun withStore(root: File, action: suspend Store.() -> Unit) {
        val client = HttpClient(OkHttp) {
            followRedirects = false
            // 모든 요청을 네트워크에 전달하기 전에 처리한다.
            engine { addInterceptor { fixture(it.request()) } }
        }
        val store = Store(root.path, client)
        try {
            store.action()
        } finally {
            store.close()
        }
    }

    private fun fixture(request: Request): Response {
        check(request.isHttps && request.url.host == "vault.example")
        val response = Response.Builder().request(request).protocol(Protocol.HTTP_1_1).message("OK").code(200)
        val body = when (request.url.encodedPath) {
            "/api/app-login/csrf" -> {
                response.header("Set-Cookie", "XSRF-TOKEN=fixture; Path=/")
                ""
            }
            "/api/app-login/start" -> """{"issuer":"https://vault.example","requestId":"${"r".repeat(43)}"}"""
            "/api/app-login/exchange" -> {
                response.code(204).header("Set-Cookie", "agent_docs_session=androidFixture; Secure; HttpOnly")
                ""
            }
            else -> authenticated(request)
        }
        return response.body(body.toResponseBody()).build()
    }

    private fun authenticated(request: Request): String {
        check("agent_docs_session=androidFixture" in request.header("Cookie").orEmpty())
        if (request.url.encodedPath == "/api/me") return """{"login":"android-fixture","owner":false}"""
        check(request.method == "POST" && request.header("X-XSRF-TOKEN") == "fixture")
        return when (request.url.encodedPath) {
            "/api/spaces/demo/documents" -> """
                {"id":"remote-doc","spaceSlug":"demo","title":"note","path":"note","permission":"edit",
                "version":1,"revision":1,"status":"draft","tags":[],"blocks":[]}
            """.trimIndent()
            "/logout" -> ""
            else -> error("허용되지 않은 테스트 요청")
        }
    }

    @Test
    fun processRestart() {
        val root = File(directory, "restart-fixture")
        val vault = platformSessionVault(root.path)
        when (InstrumentationRegistry.getArguments().getString("phase")) {
            "write" -> vault.write(sample)
            "read" -> assertTrue(vault.read() == sample)
            "clear" -> vault.clear()
            "empty" -> assertNull(vault.read())
            else -> {
                vault.write(sample)
                vault.clear()
                assertNull(vault.read())
            }
        }
    }
}
