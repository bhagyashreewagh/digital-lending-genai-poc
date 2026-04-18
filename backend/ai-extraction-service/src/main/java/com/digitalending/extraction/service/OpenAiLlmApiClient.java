package com.digitalending.extraction.service;

import com.digitalending.extraction.config.LlmProperties;
import com.digitalending.extraction.exception.ExtractionException;
import com.digitalending.extraction.model.ExtractedPayStubData;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.util.List;
import java.util.Map;

/**
 * Production LLM client using the OpenAI Chat Completions API with JSON mode.
 *
 * Data classification: only redacted text (post-PiiRedactionService) is transmitted.
 * The Authorization header carries the API key  -  never logged.
 *
 * Prompt engineering notes:
 *   - System prompt instructs the model to return ONLY valid JSON (JSON mode enforced via response_format)
 *   - Temperature 0.1 keeps extraction deterministic
 *   - The model is asked to include a "confidence" field (0-1) in its response
 *
 * Active when spring.profiles.active does NOT contain "mock".
 */
@Slf4j
@Service
@Profile("!mock")
@RequiredArgsConstructor
public class OpenAiLlmApiClient implements LlmApiClient {

    private static final String SYSTEM_PROMPT = """
        You are a financial document data extraction assistant for a regulated mortgage lending platform.
        You will be given the text content of a pay stub that has been pre-processed for compliance
        (some PII values are represented as tokens like [PERSON_0]).

        Extract the following fields and return ONLY a valid JSON object with these exact keys:
        - employerName: string
        - employerId: string or null
        - employeeName: string (use the token value as-is if the name is redacted)
        - payPeriodStart: string (YYYY-MM-DD)
        - payPeriodEnd: string (YYYY-MM-DD)
        - payDate: string (YYYY-MM-DD)
        - grossPay: number
        - netPay: number
        - ytdGrossEarnings: number
        - ytdNetEarnings: number
        - regularHours: number or null
        - overtimeHours: number or null
        - hourlyRate: number or null
        - payFrequency: one of WEEKLY | BIWEEKLY | SEMIMONTHLY | MONTHLY
        - confidence: number between 0.0 and 1.0

        Rules:
        - All monetary values must be numbers (no currency symbols)
        - If a field cannot be determined, use null
        - Never infer or hallucinate values  -  use null for uncertain fields
        - Confidence should reflect your certainty across ALL extracted fields
        """;

    private final WebClient llmWebClient;
    private final LlmProperties props;
    private final ObjectMapper objectMapper;

    @Override
    public ExtractedPayStubData extract(String redactedText, String applicationId) {
        log.info("[OPENAI-LLM] Initiating extraction for applicationId={} model={}", applicationId, props.model());

        Map<String, Object> requestBody = Map.of(
            "model", props.model(),
            "temperature", props.temperature(),
            "response_format", Map.of("type", "json_object"),
            "messages", List.of(
                Map.of("role", "system", "content", SYSTEM_PROMPT),
                Map.of("role", "user", "content", redactedText)
            )
        );

        try {
            String responseJson = llmWebClient.post()
                .uri("/chat/completions")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + props.apiKey())
                .bodyValue(requestBody)
                .retrieve()
                .bodyToMono(String.class)
                .block();

            JsonNode root = objectMapper.readTree(responseJson);
            String content = root
                .path("choices").get(0)
                .path("message")
                .path("content")
                .asText();

            log.debug("[OPENAI-LLM] Raw extraction JSON received for applicationId={}", applicationId);

            return objectMapper.readValue(content, ExtractedPayStubData.class);

        } catch (WebClientResponseException e) {
            log.error("[OPENAI-LLM] API error status={} for applicationId={}", e.getStatusCode(), applicationId);
            throw new ExtractionException("LLM API returned error: " + e.getStatusCode(), e);
        } catch (Exception e) {
            log.error("[OPENAI-LLM] Unexpected error during extraction for applicationId={}", applicationId, e);
            throw new ExtractionException("Failed to parse LLM extraction response", e);
        }
    }
}
