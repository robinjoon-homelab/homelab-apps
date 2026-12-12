package homelab.samples.architecture.inventory.domain.stock

class InvalidStockException(
    message: String,
) : IllegalArgumentException(message)
