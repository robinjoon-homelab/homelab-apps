package xyz.robinjoon.flowbook.access.flow

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.test.context.DynamicPropertyRegistrar

/** 로그인할 때 GitHub만 가짜로 바꾼다. */
@TestConfiguration(proxyBeanMethods = false)
class GitHubConfig {
    @Bean
    fun github(): FakeGitHub = FakeGitHub()

    @Bean
    fun githubAddresses(github: FakeGitHub): DynamicPropertyRegistrar =
        DynamicPropertyRegistrar { registry ->
            registry.add("spring.security.oauth2.client.provider.github.token-uri") { github.url("/token") }
            registry.add("spring.security.oauth2.client.provider.github.user-info-uri") { github.url("/user") }
        }
}
