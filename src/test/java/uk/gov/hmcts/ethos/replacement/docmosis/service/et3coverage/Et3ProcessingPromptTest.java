package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class Et3ProcessingPromptTest {

    @Test
    void includesTheEt1Section8Fields() throws Exception {
        Et3CoverageRequest request = new Et3CoverageRequest();
        request.setEt3Text("The dismissal was fair.");
        Et3CoverageRequest.Section8 section8 = new Et3CoverageRequest.Section8();
        section8.setUnfairDismissal(true);
        section8.getDiscrimination().setDisability(true);
        section8.getOwed().setHolidayPay(true);
        section8.setOtherClaimText("Breach of contract.");
        section8.setBackgroundText("I was dismissed on 1 March.");
        request.setEt1Section8(section8);

        String prompt = new Et3ProcessingPrompt().casePrompt(request);

        assertThat(prompt).contains("Unfair dismissal: yes");
        assertThat(prompt).contains("Discrimination: disability");
        assertThat(prompt).contains("Money owed: holiday pay");
        assertThat(prompt).contains("Other claims: Breach of contract.");
        assertThat(prompt).contains("Background: I was dismissed on 1 March.");
        assertThat(prompt).doesNotContain("supplied as structured fields");
    }
}
