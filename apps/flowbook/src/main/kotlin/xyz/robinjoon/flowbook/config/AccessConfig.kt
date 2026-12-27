package xyz.robinjoon.flowbook.config

import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import tools.jackson.databind.ObjectMapper
import xyz.robinjoon.flowbook.access.adapter.outbound.http.HttpClientMetadataSource
import xyz.robinjoon.flowbook.access.adapter.outbound.persistence.ExposedLiveConnections
import xyz.robinjoon.flowbook.access.application.model.AccessSettings
import xyz.robinjoon.flowbook.access.application.port.input.AgentCallerUseCase
import xyz.robinjoon.flowbook.access.application.port.input.AuthorizationUseCase
import xyz.robinjoon.flowbook.access.application.port.input.ClientRegistrationUseCase
import xyz.robinjoon.flowbook.access.application.port.input.ConnectionUseCase
import xyz.robinjoon.flowbook.access.application.port.input.TokenUseCase
import xyz.robinjoon.flowbook.access.application.port.input.WebSessionUseCase
import xyz.robinjoon.flowbook.access.application.port.output.ClientMetadataSource
import xyz.robinjoon.flowbook.access.application.service.AgentCallerService
import xyz.robinjoon.flowbook.access.application.service.AuthorizationService
import xyz.robinjoon.flowbook.access.application.service.ClientDirectory
import xyz.robinjoon.flowbook.access.application.service.ClientRegistrationService
import xyz.robinjoon.flowbook.access.application.service.ConnectionService
import xyz.robinjoon.flowbook.access.application.service.TokenService
import xyz.robinjoon.flowbook.access.application.service.WebSessionService
import xyz.robinjoon.flowbook.application.port.output.LiveConnections
import xyz.robinjoon.flowbook.application.port.output.SpaceCatalog
import java.time.Clock

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AccessProperties::class)
class AccessConfig {
    @Bean
    fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun accessSettings(properties: AccessProperties): AccessSettings = AccessSettings(properties.owner, properties.publicUrl)

    @Bean
    fun accessPorts(clock: Clock): AccessPorts = AccessPorts(clock)

    @Bean
    fun clientMetadataSource(json: ObjectMapper): ClientMetadataSource = HttpClientMetadataSource(json)

    @Bean
    fun clientDirectory(
        ports: AccessPorts,
        documents: ClientMetadataSource,
        properties: AccessProperties,
    ): ClientDirectory = ClientDirectory(ports.clients, documents, properties.clientDocumentHosts, ports.secrets, ports.clock)

    @Bean
    fun webSessionUseCase(
        ports: AccessPorts,
        settings: AccessSettings,
    ): WebSessionUseCase = WebSessionService(ports.sessions, ports.secrets, settings, ports.clock)

    @Bean
    fun clientRegistrationUseCase(directory: ClientDirectory): ClientRegistrationUseCase = ClientRegistrationService(directory)

    @Bean
    fun authorizationUseCase(
        ports: AccessPorts,
        directory: ClientDirectory,
        spaces: SpaceCatalog,
        settings: AccessSettings,
    ): AuthorizationUseCase = AuthorizationService(ports.requests, directory, spaces, ports.secrets, settings, ports.clock)

    @Bean
    fun tokenUseCase(
        ports: AccessPorts,
        directory: ClientDirectory,
        settings: AccessSettings,
    ): TokenUseCase = TokenService(ports.requests, ports.connections, directory, ports.secrets, settings, ports.clock)

    @Bean
    fun agentCallerUseCase(
        ports: AccessPorts,
        settings: AccessSettings,
    ): AgentCallerUseCase = AgentCallerService(ports.connections, settings, ports.clock)

    @Bean
    fun liveConnections(
        ports: AccessPorts,
        settings: AccessSettings,
    ): LiveConnections = ExposedLiveConnections(ports.connections, settings, ports.clock)

    @Bean
    fun connectionUseCase(ports: AccessPorts): ConnectionUseCase = ConnectionService(ports.connections, ports.clock)
}
