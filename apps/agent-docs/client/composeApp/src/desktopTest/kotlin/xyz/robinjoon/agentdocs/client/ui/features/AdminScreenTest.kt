package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import kotlinx.coroutines.*
import xyz.robinjoon.agentdocs.client.*
import androidx.compose.foundation.layout.Column
import xyz.robinjoon.agentdocs.client.ui.AppState
import xyz.robinjoon.agentdocs.client.ui.FakeSessionStore
import xyz.robinjoon.agentdocs.client.ui.Route
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class AdminScreenTest {
    @Test
    fun archivedGrantCanBeRemovedAndGlobalDelegationIsIndependent() = runComposeUiTest {
        var grant by mutableStateOf(AdminGrant(mapOf("a" to "comment")))
        val spaces = listOf(
            ClientSpace("old", "기존 공간", "owner", "a", archivedAt = "2025-01-01T00:00:00Z"),
            ClientSpace("new", "활성 공간", "owner", "b"),
            ClientSpace("hidden", "보관 공간", "owner", "c", archivedAt = "2025-01-01T00:00:00Z"),
        )
        setContent { Column { GrantFields(spaces, grant, true) { grant = it } } }
        onNodeWithContentDescription("보관 공간 권한").assertDoesNotExist()
        onNodeWithContentDescription("활성 공간 권한").performClick()
        onNodeWithText("편집").performClick()
        runOnIdle { assertEquals(mapOf("a" to "comment", "b" to "edit"), grant.spaces) }
        onNodeWithContentDescription("기존 공간 권한").performClick()
        onNodeWithText("허용 안 함").performClick()
        onNodeWithContentDescription("기존 공간 권한").assertDoesNotExist()
        onNodeWithText("전역 라이브러리 관리").performClick()
        runOnIdle { assertEquals(AdminGrant(mapOf("b" to "edit"), true), grant) }
    }

    @Test
    fun membersCanManageTheirOwnAgentsButCannotDelegateGlobalAccess() = runComposeUiTest {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val member = object : ClientStore by FakeSessionStore().store {
            override val login = "member"
            override val owner = false
            override suspend fun restoreSession() = SessionRestore.RESTORED
            override suspend fun home() = listOf(ClientSpace("area", "공간", "comment", "id"))
        }
        try {
            val state = AppState(member, scope)
            state.sessionCheck.start()
            setContent { AdminScreen(state, Route.Feature("agents")) }
            onNodeWithText("스크립트 토큰 발급").performClick()
            onNodeWithText("전역 라이브러리 관리").assertDoesNotExist()
            onNodeWithContentDescription("공간 권한").performClick()
            onNodeWithText("편집").assertDoesNotExist()
            onNodeWithText("댓글").performClick()
            onNodeWithText("댓글").assertExists()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun webhookRegistrationStartsWithAllEventsAndCancelDiscardsDraft() = runComposeUiTest {
        val owner = object : ClientStore by FakeSessionStore().store {
            override val login = "owner"
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val state = AppState(owner, scope)
            setContent { AdminScreen(state, Route.Feature("webhooks")) }
            onNodeWithText("Webhook 등록").performClick()
            onNodeWithText("멘션").assertIsOn().performClick()
            onNodeWithText("댓글 생성").assertIsOn()
            onNodeWithText("문서 변경(리비전 확정)").assertIsOn()
            onNodeWithText("취소").performClick()
            onNodeWithText("Webhook 등록").performClick()
            onNodeWithText("멘션").assertIsOn()
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun directRouteForNonOwnerShowsOnlyTheWayHome() = runComposeUiTest {
        val member = object : ClientStore by FakeSessionStore().store {
            override val login = "member"
            override val owner = false
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val state = AppState(member, scope)
            val route = Route.Feature("webhooks")
            state.navigateTop(route)
            setContent { AdminScreen(state, route) }
            onNodeWithText("Webhook 등록").assertDoesNotExist()
            onNodeWithText("찾을 수 없습니다").assertExists()
            onNodeWithText("홈으로").performClick()
            runOnIdle { assertEquals(Route.Home, state.route) }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun closingSecretRemovesItFromTheDialog() = runComposeUiTest {
        setContent {
            var visible by remember { mutableStateOf(true) }
            if (visible) AdminSecret("등록됨", "mock-test-value", "예제") { visible = false }
        }
        onNodeWithText("mock-test-value").assertExists()
        onNodeWithText("복사했습니다").performClick()
        onNodeWithText("mock-test-value").assertDoesNotExist()
        onNodeWithText("비밀 복사").assertDoesNotExist()
    }

    @Test
    fun approvalWithoutRequestExplainsHowToRestart() = runComposeUiTest {
        val owner = object : ClientStore by FakeSessionStore().store {
            override val login = "owner"
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            val state = AppState(owner, scope)
            state.navigate(Route.Feature("agents"))
            state.navigate(Route.Feature("authorize"))
            setContent { AdminScreen(state, Route.Feature("authorize")) }
            onNodeWithText("주소에 연결 요청이 없습니다.").assertExists()
            onNodeWithText("승인").assertDoesNotExist()
            onNodeWithText("뒤로").performClick()
            runOnIdle { assertEquals(Route.Feature("agents"), state.route) }
        } finally {
            scope.cancel()
        }
    }
}
