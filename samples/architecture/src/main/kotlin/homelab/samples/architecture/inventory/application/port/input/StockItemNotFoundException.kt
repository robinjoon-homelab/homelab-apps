package homelab.samples.architecture.inventory.application.port.input

import homelab.samples.architecture.inventory.domain.stock.Sku

class StockItemNotFoundException(
    sku: Sku,
) : RuntimeException("Stock item not found: $sku")
