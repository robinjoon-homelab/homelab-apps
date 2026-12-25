package xyz.robinjoon.notionblog.config

import org.springframework.boot.actuate.autoconfigure.endpoint.web.WebEndpointProperties
import org.springframework.boot.actuate.autoconfigure.web.server.ManagementPortType
import org.springframework.boot.actuate.endpoint.web.EndpointLinksResolver
import org.springframework.boot.actuate.endpoint.web.EndpointMapping
import org.springframework.boot.actuate.endpoint.web.EndpointMediaTypes
import org.springframework.boot.actuate.endpoint.web.WebEndpointsSupplier
import org.springframework.boot.webmvc.actuate.endpoint.web.WebMvcEndpointHandlerMapping
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Profile
import org.springframework.core.env.Environment

@Configuration(proxyBeanMethods = false)
@Profile("prod")
internal class ManagementConfig {
    // 서비스 포트의 매핑이 관리 서버의 기본 Actuator 매핑 생성을 막지 않도록 기본 후보에서 제외한다.
    @Bean(defaultCandidate = false)
    fun publicActuatorMapping(
        environment: Environment,
        supplier: WebEndpointsSupplier,
        mediaTypes: EndpointMediaTypes,
        properties: WebEndpointProperties,
    ): WebMvcEndpointHandlerMapping {
        check(ManagementPortType.get(environment) == ManagementPortType.DIFFERENT) {
            "운영 지표를 노출하려면 별도 관리 포트가 필요합니다."
        }
        val endpoints = supplier.endpoints.filter { it.endpointId.toString() in setOf("health", "info") }
        return WebMvcEndpointHandlerMapping(
            EndpointMapping(properties.basePath),
            endpoints,
            mediaTypes,
            null,
            EndpointLinksResolver(endpoints, properties.basePath),
            properties.discovery.isEnabled,
        )
    }
}
