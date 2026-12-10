package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.models.Reasoning;
import com.openai.models.ReasoningEffort;
import com.openai.models.chat.completions.ChatCompletion;
import com.openai.models.chat.completions.ChatCompletionContentPart;
import com.openai.models.chat.completions.ChatCompletionContentPartImage;
import com.openai.models.chat.completions.ChatCompletionContentPartText;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.chat.completions.ChatCompletionUserMessageParam;
import com.openai.models.responses.EasyInputMessage;
import com.openai.models.responses.Response;
import com.openai.models.responses.ResponseCreateParams;
import com.openai.models.responses.ResponseInputContent;
import com.openai.models.responses.ResponseInputImage;
import com.openai.models.responses.ResponseInputItem;
import com.openai.models.responses.ResponseInputText;
import com.openai.models.responses.ResponseOutputItem;
import com.openai.models.responses.ResponseOutputMessage;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.OpenAiSdkProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Temporary OpenAI Java SDK client for testing alternative OpenAI-compatible gateways
 * (e.g. MoJ AI Gateway at {@code https://ai-gateway.justice.gov.uk} with
 * {@code bedrock-claude-haiku-5-5}) via either the Responses API or Chat Completions API.
 */
@Slf4j
@Component
public class OpenAiSdkClient {

    private static final String TYPE_KEY = "type";
    private static final String TEXT_KEY = "text";
    private static final String IMAGE_URL_KEY = "image_url";
    private static final String URL_KEY = "url";
    private static final String CHAT_MODE = "chat";

    private final OpenAiSdkProperties properties;
    private final Supplier<OpenAIClient> clientSupplier;

    @Autowired
    public OpenAiSdkClient(OpenAiSdkProperties properties) {
        this(properties, null);
    }

    OpenAiSdkClient(OpenAiSdkProperties properties, Supplier<OpenAIClient> clientSupplier) {
        this.properties = properties;
        this.clientSupplier = clientSupplier;
    }

    public String generateContent(String systemInstruction, List<Map<String, Object>> userParts) {
        if (StringUtils.isBlank(properties.getApiKey()) || StringUtils.isBlank(properties.getBaseUrl())) {
            log.warn("OpenAI SDK mode enabled but ai.openai.apiKey or ai.openai.baseUrl is blank; skipping AI call");
            return null;
        }

        long startNanos = System.nanoTime();
        String apiMode = StringUtils.defaultIfBlank(properties.getApiMode(), "responses").trim();
        try {
            OpenAIClient client = buildClient();
            log.info("Calling OpenAI SDK endpoint (mode={}, model={}, parts={})",
                    apiMode, properties.getModel(), userParts == null ? 0 : userParts.size());

            String rawOutput = CHAT_MODE.equalsIgnoreCase(apiMode)
                    ? callChatCompletions(client, systemInstruction, userParts)
                    : callResponsesApi(client, systemInstruction, userParts);

            long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
            log.info("OpenAI SDK call completed (mode={}, model={}, durationMs={})",
                    apiMode, properties.getModel(), durationMs);
            return rawOutput;
        } catch (Exception ex) {
            long durationMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos);
            log.error("OpenAI SDK call failed (mode={}, model={}, durationMs={}): {}",
                    apiMode, properties.getModel(), durationMs, ex.getMessage(), ex);
            return null;
        }
    }

    private OpenAIClient buildClient() {
        if (clientSupplier != null) {
            return clientSupplier.get();
        }
        return OpenAIOkHttpClient.builder()
                .baseUrl(StringUtils.removeEnd(properties.getBaseUrl().trim(), "/"))
                .apiKey(properties.getApiKey().trim())
                .timeout(Duration.ofMillis(Math.max(1_000, properties.getReadTimeoutMs())))
                .maxRetries(Math.max(0, properties.getMaxRetries()))
                .build();
    }

    private String callResponsesApi(OpenAIClient client,
                                    String systemInstruction,
                                    List<Map<String, Object>> userParts) {
        List<ResponseInputContent> contentList = buildResponseInputContent(userParts);
        EasyInputMessage userMessage = EasyInputMessage.builder()
                .role(EasyInputMessage.Role.USER)
                .contentOfResponseInputMessageContentList(contentList)
                .build();

        ResponseCreateParams.Builder paramsBuilder = ResponseCreateParams.builder()
                .model(properties.getModel())
                .maxOutputTokens(Math.max(1L, properties.getMaxOutputTokens()))
                .inputOfResponse(List.of(ResponseInputItem.ofEasyInputMessage(userMessage)));

        if (StringUtils.isNotBlank(systemInstruction)) {
            paramsBuilder.instructions(systemInstruction);
        }
        if (properties.getTemperature() != null) {
            paramsBuilder.temperature(properties.getTemperature());
        }
        if (StringUtils.isNotBlank(properties.getReasoningEffort())) {
            paramsBuilder.reasoning(Reasoning.builder()
                    .effort(ReasoningEffort.of(properties.getReasoningEffort().trim()))
                    .build());
        }

        Response response = client.responses().create(paramsBuilder.build());
        String status = response.status().map(Object::toString).orElse("unknown");
        String usageSummary = response.usage()
                .map(usage -> "input=" + usage.inputTokens() + ", output=" + usage.outputTokens())
                .orElse("unavailable");
        response.incompleteDetails().ifPresent(details ->
                log.warn("OpenAI SDK response was incomplete: {}", details));
        String text = extractResponseText(response);
        log.info("OpenAI SDK response metadata (status={}, usage=[{}], chars={}, endsWithBrace={})",
                status, usageSummary, text == null ? 0 : text.length(), text != null && text.endsWith("}"));
        return text;
    }

    private String callChatCompletions(OpenAIClient client,
                                       String systemInstruction,
                                       List<Map<String, Object>> userParts) {
        ChatCompletionCreateParams.Builder paramsBuilder = ChatCompletionCreateParams.builder()
                .model(properties.getModel())
                .maxCompletionTokens(Math.max(1L, properties.getMaxOutputTokens()));

        if (StringUtils.isNotBlank(systemInstruction)) {
            paramsBuilder.addSystemMessage(systemInstruction);
        }

        List<ChatCompletionContentPart> chatParts = buildChatContentParts(userParts);
        paramsBuilder.addMessage(ChatCompletionUserMessageParam.builder()
                .contentOfArrayOfContentParts(chatParts)
                .build());

        if (properties.getTemperature() != null) {
            paramsBuilder.temperature(properties.getTemperature());
        }
        if (StringUtils.isNotBlank(properties.getReasoningEffort())) {
            paramsBuilder.reasoningEffort(ReasoningEffort.of(properties.getReasoningEffort().trim()));
        }

        ChatCompletion completion = client.chat().completions().create(paramsBuilder.build());
        if (completion.choices().isEmpty()) {
            return null;
        }
        return completion.choices().getFirst().message().content().orElse(null);
    }

    private List<ResponseInputContent> buildResponseInputContent(List<Map<String, Object>> userParts) {
        List<ResponseInputContent> contentList = new ArrayList<>();
        if (userParts == null) {
            return contentList;
        }
        for (Map<String, Object> part : userParts) {
            Object typeObj = part.get(TYPE_KEY);
            if (TEXT_KEY.equals(typeObj) && part.get(TEXT_KEY) instanceof String text) {
                contentList.add(ResponseInputContent.ofInputText(
                        ResponseInputText.builder().text(text).build()));
            } else if (IMAGE_URL_KEY.equals(typeObj) && part.get(IMAGE_URL_KEY) instanceof Map<?, ?> imageMap) {
                Object urlObj = imageMap.get(URL_KEY);
                if (urlObj instanceof String imageUrl && StringUtils.isNotBlank(imageUrl)) {
                    contentList.add(ResponseInputContent.ofInputImage(
                            ResponseInputImage.builder()
                                    .imageUrl(imageUrl)
                                    .detail(ResponseInputImage.Detail.AUTO)
                                    .build()));
                }
            }
        }
        return contentList;
    }

    private List<ChatCompletionContentPart> buildChatContentParts(List<Map<String, Object>> userParts) {
        List<ChatCompletionContentPart> chatParts = new ArrayList<>();
        if (userParts == null) {
            return chatParts;
        }
        for (Map<String, Object> part : userParts) {
            Object typeObj = part.get(TYPE_KEY);
            if (TEXT_KEY.equals(typeObj) && part.get(TEXT_KEY) instanceof String text) {
                chatParts.add(ChatCompletionContentPart.ofText(
                        ChatCompletionContentPartText.builder().text(text).build()));
            } else if (IMAGE_URL_KEY.equals(typeObj) && part.get(IMAGE_URL_KEY) instanceof Map<?, ?> imageMap) {
                Object urlObj = imageMap.get(URL_KEY);
                if (urlObj instanceof String imageUrl && StringUtils.isNotBlank(imageUrl)) {
                    chatParts.add(ChatCompletionContentPart.ofImageUrl(
                            ChatCompletionContentPartImage.builder()
                                    .imageUrl(ChatCompletionContentPartImage.ImageUrl.builder()
                                            .url(imageUrl)
                                            .build())
                                    .build()));
                }
            }
        }
        return chatParts;
    }

    private String extractResponseText(Response response) {
        StringBuilder builder = new StringBuilder();
        for (ResponseOutputItem item : response.output()) {
            item.message().ifPresent(message -> {
                for (ResponseOutputMessage.Content content : message.content()) {
                    content.outputText().ifPresent(outputText -> builder.append(outputText.text()));
                }
            });
        }
        String text = builder.toString().trim();
        return text.isEmpty() ? null : text;
    }
}
