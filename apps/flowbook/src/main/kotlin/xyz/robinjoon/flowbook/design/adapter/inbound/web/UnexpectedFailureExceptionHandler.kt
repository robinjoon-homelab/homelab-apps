package xyz.robinjoon.flowbook.design.adapter.inbound.web

import org.slf4j.LoggerFactory

/** 예상하지 못한 실패의 최종 경계. 예외 메시지에는 입력 원문이나 SQL이 들어 있을 수 있어 답에도 로그에도 옮기지 않는다. */
internal object UnexpectedFailureExceptionHandler {
    private const val FRAMES = 8
    private val log = LoggerFactory.getLogger(UnexpectedFailureExceptionHandler::class.java)

    // quality-exception: 도구 호출의 최종 오류 경계. 무엇이 실패해도 원문 없이 종류와 위치만 남기고 짧게 답한다.
    @Suppress("TooGenericExceptionCaught")
    fun handle(
        what: String,
        call: () -> Map<String, Any?>,
    ): Map<String, Any?> =
        try {
            call()
        } catch (failure: OutOfMemoryError) {
            // 메모리가 모자라면 답을 만들 수도 없고 다른 요청도 온전하지 않다.
            throw failure
        } catch (failure: Throwable) {
            val chain = generateSequence(failure) { it.cause }.toList()
            val frames = chain.last().stackTrace.take(FRAMES)
            log.error("{} 실패: {} at {}", what, chain.joinToString(" < ") { it.javaClass.name }, frames)
            mapOf("error" to "internal")
        }
}
