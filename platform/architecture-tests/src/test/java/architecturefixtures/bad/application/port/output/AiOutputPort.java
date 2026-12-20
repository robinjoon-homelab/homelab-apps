package architecturefixtures.bad.application.port.output;

interface AiOutputPort {
    java.util.List<? extends homelab.ai.AiResponse> generate();
}
