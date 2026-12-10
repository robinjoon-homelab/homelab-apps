package com.example.template.homelab.application.model

import com.example.template.homelab.domain.adapter.OutputSettings
import java.util.UUID

data class Delivery(
    val id: UUID,
    val settings: OutputSettings,
    val payload: String,
)
