package xyz.robinjoon.flowbook.config

import jakarta.servlet.FilterChain
import jakarta.servlet.http.HttpFilter
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.actuate.autoconfigure.endpoint.web.WebEndpointProperties
import org.springframework.boot.actuate.autoconfigure.web.server.ConditionalOnManagementPort
import org.springframework.boot.actuate.autoconfigure.web.server.ManagementPortType
import org.springframework.boot.actuate.endpoint.web.EndpointLinksResolver
import org.springframework.boot.actuate.endpoint.web.EndpointMapping
import org.springframework.boot.actuate.endpoint.web.EndpointMediaTypes
import org.springframework.boot.actuate.endpoint.web.WebEndpointsSupplier
import org.springframework.boot.autoconfigure.condition.ConditionalOnCloudPlatform
import org.springframework.boot.cloud.CloudPlatform
import org.springframework.boot.webmvc.actuate.endpoint.web.WebMvcEndpointHandlerMapping
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.core.env.Environment

@Configuration(proxyBeanMethods = false)
@ConditionalOnCloudPlatform(CloudPlatform.KUBERNETES)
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
        val endpoints = supplier.endpoints.filter { it.endpointId.toString() == "health" }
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

// 관리 컨텍스트의 imports로만 등록해 서비스 포트의 인증 체인을 건드리지 않는다.
@ConditionalOnManagementPort(ManagementPortType.DIFFERENT)
@Order(Ordered.HIGHEST_PRECEDENCE)
internal class PrometheusOnlyFilter : HttpFilter() {
    override fun doFilter(
        request: HttpServletRequest,
        response: HttpServletResponse,
        chain: FilterChain,
    ) {
        if (request.method == "GET" && request.requestURI == "/actuator/prometheus") {
            chain.doFilter(request, response)
        } else {
            response.status = HttpServletResponse.SC_NOT_FOUND
        }
    }
}
