package xyz.robinjoon.flowbook.support

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import org.springframework.test.context.DynamicPropertyRegistry

/** 앱을 통째로 띄우는 테스트가 함께 쓰는 PostgreSQL. 테스트마다 스페이스를 새로 만들어 서로 섞이지 않게 한다. */
object TestDatabase {
    private val server by lazy { EmbeddedPostgres.builder().setServerConfig("listen_addresses", "localhost").start() }

    fun register(registry: DynamicPropertyRegistry) {
        registry.add("spring.datasource.url") { server.getJdbcUrl("postgres", "postgres") }
        registry.add("spring.datasource.username") { "postgres" }
        registry.add("spring.datasource.password") { "" }
    }
}
