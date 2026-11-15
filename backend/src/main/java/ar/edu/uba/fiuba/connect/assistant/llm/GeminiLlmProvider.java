package ar.edu.uba.fiuba.connect.assistant.llm;

import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatMessage;
import ar.edu.uba.fiuba.connect.assistant.api.AssistantDtos.ChatRole;
import ar.edu.uba.fiuba.connect.assistant.application.AssistantPorts.LlmProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Proveedor HTTP para Gemini (solo activo si se configura {@code assistant.llm.api-key} / {@code GEMINI_API_KEY}).
 * Ante ausencia de credenciales o cualquier falla de red devuelve {@link Optional#empty()} para que
 * el generador degrade de forma transparente al fallback determinístico.
 */
@Primary
@Component
public class GeminiLlmProvider implements LlmProvider {

    private static final Logger log = LoggerFactory.getLogger(GeminiLlmProvider.class);
    private static final String BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models";

    private final String apiKey;
    private final String model;
    private final int maxOutputTokens;
    private final RestClient restClient;

    public GeminiLlmProvider(String apiKey, String model) {
        this(apiKey, model, 2048);
    }

    @Autowired
    public GeminiLlmProvider(
            @Value("${assistant.llm.api-key:}") String apiKey,
            @Value("${assistant.llm.model:gemini-2.5-flash}") String model,
            @Value("${assistant.llm.max-output-tokens:2048}") int maxOutputTokens) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = (model == null || model.isBlank()) ? "gemini-2.5-flash" : model.trim();
        this.maxOutputTokens = maxOutputTokens > 0 ? maxOutputTokens : 2048;
        SimpleClientHttpRequestFactory rf = new SimpleClientHttpRequestFactory();
        rf.setConnectTimeout(Duration.ofSeconds(4));
        rf.setReadTimeout(Duration.ofSeconds(12));
        this.restClient = RestClient.builder().requestFactory(rf).build();
    }

    @Override
    public boolean isAvailable() {
        return !apiKey.isBlank();
    }

    @Override
    public String name() {
        return "gemini:" + model;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Optional<String> complete(String systemPrompt, List<ChatMessage> conversation) {
        if (!isAvailable() || conversation == null || conversation.isEmpty()) {
            return Optional.empty();
        }
        try {
            List<Map<String, Object>> contents = new ArrayList<>();
            for (ChatMessage msg : conversation) {
                if (msg == null || msg.content() == null || msg.content().isBlank()) continue;
                String role = msg.role() == ChatRole.ASSISTANT ? "model" : "user";
                contents.add(Map.of(
                        "role", role,
                        "parts", List.of(Map.of("text", msg.content()))
                ));
            }

            Map<String, Object> body = Map.of(
                    "systemInstruction", Map.of("parts", List.of(Map.of("text", systemPrompt))),
                    "contents", contents,
                    "generationConfig", Map.of(
                            "temperature", 0.2,
                            "maxOutputTokens", maxOutputTokens,
                            "thinkingConfig", Map.of("thinkingBudget", 0)
                    )
            );

            Map<String, Object> response = restClient.post()
                    .uri(BASE_URL + "/{model}:generateContent", model)
                    .header("x-goog-api-key", apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(Map.class);

            return extractCandidateText(response);
        } catch (RuntimeException e) {
            log.warn("Error invocando a Gemini ({}); se degrada al fallback determinístico: {}", model, e.getMessage());
            return Optional.empty();
        }
    }

    @SuppressWarnings("unchecked")
    private static Optional<String> extractCandidateText(Map<String, Object> response) {
        if (response == null) return Optional.empty();
        Object candidatesObj = response.get("candidates");
        if (!(candidatesObj instanceof List<?> candidates) || candidates.isEmpty()) return Optional.empty();
        Object first = candidates.get(0);
        if (!(first instanceof Map<?, ?> firstMap)) return Optional.empty();
        Object contentObj = firstMap.get("content");
        if (!(contentObj instanceof Map<?, ?> contentMap)) return Optional.empty();
        Object partsObj = contentMap.get("parts");
        if (!(partsObj instanceof List<?> parts) || parts.isEmpty()) return Optional.empty();
        Object part0 = parts.get(0);
        if (!(part0 instanceof Map<?, ?> partMap)) return Optional.empty();
        Object text = partMap.get("text");
        if (text instanceof String s && !s.isBlank()) {
            return Optional.of(s.trim());
        }
        return Optional.empty();
    }
}
