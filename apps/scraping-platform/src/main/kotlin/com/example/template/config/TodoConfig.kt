package com.example.template.config

import com.example.template.todo.adapter.outbound.persistence.ExposedTodoRepository
import com.example.template.todo.application.port.input.TodoUseCase
import com.example.template.todo.application.port.output.TodoRepository
import com.example.template.todo.application.service.TodoService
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
