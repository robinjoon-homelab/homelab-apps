package homelab.samples.architecture.todo.application.port.input

import homelab.samples.architecture.todo.domain.todo.Todo
import homelab.samples.architecture.todo.domain.todo.TodoId

interface TodoUseCase {
    fun create(title: String): Todo

    fun get(id: TodoId): Todo

    fun list(): List<Todo>

    fun complete(id: TodoId): Todo
}
