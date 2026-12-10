package com.example.template.homelab.application.model

import com.example.template.homelab.domain.adapter.APP_OUTPUT_SCHEMA
import com.example.template.homelab.domain.adapter.AppColumnType
import com.example.template.homelab.domain.adapter.AppOutputTable
import com.example.template.homelab.domain.adapter.TypeParameter
import java.util.UUID

data class AppOutputCatalog(
    val available: Boolean,
    val tables: List<AppOutputTable>,
    val database: String? = null,
    val schema: String = APP_OUTPUT_SCHEMA,
    val types: List<AppTypeOption> = AppColumnType.entries.map { AppTypeOption(it, it.label, it.parameter, it.allowsArray) },
)

data class AppTypeOption(
    val type: AppColumnType,
    val label: String,
    val parameter: TypeParameter,
    val allowsArray: Boolean,
)

data class RegisteredAppOutputTable(
    val definition: AppOutputTable,
    val token: UUID,
)
