package homelab.samples.architecture.ordering.application.port.input

import homelab.samples.architecture.ordering.domain.Sku
import homelab.samples.architecture.ordering.domain.offer.Offer
import homelab.samples.architecture.ordering.domain.offer.OfferId

interface OfferUseCase {
    // Fails with DuplicateOfferException when the SKU already has an Offer.
    fun register(sku: Sku): Offer

    fun get(id: OfferId): Offer

    // Repeating the request returns the discontinued offer unchanged. Existing orders are not touched.
    fun discontinue(id: OfferId): Offer
}
