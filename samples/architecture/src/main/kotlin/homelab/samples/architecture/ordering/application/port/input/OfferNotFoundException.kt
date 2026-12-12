package homelab.samples.architecture.ordering.application.port.input

import homelab.samples.architecture.ordering.domain.offer.OfferId

class OfferNotFoundException(
    id: OfferId,
) : RuntimeException("Offer not found: $id")
