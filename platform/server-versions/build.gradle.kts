plugins {
    `java-platform`
}

javaPlatform { allowDependencies() }

dependencies {
    api(platform(libs.spring.boot.bom))
    constraints {
        api(libs.tomcat.core)
        api(libs.tomcat.el)
        api(libs.tomcat.jasper)
        api(libs.tomcat.websocket)
        runtime(libs.postgresql)
        api(libs.exposed.starter)
        api(libs.exposed.core)
        api(libs.exposed.dao)
        api(libs.exposed.jdbc)
        api(libs.exposed.java.time)
        api(libs.exposed.json)
        api(libs.exposed.transaction)
    }
}
