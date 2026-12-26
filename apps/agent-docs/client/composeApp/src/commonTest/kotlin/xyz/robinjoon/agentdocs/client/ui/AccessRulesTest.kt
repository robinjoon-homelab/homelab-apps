package xyz.robinjoon.agentdocs.client.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

/** Which settings pages each account may open, after the web's routes. */
class AccessRulesTest {
    private fun TestScope.open(fake: FakeSessionStore): AppState {
        val state = AppState(fake.store, CoroutineScope(StandardTestDispatcher(testScheduler) + Job()), browserHistory = true)
        state.sessionCheck.start()
        advanceUntilIdle()
        return state
    }

    private val everyone = listOf(FeatureKeys.AGENTS, FeatureKeys.AUTHORIZE, FeatureKeys.FLOW, FeatureKeys.DESIGN)

    @Test
    fun `a member manages their own agent connections but no owner pages`() = runTest {
        val state = open(FakeSessionStore(saved = "member"))
        assertFalse(state.owner)
        assertFalse(featureAllowed(state, FeatureKeys.SPACE_SETTINGS))
        everyone.forEach { assertTrue(featureAllowed(state, it), it) }
    }

    @Test
    fun `the account owner opens every settings page`() = runTest {
        val state = open(FakeSessionStore(saved = "owner").apply { ownerAccount = true })
        (everyone + FeatureKeys.SPACE_SETTINGS).forEach { assertTrue(featureAllowed(state, it), it) }
    }

    @Test
    fun `switching to a member takes the owner pages, the history and open dialogs away`() = runTest {
        val fake = FakeSessionStore(saved = "owner").apply { ownerAccount = true }
        val state = open(fake)
        state.navigate(Route.Feature(FeatureKeys.SPACE_SETTINGS, "team"))
        state.navigate(Route.Feature(FeatureKeys.AGENTS))
        state.back()
        state.newDocument = NewDocumentRequest("team")
        state.newSpaceRequested = true
        state.paletteOpen = true

        fake.ownerAccount = false
        fake.signIn("member")
        state.onSessionChanged()

        assertEquals(listOf<Route>(Route.Home), state.backStack)
        assertFalse(state.canGoForward)
        assertFalse(featureAllowed(state, FeatureKeys.SPACE_SETTINGS))
        assertNull(state.newDocument)
        assertFalse(state.newSpaceRequested)
        assertFalse(state.paletteOpen)
    }

    @Test
    fun `logging out leaves no way back to the account's pages`() = runTest {
        val state = open(FakeSessionStore(saved = "member"))
        state.navigate(Route.Feature(FeatureKeys.AGENTS))
        state.navigate(Route.Document("d1"))
        state.back()

        state.logout()

        assertNull(state.login)
        assertEquals(listOf<Route>(Route.Home), state.backStack)
        assertFalse(state.canGoForward)
    }

    @Test
    fun `the old quick memo address goes home and a space-less document link opens the document`() {
        assertEquals(Route.Home, routeForWebPath("/m"))
        assertEquals(Route.Home, routeForWebPath("https://docs.test/m?x=1"))
        assertEquals(Route.Document("abc"), routeForWebPath("/d/abc"))
        assertEquals(Route.Feature(FeatureKeys.AGENTS), routeForWebPath("/settings/agents"))
        assertEquals(Route.Feature(FeatureKeys.AUTHORIZE, id = "r1"), routeForWebPath("/oauth/authorize?request=r1"))
        assertEquals(Route.Feature(FeatureKeys.SPACE_SETTINGS, "team"), routeForWebPath("/s/team/settings"))
    }

    @Test
    fun `document links keep the thread or the flow screen and removed pages open nothing`() {
        assertEquals(Route.Document("abc", "t1"), routeForWebPath("/s/team/d/abc#thread-t1"))
        assertEquals(
            Route.Feature(FeatureKeys.FLOW, "team", "abc?flowScreen=s1"),
            routeForWebPath("https://docs.test/s/team/d/abc?flowScreen=s1"),
        )
        assertEquals(Route.History("abc", 3), routeForWebPath("/s/team/d/abc/history?rev=3"))
        listOf("/settings/data", "/settings/webhooks", "/s/team/templates", "/s/team/lifecycles", "/s/team/lifecycles?view=board")
            .forEach { assertNull(routeForWebPath(it), it) }
    }
}
