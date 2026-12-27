package xyz.robinjoon.tosstrading.trading.application.port.output

import xyz.robinjoon.tosstrading.trading.application.model.SealedKeys
import xyz.robinjoon.tosstrading.trading.application.model.TossKeys

interface CredentialVault {
    fun seal(keys: TossKeys): SealedKeys

    fun open(keys: SealedKeys): TossKeys?
}
