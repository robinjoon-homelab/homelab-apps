package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.kit.KitDesign

/** 부품의 HTML과 CSS, 토큰 값을 해석해 허용한 것만 썼는지 본다. */
interface LookVerifier {
    fun verify(design: KitDesign): List<Finding>
}
