package xyz.robinjoon.agentdocs.client.ui.features

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import xyz.robinjoon.agentdocs.client.ui.Route
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlinx.coroutines.*
import xyz.robinjoon.agentdocs.client.*
import xyz.robinjoon.agentdocs.client.ui.AppState

@OptIn(ExperimentalTestApi::class)
class DataScreenTest {
    @Test
    fun folderAndToolAreRequiredAndCancellingKeepsSelection() = runComposeUiTest {
        val directory = createTempDirectory("data-screen").toFile()
        val local = ClientStore(directory.absolutePath)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = object : ClientStore by local {
            override val login = "example"
            override suspend fun restoreSession() = SessionRestore.RESTORED
            override suspend fun home() = listOf(ClientSpace("test", "예제", "owner"))
        }
        val files = object : NativeFiles {
            var selected = false
            override suspend fun pickFolder(): List<NativeFile>? {
                if (selected) return null
                selected = true
                return listOf(NativeFile("notes/test.md", "text/markdown", byteArrayOf(1)))
            }
            override suspend fun pick() = null
            override suspend fun save(file: NativeFile) = false
        }
        try {
            val state = AppState(store, scope)
            state.sessionCheck.start()
            runBlocking { state.refreshSpaces() }
            setContent { Column { DataForm(state, files) } }
            onNodeWithText("예제").assertExists()
            onNodeWithText("가져오기").assertIsNotEnabled()
            onNodeWithContentDescription("가져올 폴더").performClick()
            onNodeWithText("가져오기").assertIsEnabled()
            onNodeWithContentDescription("가져올 폴더").performClick()
            onNodeWithText("test.md").assertExists()
            onNodeWithContentDescription("원본 도구").performTextClearance()
            onNodeWithText("가져오기").assertIsNotEnabled()
        } finally {
            scope.cancel()
            local.close()
            directory.deleteRecursively()
        }
    }

    @Test
    fun memberCannotOpenDataThroughDirectRoute() = runComposeUiTest {
        val directory = createTempDirectory("data-member").toFile()
        val local = ClientStore(directory.absolutePath)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val store = object : ClientStore by local {
            override val login = "example"
            override val owner = false
        }
        try {
            val state = AppState(store, scope)
            val route = Route.Feature("data")
            state.navigateTop(route)
            setContent { DataScreen(state, route) }
            onNodeWithText("찾을 수 없습니다").assertExists()
            onNodeWithText("가져오기").assertDoesNotExist()
            onNodeWithText("전체 내보내기").assertDoesNotExist()
            onNodeWithText("홈으로").performClick()
            runOnIdle { kotlin.test.assertEquals(Route.Home, state.route) }
        } finally {
            scope.cancel()
            local.close()
            directory.deleteRecursively()
        }
    }
}
