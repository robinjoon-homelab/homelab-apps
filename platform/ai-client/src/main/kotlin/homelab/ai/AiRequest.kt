package homelab.ai

import java.time.Duration

public object AiPresets {
    // const로 인라인하면 소비 코드의 프리셋 참조가 바이트코드에서 사라져 ArchUnit이 검사할 수 없다.
    public val fast: String = "fast"
    public val smart: String = "smart"
    public val research: String = "research"
}

public class AiRequest(
    public val model: String,
    public val prompt: String,
    public val system: String? = null,
    public val options: AiOptions = AiOptions(),
) {
    init {
        require(prompt.isNotBlank()) { "프롬프트를 입력하세요." }
        require(system == null || system.isNotBlank()) { "시스템 메시지는 비워 둘 수 없습니다." }
    }
}

public class AiOptions(
    public val effort: ReasoningEffort? = null,
    public val maxOutputTokens: Int? = null,
    public val webSearch: Boolean = false,
    public val stopSequence: String? = null,
    public val timeout: Duration? = null,
) {
    init {
        require(maxOutputTokens == null || maxOutputTokens > 0) { "최대 출력 토큰은 양수여야 합니다." }
        require(stopSequence == null || stopSequence.isNotEmpty()) { "중지 문자열을 입력하세요." }
        require(!webSearch || stopSequence == null) { "웹 검색과 중지 문자열을 함께 사용할 수 없습니다." }
        require(timeout == null || timeout in Duration.ofMillis(1)..Duration.ofMillis(Int.MAX_VALUE.toLong())) {
            "요청 제한 시간은 1~2147483647밀리초 범위로 지정하세요."
        }
    }
}

public enum class ReasoningEffort {
    NONE,
    MINIMAL,
    LOW,
    MEDIUM,
    HIGH,
    XHIGH,
    MAX,
}
