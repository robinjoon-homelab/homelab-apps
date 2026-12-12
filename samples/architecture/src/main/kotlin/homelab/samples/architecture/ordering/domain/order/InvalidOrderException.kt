package homelab.samples.architecture.ordering.domain.order

class InvalidOrderException(
    message: String,
) : IllegalArgumentException(message)
