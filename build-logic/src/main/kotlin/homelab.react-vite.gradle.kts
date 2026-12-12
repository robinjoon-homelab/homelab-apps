import com.github.gradle.node.pnpm.task.PnpmInstallTask
import com.github.gradle.node.pnpm.task.PnpmTask
import org.springframework.boot.gradle.tasks.bundling.BootJar

plugins {
    id("homelab.node")
}

val frontend = layout.projectDirectory.dir("frontend")
val dist = frontend.dir("dist")

node { nodeProjectDir.set(frontend) }

tasks.named<PnpmInstallTask>("pnpmInstall") {
    args.set(listOf("--frozen-lockfile"))
    inputs.file(frontend.file("pnpm-lock.yaml"))
}

val frontendCheck =
    tasks.register<PnpmTask>("frontendCheck") {
        dependsOn("pnpmInstall")
        args.set(listOf("check"))
        inputs.files(
            frontend.asFileTree.matching {
                exclude("node_modules/**", "dist/**", "**/*.tsbuildinfo")
            },
        )
        outputs.dir(dist)
    }

tasks.named("check") { dependsOn(frontendCheck) }
tasks.named<BootJar>("bootJar") {
    from(frontendCheck) { into("BOOT-INF/classes/static") }
}
