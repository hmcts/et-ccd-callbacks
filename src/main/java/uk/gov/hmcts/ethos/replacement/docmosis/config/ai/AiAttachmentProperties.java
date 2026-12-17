package uk.gov.hmcts.ethos.replacement.docmosis.config.ai;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Data
@Configuration
@ConfigurationProperties(prefix = "ai.attachments")
public class AiAttachmentProperties {

    private int maxBytes = 15 * 1024 * 1024;
    private long maxTotalBytes = 25L * 1024 * 1024;
    private int maxCount = 10;
    private int maxExtractedCharsPerDocument = 60_000;
}
