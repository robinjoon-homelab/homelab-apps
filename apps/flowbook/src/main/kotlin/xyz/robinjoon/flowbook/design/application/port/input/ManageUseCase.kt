package xyz.robinjoon.flowbook.design.application.port.input

import xyz.robinjoon.flowbook.design.application.model.Management
import xyz.robinjoon.flowbook.design.application.model.Receipt
import xyz.robinjoon.flowbook.design.application.model.RequestMark
import xyz.robinjoon.flowbook.design.application.model.Requester

interface ManageUseCase {
    /** [mark]가 있으면 다시 보낸 요청에 처음 결과를 돌려준다. */
    fun manage(
        requester: Requester,
        management: Management,
        mark: RequestMark?,
    ): Receipt
}
