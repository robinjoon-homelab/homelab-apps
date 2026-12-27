package xyz.robinjoon.flowbook.design.application.port.input

import xyz.robinjoon.flowbook.design.application.model.CurrentValue
import xyz.robinjoon.flowbook.design.application.model.LocatedFinding

/** 요청을 들어주지 못한 까닭. 던지면 그때까지 한 저장도 되돌린다. */
sealed class DesignFailure(
    message: String,
) : RuntimeException(message)

/** 없거나 볼 수 없다. 둘을 구별해 알려 주지 않는다. */
class NotFoundException(
    val what: String,
) : DesignFailure("$what not found")

class ForbiddenException : DesignFailure("edit permission required")

/** 규칙을 어겨 아무것도 저장하지 않았다. */
class RejectedException(
    val findings: List<LocatedFinding>,
) : DesignFailure("rejected")

/** 읽은 뒤에 다른 요청이 같은 대상을 바꿔 아무것도 저장하지 않았다. */
class ConflictException(
    val version: Int,
    val current: List<CurrentValue>,
) : DesignFailure("conflict")

/** 읽은 버전을 적지 않았다. */
class BaseRequiredException(
    val version: Int,
) : DesignFailure("base required")

/** 읽었다고 적은 버전이 없다. */
class BaseUnknownException(
    val version: Int,
) : DesignFailure("base unknown")

/** 같은 opId를 다른 내용에 다시 썼다. */
class OperationReusedException : DesignFailure("opId was used for another request")

/** 해결한 스레드에는 사람만 말을 더할 수 있다. */
class ResolvedException : DesignFailure("thread is resolved")

/** 휴지통에 있어 고칠 수 없다. */
class TrashedException : DesignFailure("flow is in the trash")
