package architecturefixtures.good.config;

import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStatelessServerTransport;

interface ChatConfig {
    homelab.ai.AiClient client(homelab.ai.AiOptions options);

    WebMvcStatelessServerTransport transport(WebMvcStatelessServerTransport.Builder builder);
}
