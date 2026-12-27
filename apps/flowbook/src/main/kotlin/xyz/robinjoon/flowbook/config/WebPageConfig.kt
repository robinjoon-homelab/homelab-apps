package xyz.robinjoon.flowbook.config

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.context.annotation.Configuration
import org.springframework.http.CacheControl
import org.springframework.web.servlet.HandlerInterceptor
import org.springframework.web.servlet.config.annotation.InterceptorRegistry
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import java.time.Duration

/** 웹 화면을 정적 파일로 제공한다. 화면은 브라우저 안에서 주소를 바꾸므로 화면 주소를 직접 열어도 같은 파일을 준다. */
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

    // 화면 주소는 모두 이 파일로 넘어오므로 여기에만 붙이면 된다.
    override fun addInterceptors(registry: InterceptorRegistry) {
        registry.addInterceptor(PagePolicy).addPathPatterns(PAGE)
    }

    /**
     * 에이전트가 쓴 부품 모양을 그리는 화면이다. 웹의 거르기에 틈이 있어도 인라인 스크립트가 돌거나 외부 주소를 부르지 못하게 한다.
     * 시안의 스타일은 스크립트로 만든 스타일시트라서 인라인 스타일을 허용하지 않아도 된다.
     */
    private object PagePolicy : HandlerInterceptor {
        private val policy =
            listOf(
                "default-src 'none'",
                "script-src 'self'",
                "style-src 'self'",
                "img-src 'self'",
                "font-src 'self'",
                "connect-src 'self'",
                "base-uri 'none'",
                "form-action 'self'",
                "frame-ancestors 'none'",
            ).joinToString("; ")

        override fun preHandle(
            request: HttpServletRequest,
            response: HttpServletResponse,
            handler: Any,
        ): Boolean {
            response.setHeader("Content-Security-Policy", policy)
            return true
        }
    }

    private companion object {
        const val PAGE = "/index.html"

        /** 웹의 `AppRoutes`와 같아야 한다. `/`는 Spring Boot가 첫 화면으로 준다. */
        val screens = listOf("/spaces/**", "/flows/**", "/connections")
    }
}
