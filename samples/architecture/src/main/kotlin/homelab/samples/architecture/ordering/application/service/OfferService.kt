package homelab.samples.architecture.ordering.application.service

import homelab.samples.architecture.ordering.application.port.input.OfferNotFoundException
import homelab.samples.architecture.ordering.application.port.input.OfferUseCase
import homelab.samples.architecture.ordering.application.port.output.OfferRepository
import homelab.samples.architecture.ordering.domain.Sku
import homelab.samples.architecture.ordering.domain.offer.Offer
import homelab.samples.architecture.ordering.domain.offer.OfferId
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Transactional(readOnly = true)
class OfferService(
    private val repository: OfferRepository,
) : OfferUseCase {
    // The stored SKU key alone decides uniqueness, so a sequential and a concurrent duplicate fail the same way.
    @Transactional
    override fun register(sku: Sku): Offer = repository.add(Offer.register(OfferId(UUID.randomUUID()), sku))

    override fun get(id: OfferId): Offer = repository.findById(id) ?: throw OfferNotFoundException(id)

    // The row lock serializes concurrent discontinuations, so only the first one writes. Orders are never read or
    // written here.
    @Transactional
    override fun discontinue(id: OfferId): Offer {
        val offer = repository.findByIdForUpdate(id) ?: throw OfferNotFoundException(id)
        val discontinued = offer.discontinue() ?: return offer
        return repository.update(discontinued)
    }
}
