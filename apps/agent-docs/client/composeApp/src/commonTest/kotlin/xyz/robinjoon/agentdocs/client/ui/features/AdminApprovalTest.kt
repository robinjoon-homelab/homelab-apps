package xyz.robinjoon.agentdocs.client.ui.features

import xyz.robinjoon.agentdocs.client.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AdminApprovalTest {
    private val oauth = AdminAccount("a", "Agent", listOf("adc_known"), mapOf("space" to "comment"))
    private val script = AdminAccount("b", "Agent", listOf("script:other"), mapOf("space" to "read"))
    private val accounts = listOf(script, oauth)

    @Test
    fun accountSelectionRequiresAnUnboundDynamicRegistration() {
        val client = AdminClient("adc_new", "Agent", kind = "registered")
        val request = AdminRequest("req", client, "localhost", expiresAt = "2099-01-01T00:00:00Z")
        assertNull(request.knownAccount(accounts))
        assertEquals(listOf(oauth), request.accountChoices(accounts))
        val known = request.copy(client = client.copy(id = "adc_known", name = "Other"))
        assertEquals(oauth, known.knownAccount(accounts))
        assertEquals(emptyList(), known.accountChoices(accounts))
        assertEquals(emptyList(), request.copy(client = client.copy(kind = "metadata_document")).accountChoices(accounts))
        assertEquals(emptyList(), request.copy(client = client.copy(id = "other")).accountChoices(accounts))
        val draft = AdminGrant(mapOf("space" to "edit"), global = true, days = "15")
        assertEquals(AdminGrant(accountId = "a", days = "15"), draft.forApproval(oauth))
        assertEquals(draft, draft.forApproval(null))
    }

    @Test
    fun delegationNeverExceedsTheMemberRole() {
        val all = listOf("", "read", "comment", "edit")
        assertEquals(all, grantOptions(true, "owner").keys.toList())
        assertEquals(all, grantOptions(false, "edit").keys.toList())
        assertEquals(all.take(3), grantOptions(false, "comment").keys.toList())
        assertEquals(all.take(2), grantOptions(false, "read").keys.toList())
    }

    @Test
    fun approvalLinkMustBelongToTheCurrentServer() {
        val origin = "https://docs.example"
        val id = "00000000-0000-4000-8000-000000000001"
        val path = "/oauth/authorize?request=$id"
        assertEquals(id, adminRequestId("$origin/", " $origin$path "))
        assertNull(adminRequestId(origin, "$origin.evil.test$path"))
        assertNull(adminRequestId(origin, "http://docs.example$path"))
        assertNull(adminRequestId(origin, "$origin$path&request=another"))
        assertNull(adminRequestId(origin, "$origin/oauth/authorize?request=../other"))
        assertNull(adminRequestId(origin, "$origin/oauth/authorize"))
    }
}
