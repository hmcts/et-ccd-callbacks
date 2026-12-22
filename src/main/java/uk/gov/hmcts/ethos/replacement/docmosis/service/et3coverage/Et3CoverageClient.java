package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import java.time.Duration;

/**
 * Calls the local coverage checker. This client does not log the request or the response body.
 */
@Component
public class Et3CoverageClient {

    private final RestTemplate restTemplate;
    private final String coverageUrl;

    /**
     * Creates a client with its own timeouts.
     *
     * @param baseUrl checker API origin, for example http://localhost:3101
     */
    public Et3CoverageClient(@Value("${et3-coverage.base-url:}") String baseUrl) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofMinutes(3));
        this.restTemplate = new RestTemplate(factory);
        String origin = baseUrl == null ? "" : baseUrl.trim().replaceAll("/$", "");
        this.coverageUrl = origin.isEmpty() ? "" : origin + "/coverage";
    }

    /**
     * Posts one coverage check.
     *
     * @param request section 8 and the ET3 text
     * @return the checker report
     */
    public Et3CoverageReport check(Et3CoverageRequest request) {
        if (coverageUrl.isEmpty()) {
            throw new Et3CoverageException("The coverage checker is not configured.");
        }
        try {
            Et3CoverageReport report = restTemplate.postForObject(coverageUrl, request, Et3CoverageReport.class);
            if (report == null) {
                throw new Et3CoverageException("The coverage checker returned an empty response.");
            }
            return report;
        } catch (RestClientException ex) {
            throw new Et3CoverageException("The coverage checker did not respond.", ex);
        }
    }
}
