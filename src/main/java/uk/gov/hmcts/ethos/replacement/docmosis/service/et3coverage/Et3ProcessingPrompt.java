package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Static coverage instructions, kept separate from the case text so the gateway can cache the prefix.
 */
@Component
public class Et3ProcessingPrompt {

    public static final String VERSION = "coverage-v1.11.0";
    private static final String RESOURCE = "ai/et3-coverage-system-instruction.txt";

    private final String systemInstruction;

    public Et3ProcessingPrompt() throws IOException {
        ClassPathResource resource = new ClassPathResource(RESOURCE);
        try (InputStream input = resource.getInputStream()) {
            systemInstruction = StreamUtils.copyToString(input, StandardCharsets.UTF_8);
        }
    }

    public String systemInstruction() {
        return systemInstruction;
    }

    /**
     * Case facts only. The system instruction stays unchanged.
     *
     * @param request section 8 and the ET3 text already mapped from the case
     * @return the user message
     */
    public String casePrompt(Et3CoverageRequest request) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("ET3 contest text:\n");
        prompt.append(request.getEt3Text() == null ? "" : request.getEt3Text());
        prompt.append("\n\nET3 statement:\n");
        prompt.append(request.getEt3StatementText() == null ? "" : request.getEt3StatementText());
        prompt.append("\n\nET1 section 8 is supplied as structured fields on the case.");
        return prompt.toString();
    }
}
