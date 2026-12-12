package xyz.robinjoon.agentdocs.workspace.adapter.inbound.web

import io.mockk.every
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import xyz.robinjoon.agentdocs.application.model.Credential
import xyz.robinjoon.agentdocs.application.model.CurrentCallerSnapshot
import xyz.robinjoon.agentdocs.application.model.CurrentCallerSnapshot.Scope
import xyz.robinjoon.agentdocs.application.port.input.CurrentCallerUseCase
import xyz.robinjoon.agentdocs.workspace.adapter.inbound.web.WebFixtures.agentAccess
import xyz.robinjoon.agentdocs.workspace.adapter.inbound.web.WebFixtures.connectionId
import xyz.robinjoon.agentdocs.workspace.adapter.inbound.web.WebFixtures.spaceId
import xyz.robinjoon.agentdocs.workspace.adapter.inbound.web.WebFixtures.userId
import xyz.robinjoon.agentdocs.workspace.domain.Permission
import xyz.robinjoon.agentdocs.workspace.domain.SpaceId
import java.util.UUID

class DocumentEventCallerTest {
    @Test
    fun `an open stream uses fresh grants for the same credential until its connection is revoked`() {
        val current = mockk<CurrentCallerUseCase>()
        val stream = DocumentEventCaller(current)
        val credential = Credential(Credential.Kind.BEARER, "stream")
        val agent = CurrentCallerSnapshot.Connection(connectionId, "Claude Code")
        val elsewhere = SpaceId(UUID.randomUUID())
        val initial = mapOf(spaceId.value to Scope.EDIT, elsewhere.value to Scope.EDIT)
        every { current.current(credential) } returns CurrentCallerSnapshot(userId, "robinjoon", agent, initial, Scope.EDIT)
        val access = stream.current(credential)

        assertThat(access.actor).isEqualTo(agentAccess.actor)
        assertThat(access.permissionIn(spaceId)).isEqualTo(Permission.EDIT)
        assertThat(access.permissionIn(elsewhere)).isEqualTo(Permission.EDIT)

        val grants = mapOf(spaceId.value to Scope.COMMENT)
        every { current.current(credential) } returns CurrentCallerSnapshot(userId, "robinjoon", agent, grants, Scope.COMMENT)
        val reduced = stream.current(credential)

        assertThat(reduced.permission).isEqualTo(Permission.COMMENT)
        assertThat(reduced.permissionIn(spaceId)).isEqualTo(Permission.COMMENT)
        assertThat(reduced.permissionIn(elsewhere)).isNull()

        every { current.current(credential) } returns null
        assertThatThrownBy { stream.current(credential) }.isInstanceOf(UnauthenticatedException::class.java)
    }
}
