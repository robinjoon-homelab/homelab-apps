package xyz.robinjoon.agentdocs.access.application.port.input

import xyz.robinjoon.agentdocs.access.application.model.AppExchange
import xyz.robinjoon.agentdocs.access.application.model.AppLogin
import xyz.robinjoon.agentdocs.access.application.model.AppLoginError
import xyz.robinjoon.agentdocs.access.application.model.AppLoginTicket
import xyz.robinjoon.agentdocs.application.model.Caller
import java.util.UUID

interface AppLoginUseCase {
    fun start(login: AppLogin): AppLoginTicket?

    fun bind(
        requestId: String,
        state: String,
        githubState: String,
    ): Boolean

    fun authenticated(
        githubState: String,
        caller: Caller,
    ): String?

    fun failed(
        githubState: String,
        error: AppLoginError,
    ): String?

    fun exchange(request: AppExchange): UUID?
}
