package homelab.samples.architecture.config

import homelab.samples.architecture.ordering.adapter.outbound.persistence.ExposedOfferRepository
import homelab.samples.architecture.ordering.adapter.outbound.persistence.ExposedOrderRepository
import homelab.samples.architecture.ordering.application.port.input.OfferUseCase
import homelab.samples.architecture.ordering.application.port.input.OrderUseCase
import homelab.samples.architecture.ordering.application.port.output.OfferRepository
import homelab.samples.architecture.ordering.application.port.output.OrderRepository
import homelab.samples.architecture.ordering.application.service.OfferService
import homelab.samples.architecture.ordering.application.service.OrderService
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.time.Clock

@Configuration(proxyBeanMethods = false)
class OrderingConfig {
    @Bean
    fun orderRepository(): OrderRepository = ExposedOrderRepository()

    @Bean
    fun offerRepository(): OfferRepository = ExposedOfferRepository()

    @Bean
    fun orderUseCase(
        repository: OrderRepository,
        offers: OfferRepository,
        clock: Clock,
    ): OrderUseCase = OrderService(repository, offers, clock)

    @Bean
    fun offerUseCase(repository: OfferRepository): OfferUseCase = OfferService(repository)
}
