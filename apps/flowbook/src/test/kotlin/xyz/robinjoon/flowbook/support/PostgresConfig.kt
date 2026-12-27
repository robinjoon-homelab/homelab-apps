package xyz.robinjoon.flowbook.support

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.test.context.DynamicPropertyRegistrar
import java.util.UUID

/**
 * 앱 전체를 띄우는 테스트에 임시 PostgreSQL을 준다. 스키마는 운영과 같은 Flyway 마이그레이션이 만든다.
 *
 * 서버는 하나를 함께 쓰고 데이터베이스는 스프링 컨텍스트마다 새로 만들어 서로 섞이지 않게 한다.
 */
@TestConfiguration(proxyBeanMethods = false)
class PostgresConfig {
    @Bean
    fun testDatabase(): DynamicPropertyRegistrar =
        DynamicPropertyRegistrar { registry ->
            val name = "app_" + UUID.randomUUID().toString().replace("-", "")
            server.postgresDatabase.connection.use { it.createStatement().execute("CREATE DATABASE $name") }
            registry.add("spring.datasource.url") { server.getJdbcUrl("postgres", name) }
            registry.add("spring.datasource.username") { "postgres" }
            registry.add("spring.datasource.password") { "" }
        }

    private companion object {
        val server: EmbeddedPostgres by lazy { EmbeddedPostgres.builder().setServerConfig("listen_addresses", "localhost").start() }
    }
}
