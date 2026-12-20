package homelab.ai

public class AiResponse(
    public val text: String,
    public val model: String,
    public val inputTokens: Int?,
    public val outputTokens: Int?,
)

public enum class AiFailure {
    HTTP,
    TIMEOUT,
    TRANSPORT,
    TRUNCATED,
    FILTERED,
    INCOMPLETE,
    EMPTY,
    INVALID_RESPONSE,
}

public class AiException(
    public val reason: AiFailure,
    public val statusCode: Int? = null,
) : RuntimeException("AI 요청 실패 ($reason)")
