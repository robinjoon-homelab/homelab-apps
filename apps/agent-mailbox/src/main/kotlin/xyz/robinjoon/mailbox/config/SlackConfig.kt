package xyz.robinjoon.mailbox.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.env.Environment
import org.springframework.jdbc.core.JdbcTemplate
import xyz.robinjoon.mailbox.delivery.adapter.inbound.slack.SlackMentions
import xyz.robinjoon.mailbox.delivery.adapter.outbound.persistence.SlackCursors
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackApi
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackPublisher
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackRecovery
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackSockets
import xyz.robinjoon.mailbox.delivery.adapter.outbound.slack.SlackWorkspace
import xyz.robinjoon.mailbox.delivery.application.port.input.SlackInbox
import xyz.robinjoon.mailbox.delivery.application.port.output.SlackPort
import xyz.robinjoon.mailbox.delivery.domain.letter.DirectChannel
import java.net.http.HttpClient
import java.time.Duration
import javax.sql.DataSource

@Configuration(proxyBeanMethods = false)
internal class SlackConfig(
    private val environment: Environment,
) {
    private val agents = listOf("dot", "muse", "pickle")
    private val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build()
    private val userPattern = Regex("U[A-Z0-9]+")

    private fun setting(key: String) = environment.getProperty("MAILBOX_SLACK_$key").orEmpty().trim()

    private fun users() = setting("ALLOWED_USERS").split(",").map(String::trim).toSet()

    internal fun channels(): Map<String, String> {
        val setting = setting("CHANNELS")
        if (setting.isEmpty()) return emptyMap()
        val bindings = setting.split(",").map(String::trim)
        val aliases = bindings.associate { it.substringBefore("=") to it.substringAfter("=") }
        require(aliases.size == bindings.size && aliases.values.toSet().size == bindings.size)
        require(aliases.keys.all(::validAlias))
        require(aliases.values.all { it.matches(Regex("[CG][A-Z0-9]{1,63}")) })
        return aliases
    }

    private fun validAlias(alias: String): Boolean {
        if (!alias.matches(Regex("[a-z][a-z0-9_-]{0,63}")) || alias.endsWith("-mac")) return false
        return !DirectChannel.exists(alias)
    }

    @Bean
    fun slackWorkspace(dataSource: DataSource): SlackWorkspace {
        val team = setting("TEAM_ID")
        val orca = setting("ORCA_USER_ID").ifEmpty { null }
        val tokens =
            agents.associateWith { agent ->
                setting("${agent.uppercase()}_BOT_TOKEN") to setting("${agent.uppercase()}_APP_TOKEN")
            }
        if (team.isEmpty() && orca == null && setting("CHANNELS").isEmpty() && setting("ALLOWED_USERS").isEmpty() &&
            tokens.values.all { it.first.isEmpty() && it.second.isEmpty() }
        ) {
            return SlackWorkspace("", emptyMap(), emptyMap(), null, null)
        }
        require(team.matches(Regex("T[A-Z0-9]+")))
        require(orca == null || orca.matches(userPattern))
        require(users().all { it.matches(userPattern) })
        val clients =
            tokens.mapValues { (_, token) ->
                require(token.first.matches(Regex("xoxb-[A-Za-z0-9_-]+")) && token.second.matches(Regex("xapp-[A-Za-z0-9_-]+")))
                SlackApi(token.first, token.second, client)
            }
        require(
            tokens.values
                .map { it.second }
                .distinct()
                .size == agents.size,
        )
        return SlackWorkspace(team, channels(), clients, SlackCursors(JdbcTemplate(dataSource)), orca, relayChannels())
    }

    private fun relayChannels() =
        environment
            .getProperty("MAILBOX_RELAY_CHANNELS", "")
            .split(",")
            .map(String::trim)
            .filter(String::isNotEmpty)
            .toSet()

    @Bean
    fun slackPort(workspace: SlackWorkspace): SlackPort = SlackPublisher(workspace)

    @Bean
    fun slackSockets(
        workspace: SlackWorkspace,
        inbox: SlackInbox,
    ): SlackSockets {
        val mentions = SlackMentions(workspace.team, users(), workspace.users, inbox)
        val recoveries = workspace.clients.keys.associateWith { SlackRecovery(workspace, it, mentions::receive) }
        return SlackSockets(workspace, client, recoveries)
    }
}
