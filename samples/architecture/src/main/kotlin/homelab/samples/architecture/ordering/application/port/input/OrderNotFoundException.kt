package homelab.samples.architecture.ordering.application.port.input

import homelab.samples.architecture.ordering.domain.order.OrderId

class OrderNotFoundException(
    id: OrderId,
) : RuntimeException("Order not found: $id")
