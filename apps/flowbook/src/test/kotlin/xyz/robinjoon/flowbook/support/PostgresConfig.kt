package xyz.robinjoon.flowbook.support

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import javax.sql.DataSource

/** 앱 전체를 띄우는 테스트에 임시 PostgreSQL을 준다. 스키마는 운영과 같은 Flyway 마이그레이션이 만든다. */
@TestConfiguration(proxyBeanMethods = false)
class PostgresConfig {
    @Bean(destroyMethod = "close")
    fun postgres(): EmbeddedPostgres = EmbeddedPostgres.builder().setServerConfig("listen_addresses", "localhost").start()

    @Bean
    fun dataSource(postgres: EmbeddedPostgres): DataSource = postgres.postgresDatabase
}
