package homelab.samples.architecture.adapter.inbound.web

import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler

// An unscoped fallback handles failures before MVC selects a controller, including unsupported methods.
@RestControllerAdvice
class ApiExceptionHandler : ResponseEntityExceptionHandler()
