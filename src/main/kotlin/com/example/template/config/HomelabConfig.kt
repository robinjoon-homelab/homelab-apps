package com.example.template.config

import com.example.template.homelab.adapter.inbound.scheduling.HomelabDeliverySchedule
import com.example.template.homelab.adapter.inbound.web.AdapterJson
import com.example.template.homelab.adapter.inbound.web.HomelabIngestServlet
import com.example.template.homelab.adapter.outbound.persistence.ExposedAdapterRepository
import com.example.template.homelab.adapter.outbound.persistence.ExposedDeliveryStore
import com.example.template.homelab.adapter.outbound.persistence.ExposedPostgresCredentialStore
import com.example.template.homelab.adapter.outbound.persistence.JdbcPostgresGateway
import com.example.template.homelab.application.port.input.AdapterUseCase
import com.example.template.homelab.application.port.input.DeliveryUseCase
import com.example.template.homelab.application.port.input.IngestUseCase
import com.example.template.homelab.application.port.output.AdapterRepository
import com.example.template.homelab.application.port.output.DeliveryStore
import com.example.template.homelab.application.port.output.PostgresCredentialStore
import com.example.template.homelab.application.port.output.PostgresGateway
import com.example.template.homelab.application.service.AdapterService
import com.example.template.homelab.application.service.DeliveryService
import com.example.template.homelab.application.service.IngestService
import org.springframework.boot.web.servlet.ServletRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import tools.jackson.databind.ObjectMapper
import java.time.Clock

@Configuration(proxyBeanMethods = false)
@EnableScheduling
class HomelabConfig {
    @Bean
    fun homelabRepository(mapper: ObjectMapper): AdapterRepository = ExposedAdapterRepository(mapper)

    @Bean
    fun homelabDeliveryStore(mapper: ObjectMapper): DeliveryStore = ExposedDeliveryStore(mapper)

    @Bean
    fun homelabPostgresCredentials(): PostgresCredentialStore = ExposedPostgresCredentialStore(System.getenv("HOMELAB_DB_CREDENTIAL_KEY"))

    @Bean
    fun homelabPostgres(credentials: PostgresCredentialStore): PostgresGateway = JdbcPostgresGateway(credentials, System::getenv)

    @Bean
    fun homelabManagement(
        adapters: AdapterRepository,
        postgres: PostgresGateway,
        credentials: PostgresCredentialStore,
        clock: Clock,
    ): AdapterUseCase = AdapterService(adapters, postgres, credentials, clock)

    @Bean
    fun homelabIngest(
        adapters: AdapterRepository,
        deliveries: DeliveryStore,
        clock: Clock,
    ): IngestUseCase = IngestService(adapters, deliveries, clock)

    @Bean
    fun homelabDelivery(
        deliveries: DeliveryStore,
        postgres: PostgresGateway,
        clock: Clock,
    ): DeliveryUseCase = DeliveryService(deliveries, postgres, clock)

    @Bean
    fun homelabSchedule(delivery: DeliveryUseCase): HomelabDeliverySchedule = HomelabDeliverySchedule(delivery)

    @Bean
    fun homelabJson(mapper: ObjectMapper): AdapterJson = AdapterJson(mapper)

    @Bean
    fun homelabIngestEndpoint(
        ingest: IngestUseCase,
        json: AdapterJson,
        mapper: ObjectMapper,
    ): ServletRegistrationBean<HomelabIngestServlet> =
        ServletRegistrationBean(HomelabIngestServlet(ingest, json, mapper, System.getenv("HOMELAB_INGEST_TOKEN")), "/ingest/*")
}
