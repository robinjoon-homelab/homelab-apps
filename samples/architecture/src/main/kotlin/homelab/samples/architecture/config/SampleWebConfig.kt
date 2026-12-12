package homelab.samples.architecture.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.core.io.ClassPathResource
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.core.userdetails.UserDetailsService
import org.springframework.security.provisioning.InMemoryUserDetailsManager
import org.springframework.security.web.SecurityFilterChain
import org.springframework.security.web.util.matcher.RequestMatcher
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer

@Configuration(proxyBeanMethods = false)
class SampleWebConfig : WebMvcConfigurer {
    override fun addResourceHandlers(registry: ResourceHandlerRegistry) {
        // bootRun generates the same docs without adding a build directory to the JVM classpath.
        if (!ClassPathResource("static/docs/index.html").exists()) {
            registry.addResourceHandler("/docs/**").addResourceLocations("file:./build/docs/asciidoc/")
        }
    }

    override fun addViewControllers(registry: ViewControllerRegistry) {
        registry.addRedirectViewController("/", "/admin/todos")
    }

    @Bean
    fun users(): UserDetailsService = InMemoryUserDetailsManager()

    @Bean
    fun sampleSecurity(http: HttpSecurity): SecurityFilterChain {
        val foreignHost = RequestMatcher { it.serverName != "127.0.0.1" && it.serverName != "localhost" }
        // Keep CSRF on forms and browser API requests. The documented curl requests have no browser origin.
        val localApi =
            RequestMatcher {
                it.requestURI.startsWith("/api/") && it.getHeader("Origin") == null && it.getHeader("Sec-Fetch-Site") == null
            }
        http.authorizeHttpRequests {
            it.requestMatchers(foreignHost).denyAll()
            it.requestMatchers("/", "/admin/todos/**", "/api/**", "/docs/**", "/ui/**", "/app/**", "/error").permitAll()
            it.anyRequest().denyAll()
        }
        http.csrf { it.ignoringRequestMatchers(localApi) }
        http.logout { it.disable() }
        return http.build()
    }
}
