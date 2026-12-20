package xyz.robinjoon.agentdocs.client

/**
 * Platform half of GitHub login in the system browser, passed to [App].
 *
 * [authenticate] gets a return address ready (Android `xyz.robinjoon.agentdocs.client://oauth/callback`, macOS
 * `http://127.0.0.1:<port>/oauth/callback`), calls [prepare] with it exactly once, opens the returned
 * authorization address in the system browser, and returns the whole callback URI unchanged, error callbacks
 * included; the store checks `state` and turns `error` into a message.
 *
 * The app cancels the call when the user cancels, the time limit passes or the screen goes away. Cancellation
 * must close what was opened, such as the loopback listener, and a callback arriving afterwards must be dropped.
 */
fun interface LoginBrowser {
    suspend fun authenticate(prepare: suspend (redirectUri: String) -> String): String
}
