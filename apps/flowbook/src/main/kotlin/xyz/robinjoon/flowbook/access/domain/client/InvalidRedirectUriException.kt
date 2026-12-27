package xyz.robinjoon.flowbook.access.domain.client

import xyz.robinjoon.flowbook.access.domain.InvalidAccessException

class InvalidRedirectUriException(
    message: String,
) : InvalidAccessException(message)
