package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Item;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Summary;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class Et3CoverageServiceTest {

    @Mock
    private Et3CoverageClient client;

    @InjectMocks
    private Et3CoverageService service;

    @Test
    void doesNotCallTheCheckerWhenTheEt3TextIsEmpty() {
        CaseData caseData = new CaseData();

        List<String> warnings = service.check(caseData, "1756969501994958");

        assertThat(warnings).containsExactly("The ET3 response text is empty, so the coverage check was not run.");
        verify(client, never()).check(any());
    }

    @Test
    void usesContestTextStoredOnTheRespondent() {
        CaseData caseData = new CaseData();
        RespondentSumType respondent = new RespondentSumType();
        respondent.setEt3ResponseContestClaimDetails("The respondent denies the holiday pay claim.");
        RespondentSumTypeItem item = new RespondentSumTypeItem();
        item.setValue(respondent);
        caseData.setRespondentCollection(List.of(item));
        when(client.check(any())).thenReturn(new Et3CoverageReport());

        List<String> warnings = service.check(caseData, "1756969501994958");

        assertThat(warnings).isNotEmpty();
        verify(client).check(any());
    }

    @Test
    void returnsAdvisoryWarningsForEachLabel() {
        CaseData caseData = new CaseData();
        caseData.setEt3ResponseContestClaimDetails("The respondent denies the holiday pay claim.");
        Et3CoverageReport report = new Et3CoverageReport();
        Summary summary = new Summary();
        summary.setMissing(1);
        report.setSummary(summary);
        Item item = new Item();
        item.setAllegationText("I am owed holiday pay.");
        item.setLabel("missing");
        item.setExtraDetail(true);
        report.setItems(List.of(item));
        when(client.check(any())).thenReturn(report);

        List<String> warnings = service.check(caseData, "1756969501994958");

        assertThat(warnings).contains(
                "Advisory coverage check. It does not decide merits or write to the case.",
                "Addressed 0, partially addressed 0, missing 1, unclear 0, denied without explanation 0.");
        assertThat(warnings.get(2)).isEqualTo("I am owed holiday pay.: missing. Extra detail provided.");
    }

    @Test
    void tellsTheCaseworkerToReviewWhenTheCheckerDoesNotRespond() {
        CaseData caseData = new CaseData();
        caseData.setEt3ResponseContestClaimDetails("The respondent denies the claim.");
        when(client.check(any())).thenThrow(new Et3CoverageException("The coverage checker did not respond."));

        List<String> warnings = service.check(caseData, "1756969501994958");

        assertThat(warnings).containsExactly("The coverage check could not be completed. Review the ET3 yourself.");
    }
}
