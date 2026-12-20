package homelab.ai.internal

import com.openai.errors.OpenAIException
import com.openai.errors.OpenAIIoException
import com.openai.errors.OpenAIServiceException
import homelab.ai.AiClient
import homelab.ai.AiException
import homelab.ai.AiFailure
import homelab.ai.AiRequest
import homelab.ai.AiResponse
import org.springframework.ai.chat.client.ChatClient
import org.springframework.ai.chat.messages.SystemMessage
import org.springframework.ai.chat.messages.UserMessage
import org.springframework.ai.chat.metadata.FinishReasonCategory
import org.springframework.ai.chat.model.ChatResponse
import org.springframework.ai.openai.OpenAiChatModel
import org.springframework.ai.openai.OpenAiChatOptions
import org.springframework.ai.openai.responses.HostedTool
import org.springframework.ai.openai.responses.OpenAiResponsesChatModel
import org.springframework.ai.openai.responses.OpenAiResponsesChatOptions
import org.springframework.ai.openai.responses.OpenAiResponsesException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

internal class GatewayAiClient(
    baseUrl: String,
    apiKey: String,
) : AiClient {
    init {
        require(apiKey.isNotBlank()) { "LLM 게이트웨이 키가 필요합니다." }
    }

    // 재시도는 장애 전환 프리셋에만 적용한다. 유료 요청을 두 API로 중복 전송하지 않는다.
    private val chat =
        ChatClient.create(
            OpenAiChatModel
                .builder()
                .options(
                    OpenAiChatOptions
                        .builder()
                        .baseUrl(baseUrl)
                        .apiKey(apiKey)
                        .maxRetries(0)
                        .build(),
                ).build(),
        )
    private val responses =
        ChatClient.create(
            OpenAiResponsesChatModel
                .builder()
                .options(
                    OpenAiResponsesChatOptions
                        .builder()
                        .baseUrl(baseUrl)
                        .apiKey(apiKey)
                        .maxRetries(0)
                        .build(),
                ).build(),
        )

    override fun generate(request: AiRequest): AiResponse {
        val route = request.route()
        return try {
            executeWithFailover(route, request).toAiResponse()
        } catch (failure: OpenAIException) {
            throw sanitizedFailure(failure)
        } catch (failure: OpenAiResponsesException) {
            throw sanitizedFailure(failure)
        }
    }

    private fun executeWithFailover(
        route: Route,
        request: AiRequest,
    ): ChatResponse? =
        try {
            execute(route.endpoint, request)
        } catch (failure: OpenAIServiceException) {
            if (!route.canRetry(failure.statusCode())) throw failure
            execute(route.endpoint, request)
        }

    private fun execute(
        endpoint: Endpoint,
        request: AiRequest,
    ): ChatResponse? {
        val prompt =
            when (endpoint) {
                Endpoint.CHAT -> chat.prompt().options(request.chatOptions())
                Endpoint.RESPONSES -> responses.prompt().options(request.responseOptions())
            }
        request.system?.let { prompt.messages(SystemMessage(it)) }
        return prompt.messages(UserMessage(request.prompt)).call().chatResponse()
    }
}

private fun AiRequest.chatOptions(): OpenAiChatOptions.Builder =
    OpenAiChatOptions
        .builder()
        .model(model)
        .reasoningEffort(options.effort?.name?.lowercase())
        .timeout(options.timeout ?: Endpoint.CHAT.defaultTimeout)
        .maxCompletionTokens(options.maxOutputTokens)
        .stop(options.stopSequence?.let(::listOf))

private fun AiRequest.responseOptions(): OpenAiResponsesChatOptions.Builder {
    val builder =
        OpenAiResponsesChatOptions
            .builder()
            .model(model)
            .reasoningEffort(options.effort?.name?.lowercase())
            .timeout(options.timeout ?: Endpoint.RESPONSES.defaultTimeout)
            .maxOutputTokens(options.maxOutputTokens)
    if (options.webSearch) builder.hostedTools(HostedTool.WebSearch.of())
    return builder
}

private fun ChatResponse?.toAiResponse(): AiResponse {
    val generation = this?.results?.firstOrNull() ?: throw AiException(AiFailure.EMPTY)
    when (generation.metadata.finishReasonCategory) {
        FinishReasonCategory.COMPLETED -> Unit
        FinishReasonCategory.TRUNCATED -> throw AiException(AiFailure.TRUNCATED)
        FinishReasonCategory.FILTERED -> throw AiException(AiFailure.FILTERED)
        else -> throw AiException(AiFailure.INCOMPLETE)
    }
    val text = generation.output.text
    if (text.isNullOrBlank()) throw AiException(AiFailure.EMPTY)
    val usage = metadata.usage
    return AiResponse(text, metadata.model, usage.promptTokens, usage.completionTokens)
}

// SDK 예외 메시지와 원인에는 벤더가 돌려준 입력 원문이 포함될 수 있다.
private fun sanitizedFailure(failure: RuntimeException): AiException =
    when (failure) {
        is OpenAIServiceException -> {
            AiException(AiFailure.HTTP, failure.statusCode())
        }

        is OpenAiResponsesException -> {
            AiException(AiFailure.INCOMPLETE)
        }

        is OpenAIIoException -> {
            AiException(failure.ioFailure())
        }

        else -> {
            AiException(AiFailure.INVALID_RESPONSE)
        }
    }

internal fun OpenAIIoException.ioFailure(): AiFailure {
    // OkHttp의 호출 기한 만료와 Okio의 스레드 인터럽트는 같은 예외 타입을 쓴다.
    val timedOut =
        generateSequence<Throwable>(this) { it.cause }.any {
            it is SocketTimeoutException || (it is InterruptedIOException && it.message == "timeout")
        }
    return if (timedOut) AiFailure.TIMEOUT else AiFailure.TRANSPORT
}
