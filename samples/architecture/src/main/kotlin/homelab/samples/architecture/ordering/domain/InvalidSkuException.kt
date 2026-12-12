package homelab.samples.architecture.ordering.domain

class InvalidSkuException(
    message: String,
) : IllegalArgumentException(message)
