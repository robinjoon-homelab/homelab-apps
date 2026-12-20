package homelab.ai

import homelab.ai.internal.GatewayAiClient

public fun interface AiClient {
    public fun generate(request: AiRequest): AiResponse

    public companion object {
        public fun gateway(apiKey: String): AiClient = GatewayAiClient("https://llm.internal:18443/v1", apiKey)
    }
}
