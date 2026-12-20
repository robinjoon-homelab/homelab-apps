package xyz.robinjoon.agentdocs.client.ui

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import xyz.robinjoon.agentdocs.client.AppLifecycle
import xyz.robinjoon.agentdocs.client.ClientSpace
import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.unreadCount
import xyz.robinjoon.agentdocs.client.ClientSummary
import xyz.robinjoon.agentdocs.client.LoginBrowser
import xyz.robinjoon.agentdocs.client.SessionRestore
import xyz.robinjoon.agentdocs.client.ui.document.CommentDrafts
import xyz.robinjoon.agentdocs.client.ui.login.EXPIRED_NOTICE
import xyz.robinjoon.agentdocs.client.ui.login.LOST_NOTICE
import xyz.robinjoon.agentdocs.client.ui.login.SessionCheck
import xyz.robinjoon.agentdocs.client.ui.login.SessionCheckStatus
import xyz.robinjoon.agentdocs.client.ui.navigation.ancestorPaths
import xyz.robinjoon.agentdocs.client.ui.theme.ThemeMode
import androidx.compose.ui.unit.dp

/** Screens of the app; each matches a web route and screen-flow code. */
sealed interface Route {
    /** S-02 home: spaces, recent and favorite documents. */
    data object Home : Route

    /** S-01 login: GitHub in the system browser, then back to the app; the login is kept on the device. */
    data object Login : Route

    /** S-03 space home. */
    data class Space(val slug: String) : Route

    /**
     * S-04 document; [threadId] opens the comment panel at that thread. [created] marks a document just made,
     * which opens in edit mode on touch like the web's navigation state after creation.
     */
    /** [threadId] and [blockId] are the web's #thread- and #block- deep links. */
    data class Document(
        val id: String,
        val threadId: String? = null,
        val created: Boolean = false,
        val blockId: String? = null,
    ) : Route

    /** S-05 history of a document; [revision] preselects one like the web's ?rev=, [replyRevision] its ?replyRev=. */
    data class History(val documentId: String, val revision: Long? = null, val replyRevision: Long? = null) : Route

    /** S-07 search, optionally limited to one space. */
    data class Search(val query: String = "", val space: String? = null) : Route

    /** S-06 inbox. */
    data object Inbox : Route

    /** S-16 trash of a space. */
    data class Trash(val space: String) : Route

    /** Account, server connection and theme. */
    data object Settings : Route

    /**
     * A screen another part of the app draws inside the shell, by [key]: templates, lifecycles and board (library),
     * space-settings, agents, authorize and webhooks (administration), data, and flow or design documents. [space]
     * is a space slug and [id] a document, definition or request id, as each screen defines.
     */
    data class Feature(val key: String, val space: String? = null, val id: String? = null) : Route
}

/**
 * Whether the account on screen may open the feature [key], as the web's routes allow: space settings, data and
 * webhooks need the account owner (RequireOwner), agent connections and their approval anyone signed in, and the
 * local sample has none of these. Other features follow their own screen's rules.
 */
fun featureAllowed(state: AppState, key: String): Boolean = when (key) {
    FeatureKeys.SPACE_SETTINGS, FeatureKeys.DATA, FeatureKeys.WEBHOOKS -> state.owner && !state.isLocal
    FeatureKeys.AGENTS, FeatureKeys.AUTHORIZE -> !state.isLocal
    else -> true
}

/** Feature keys and the web paths they stand for. */
object FeatureKeys {
    const val TEMPLATES = "templates"
    const val LIFECYCLES = "lifecycles"
    const val BOARD = "board"
    const val SPACE_SETTINGS = "space-settings"
    const val AGENTS = "agents"
    const val AUTHORIZE = "authorize"
    const val WEBHOOKS = "webhooks"
    const val DATA = "data"
    const val FLOW = "flow"
    const val DESIGN = "design"
}

/** S-03 new document in [space]; [parent] fills the path for a child document. */
data class NewDocumentRequest(val space: String, val parent: String? = null)

/**
 * Unsaved input of the open screen, registered so it is saved before leaving the screen, closing the window
 * or going to the background.
 */
class InputGuard(
    /** Saves pending input, including a save on its way, and waits; true when nothing is left unsaved. */
    val save: suspend () -> Boolean,
    /** Starts saving pending input now without waiting. */
    val startSave: () -> Unit,
    /** Why input is still unsaved, for the dialog that holds a close back. */
    val problem: () -> String,
    /** Copies the unsaved input to the clipboard. */
    val copy: () -> Unit,
)

/**
 * App-wide state: the back stack, the spaces and sidebar documents, and the connection. Screens load their
 * own data; this holds what the shell and several screens share.
 */
class AppState(
    store: ClientStore,
    val scope: CoroutineScope,
    val lifecycle: AppLifecycle = AppLifecycle(),
    /**
     * Keeps the visited screens like a Mac browser: sidebar choices add a visit instead of starting over, and a
     * screen left with back can be reached again with forward. Off on Android, whose system back keeps its old path.
     */
    val browserHistory: Boolean = BROWSER_HISTORY,
) {
    private val base = store

    /** The store for screens: document calls wait for the saved-login check and stay on the account shown. */
    val store: ClientStore = SessionBoundStore(
        base,
        blocked = {
            when {
                sessionCheck.status !is SessionCheckStatus.Ready -> SESSION_UNCHECKED
                sessionLost -> SESSION_MOVED
                else -> null
            }
        },
        shown = { login },
        onMoved = { scope.launch { followStore() } },
    )

    /**
     * Checks the saved login before the first screen; the shell stays hidden until it is ready. The automatic check
     * never prompts; the keychain is asked only from the unlock button.
     */
    val sessionCheck = SessionCheck(scope, base::restoreSession, base::unlockSession, ::applyRestore)

    /**
     * Visited screens in order and the one on screen. Entries after [position] are the forward history; both are
     * changed in one snapshot, so no reader sees a position outside the list.
     */
    private val visits = mutableStateListOf(Visit(Route.Home, 0))
    private var position by mutableIntStateOf(0)
    private var nextVisit = 1L

    /** The screens back to the first one, the open screen last. */
    val backStack: List<Route> get() = visits.take(position + 1).map { it.route }

    /** Screens left with back, the next one first; empty after a new navigation. */
    val forwardStack: List<Route> get() = visits.drop(position + 1).map { it.route }

    val route: Route get() = visits.getOrNull(position)?.route ?: Route.Home
    val canGoBack: Boolean get() = position > 0
    val canGoForward: Boolean get() = position < visits.lastIndex

    /** Stays with the open visit through replaces, back and forward, so its screen state can come back with it. */
    internal val visitKey: Long get() = visits.getOrNull(position)?.key ?: -1L

    /** Every visit still reachable; saved screen state of any other one can go. */
    internal val visitKeys: List<Long> get() = visits.map { it.key }

    val snackbar = SnackbarHostState()
    var themeMode by mutableStateOf(ThemeMode.SYSTEM)

    /** Unsent comment text of this window's account, kept in memory only. */
    val commentDrafts = CommentDrafts(scope)

    /** People's GitHub pictures load only in the real app; tests and previews keep their initials. */
    var avatarsEnabled by mutableStateOf(false)

    /** Bumped on login and logout so every screen reloads from the new source. */
    var session by mutableIntStateOf(0)
        private set
    var login by mutableStateOf(store.login)
        private set
    var server by mutableStateOf(store.server)
        private set
    var owner by mutableStateOf(store.owner)
        private set

    var spaces by mutableStateOf<List<ClientSpace>>(emptyList())
        private set
    var spacesError by mutableStateOf<String?>(null)
        private set

    /** The space the sidebar shows: the one of the open screen, kept when leaving to home or search. */
    var currentSpace by mutableStateOf<String?>(null)
    val documents = mutableStateMapOf<String, List<ClientSummary>>()
    val documentErrors = mutableStateMapOf<String, String>()

    /** Expanded tree paths per space; the user's own toggles win over the automatic expansion. */
    val expanded = mutableStateMapOf<String, Set<String>>()

    /** Open new-document dialog, from the sidebar, a tree row or the space home. */
    var newDocument by mutableStateOf<NewDocumentRequest?>(null)

    /** Id of the document on screen, highlighted in the sidebar tree. */
    var openDocument by mutableStateOf<ClientSummary?>(null)

    var unread by mutableIntStateOf(0)
        private set

    /** Web 1024 and wider: the sidebar folded away, and its width as the user dragged it (220 by default). */
    var sidebarCollapsed by mutableStateOf(false)
    var sidebarWidth by mutableStateOf(SIDEBAR_WIDTH)

    /** The document's comment rail folded away on wide screens, kept across documents like the web. */
    var railCollapsed by mutableStateOf(false)

    /** The last press was a finger; documents then open for reading first, like the web. */
    var touchInput by mutableStateOf<Boolean?>(null)

    /**
     * Set by the open document: saves pending input before leaving and says whether leaving is safe.
     * A failed save keeps the user on the document, which then explains what is unsaved.
     */
    var inputGuard: InputGuard? = null

    /** Platform half of GitHub login in the system browser; null where the platform has none. */
    var loginBrowser: LoginBrowser? = null

    /** Title quick jump, opened with Ctrl/Cmd+K or the sidebar's search. */
    var paletteOpen by mutableStateOf(false)

    /** Set by the sidebar's "새 스페이스" and /?new=space; home opens its new space dialog and clears it. */
    var newSpaceRequested by mutableStateOf(false)

    /** Navigation the guard held back; the document offers to leave anyway. */
    var pendingLeave by mutableStateOf<(() -> Unit)?>(null)
        private set

    /** Why the user is on the login screen without asking: the saved login ran out. Cleared on the next login. */
    var loginNotice by mutableStateOf<String?>(null)
        private set

    /**
     * The login ended while the app was open. The store holds back every document call until the user logs in
     * again or logs out, so only the login screen shows.
     */
    var sessionLost by mutableStateOf(false)
        private set

    /** The last logout did not finish, for example the device's store could not delete the saved login. */
    var logoutProblem by mutableStateOf<String?>(null)
        private set

    /** A lost session waits for the open document to save or for the user to let its input go. */
    private var following = false

    val isLocal: Boolean get() = login == null

    fun space(slug: String?): ClientSpace? = spaces.firstOrNull { it.slug == slug }

    /** Opens [route] as a new visit, dropping the forward history; the screen already open adds nothing. */
    fun navigate(route: Route) {
        guarded {
            spaceOf(route)?.let { currentSpace = it }
            if (this.route != route) visit(route)
        }
    }

    /**
     * A top-level destination chosen from the sidebar. With [browserHistory] it is one more visit, like a link in
     * the web's sidebar; otherwise it replaces the whole stack so system back leads home.
     */
    fun navigateTop(route: Route) {
        guarded {
            spaceOf(route)?.let { currentSpace = it }
            when {
                !browserHistory -> resetStack(if (route == Route.Home) listOf(route) else listOf(Route.Home, route))
                this.route != route -> visit(route)
            }
        }
    }

    fun back() {
        if (!canGoBack) return
        guarded {
            // Checked again: the history may have changed while the open input was saving.
            if (!canGoBack) return@guarded
            Snapshot.withMutableSnapshot {
                position--
                // Without browser history the screen left is gone, as before, so nothing waits ahead.
                if (!browserHistory) dropForward()
            }
            spaceOf(route)?.let { currentSpace = it }
        }
    }

    /** Opens the screen left with back again, after the open input is saved like any other move. */
    fun forward() {
        if (!canGoForward) return
        guarded {
            if (!canGoForward) return@guarded
            position++
            spaceOf(route)?.let { currentSpace = it }
        }
    }

    /**
     * A dialog or popup the shell knows of is open, or the session is not ready: history moves from shortcuts,
     * mouse buttons and gestures wait, so they never change the screen behind it.
     */
    internal val historyBlocked: Boolean
        get() = sessionCheck.status !is SessionCheckStatus.Ready || paletteOpen || newDocument != null ||
            pendingLeave != null || lifecycle.closing || lifecycle.held || lifecycle.unsentHeld

    /** Back from an arrow, a shortcut, a mouse button or a gesture; false when nothing could happen. */
    internal fun historyBack(): Boolean {
        if (historyBlocked || !canGoBack) return false
        back()
        return true
    }

    /** Forward from an arrow, a shortcut, a mouse button or a gesture; false when nothing could happen. */
    internal fun historyForward(): Boolean {
        if (historyBlocked || !canGoForward) return false
        forward()
        return true
    }

    /**
     * Replaces the current screen, for example a deleted document by its space or a search with its new query. Like
     * the browser's replaceState it adds no visit and keeps the forward history.
     */
    fun replace(route: Route) {
        spaceOf(route)?.let { currentSpace = it }
        val current = visits.getOrNull(position)
        if (current == null) visit(route) else visits[position] = current.copy(route = route)
    }

    private fun visit(route: Route) {
        Snapshot.withMutableSnapshot {
            dropForward()
            visits.add(Visit(route, nextVisit++))
            // Bounded like a browser tab's history, so memory and kept screen state stay small.
            if (visits.size > MAX_VISITS) visits.removeAt(0)
            position = visits.lastIndex
        }
    }

    private fun dropForward() {
        while (visits.lastIndex > position) visits.removeAt(visits.lastIndex)
    }

    /** Swaps the history in one snapshot so no reader, on any thread, sees it empty in between. */
    private fun resetStack(routes: List<Route>) {
        Snapshot.withMutableSnapshot {
            visits.clear()
            routes.forEach { visits.add(Visit(it, nextVisit++)) }
            position = visits.lastIndex
        }
    }

    /** Counts leave requests so only the latest one acts once the open input is saved. */
    private var leaveRequest = 0

    /**
     * Runs a navigation after the open document's input is saved. A save that finishes late acts only if it is
     * still the latest request on the same account and screen, so a double back, a newer click or an account
     * switch meanwhile does not open another screen.
     */
    private fun guarded(action: () -> Unit) {
        val guard = inputGuard
        val request = ++leaveRequest
        if (guard == null) {
            action()
            return
        }
        val account = session
        val from = route
        scope.launch {
            val saved = guard.save()
            if (request != leaveRequest || account != session || route != from) return@launch
            if (saved) action() else pendingLeave = action
        }
    }

    /** Leaves without saving after the user chose to discard; the guard is dropped first. */
    fun forceLeave() {
        val action = pendingLeave ?: return
        pendingLeave = null
        inputGuard = null
        action()
    }

    fun stay() {
        pendingLeave = null
    }

    /**
     * The space whose tree the sidebar lists, like the web's /s/:space match: none on home, inbox, search and the
     * global settings pages.
     */
    val sidebarSpace: String?
        get() = when (val current = route) {
            is Route.Space -> current.slug
            is Route.Trash -> current.space
            is Route.Feature -> current.space
            is Route.Document, is Route.History -> currentSpace
            else -> null
        }

    private fun spaceOf(route: Route): String? = when (route) {
        is Route.Space -> route.slug
        is Route.Trash -> route.space
        is Route.Search -> route.space
        is Route.Feature -> route.space
        else -> null
    }

    /** Flow documents open in the flow owner's screen, everything else in S-04, like the web's document page. */
    fun documentRoute(summary: ClientSummary, threadId: String? = null, blockId: String? = null): Route =
        if (summary.type == "flow") flowRoute(summary.space, summary.id, threadId)
        else Route.Document(summary.id, threadId, blockId = blockId)

    /** The flow owner reads a thread to open as "?thread=" after the id. */
    fun flowRoute(space: String, id: String, threadId: String? = null): Route.Feature =
        Route.Feature(FeatureKeys.FLOW, space, if (threadId == null) id else "$id?thread=$threadId")

    /**
     * Opens a web address of this app, such as a link in a document or one the platform received, on the screen
     * that matches it. False when the path is not one the app has a screen for.
     */
    fun openWebPath(path: String): Boolean {
        val route = routeForWebPath(path) ?: return false
        if (route == Route.Home && Regex("[?&]new=space(&|#|$)").containsMatchIn(path)) newSpaceRequested = true
        navigate(route)
        return true
    }

    fun message(text: String) {
        scope.launch { snackbar.showSnackbar(text, withDismissAction = true) }
    }

    fun messageWithAction(text: String, action: String, onAction: suspend () -> Unit) {
        scope.launch {
            val result = snackbar.showSnackbar(text, actionLabel = action, duration = SnackbarDuration.Long)
            if (result == SnackbarResult.ActionPerformed) onAction()
        }
    }

    fun launch(block: suspend CoroutineScope.() -> Unit) {
        scope.launch(block = block)
    }

    suspend fun refreshSpaces() {
        try {
            spaces = store.home()
            spacesError = null
            if (currentSpace != null && spaces.none { it.slug == currentSpace }) currentSpace = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            spacesError = e.message ?: "스페이스를 불러오지 못했습니다."
        }
    }

    suspend fun refreshDocuments(space: String) {
        try {
            documents[space] = store.documents(space)
            documentErrors.remove(space)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            documentErrors[space] = e.message ?: "문서 목록을 불러오지 못했습니다."
        }
    }

    suspend fun refreshUnread() {
        // The web's sidebar count comes from the server's unread count, not from loading the whole inbox.
        unread = if (isLocal) 0 else runCatching { store.unreadCount() }.getOrDefault(unread)
    }

    /** Opens the tree down to a document the first time it is shown, keeping the user's own toggles. */
    fun revealInTree(document: ClientSummary) {
        val current = expanded[document.space] ?: emptySet()
        val needed = ancestorPaths(document.path)
        if (!current.containsAll(needed)) expanded[document.space] = current + needed
    }

    fun toggleExpanded(space: String, path: String) {
        val current = expanded[space] ?: emptySet()
        expanded[space] = if (path in current) current - path else current + path
    }

    /** Reloads connection facts after login or logout and sends every screen back to home. */
    suspend fun onSessionChanged() {
        resetSession()
        refreshSpaces()
        refreshUnread()
    }

    /**
     * Takes the account from the store and drops everything the screens kept from the one before. A [lost] login
     * keeps its unsent comments hidden behind the login screen until the same account is back.
     */
    private fun resetSession(lost: Boolean = false) {
        login = base.login
        server = base.server
        if (!lost) commentDrafts.follow(login?.let { "$server\n$it" })
        owner = base.owner
        spaces = emptyList()
        spacesError = null
        unread = 0
        documents.clear()
        documentErrors.clear()
        expanded.clear()
        openDocument = null
        currentSpace = null
        inputGuard = null
        pendingLeave = null
        // Dialogs opened for the account before must not stay up for the next one.
        newDocument = null
        newSpaceRequested = false
        paletteOpen = false
        loginNotice = null
        sessionLost = false
        following = false
        leaveRequest++
        resetStack(listOf(Route.Home))
        session++
    }

    /** Opens the screens on what the saved-login check found, before they first appear. */
    private fun applyRestore(result: SessionRestore) {
        when (result) {
            SessionRestore.RESTORED -> resetSession()
            SessionRestore.EXPIRED -> {
                resetSession()
                visit(Route.Login)
                loginNotice = EXPIRED_NOTICE
            }
            SessionRestore.NONE -> if (login != base.login) resetSession()
        }
    }

    /** From the local sample after a failed check: saves open input first, then checks the saved login again. */
    fun recheckSession() {
        if (!sessionCheck.localFallback) return
        guarded { sessionCheck.start() }
    }

    /**
     * The store dropped the account on screen: the login ran out or another window logged out or in. Open input is
     * saved first; when that fails the document asks whether to copy it or let it go before the login screen.
     * A store already on a new account is a login finishing, which syncs the screens itself.
     */
    private fun followStore() {
        if (login == null || base.login != null || sessionLost || sessionCheck.status !is SessionCheckStatus.Ready) return
        val guard = inputGuard
        if (guard == null) {
            loseSession()
            return
        }
        if (following) return
        following = true
        scope.launch { if (guard.save()) loseSession() else pendingLeave = ::loseSession }
    }

    private fun loseSession() {
        resetSession(lost = true)
        sessionLost = true
        loginNotice = LOST_NOTICE
        resetStack(listOf(Route.Login))
    }

    /**
     * Ends the server session and deletes the saved login. The store is on the local sample afterwards even when
     * part of it failed, so the screens follow it and keep the problem for a retry.
     */
    suspend fun logout() {
        val failure = try {
            base.logout()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }
        val problem = failure?.let { logoutFailure(it.message) }
        if (problem != null) message(problem)
        if (login != base.login || sessionLost) onSessionChanged()
        logoutProblem = problem
    }

    /** Address of a page in the web app, for settings the app does not have; null in local mode. */
    fun webUrl(path: String): String? = server?.trimEnd('/')?.let { "$it$path" }
}

/** One visited screen; [key] identifies it while [route] may be replaced in place. */
private data class Visit(val route: Route, val key: Long)

/** Visits kept per window, near what browsers keep per tab. */
private const val MAX_VISITS = 100

/** Browser-like history on this platform: true on the desktop, false on Android. */
internal expect val BROWSER_HISTORY: Boolean

/** Default sidebar width, the web's min(220px, --sidebar-width). */
val SIDEBAR_WIDTH = 220.dp

/**
 * The app screen for a path of the web app, with or without its origin; null for anything else. Follows the web
 * router: /s/:space, /s/:space/d/:id, /s/:space/d/:id/history, /s/:space/trash, /s/:space/templates and so on.
 */
fun routeForWebPath(address: String): Route? {
    val withoutOrigin = address.substringAfter("://", "").let { if (it.isEmpty()) address else "/" + it.substringAfter('/', "") }
    val path = withoutOrigin.substringBefore('?').substringBefore('#').trimEnd('/').ifEmpty { "/" }
    val query = withoutOrigin.substringAfter('?', "").substringBefore('#')
    val fragment = withoutOrigin.substringAfter('#', "")
    fun param(name: String) = query.split('&').firstOrNull { it.substringBefore('=') == name }
        ?.substringAfter('=', "")?.let(::decodeQuery)
    val parts = path.split('/').filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> Route.Home
        parts == listOf("inbox") -> Route.Inbox
        // The quick memo page is gone; the web sends its old address home.
        parts == listOf("m") -> Route.Home
        // The web's /d/:docId finds the document's space itself, as the document screen does here.
        parts.size == 2 && parts[0] == "d" -> Route.Document(parts[1])
        parts == listOf("search") -> Route.Search(param("q").orEmpty(), param("space")?.ifEmpty { null })
        parts == listOf("settings", "agents") ->
            Route.Feature(FeatureKeys.AGENTS, id = listOf("approved", "denied").firstOrNull { param(it) != null })
        parts == listOf("settings", "data") -> Route.Feature(FeatureKeys.DATA)
        parts == listOf("settings", "webhooks") -> Route.Feature(FeatureKeys.WEBHOOKS)
        parts == listOf("oauth", "authorize") -> Route.Feature(FeatureKeys.AUTHORIZE, id = param("request"))
        parts.size >= 2 && parts[0] == "s" -> {
            val space = parts[1]
            val rest = parts.drop(2)
            when {
                rest.isEmpty() -> Route.Space(space)
                rest == listOf("trash") -> Route.Trash(space)
                rest == listOf("settings") -> Route.Feature(FeatureKeys.SPACE_SETTINGS, space)
                rest == listOf("search") -> Route.Search(param("q").orEmpty(), space)
                rest[0] == "templates" -> Route.Feature(FeatureKeys.TEMPLATES, space, rest.getOrNull(1))
                // The web keeps the lifecycle view in the query; the library owner reads these packed ids.
                rest == listOf("lifecycles") && param("view") == "board" ->
                    Route.Feature(FeatureKeys.BOARD, space, "${param("definition").orEmpty()}:${param("card").orEmpty()}")
                rest == listOf("lifecycles") && param("view") != null ->
                    Route.Feature(
                        FeatureKeys.LIFECYCLES, space,
                        "${param("view")}:${param("definition").orEmpty()}:${param("state").orEmpty()}",
                    )
                rest[0] == "lifecycles" && rest.getOrNull(2) == "board" -> Route.Feature(FeatureKeys.BOARD, space, rest[1])
                rest[0] == "lifecycles" -> Route.Feature(FeatureKeys.LIFECYCLES, space, rest.getOrNull(1))
                // Flow screen links carry the screen in the query; the flow owner parses the rest.
                rest[0] == "d" && rest.size == 2 && param("flowScreen") != null ->
                    Route.Feature(FeatureKeys.FLOW, space, rest[1] + "?" + query)
                // Web deep links put the thread or block in the fragment: #thread-<id>, #block-<id>.
                rest[0] == "d" && rest.size == 2 -> Route.Document(
                    rest[1],
                    fragment.takeIf { it.startsWith("thread-") }?.removePrefix("thread-")?.let(::decodeQuery),
                    blockId = fragment.takeIf { it.startsWith("block-") }?.removePrefix("block-")?.let(::decodeQuery),
                )
                rest[0] == "d" && rest.size == 3 && rest[2] == "history" ->
                    Route.History(rest[1], param("rev")?.toLongOrNull(), param("replyRev")?.toLongOrNull())
                else -> null
            }
        }
        else -> null
    }
}

private fun decodeQuery(value: String): String {
    val bytes = ArrayList<Byte>(value.length)
    var index = 0
    while (index < value.length) {
        val char = value[index]
        if (char == '%' && index + 2 <= value.lastIndex) {
            val byte = value.substring(index + 1, index + 3).toIntOrNull(16)
            if (byte != null) {
                bytes += byte.toByte()
                index += 3
                continue
            }
        }
        if (char == '+') bytes += ' '.code.toByte() else bytes += char.toString().encodeToByteArray().toList()
        index++
    }
    return bytes.toByteArray().decodeToString()
}

/** Message for a logout that did not finish; the saved login may still be on the device until a retry works. */
fun logoutFailure(message: String?): String {
    val reason = message?.trim().orEmpty()
    val retry = if ("세요" in reason) "" else " 다시 로그아웃하세요."
    return "로그아웃을 끝내지 못했습니다.${if (reason.isEmpty()) "" else " $reason"}$retry"
}
