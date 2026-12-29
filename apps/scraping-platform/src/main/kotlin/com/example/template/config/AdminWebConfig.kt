package com.example.template.config

import com.example.template.adapter.inbound.web.WebSecurityHeadersFilter
import homelab.admin.login.CentralLoginProperties
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.boot.web.servlet.FilterRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.Ordered
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

private const val ADAPTERS_PATH = "/admin/adapters"

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(CentralLoginProperties::class)
class AdminWebConfig(
    private val centralLogin: CentralLoginProperties,
) : WebMvcConfigurer {
    override fun addViewControllers(registry: ViewControllerRegistry) {
        registry.addViewController(ADMIN_LOGIN_PATH).setViewName(if (centralLogin.enabled) "app/central-login" else "app/login")
        registry.addRedirectViewController("/", ADAPTERS_PATH)
        registry.addRedirectViewController("/admin", ADAPTERS_PATH)
    }

    // Runs before the security chain, so that its 302 and 403 responses carry the headers too.
    @Bean
    fun webSecurityHeadersFilterRegistration(): FilterRegistrationBean<WebSecurityHeadersFilter> =
        FilterRegistrationBean(WebSecurityHeadersFilter()).apply { order = Ordered.HIGHEST_PRECEDENCE }
}
