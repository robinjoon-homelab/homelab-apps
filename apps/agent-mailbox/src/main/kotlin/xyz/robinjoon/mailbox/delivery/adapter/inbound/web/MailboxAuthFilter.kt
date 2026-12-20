package xyz.robinjoon.mailbox.delivery.adapter.inbound.web

import jakarta.servlet.DispatcherType
import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpFilter
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletRequestWrapper
import jakarta.servlet.http.HttpServletResponse
import org.slf4j.LoggerFactory
import org.springframework.core.env.Environment
import xyz.robinjoon.mailbox.delivery.domain.letter.MAC
import java.util.Collections
import java.util.UUID

private val publicPaths = setOf("/v1", "/v1/", "/v1/docs", "/v1/docs/index.html", "/actuator/health")
private val pathCharacters = Regex("/[a-zA-Z0-9_/-]+")
private val logger = LoggerFactory.getLogger(MailboxAuthFilter::class.java)
private val actions =
    setOf(
        "agents",
        "channels",
        "messages",
        "thread",
        "inbox",
        "claim",
        "reply",
        "ack",
        "renew",
        "sessions",
        "pending",
        "delivered",
        "outbox",
        "finalize",
        "published",
    )

class MailboxAuthFilter(
    environment: Environment,
) : HttpFilter() {
    private val keys = MailboxAuthKeys(environment)
    private val limit = MailboxAuthLimit()

    override fun doFilter(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
    ) {
        response.setHeader("Cache-Control", "no-store")
        val path = request.requestURI
        val relay = path == "/v1/relay" || path.startsWith("/v1/relay/")
        when {
            request.dispatcherType == DispatcherType.ERROR && path == "/error" -> chain.doFilter(request, response)
            request.dispatcherType != DispatcherType.REQUEST -> response.reject(403, "forbidden")
            request.contextPath.isNotEmpty() -> response.reject(400, "invalid_request")
            request.method == "GET" && path in publicPaths -> chain.doFilter(request, response)
            !keys.live && path == "/docs/index.html" -> chain.doFilter(request, response)
            path !in publicPaths && ("//" in path || !pathCharacters.matches(path)) -> response.reject(400, "invalid_request")
            !keys.live && relay -> response.reject(404, "not_found")
            !keys.live -> chain.doFilter(request, response)
            else -> authenticate(request, response, chain, relay)
        }
    }

    private fun authenticate(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
        relay: Boolean,
    ) {
        val agent = keys.identify(request.getHeaders("Authorization").toList().singleOrNull())
        val id = UUID.randomUUID()
        response.setHeader("X-Request-ID", id.toString())
        try {
            when {
                agent == null -> {
                    response.setHeader("WWW-Authenticate", "Bearer")
                    response.reject(401, "unauthorized")
                }

                limited(agent, response) -> {
                    return
                }

                relay && agent != MAC -> {
                    response.reject(403, "forbidden")
                }

                request.method !in setOf("GET", "POST") -> {
                    response.reject(405, "method_not_allowed")
                }

                else -> {
                    bind(request, response, chain, agent)
                }
            }
        } finally {
            val action = request.requestURI.substringAfterLast('/').takeIf { it in actions } ?: "unknown"
            logger.info("agent={} action={} status={} requestId={}", agent, action, response.status, id)
        }
    }

    private fun limited(
        agent: String,
        response: HttpServletResponse,
    ): Boolean {
        val delay = limit.retryAfter(agent)
        if (delay == 0L) return false
        response.setHeader("Retry-After", delay.toString())
        response.reject(429, "rate_limited")
        return true
    }

    private fun bind(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
        agent: String,
    ) {
        if (request.contentType?.startsWith("multipart/", ignoreCase = true) == true) {
            return response.reject(400, "invalid_request")
        }
        val parameters = request.parameterMap
        when {
            "agent[]" in parameters || parameters.values.any { it.size != 1 } -> response.reject(400, "invalid_request")
            "agent" in parameters && request.getParameter("agent") != agent -> response.reject(403, "forbidden")
            else -> chain.doFilter(AuthenticatedRequest(request, agent), response)
        }
    }

    private fun HttpServletResponse.reject(
        code: Int,
        reason: String,
    ) {
        status = code
        contentType = "application/json"
        writer.write("""{"error":"$reason"}""")
    }
}

private class AuthenticatedRequest(
    request: HttpServletRequest,
    private val agent: String,
) : HttpServletRequestWrapper(request) {
    override fun getParameter(name: String): String? = if (name == "agent") agent else super.getParameter(name)

    override fun getParameterValues(name: String): Array<String>? = if (name == "agent") arrayOf(agent) else super.getParameterValues(name)

    override fun getParameterMap(): Map<String, Array<String>> = super.getParameterMap() + ("agent" to arrayOf(agent))

    override fun getParameterNames() = Collections.enumeration(parameterMap.keys)
}
