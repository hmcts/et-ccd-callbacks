package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class Et3CoverageClientTest {

    @Test
    void refusesToCallTheCheckerWhenTheBaseUrlIsMissing() {
        Et3CoverageClient client = new Et3CoverageClient(" ");

        assertThatThrownBy(() -> client.check(new Et3CoverageRequest()))
                .isInstanceOf(Et3CoverageException.class)
                .hasMessage("The coverage checker is not configured.");
    }
}
