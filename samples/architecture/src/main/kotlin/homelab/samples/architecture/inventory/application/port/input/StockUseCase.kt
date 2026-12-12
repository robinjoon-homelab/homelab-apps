package homelab.samples.architecture.inventory.application.port.input

import homelab.samples.architecture.inventory.domain.stock.Sku
import homelab.samples.architecture.inventory.domain.stock.StockItem

interface StockUseCase {
    // Fails with DuplicateSkuException when the SKU is already registered.
    fun register(
        sku: Sku,
        onHand: Int,
    ): StockItem

    fun restock(
        sku: Sku,
        quantity: Int,
    ): StockItem

    fun get(sku: Sku): StockItem
}
