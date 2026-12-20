package architecturefixtures.good.adapter.outbound.chat;

interface ChatAdapter {
    homelab.ai.AiResponse send(homelab.ai.AiClient client, homelab.ai.AiRequest request, homelab.ai.AiOptions options);
}
