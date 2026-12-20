package xyz.robinjoon.agentdocs.client.ui

import xyz.robinjoon.agentdocs.client.ClientStore
import xyz.robinjoon.agentdocs.client.SessionRestore

/**
 * The real local store as a first launch sees it. The saved-login calls never reach the device's keychain or
 * session file, so a test cannot read or change the user's own login.
 */
class NoSavedLogin(base: ClientStore) : ClientStore by base {
    override suspend fun restoreSession() = SessionRestore.NONE
    override suspend fun logout() = error("tests do not touch the saved login")
}
