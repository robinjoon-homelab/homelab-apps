package homelab.samples.architecture.todo.application.port.input

import homelab.samples.architecture.todo.domain.todo.TodoId

class TodoNotFoundException(
    id: TodoId,
) : RuntimeException("Todo not found: $id")
