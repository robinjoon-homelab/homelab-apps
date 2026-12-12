package homelab.admin.login.testing

import homelab.admin.login.AdminSecurityProperties
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.junit.jupiter.api.parallel.ResourceLock
import org.junit.jupiter.api.parallel.Resources
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import java.util.UUID

@ExtendWith(OutputCaptureExtension::class)
@ResourceLock(Resources.GLOBAL)
abstract class AdminClosedModeWarningContract {
    protected abstract fun startWith(properties: AdminSecurityProperties)

    // Only the text after the logger name: a timestamp may contain any digits.
    private fun warnings(output: CapturedOutput): List<String> =
        output.all
            .lines()
            .filter { "WARN" in it && "AdminSecurityConfig" in it }
            .map { it.substringAfter("AdminSecurityConfig") }

    @Test
    fun `missing credentials warn once with the reason`(output: CapturedOutput) {
        startWith(AdminSecurityProperties())

        assertThat(warnings(output)).singleElement().asString().contains("not set")
    }

    @Test
    fun `an over-long password warns once without its value or length`(output: CapturedOutput) {
        val password = "closed-mode-${UUID.randomUUID()}".padEnd(73, 'x')

        val username = "operator-${UUID.randomUUID()}"
        startWith(AdminSecurityProperties(username, password))

        assertThat(warnings(output))
            .singleElement()
            .asString()
            .contains("too long")
            .doesNotContain("73")
        assertThat(output.all).doesNotContain(username, password)
    }

    @Test
    fun `usable credentials do not warn`(output: CapturedOutput) {
        val password = "open-mode-${UUID.randomUUID()}"
        startWith(AdminSecurityProperties("admin", password))
        assertThat(output.all).doesNotContain(password)

        assertThat(warnings(output)).isEmpty()
    }
}
