package xyz.robinjoon.flowbook.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("access")
data class AccessProperties(
    val owner: String,
    val publicUrl: String,
    val clientDocumentHosts: Set<String>,
)
