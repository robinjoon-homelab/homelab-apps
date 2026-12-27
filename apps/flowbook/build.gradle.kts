plugins {
    id("homelab.spring-app")
}

group = "xyz.robinjoon"

// 웹은 frontend/ 밖의 두 곳도 읽는다. 바뀌면 다시 빌드하도록 입력으로 알린다.
tasks.named("frontendCheck") {
    inputs.files(layout.projectDirectory.file("look/allowed.json"))
    inputs.files(isolated.rootProject.projectDirectory.file("platform/thymeleaf-kit/src/main/resources/static/ui/tokens.css"))
}
