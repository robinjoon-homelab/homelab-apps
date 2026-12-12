package homelab.samples.architecture.todo.domain.todo

class InvalidTodoTitleException(
    message: String,
) : IllegalArgumentException(message)
