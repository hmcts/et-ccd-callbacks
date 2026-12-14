package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import com.azure.core.credential.AccessToken;
import com.azure.core.credential.TokenCredential;
import com.azure.core.credential.TokenRequestContext;
import com.azure.identity.DefaultAzureCredentialBuilder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestTemplate;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiAttachmentProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.OpenAiSdkProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiDocumentAttachment;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Slf4j
@Component
public class AiGatewayClient {

    private static final String SUBSCRIPTION_KEY_HEADER = "Ocp-Apim-Subscription-Key";
    private static final String CONTENT_KEY = "content";
    private static final String JSON_CODE_BLOCK_PREFIX = "```json";
    private static final String CODE_BLOCK_PREFIX = "```";
    private static final long INITIAL_BACKOFF_MS = 1_000L;

    private final AiGatewayProperties properties;
    private final AiAttachmentExtractor attachmentExtractor;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final TokenCredential tokenCredential;
    private final MeterRegistry meterRegistry;
    private final OpenAiSdkProperties openAiSdkProperties;
    private final OpenAiSdkClient openAiSdkClient;

    @Autowired
    public AiGatewayClient(AiGatewayProperties properties,
                           AiAttachmentExtractor attachmentExtractor,
                           ObjectMapper objectMapper,
                           @Autowired(required = false) MeterRegistry meterRegistry,
                           @Autowired(required = false) OpenAiSdkProperties openAiSdkProperties,
                           @Autowired(required = false) OpenAiSdkClient openAiSdkClient) {
        this(properties, attachmentExtractor, buildRestTemplate(properties), objectMapper,
                new DefaultAzureCredentialBuilder().build(), meterRegistry, openAiSdkProperties, openAiSdkClient);
    }

    AiGatewayClient(AiGatewayProperties properties,
                    RestTemplate restTemplate,
                    ObjectMapper objectMapper,
                    TokenCredential tokenCredential) {
        this(properties, new AiAttachmentExtractor(new AiAttachmentProperties()), restTemplate, objectMapper,
                tokenCredential, null, null, null);
    }

    AiGatewayClient(AiGatewayProperties properties,
                    AiAttachmentExtractor attachmentExtractor,
                    RestTemplate restTemplate,
                    ObjectMapper objectMapper,
                    TokenCredential tokenCredential) {
        this(properties, attachmentExtractor, restTemplate, objectMapper, tokenCredential, null, null, null);
    }

    AiGatewayClient(AiGatewayProperties properties,
                    AiAttachmentExtractor attachmentExtractor,
                    RestTemplate restTemplate,
                    ObjectMapper objectMapper,
                    TokenCredential tokenCredential,
                    MeterRegistry meterRegistry) {
        this(properties, attachmentExtractor, restTemplate, objectMapper, tokenCredential, meterRegistry, null, null);
    }

    AiGatewayClient(AiGatewayProperties properties,
                    AiAttachmentExtractor attachmentExtractor,
                    RestTemplate restTemplate,
                    ObjectMapper objectMapper,
                    TokenCredential tokenCredential,
                    MeterRegistry meterRegistry,
                    OpenAiSdkProperties openAiSdkProperties,
                    OpenAiSdkClient openAiSdkClient) {
        this.properties = properties;
        this.attachmentExtractor = attachmentExtractor;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.tokenCredential = tokenCredential;
        this.meterRegistry = meterRegistry;
        this.openAiSdkProperties = openAiSdkProperties;
        this.openAiSdkClient = openAiSdkClient;
    }

    /**
     * Calls the HMCTS AI Gateway Chat Completions endpoint with a static system instruction,
     * dynamic case prompt, and converted/extracted document attachments.
     *
     * @param systemInstruction Static system rules and JSON schema (prefix-cached by Azure OpenAI)
     * @param prompt Dynamic user prompt text containing claim facts
     * @param attachments List of binary file attachments (ET1, Particulars, ACAS certificates)
     * @return Raw JSON text response from the model, or null if unavailable/failed
     */
    public String generateContent(String systemInstruction,
                                  String prompt,
                                  List<AiDocumentAttachment> attachments) {
        if (openAiSdkProperties != null && openAiSdkProperties.isEnabled()) {
            if (openAiSdkClient == null) {
                log.warn("OpenAI SDK mode enabled but OpenAiSdkClient is not wired; skipping AI call");
                return null;
            }
            List<Map<String, Object>> userParts = attachmentExtractor.buildUserParts(prompt, attachments);
            return stripMarkdownCodeFences(openAiSdkClient.generateContent(systemInstruction, userParts));
        }

        if (StringUtils.isBlank(properties.getSubscriptionKey())
                || StringUtils.isBlank(properties.getGatewayClientId())) {
            log.warn("AI Gateway subscription key or client ID is not configured; skipping AI call");
            return null;
        }

        try {
            String bearerToken = fetchAccessToken();
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(bearerToken);
            headers.set(SUBSCRIPTION_KEY_HEADER, properties.getSubscriptionKey());

            Map<String, Object> requestBody = buildRequestBody(systemInstruction, prompt, attachments);
            log.info("Calling AI Gateway model={} with {} attachment(s)",
                    properties.getModel(), attachments == null ? 0 : attachments.size());
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(requestBody, headers);
            String url = buildChatCompletionsUrl();

            return executeWithRetry(url, entity);
        } catch (Exception ex) {
            log.error("Error communicating with HMCTS AI Gateway: {}", ex.getMessage(), ex);
            return null;
        }
    }

    private String fetchAccessToken() {
        String scope = "api://" + properties.getGatewayClientId().trim() + "/.default";
        TokenRequestContext context = new TokenRequestContext().addScopes(scope);
        AccessToken token = tokenCredential.getTokenSync(context);
        if (token == null || StringUtils.isBlank(token.getToken())) {
            throw new IllegalStateException("Acquired empty Entra ID access token for AI Gateway");
        }
        return token.getToken();
    }

    private String buildChatCompletionsUrl() {
        String baseUrl = StringUtils.removeEnd(StringUtils.trimToEmpty(properties.getBaseUrl()), "/");
        return String.format("%s/ai/platform/v1/chat/completions?api-version=%s",
                baseUrl, properties.getApiVersion());
    }

    private Map<String, Object> buildRequestBody(String systemInstruction,
                                                 String prompt,
                                                 List<AiDocumentAttachment> attachments) {
        List<Map<String, Object>> messages = new ArrayList<>();
        if (StringUtils.isNotBlank(systemInstruction)) {
            messages.add(Map.of("role", "system", CONTENT_KEY, systemInstruction));
        }
        messages.add(Map.of("role", "user", CONTENT_KEY, attachmentExtractor.buildUserParts(prompt, attachments)));

        Map<String, Object> requestBody = new HashMap<>();
        requestBody.put("model", properties.getModel());
        if (properties.getTemperature() != null) {
            requestBody.put("temperature", properties.getTemperature());
        }
        if (StringUtils.isNotBlank(properties.getReasoningEffort())) {
            requestBody.put("reasoning_effort", properties.getReasoningEffort().trim());
        }
        requestBody.put("response_format", Map.of("type", "json_object"));
        requestBody.put("messages", messages);
        return requestBody;
    }

    private String executeWithRetry(String url, HttpEntity<Map<String, Object>> entity) {
        int maxAttempts = Math.max(1, properties.getMaxRetries() + 1);
        long startNanos = System.nanoTime();
        String outcome = "error";
        try {
            for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                try {
                    ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.POST, entity, String.class);
                    if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                        outcome = "success";
                        long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
                        log.info("AI Gateway call succeeded (model={}, attempt={}/{}, durationMs={})",
                                properties.getModel(), attempt, maxAttempts, durationMs);
                        return extractTextFromResponse(response.getBody());
                    }
                    outcome = "non_2xx";
                    log.error("AI Gateway returned non-success response: status={}", response.getStatusCode());
                    return null;
                } catch (HttpClientErrorException.TooManyRequests ex) {
                    outcome = "rate_limited";
                    String retryAfter = ex.getResponseHeaders() != null
                            ? ex.getResponseHeaders().getFirst(HttpHeaders.RETRY_AFTER)
                            : null;
                    log.warn("AI Gateway rate limited (429, retryAfter={}); failing fast so DB queue retries "
                            + "after cooldown: {}", retryAfter, ex.getMessage());
                    return null;
                } catch (HttpServerErrorException ex) {
                    outcome = "server_error";
                    if (!shouldRetryTransientError(attempt, maxAttempts, outcome, "5xx", ex)) {
                        return null;
                    }
                } catch (HttpClientErrorException ex) {
                    outcome = "client_error";
                    throw ex;
                }
            }
            return null;
        } finally {
            recordRequestMetric(outcome, System.nanoTime() - startNanos);
        }
    }

    private boolean shouldRetryTransientError(int attempt,
                                              int maxAttempts,
                                              String outcome,
                                              String retryReason,
                                              Exception ex) {
        if (attempt == maxAttempts) {
            log.error("AI Gateway request failed after {} attempts (outcome={}): {}",
                    attempt, outcome, ex.getMessage());
            return false;
        }
        recordRetryMetric(retryReason);
        log.warn("AI Gateway transient error (attempt {}/{}, outcome={}): {}",
                attempt, maxAttempts, outcome, ex.getMessage());
        sleepBackoff(attempt);
        return true;
    }

    private void recordRequestMetric(String outcome, long durationNanos) {
        if (meterRegistry == null) {
            return;
        }
        String model = StringUtils.defaultIfBlank(properties.getModel(), "unknown");
        Timer.builder("et.ai.gateway.request.duration")
                .description("Duration of HMCTS AI Gateway Chat Completions requests")
                .tag("model", model)
                .tag("outcome", outcome)
                .register(meterRegistry)
                .record(durationNanos, TimeUnit.NANOSECONDS);
    }

    private void recordRetryMetric(String reason) {
        if (meterRegistry == null) {
            return;
        }
        String model = StringUtils.defaultIfBlank(properties.getModel(), "unknown");
        meterRegistry.counter("et.ai.gateway.retries", "model", model, "reason", reason).increment();
    }

    private void sleepBackoff(int attempt) {
        try {
            Thread.sleep(INITIAL_BACKOFF_MS * attempt);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private String extractTextFromResponse(String responseBody) {
        try {
            JsonNode rootNode = objectMapper.readTree(responseBody);
            recordTokenUsageMetrics(rootNode.path("usage"));
            JsonNode choices = rootNode.path("choices");
            if (choices.isArray() && !choices.isEmpty()) {
                JsonNode contentNode = choices.get(0).path("message").path("content");
                if (!contentNode.isMissingNode() && !contentNode.isNull()) {
                    return stripMarkdownCodeFences(contentNode.asText());
                }
            }
            log.warn("AI Gateway response did not contain expected choices[0].message.content structure");
            return null;
        } catch (Exception ex) {
            log.error("Failed to parse AI Gateway response JSON: {}", ex.getMessage(), ex);
            return null;
        }
    }

    private void recordTokenUsageMetrics(JsonNode usageNode) {
        if (usageNode == null || usageNode.isMissingNode() || usageNode.isNull()) {
            return;
        }
        long promptTokens = usageNode.path("prompt_tokens").asLong(0L);
        long completionTokens = usageNode.path("completion_tokens").asLong(0L);
        long cachedTokens = usageNode.path("prompt_tokens_details").path("cached_tokens").asLong(0L);
        long reasoningTokens = usageNode.path("completion_tokens_details").path("reasoning_tokens").asLong(0L);
        String model = StringUtils.defaultIfBlank(properties.getModel(), "unknown");

        log.info("AI Gateway token usage (model={}, prompt={}, cached={}, completion={}, reasoning={})",
                model, promptTokens, cachedTokens, completionTokens, reasoningTokens);

        if (meterRegistry == null) {
            return;
        }
        incrementTokenCounter(model, "prompt", promptTokens);
        incrementTokenCounter(model, "completion", completionTokens);
        incrementTokenCounter(model, "cached", cachedTokens);
        incrementTokenCounter(model, "reasoning", reasoningTokens);
    }

    private void incrementTokenCounter(String model, String type, long tokens) {
        if (tokens > 0) {
            meterRegistry.counter("et.ai.gateway.tokens", "model", model, "type", type).increment(tokens);
        }
    }

    private String stripMarkdownCodeFences(String rawText) {
        if (StringUtils.isBlank(rawText)) {
            return rawText;
        }
        String trimmed = rawText.trim();
        if (trimmed.startsWith(JSON_CODE_BLOCK_PREFIX)) {
            trimmed = trimmed.substring(JSON_CODE_BLOCK_PREFIX.length()).trim();
        } else if (trimmed.startsWith(CODE_BLOCK_PREFIX)) {
            trimmed = trimmed.substring(CODE_BLOCK_PREFIX.length()).trim();
        }
        if (trimmed.endsWith(CODE_BLOCK_PREFIX)) {
            trimmed = trimmed.substring(0, trimmed.length() - CODE_BLOCK_PREFIX.length()).trim();
        }
        return trimmed;
    }

    private static RestTemplate buildRestTemplate(AiGatewayProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.getConnectTimeoutMs());
        factory.setReadTimeout(properties.getReadTimeoutMs());
        return new RestTemplate(factory);
    }
}
