package homelab.architecture

import com.tngtech.archunit.core.domain.JavaClasses
import com.tngtech.archunit.core.importer.ImportOption
import org.assertj.core.api.Assertions.assertThat
import org.springframework.modulith.core.ApplicationModuleDetectionStrategy
import org.springframework.modulith.core.ApplicationModules
import org.springframework.modulith.core.JavaPackage
import java.util.stream.Stream

internal class BusinessModules : ApplicationModuleDetectionStrategy {
    override fun getModuleBasePackages(parent: JavaPackage): Stream<JavaPackage> =
        parent.directSubPackages.stream().filter { it.localName in registered.get() }

    companion object {
        private const val STRATEGY = "spring.modulith.detection-strategy"

        // Spring constructs the strategy without arguments. Bind the inventory only during this scan.
        private val registered = ScopedValue.newInstance<Set<String>>()

        fun verify(
            application: Class<*>,
            contexts: Set<String>,
            production: JavaClasses,
        ) {
            val sources = production.map { it.source.orElseThrow().uri }.toSet()
            val modules = detect(application, contexts, ImportOption { it.asURI() in sources })
            assertThat(modules.map { it.identifier.toString() }).containsExactlyInAnyOrderElementsOf(contexts)
            assertThat(modules.map { it.basePackage.name })
                .containsExactlyInAnyOrderElementsOf(contexts.map { "${application.packageName}.$it" })
            assertThat(modules.filter { it.isOpen }).isEmpty()
            modules.verify()
        }

        private fun detect(
            application: Class<*>,
            contexts: Set<String>,
            sources: ImportOption,
        ): ApplicationModules {
            val previous = System.setProperty(STRATEGY, BusinessModules::class.java.name)
            try {
                return ScopedValue.where(registered, contexts).call<ApplicationModules, RuntimeException> {
                    ApplicationModules.of(application, sources)
                }
            } finally {
                if (previous == null) System.clearProperty(STRATEGY) else System.setProperty(STRATEGY, previous)
            }
        }
    }
}
