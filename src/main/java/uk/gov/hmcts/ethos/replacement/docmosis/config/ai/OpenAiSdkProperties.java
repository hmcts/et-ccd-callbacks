package uk.gov.hmcts.ethos.replacement.docmosis.config.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "ai.openai")
public class OpenAiSdkProperties {

    private boolean enabled;
    private String baseUrl;
    private String apiKey;
    private String model = "bedrock-claude-haiku-5-5";
    private String apiMode = "responses";
    private Double temperature;
    private String reasoningEffort;
    private long maxOutputTokens = 16_384L;
    private int readTimeoutMs = 120_000;
    private int maxRetries;
}
