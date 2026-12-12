package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.security.authentication.TestingAuthenticationToken
import xyz.robinjoon.agentdocs.application.model.Caller
import xyz.robinjoon.agentdocs.application.model.CallerAgent
import xyz.robinjoon.agentdocs.application.model.CallerScope
import xyz.robinjoon.agentdocs.support.web.authenticated
import xyz.robinjoon.agentdocs.workspace.adapter.inbound.web.WebFixtures.connectionId
import xyz.robinjoon.agentdocs.workspace.adapter.inbound.web.WebFixtures.spaceId
import xyz.robinjoon.agentdocs.workspace.adapter.inbound.web.WebFixtures.userId
import xyz.robinjoon.agentdocs.workspace.domain.Actor
import xyz.robinjoon.agentdocs.workspace.domain.AgentIdentity
import xyz.robinjoon.agentdocs.workspace.domain.Permission
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import xyz.robinjoon.agentdocs.workspace.domain.document.ChangeSource
import java.util.UUID

class CallerAccessTest {
    @Test
    fun `only the human owner has unbounded access and member grants stay separate`() {
        val owner = CallerAccess.write(WebFixtures.owner, null, null)
        val member = CallerAccess.write(WebFixtures.member, null, null)
        val elsewhere = SpaceId(UUID.randomUUID())

        assertThat(owner).isEqualTo(WebFixtures.webContext)
        assertThat(owner.access.permissionIn(elsewhere)).isEqualTo(Permission.OWNER)
        assertThat(member.source).isEqualTo(ChangeSource.WEB)
        assertThat(member.access.actor.isAgent).isFalse()
        assertThat(member.access.permissionIn(spaceId)).isEqualTo(Permission.COMMENT)
        assertThat(member.access.permissionIn(elsewhere)).isNull()
        assertThat(member.access.canManageGlobalLibrary).isFalse()
    }

    @Test
    fun `CLI origin and global library delegation are independent of each other and of space permissions`() {
        val agent = CallerAgent(connectionId, "adocs", cli = true)
        val delegated = agent.copy(cli = false, manageGlobalLibrary = true)
        val other = SpaceId(UUID.randomUUID())
        val grants = mapOf(spaceId.value to CallerScope.READ, other.value to CallerScope.COMMENT)

        for (identity in listOf(agent, delegated)) {
            val caller = Caller(userId, "robinjoon", false, identity, grants, CallerScope.EDIT)
            val write = CallerAccess.write(authenticated(caller), "write-1", "summary")

            assertThat(write.source).isEqualTo(if (identity.cli) ChangeSource.CLI else ChangeSource.REST)
            assertThat(write.operationId).isEqualTo("write-1")
            assertThat(write.summary).isEqualTo("summary")
            assertThat(write.access.actor).isEqualTo(Actor.agent(userId, "robinjoon", AgentIdentity(connectionId, "adocs")))
            assertThat(write.access.isOwner).isFalse()
            assertThat(write.access.canManageGlobalLibrary).isEqualTo(identity.manageGlobalLibrary)
            assertThat(write.access.permission).isEqualTo(Permission.EDIT)
            assertThat(write.access.permissionIn(spaceId)).isEqualTo(Permission.READ)
            assertThat(write.access.permissionIn(other)).isEqualTo(Permission.COMMENT)
            assertThat(write.access.permissionIn(SpaceId(UUID.randomUUID()))).isNull()
            assertThat(CallerAccess.of(authenticated(caller))).isEqualTo(write.access)
        }
    }

    @Test
    fun `a Spring role alone cannot substitute for the caller`() {
        val foreign = TestingAuthenticationToken("owner", null, "ROLE_OWNER")

        assertThatThrownBy { CallerAccess.of(foreign) }.isInstanceOf(UnauthenticatedException::class.java)
        assertThatThrownBy { CallerAccess.write(null, null, null) }.isInstanceOf(UnauthenticatedException::class.java)
    }
}
