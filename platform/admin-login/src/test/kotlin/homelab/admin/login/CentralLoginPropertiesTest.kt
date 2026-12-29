package homelab.admin.login

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class CentralLoginPropertiesTest {
    @Test
    fun `without the admin the password login stays`() {
        assertThat(CentralLoginProperties().enabled).isFalse()
        assertThat(properties(admin = "").enabled).isFalse()
    }

    @Test
    fun `the admin turns the central login on`() {
        assertThat(properties(admin = "42").enabled).isTrue()
    }

    @Test
    fun `an incomplete address or a login name stops the start`() {
        assertThatThrownBy { CentralLoginProperties(adminGithubId = "42") }.isInstanceOf(IllegalArgumentException::class.java)
        assertThatThrownBy { properties(admin = "robinjoon") }.isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun properties(admin: String) =
        CentralLoginProperties("app", "https://app.example.com/login/oauth2/code/sms", "https://sms.example.com", "http://sms", admin)
}
