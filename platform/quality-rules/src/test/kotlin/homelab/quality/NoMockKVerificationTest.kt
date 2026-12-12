package homelab.quality

import dev.detekt.api.Config
import dev.detekt.api.RuleName
import dev.detekt.test.junit.KotlinAnalysisApiEngineTest
import dev.detekt.test.utils.KotlinAnalysisApiEngine
import org.jetbrains.kotlin.config.LanguageVersionSettingsImpl
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@KotlinAnalysisApiEngineTest
class NoMockKVerificationTest(
    private val engine: KotlinAnalysisApiEngine,
) {
    private val rule = CleanCodeRuleSetProvider().instance().rules.getValue(RuleName("NoMockKVerification"))(Config.empty)

    @Test
    fun `both ordinary and coroutine verification DSLs are forbidden`() {
        val calls =
            listOf(
                "verify",
                "verifyAll",
                "verifyOrder",
                "verifySequence",
                "verifyCount",
                "coVerify",
                "coVerifyAll",
                "coVerifyOrder",
                "coVerifySequence",
                "coVerifyCount",
            )
        val declarations = calls.joinToString("\n") { "fun $it(block: () -> Unit) = block()" }
        val body = calls.joinToString("\n") { "$it { operation() }" }
        assertFindings(
            """
            import io.mockk.*
            fun test(operation: () -> Unit) {
                $body
                confirmVerified(operation)
                checkUnnecessaryStub(operation)
            }
            """,
            """
            $declarations
            fun confirmVerified(vararg mocks: Any) = Unit
            fun checkUnnecessaryStub(vararg mocks: Any) = Unit
            """,
            calls + listOf("confirmVerified", "checkUnnecessaryStub"),
        )
    }

    @Test
    fun `aliases qualified calls and callable references resolve inside nested helpers`() {
        assertFindings(
            """
            import io.mockk.verify as recorded
            import io.mockk.confirmVerified
            fun test(operation: () -> Unit) {
                fun assertCalls() = recorded(exactly = 0) { operation() }
                run { io.mockk.verify { operation() } }
                val check: (Array<out Any>, Boolean) -> Unit = ::confirmVerified
                check(arrayOf(operation), false)
            }
            """,
            """
            fun verify(exactly: Int = -1, block: () -> Unit) = block()
            fun confirmVerified(vararg mocks: Any, clear: Boolean = false) = Unit
            fun confirmVerified(function: kotlin.reflect.KFunction<*>, clear: Boolean = false) = Unit
            """,
            listOf("verify", "verify", "confirmVerified"),
        )
    }

    @Test
    fun `stubs same named business functions and HTTP assertions are allowed`() {
        assertFindings(
            """
            import io.mockk.*
            import java.net.http.HttpResponse
            class Signature {
                fun verify(body: String) = body.isNotBlank()
                fun confirmVerified(status: Int) = status == 200
            }
            fun test(signature: Signature, response: HttpResponse<String>) {
                every { signature.verify("body") } returns true
                coEvery { signature.confirmVerified(200) } returns true
                val verify = signature::verify
                check(verify(response.body()))
                check(signature.confirmVerified(response.statusCode()))
                check(response.headers().firstValue("Content-Type").isPresent)
                check("io.mockk.verify" in response.body())
            }
            """,
            """
            fun verify(block: () -> Unit) = block()
            fun confirmVerified(vararg mocks: Any) = Unit
            class Stub<T> { infix fun returns(value: T) = Unit }
            fun <T> every(block: () -> T) = Stub<T>()
            fun <T> coEvery(block: suspend () -> T) = Stub<T>()
            """,
            emptyList(),
        )
    }

    private fun assertFindings(
        source: String,
        api: String,
        expected: List<String>,
    ) {
        val file =
            engine.compile(
                code = source.trimIndent(),
                dependencyCodes = listOf("package io.mockk\n" + api.trimIndent()),
                allowCompilationErrors = false,
            )
        val findings = rule.visitFile(file, LanguageVersionSettingsImpl.DEFAULT)
        assertEquals(expected.size, findings.size)
        expected.zip(findings).forEach { (function, finding) ->
            assertTrue("io.mockk.$function " in finding.message, finding.message)
        }
    }
}
