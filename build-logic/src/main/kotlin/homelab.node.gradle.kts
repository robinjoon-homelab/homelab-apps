plugins {
    id("com.github.node-gradle.node")
}

val catalog = extensions.getByType<VersionCatalogsExtension>().named("libs")
node {
    version.set(catalog.findVersion("node").get().requiredVersion)
    pnpmVersion.set(catalog.findVersion("pnpm").get().requiredVersion)
    download.set(true)
    // The Node Ivy repository belongs to settings, including for standalone app builds.
    distBaseUrl.unset()
    distBaseUrl.unsetConvention()
}

tasks.named("pnpmInstall") { dependsOn(":verifyUiTools") }
