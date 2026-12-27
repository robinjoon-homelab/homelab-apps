package xyz.robinjoon.tosstrading.config

import org.springframework.boot.test.context.TestComponent
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Import
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.setup.DefaultMockMvcBuilder
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.context.WebApplicationContext
import org.springframework.web.servlet.config.annotation.EnableWebMvc
import org.thymeleaf.spring6.SpringTemplateEngine
import org.thymeleaf.spring6.view.ThymeleafViewResolver
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver
import xyz.robinjoon.tosstrading.trading.adapter.inbound.web.AdminLoginController
import java.time.Clock

internal fun securedMockMvc(context: WebApplicationContext): MockMvc =
    MockMvcBuilders.webAppContextSetup(context).apply<DefaultMockMvcBuilder>(springSecurity()).build()

@TestConfiguration(proxyBeanMethods = false)
@EnableWebMvc
@EnableWebSecurity
@Import(AdminSecurityConfig::class, AdminLoginController::class, AdminSecurityProbeController::class)
class AdminSecurityProbeConfig {
    @Bean
    fun clock(): Clock = Clock.systemUTC()

    @Bean
    fun loginViewResolver(): ThymeleafViewResolver {
        val templates = ClassLoaderTemplateResolver()
        templates.prefix = "templates/"
        templates.suffix = ".html"
        templates.characterEncoding = "UTF-8"
        val engine = SpringTemplateEngine()
        engine.setTemplateResolver(templates)
        val resolver = ThymeleafViewResolver()
        resolver.templateEngine = engine
        resolver.characterEncoding = "UTF-8"
        return resolver
    }
}

@TestComponent
@RestController
class AdminSecurityProbeController {
    @GetMapping("/", "/settings", "/actuator/health", "/actuator/health/readiness", "/ui/tokens.css")
    fun read(): String = "ok"

    @PostMapping("/settings")
    fun write(): String = "ok"
}
