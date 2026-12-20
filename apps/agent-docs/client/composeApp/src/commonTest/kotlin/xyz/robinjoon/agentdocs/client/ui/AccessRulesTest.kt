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

/** Which settings pages each account may open, after the web's routes and the product flow's S-08 to S-11 and S-15. */
class AccessRulesTest {
    private fun TestScope.open(fake: FakeSessionStore): AppState {
        val state = AppState(fake.store, CoroutineScope(StandardTestDispatcher(testScheduler) + Job()), browserHistory = true)
        state.sessionCheck.start()
        advanceUntilIdle()
        return state
    }

    private val ownerOnly = listOf(FeatureKeys.SPACE_SETTINGS, FeatureKeys.DATA, FeatureKeys.WEBHOOKS)
    private val signedIn = listOf(FeatureKeys.AGENTS, FeatureKeys.AUTHORIZE)
    private val everyone = listOf(FeatureKeys.TEMPLATES, FeatureKeys.LIFECYCLES, FeatureKeys.BOARD, FeatureKeys.FLOW, FeatureKeys.DESIGN)

    @Test
    fun `the local sample opens no account settings`() = runTest {
        val state = open(FakeSessionStore())
        assertTrue(state.isLocal)
        (ownerOnly + signedIn).forEach { assertFalse(featureAllowed(state, it), it) }
        everyone.forEach { assertTrue(featureAllowed(state, it), it) }
    }

    @Test
    fun `a member manages their own agent connections but no owner pages`() = runTest {
        val state = open(FakeSessionStore(saved = "member"))
        assertFalse(state.owner)
        ownerOnly.forEach { assertFalse(featureAllowed(state, it), it) }
        signedIn.forEach { assertTrue(featureAllowed(state, it), it) }
        everyone.forEach { assertTrue(featureAllowed(state, it), it) }
    }

    @Test
    fun `the account owner opens every settings page`() = runTest {
        val state = open(FakeSessionStore(saved = "owner").apply { ownerAccount = true })
        (ownerOnly + signedIn + everyone).forEach { assertTrue(featureAllowed(state, it), it) }
    }

    @Test
    fun `switching to a member takes the owner pages, the history and open dialogs away`() = runTest {
        val fake = FakeSessionStore(saved = "owner").apply { ownerAccount = true }
        val state = open(fake)
        state.navigate(Route.Feature(FeatureKeys.DATA))
        state.navigate(Route.Feature(FeatureKeys.WEBHOOKS))
        state.back()
        state.newDocument = NewDocumentRequest("team")
        state.newSpaceRequested = true
        state.paletteOpen = true

        fake.ownerAccount = false
        fake.signIn("member")
        state.onSessionChanged()

        assertEquals(listOf<Route>(Route.Home), state.backStack)
        assertFalse(state.canGoForward)
        assertFalse(featureAllowed(state, FeatureKeys.DATA))
        assertNull(state.newDocument)
        assertFalse(state.newSpaceRequested)
        assertFalse(state.paletteOpen)
    }

    @Test
    fun `logging out to the local sample leaves no way back to the account's pages`() = runTest {
        val state = open(FakeSessionStore(saved = "member"))
        state.navigate(Route.Feature(FeatureKeys.AGENTS))
        state.navigate(Route.Document("d1"))
        state.back()

        state.logout()

        assertTrue(state.isLocal)
        assertEquals(listOf<Route>(Route.Home), state.backStack)
        assertFalse(state.canGoForward)
        assertFalse(featureAllowed(state, FeatureKeys.AGENTS))
    }

    @Test
    fun `the old quick memo address goes home and a space-less document link opens the document`() {
        assertEquals(Route.Home, routeForWebPath("/m"))
        assertEquals(Route.Home, routeForWebPath("https://docs.test/m?x=1"))
        assertEquals(Route.Document("abc"), routeForWebPath("/d/abc"))
        assertEquals(Route.Feature(FeatureKeys.AGENTS), routeForWebPath("/settings/agents"))
        assertEquals(Route.Feature(FeatureKeys.AUTHORIZE, id = "r1"), routeForWebPath("/oauth/authorize?request=r1"))
        assertEquals(Route.Feature(FeatureKeys.DATA), routeForWebPath("/settings/data"))
        assertEquals(Route.Feature(FeatureKeys.WEBHOOKS), routeForWebPath("/settings/webhooks"))
        assertEquals(Route.Feature(FeatureKeys.SPACE_SETTINGS, "team"), routeForWebPath("/s/team/settings"))
    }
}
