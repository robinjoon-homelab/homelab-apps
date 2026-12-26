package xyz.robinjoon.agentdocs.client

import com.sun.jna.ptr.ByteByReference
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import java.io.File
import java.net.URLClassLoader
import java.nio.file.Files
import kotlinx.serialization.json.JsonArray
import xyz.robinjoon.agentdocs.client.editor.flow.newFlow
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class MacSessionVaultTest {
    private class Interaction(var allowed: Boolean, val refuseDisable: Boolean = false) : KeychainInteraction {
        override fun SecKeychainGetUserInteractionAllowed(state: ByteByReference): Int {
            state.value = if (allowed) 1 else 0
            return 0
        }

        override fun SecKeychainSetUserInteractionAllowed(state: Byte): Int {
            if (refuseDisable && state.toInt() == 0) return -25308
            allowed = state.toInt() != 0
            return 0
        }
    }

    @Test
    fun silentAccessRestoresPreviousStateAfterSuccessAndDenial() {
        val api = Interaction(true)
        keychainCall(api, interactive = false) { assertFalse(api.allowed) }
        assertTrue(api.allowed)
        for (status in listOf(-25308, -25315, -25293, -128)) {
            assertFailsWith<SessionUnlockRequired> {
                keychainCall(api, interactive = false) {
                    assertFalse(api.allowed)
                    checkKeychainStatus(status)
                }
            }
            assertTrue(api.allowed)
        }
        keychainCall(api, interactive = true) { assertTrue(api.allowed) }
    }

    @Test
    fun explicitReadNeverOverridesAnExistingInteractionBan() {
        val api = Interaction(false)
        keychainCall(api, interactive = true) { assertFalse(api.allowed) }
        keychainCall(api, interactive = false) { assertFalse(api.allowed) }
        assertFalse(api.allowed)
    }

    @Test
    fun cannotProceedIfInteractionCannotBeDisabled() {
        val api = Interaction(true, refuseDisable = true)
        assertFailsWith<SessionUnlockRequired> {
            keychainCall(api, interactive = false) { error("인증 창을 막지 못한 채 실행됐습니다.") }
        }
        assertTrue(api.allowed)
    }

    @Test
    fun unavailableKeychainIsNotAnEmptySession() {
        val root = Files.createTempDirectory("agent-docs-vault-").toFile()
        try {
            probe(root, "unavailable")
        } finally {
            root.delete()
        }
    }

    @Test
    fun temporaryItemSurvivesRestartAndIsRemoved() {
        org.junit.Assume.assumeTrue(System.getenv("AGENT_DOCS_TEST_KEYCHAIN") == "1")
        val root = Files.createTempDirectory("agent-docs-vault-").toFile()
        try {
            probe(root, "empty")
            probe(root, "write")
            probe(root, "silent")
            probe(root, "read")
            probe(root, "replace")
            probe(root, "updated")
            assertTrue(root.listFiles()!!.isEmpty())
        } finally {
            probe(root, "clear")
            root.delete()
        }
        probe(root, "empty")
    }

    @Test
    fun newProcessRestoresStoreAndWritesUntilExplicitLogout() {
        org.junit.Assume.assumeTrue(System.getenv("AGENT_DOCS_TEST_KEYCHAIN") == "1")
        val root = Files.createTempDirectory("agent-docs-vault-").toFile()
        try {
            probe(root, "login")
            probe(root, "restore-and-logout")
            probe(root, "logged-out")
        } finally {
            probe(root, "clear")
            root.deleteRecursively()
        }
    }

    private fun probe(root: File, phase: String) {
        val loader = javaClass.classLoader
        val paths = if (loader is URLClassLoader) {
            loader.urLs.joinToString(File.pathSeparator) { File(it.toURI()).path }
        } else {
            System.getProperty("java.class.path")
        }
        val child = ProcessBuilder(
            File(System.getProperty("java.home"), "bin/java").absolutePath,
            "-cp", paths, VaultProbe::class.java.name, root.absolutePath, phase,
        ).inheritIO().start()
        if (!child.waitFor(20, TimeUnit.SECONDS)) {
            child.destroyForcibly()
            error("키체인 검증 시간 초과")
        }
        assertEquals(0, child.exitValue(), phase)
    }
}

private object VaultProbe {
    @JvmStatic
    fun main(args: Array<String>) {
        val (root, phase) = args
        require(File(root).name.startsWith("agent-docs-vault-"))
        val vault = platformSessionVault(root)
        val sample = "임시 데이터".repeat(32)
        when (phase) {
            "unavailable" -> {
                System.setProperty("user.home", root)
                check(runCatching { vault.read() }.exceptionOrNull() is IllegalStateException)
            }
            "login", "restore-and-logout", "logged-out" -> verifyStore(root, phase)
            "empty" -> check(vault.readSilently() == null)
            "silent" -> check(vault.readSilently() == sample)
            "write" -> vault.write(sample)
            "read" -> check(vault.read() == sample)
            "replace" -> vault.write(sample + "갱신")
            "updated" -> check(vault.readSilently() == sample + "갱신")
            "clear" -> vault.clear()
            else -> error("잘못된 검증 단계")
        }
    }

    private fun verifyStore(root: String, phase: String) = runBlocking {
        val store = Store(root, client())
        try {
            when (phase) {
                "login" -> {
                    val redirect = "http://127.0.0.1:41234/oauth/callback"
                    val login = store.startLogin("https://vault.example", redirect)
                    store.completeLogin(login, "$redirect?code=${"c".repeat(43)}&state=${login.state}")
                }
                "restore-and-logout" -> {
                    check(store.restoreSession() == SessionRestore.RESTORED)
                    check(store.login == "mac-fixture" && store.server == "https://vault.example")
                    check(store.createFlow("demo", "note", "note", newFlow("phone", "M"), "op").id == "remote-doc")
                    store.logout()
                    check(store.login == null)
                }
                "logged-out" -> {
                    check(store.restoreSession() == SessionRestore.NONE)
                    check(store.login == null)
                }
                else -> error("잘못된 검증 단계")
            }
        } finally {
            store.close()
        }
    }

    private fun client() = HttpClient(MockEngine) {
        followRedirects = false
        engine {
            addHandler { request ->
                check(request.url.protocol.name == "https" && request.url.host == "vault.example")
                when (request.url.encodedPath) {
                    "/api/app-login/csrf" -> respond("", headers = headersOf("Set-Cookie", "XSRF-TOKEN=fixture; Path=/"))
                    "/api/app-login/start" -> respond("""{"issuer":"https://vault.example","requestId":"${"r".repeat(43)}"}""")
                    "/api/app-login/exchange" -> respond(
                        "", HttpStatusCode.NoContent, headersOf("Set-Cookie", "agent_docs_session=macFixture; Secure; HttpOnly"),
                    )
                    else -> respond(authenticated(request))
                }
            }
        }
    }

    private fun authenticated(request: HttpRequestData): String {
        check("agent_docs_session=macFixture" in request.headers[HttpHeaders.Cookie].orEmpty())
        if (request.url.encodedPath == "/api/me") return """{"login":"mac-fixture","owner":false}"""
        check(request.method == HttpMethod.Post && request.headers["X-XSRF-TOKEN"] == "fixture")
        return when (request.url.encodedPath) {
            "/api/spaces/demo/documents" -> DOCUMENT
            "/logout" -> ""
            else -> error("허용되지 않은 테스트 요청")
        }
    }

    private val DOCUMENT = """{"id":"remote-doc","type":"flow","space":{"slug":"demo"},"title":"note","path":"note",
        "permission":"edit","version":1,"revision":1,"status":"draft","tags":[],"blocks":${JsonArray(newFlow("phone", "M"))}}"""
}
