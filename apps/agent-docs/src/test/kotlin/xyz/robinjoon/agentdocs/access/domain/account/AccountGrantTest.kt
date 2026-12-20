package xyz.robinjoon.agentdocs.access.domain.account

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.access.domain.connection.ConnectionScope
import java.util.UUID

class AccountGrantTest {
    private val plan = UUID.randomUUID()
    private val dev = UUID.randomUUID()

    @Test
    fun `member ceiling removes lost spaces and global permission without granting new spaces`() {
        val source = mutableMapOf(plan to ConnectionScope.EDIT, dev to ConnectionScope.READ)
        val grant = AccountGrant(source, true)
        source.clear()
        val limited = grant.limitedTo(mapOf(plan to ConnectionScope.COMMENT, UUID.randomUUID() to ConnectionScope.EDIT))
        assertThat(limited.spaces).isEqualTo(mapOf(plan to ConnectionScope.COMMENT))
        assertThat(limited.manageGlobalLibrary).isFalse()
        assertThat(grant.limitedTo(mapOf(dev to ConnectionScope.EDIT)).spaces).isEqualTo(mapOf(dev to ConnectionScope.READ))
    }
}
