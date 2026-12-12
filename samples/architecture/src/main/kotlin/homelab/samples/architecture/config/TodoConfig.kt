package homelab.samples.architecture.config

import homelab.samples.architecture.todo.adapter.outbound.persistence.ExposedTodoRepository
import homelab.samples.architecture.todo.application.port.input.TodoUseCase
import homelab.samples.architecture.todo.application.port.output.TodoRepository
import homelab.samples.architecture.todo.application.service.TodoService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration(proxyBeanMethods = false)
class TodoConfig {
    @Bean
    fun todoRepository(): TodoRepository = ExposedTodoRepository()

    @Bean
    fun todoUseCase(
        repository: TodoRepository,
        clock: Clock,
    ): TodoUseCase = TodoService(repository, clock)
}
