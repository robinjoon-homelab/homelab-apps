package homelab.samples.architecture

import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.runApplication
import org.springframework.core.env.StandardEnvironment
import org.springframework.web.context.support.StandardServletEnvironment

@SpringBootApplication
class ArchitectureApplication

fun main() {
    runApplication<ArchitectureApplication> {
        // Keep inherited database, Flyway, profile and network settings out before Boot loads config data.
        val environment = StandardServletEnvironment()
        environment.propertySources.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME)
        environment.propertySources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME)
        setEnvironment(environment)
        setDefaultProperties(mapOf("spring.config.location" to "classpath:/architecture.yaml"))
    }
}
