package xyz.robinjoon.flowbook.config

import org.springframework.context.annotation.Configuration
import org.springframework.http.CacheControl
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import java.time.Duration

/**
 * 웹 화면을 정적 파일로 제공한다. 화면은 브라우저 안에서 주소를 바꾸므로 화면 주소를 직접 열어도 같은 파일을 준다.
 *
 * 누가 열 수 있는지와 화면의 보안 정책은 [SecurityConfig]가 정한다.
 */
@Configuration(proxyBeanMethods = false)
class WebPageConfig : WebMvcConfigurer {
    override fun addViewControllers(registry: ViewControllerRegistry) {
        screens.forEach { registry.addViewController(it).setViewName("forward:$PAGE") }
    }

    // assets/의 파일 이름에는 내용의 해시가 들어 있어 바뀌지 않는다. 나머지는 이름이 그대로라 매번 다시 확인하게 한다.
    override fun addResourceHandlers(registry: ResourceHandlerRegistry) {
        registry
            .addResourceHandler("/assets/**")
            .addResourceLocations("classpath:/static/assets/")
            .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
    }

    private companion object {
        const val PAGE = "/index.html"

        /** 웹의 `AppRoutes`와 같아야 하고, [SecurityConfig]의 `screens`에도 있어야 한다. `/`는 Spring Boot가 첫 화면으로 준다. */
        val screens = listOf("/spaces/**", "/flows/**", "/connections")
    }
}
