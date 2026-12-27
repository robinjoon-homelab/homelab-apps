package xyz.robinjoon.flowbook.access.flow

import org.springframework.boot.test.context.SpringBootTest
import org.springframework.context.annotation.Import
import xyz.robinjoon.flowbook.support.PostgresConfig

/** 앱 전체를 실제 포트로 띄운다. 조립이 같은 시험끼리는 서버 하나와 시계 하나를 나누어 쓴다. */
@Target(AnnotationTarget.CLASS)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(
    PostgresConfig::class,
    GitHubConfig::class,
    AccessServerConfig::class,
    AccessServerConfig.CallerController::class,
    AccessServerConfig.ScreenController::class,
)
annotation class AccessServerTest
