package xyz.robinjoon.agentdocs.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.scheduling.annotation.EnableScheduling
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler
import xyz.robinjoon.agentdocs.adapter.inbound.scheduling.ActivityRetentionScheduler
import xyz.robinjoon.agentdocs.application.port.input.ActivityRetentionUseCase
import xyz.robinjoon.agentdocs.workspace.adapter.inbound.scheduling.TrashCleanupScheduler
import xyz.robinjoon.agentdocs.workspace.adapter.inbound.scheduling.UploadGrantCleanupScheduler
import xyz.robinjoon.agentdocs.workspace.application.port.input.DocumentUseCase
import xyz.robinjoon.agentdocs.workspace.application.port.input.UploadGrantUseCase

@Configuration(proxyBeanMethods = false)
@EnableScheduling
class SchedulingConfig {
    // 이 빈이 없으면 Spring이 예약 작업을 문서 변경 알림용 실행기에서 돌린다. 그러면 정리 작업이 알림을 늦추고, 종료할 때
    // DB 연결이 닫힌 뒤에도 작업이 돌아 오류가 남는다.
    @Bean
    fun taskScheduler(): ThreadPoolTaskScheduler =
        ThreadPoolTaskScheduler().apply {
            setPoolSize(1)
            setThreadNamePrefix("scheduling-")
        }

    @Bean
    fun trashCleanupScheduler(documents: DocumentUseCase): TrashCleanupScheduler = TrashCleanupScheduler(documents)

    @Bean
    fun uploadGrantCleanupScheduler(uploads: UploadGrantUseCase): UploadGrantCleanupScheduler = UploadGrantCleanupScheduler(uploads)

    @Bean
    fun activityRetentionScheduler(retention: ActivityRetentionUseCase): ActivityRetentionScheduler = ActivityRetentionScheduler(retention)
}
