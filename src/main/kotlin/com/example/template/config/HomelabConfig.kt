package com.example.template.config

import com.example.template.homelab.adapter.inbound.scheduling.HomelabDeliverySchedule
import com.example.template.homelab.adapter.inbound.web.AdapterJson
import com.example.template.homelab.adapter.inbound.web.HomelabIngestServlet
import com.example.template.homelab.adapter.outbound.persistence.ExposedAdapterRepository
import com.example.template.homelab.adapter.outbound.persistence.ExposedDeliveryStore
import com.example.template.homelab.adapter.outbound.persistence.ExposedPostgresCredentialStore
import com.example.template.homelab.adapter.outbound.persistence.JdbcAppOutputStore
import com.example.template.homelab.adapter.outbound.persistence.JdbcPostgresGateway
import com.example.template.homelab.adapter.outbound.persistence.JdbcRequestHistoryStore
import com.example.template.homelab.application.port.input.AdapterUseCase
import com.example.template.homelab.application.port.input.DeliveryUseCase
import com.example.template.homelab.application.port.input.IngestUseCase
import com.example.template.homelab.application.port.input.RequestHistoryUseCase
import com.example.template.homelab.application.port.output.AdapterRepository
import com.example.template.homelab.application.port.output.AppOutputStore
import com.example.template.homelab.application.port.output.DeliveryStore
import com.example.template.homelab.application.port.output.PostgresCredentialStore
import com.example.template.homelab.application.port.output.PostgresGateway
import com.example.template.homelab.application.port.output.RequestHistoryStore
import com.example.template.homelab.application.service.AdapterService
import com.example.template.homelab.application.service.DeliveryService
import com.example.template.homelab.application.service.DeliveryTransactions
import com.example.template.homelab.application.service.IngestService
import com.example.template.homelab.application.service.RequestHistoryService
import com.example.template.homelab.application.service.RequestHistoryTransactions
import org.springframework.boot.web.servlet.ServletRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.scheduling.annotation.EnableScheduling
import tools.jackson.databind.ObjectMapper
import java.time.Clock
import javax.sql.DataSource

@Configuration(proxyBeanMethods = false)
@EnableScheduling
class HomelabConfig(
    private val clock: Clock,
) {
    @Bean
    fun homelabRepository(mapper: ObjectMapper): AdapterRepository = ExposedAdapterRepository(mapper)

    @Bean
    fun homelabDeliveryStore(mapper: ObjectMapper): DeliveryStore = ExposedDeliveryStore(mapper)

    @Bean
    fun homelabAppOutput(
        dataSource: DataSource,
        mapper: ObjectMapper,
    ): AppOutputStore = JdbcAppOutputStore(JdbcTemplate(dataSource), mapper)

    @Bean
    fun homelabPostgresCredentials(): PostgresCredentialStore = ExposedPostgresCredentialStore(System.getenv("HOMELAB_DB_CREDENTIAL_KEY"))

    @Bean
    fun homelabPostgres(credentials: PostgresCredentialStore): PostgresGateway = JdbcPostgresGateway(credentials, System::getenv)

    @Bean
    fun homelabManagement(
        adapters: AdapterRepository,
        postgres: PostgresGateway,
        credentials: PostgresCredentialStore,
        appOutput: AppOutputStore,
    ): AdapterUseCase = AdapterService(adapters, postgres, credentials, clock, appOutput)

    @Bean
    fun homelabIngest(
        adapters: AdapterRepository,
        deliveries: DeliveryStore,
        appOutput: AppOutputStore,
    ): IngestUseCase = IngestService(adapters, deliveries, clock, appOutput)

    @Bean
    fun homelabDeliveryTransactions(
        deliveries: DeliveryStore,
        appOutput: AppOutputStore,
        postgres: PostgresGateway,
    ): DeliveryTransactions = DeliveryTransactions(deliveries, appOutput, postgres, clock)

    @Bean
    fun homelabDelivery(
        transactions: DeliveryTransactions,
        history: RequestHistoryUseCase,
    ): DeliveryUseCase = DeliveryService(transactions, history)

    @Bean
    fun homelabSchedule(delivery: DeliveryUseCase): HomelabDeliverySchedule = HomelabDeliverySchedule(delivery)

    @Bean
    fun homelabJson(mapper: ObjectMapper): AdapterJson = AdapterJson(mapper)

    @Bean
    fun homelabRequestHistoryStore(dataSource: DataSource): RequestHistoryStore =
        JdbcRequestHistoryStore(JdbcTemplate(dataSource).also { it.queryTimeout = 2 })

    @Bean
    fun homelabRequestHistoryTransactions(store: RequestHistoryStore): RequestHistoryTransactions = RequestHistoryTransactions(store)

    @Bean
    fun homelabRequestHistory(
        transactions: RequestHistoryTransactions,
        store: RequestHistoryStore,
    ): RequestHistoryUseCase = RequestHistoryService(transactions, store)

    @Bean
    fun homelabIngestEndpoint(
        ingest: IngestUseCase,
        json: AdapterJson,
        mapper: ObjectMapper,
        history: RequestHistoryUseCase,
    ): ServletRegistrationBean<HomelabIngestServlet> =
        ServletRegistrationBean(
            HomelabIngestServlet(ingest, json, mapper, System.getenv("HOMELAB_INGEST_TOKEN"), history, clock),
            "/ingest/*",
        )
}
