package uk.gov.hmcts.ethos.replacement.docmosis.service.ai;

import com.openai.client.OpenAIClient;
import com.openai.models.chat.completions.ChatCompletion;
import com.openai.models.chat.completions.ChatCompletionCreateParams;
import com.openai.models.chat.completions.ChatCompletionMessage;
import com.openai.models.responses.Response;
import com.openai.models.responses.ResponseCreateParams;
import com.openai.models.responses.ResponseOutputItem;
import com.openai.models.responses.ResponseOutputMessage;
import com.openai.models.responses.ResponseOutputText;
import com.openai.models.responses.ResponseStatus;
import com.openai.models.responses.ResponseUsage;
import com.openai.services.blocking.ChatService;
import com.openai.services.blocking.ResponseService;
import com.openai.services.blocking.chat.ChatCompletionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.OpenAiSdkProperties;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OpenAiSdkClientTest {

    @Mock
    private OpenAIClient openAiClient;
    @Mock
    private ResponseService responseService;
    @Mock
    private ChatService chatService;
    @Mock
    private ChatCompletionService completionService;

    private OpenAiSdkProperties properties;
    private OpenAiSdkClient sdkClient;

    @BeforeEach
    void setUp() {
        properties = new OpenAiSdkProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("https://ai-gateway.justice.gov.uk/v1/");
        properties.setApiKey("test-api-key");
        properties.setModel("bedrock-claude-haiku-5-5");
        properties.setApiMode("responses");
        properties.setMaxOutputTokens(8_192L);
        properties.setReadTimeoutMs(30_000);
        sdkClient = new OpenAiSdkClient(properties, () -> openAiClient);
    }

    @Test
    void generateContent_returnsNullWhenCredentialsMissing() {
        properties.setApiKey(" ");
        assertThat(sdkClient.generateContent("sys", List.of())).isNull();

        properties.setApiKey("test-api-key");
        properties.setBaseUrl("");
        assertThat(sdkClient.generateContent("sys", List.of())).isNull();
        verifyNoInteractions(openAiClient);
    }

    @Test
    void generateContent_responsesMode_extractsTextAndSendsMultimodalParts() {
        properties.setTemperature(0.2);
        properties.setReasoningEffort("low");
        when(openAiClient.responses()).thenReturn(responseService);

        Response response = mock(Response.class);
        ResponseUsage usage = mock(ResponseUsage.class);
        when(usage.inputTokens()).thenReturn(1_200L);
        when(usage.outputTokens()).thenReturn(350L);
        when(response.status()).thenReturn(Optional.of(ResponseStatus.COMPLETED));
        when(response.usage()).thenReturn(Optional.of(usage));
        Response.IncompleteDetails incomplete = mock(Response.IncompleteDetails.class);
        when(response.incompleteDetails()).thenReturn(Optional.of(incomplete));

        ResponseOutputText outputText = mock(ResponseOutputText.class);
        when(outputText.text()).thenReturn("{\"ok\":true}");
        ResponseOutputMessage.Content content = mock(ResponseOutputMessage.Content.class);
        when(content.outputText()).thenReturn(Optional.of(outputText));
        ResponseOutputMessage message = mock(ResponseOutputMessage.class);
        when(message.content()).thenReturn(List.of(content));
        ResponseOutputItem outputItem = mock(ResponseOutputItem.class);
        when(outputItem.message()).thenReturn(Optional.of(message));
        when(response.output()).thenReturn(List.of(outputItem));

        when(responseService.create(any(ResponseCreateParams.class))).thenReturn(response);

        List<Map<String, Object>> parts = List.of(
                Map.of("type", "text", "text", "Claim details"),
                Map.of("type", "image_url", "image_url", Map.of("url", "data:image/png;base64,AAAA")),
                Map.of("type", "image_url", "image_url", Map.of("url", " ")),
                Map.of("type", "other", "text", "ignored")
        );

        String result = sdkClient.generateContent("System rules", parts);

        assertThat(result).isEqualTo("{\"ok\":true}");
        ArgumentCaptor<ResponseCreateParams> captor = ArgumentCaptor.forClass(ResponseCreateParams.class);
        verify(responseService).create(captor.capture());
        assertThat(captor.getValue().instructions()).contains("System rules");
        assertThat(captor.getValue().temperature()).contains(0.2);
        assertThat(captor.getValue().maxOutputTokens()).contains(8_192L);
        assertThat(captor.getValue().reasoning()).isPresent();
    }

    @Test
    void generateContent_responsesMode_returnsNullWhenOutputEmpty() {
        when(openAiClient.responses()).thenReturn(responseService);
        Response response = mock(Response.class);
        when(response.status()).thenReturn(Optional.empty());
        when(response.usage()).thenReturn(Optional.empty());
        when(response.incompleteDetails()).thenReturn(Optional.empty());
        when(response.output()).thenReturn(List.of());
        when(responseService.create(any(ResponseCreateParams.class))).thenReturn(response);

        String result = sdkClient.generateContent("", null);

        assertThat(result).isNull();
    }

    @Test
    void generateContent_chatMode_sendsMultimodalPartsAndReturnsContent() {
        properties.setApiMode("chat");
        properties.setTemperature(0.1);
        properties.setReasoningEffort("low");
        when(openAiClient.chat()).thenReturn(chatService);
        when(chatService.completions()).thenReturn(completionService);

        ChatCompletion completion = mock(ChatCompletion.class);
        ChatCompletion.Choice choice = mock(ChatCompletion.Choice.class);
        ChatCompletionMessage msg = mock(ChatCompletionMessage.class);
        when(msg.content()).thenReturn(Optional.of("{\"chat\":true}"));
        when(choice.message()).thenReturn(msg);
        when(completion.choices()).thenReturn(List.of(choice));
        when(completionService.create(any(ChatCompletionCreateParams.class))).thenReturn(completion);

        List<Map<String, Object>> parts = List.of(
                Map.of("type", "text", "text", "Prompt"),
                Map.of("type", "image_url", "image_url", Map.of("url", "data:image/jpeg;base64,BBBB")),
                Map.of("type", "image_url", "image_url", Map.of("url", ""))
        );

        String result = sdkClient.generateContent("System", parts);

        assertThat(result).isEqualTo("{\"chat\":true}");
        ArgumentCaptor<ChatCompletionCreateParams> captor = ArgumentCaptor.forClass(ChatCompletionCreateParams.class);
        verify(completionService).create(captor.capture());
        assertThat(captor.getValue().temperature()).contains(0.1);
        assertThat(captor.getValue().maxCompletionTokens()).contains(8_192L);
        assertThat(captor.getValue().reasoningEffort()).isPresent();
    }

    @Test
    void generateContent_chatMode_returnsNullWhenNoChoices() {
        properties.setApiMode("chat");
        when(openAiClient.chat()).thenReturn(chatService);
        when(chatService.completions()).thenReturn(completionService);

        ChatCompletion completion = mock(ChatCompletion.class);
        when(completion.choices()).thenReturn(List.of());
        when(completionService.create(any(ChatCompletionCreateParams.class))).thenReturn(completion);

        assertThat(sdkClient.generateContent(null, null)).isNull();
    }

    @Test
    void generateContent_returnsNullWhenClientThrowsException() {
        when(openAiClient.responses()).thenReturn(responseService);
        when(responseService.create(any(ResponseCreateParams.class)))
                .thenThrow(new RuntimeException("Gateway timeout"));

        assertThat(sdkClient.generateContent("System", List.of())).isNull();
    }
}
