package xyz.robinjoon.agentdocs.support.web

import org.springframework.security.authentication.UsernamePasswordAuthenticationToken
import org.springframework.security.core.Authentication
import xyz.robinjoon.agentdocs.application.model.Caller

// Consumer adapters must work with the shared principal without the access filters or their Spring roles.
fun authenticated(caller: Caller): Authentication = UsernamePasswordAuthenticationToken.authenticated(caller, null, emptyList())
