package homelab.ai.internal

import homelab.ai.AiOptions
import homelab.ai.AiPresets
import homelab.ai.AiRequest
import java.time.Duration

internal enum class Endpoint(
    val defaultTimeout: Duration,
) {
    CHAT(Duration.ofSeconds(60)),
    RESPONSES(Duration.ofMinutes(3)),
}

internal class Route(
    val endpoint: Endpoint,
    private val failover: Boolean = false,
) {
    fun canRetry(status: Int): Boolean = failover && (status == 429 || status in 500..599)
}

private val openAiPrefixes = listOf("gpt-", "o1", "o3", "o4", "chat-", "chatgpt-", "ft:")
private val snapshot = Regex("-[0-9]{4}-[0-9]{2}-[0-9]{2}$")
private val chatSuffixes = listOf("-chat-latest", "-audio-preview", "-search-preview", "-search-api")
private val nonTextPrefixes =
    listOf(
        "gpt-image-",
        "chatgpt-image-",
        "gpt-live-",
        "gpt-realtime",
        "whisper-",
        "tts-",
        "dall-e-",
        "text-embedding-",
        "omni-moderation-",
    )

internal fun AiRequest.route(): Route {
    require(model.isNotBlank() && model.none { it.isWhitespace() || it.isISOControl() }) { "올바른 모델 ID를 입력하세요." }
    val id = model.substringAfter('/')
    require(id.isNotBlank() && !id.startsWith('/')) { "벤더 접두사 뒤에 모델 ID를 입력하세요." }
    val required = options.requiredEndpoint()
    val route =
        when {
            model == AiPresets.fast || model == AiPresets.smart -> Route(Endpoint.CHAT, failover = true)
            model == AiPresets.research -> Route(Endpoint.RESPONSES)
            model.startsWith("anthropic/") || model.startsWith("claude-") -> Route(Endpoint.CHAT)
            model.startsWith("openai/") -> openAiRoute(id, required)
            openAiPrefixes.any(model::startsWith) -> openAiRoute(model, required)
            else -> throw IllegalArgumentException("모델을 확인하거나 openai/ 또는 anthropic/ 접두사를 사용하세요.")
        }
    require(required == null || route.endpoint == required) { "선택한 모델은 $required 전용 옵션을 지원하지 않습니다." }
    return route
}

private fun AiOptions.requiredEndpoint(): Endpoint? =
    when {
        webSearch -> Endpoint.RESPONSES
        stopSequence != null -> Endpoint.CHAT
        else -> null
    }

private fun openAiRoute(
    id: String,
    required: Endpoint?,
): Route {
    // 분류할 때만 스냅샷 날짜를 없앤다. 요청에는 벤더 접두사와 날짜를 그대로 보낸다.
    val family = id.replace(snapshot, "")
    require(nonTextPrefixes.none(family::startsWith) && "-realtime" !in family && "-transcribe" !in family && !family.endsWith("-tts")) {
        "텍스트 생성 모델을 선택하세요."
    }
    val responsesOnly = family.endsWith("-pro") || "-deep-research" in family || "-codex" in family || family.startsWith("codex-")
    return when {
        family.startsWith("gpt-audio") || chatSuffixes.any(family::endsWith) -> Route(Endpoint.CHAT)
        responsesOnly -> Route(Endpoint.RESPONSES)
        else -> Route(required ?: Endpoint.RESPONSES)
    }
}
