package xyz.robinjoon.flowbook.access.flow

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Primary
import org.springframework.test.context.DynamicPropertyRegistrar
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController
import xyz.robinjoon.flowbook.access.application.model.ClientMetadataDocument
import xyz.robinjoon.flowbook.access.application.port.output.ClientMetadataSource
import xyz.robinjoon.flowbook.application.model.Caller
import xyz.robinjoon.flowbook.application.model.CallerPrincipal
import xyz.robinjoon.flowbook.application.model.SpaceSummary
import xyz.robinjoon.flowbook.application.port.output.SpaceCatalog
import xyz.robinjoon.flowbook.support.MovableClock
import java.security.Principal
import java.time.Instant
import java.util.UUID

@TestConfiguration(proxyBeanMethods = false)
class AccessServerConfig {
    @Bean
    fun github(): FakeGitHub = FakeGitHub()

    @Bean
    fun githubAddresses(github: FakeGitHub): DynamicPropertyRegistrar =
        DynamicPropertyRegistrar { registry ->
            registry.add("spring.security.oauth2.client.provider.github.token-uri") { github.url("/token") }
            registry.add("spring.security.oauth2.client.provider.github.user-info-uri") { github.url("/user") }
        }

    @Bean
    @Primary
    fun movableClock(): MovableClock = MovableClock(Instant.parse("2026-12-27T00:00:00Z"))

    @Bean
    @Primary
    fun twoSpaces(): SpaceCatalog =
        object : SpaceCatalog {
            override fun list(): List<SpaceSummary> = listOf(SpaceSummary(notes, "메모 <앱>"), SpaceSummary(shop, "쇼핑"))
        }

    @Bean
    @Primary
    fun claudeCodeDocument(): ClientMetadataSource =
        object : ClientMetadataSource {
            override fun fetch(clientId: String): ClientMetadataDocument =
                ClientMetadataDocument(clientId, "Claude Code", listOf("http://localhost/callback"), "none")
        }

    /** 저장 갈래가 만들 MCP 처리기를 대신해 요청에 실린 요청자를 그대로 돌려준다. */
    @RestController
    class CallerController {
        @GetMapping("/mcp/caller")
        fun caller(principal: Principal): Caller = (principal as CallerPrincipal).caller
    }

    companion object {
        val notes: UUID = UUID.fromString("33333333-3333-4333-8333-333333333333")
        val shop: UUID = UUID.fromString("44444444-4444-4444-8444-444444444444")
    }
}
