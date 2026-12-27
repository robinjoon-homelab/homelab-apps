package xyz.robinjoon.flowbook.design.application.port.output

import xyz.robinjoon.flowbook.design.domain.Finding
import xyz.robinjoon.flowbook.design.domain.kit.KitDesign

/** 부품의 HTML과 CSS, 토큰 값을 해석한다. */
interface LookVerifier {
    /** 허용하지 않은 것. 초안에도 저장하지 않는다. */
    fun verify(design: KitDesign): List<Finding>

    /** 선언했지만 모양에 드러나지 않는 입력값과 상태. 발행할 때만 본다. */
    fun unseen(design: KitDesign): List<Finding>
}
