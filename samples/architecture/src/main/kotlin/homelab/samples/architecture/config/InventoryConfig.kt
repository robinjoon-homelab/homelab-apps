package homelab.samples.architecture.config

import homelab.samples.architecture.inventory.adapter.outbound.persistence.ExposedStockItemRepository
import homelab.samples.architecture.inventory.application.port.input.StockUseCase
import homelab.samples.architecture.inventory.application.port.output.StockItemRepository
import homelab.samples.architecture.inventory.application.service.StockService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration(proxyBeanMethods = false)
class InventoryConfig {
    @Bean
    fun stockItemRepository(): StockItemRepository = ExposedStockItemRepository()

    @Bean
    fun stockUseCase(repository: StockItemRepository): StockUseCase = StockService(repository)
}
