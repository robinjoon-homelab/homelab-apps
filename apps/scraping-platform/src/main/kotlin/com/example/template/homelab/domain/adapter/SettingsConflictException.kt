package com.example.template.homelab.domain.adapter

class SettingsConflictException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
