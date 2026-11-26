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
import static org.mockito.Mockito.times;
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
                "Addressed 0. Partially addressed 0. Missing 1. Unclear 0. Denied without explanation 0.");
        assertThat(warnings.get(2)).isEqualTo("Missing: I am owed holiday pay. Extra detail was provided.");
    }

    @Test
    void markdownBuildsATableAndSubmitReusesTheCheck() {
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

        String markdown = service.markdown(caseData, "1756969501994958");
        List<String> warnings = service.check(caseData, "1756969501994958");

        assertThat(markdown).contains("| <h2>Coverage check</h2>| |");
        assertThat(markdown).contains("|I am owed holiday pay.| Missing. Extra detail was provided.|");
        assertThat(warnings.get(2)).isEqualTo("Missing: I am owed holiday pay. Extra detail was provided.");
        verify(client, times(1)).check(any());
    }

    @Test
    void clearCoverageMarkdownRemovesATableThatStartsTheField() {
        CaseData caseData = new CaseData();
        caseData.setEt3Date("| <h2>Coverage check</h2>| |\r\n|--|--|\r\n");

        Et3CoverageService.clearCoverageMarkdown(caseData);

        assertThat(caseData.getEt3Date()).isNull();
    }

    @Test
    void tellsTheCaseworkerToReviewWhenTheCheckerDoesNotRespond() {
        CaseData caseData = new CaseData();
        caseData.setEt3ResponseContestClaimDetails("The respondent denies the claim.");
        when(client.check(any())).thenThrow(new Et3CoverageException("The coverage checker did not respond."));

        List<String> warnings = service.check(caseData, "1756969501994958");

        assertThat(warnings).containsExactly("The coverage check could not be completed. Review the ET3 yourself.");
    }

    @Test
    void viewReturnsLabelsWithoutCachingThemForALaterWarning() {
        CaseData caseData = new CaseData();
        caseData.setEt3ResponseContestClaimDetails("The respondent denies the holiday pay claim.");
        Et3CoverageReport report = new Et3CoverageReport();
        Item item = new Item();
        item.setAllegationText("I am owed holiday pay.");
        item.setLabel("missing");
        report.setItems(List.of(item));
        when(client.check(any())).thenReturn(report);

        Et3CoverageView view = service.view(caseData, "1756969501994958");
        List<String> warnings = service.check(caseData, "1756969501994958");

        assertThat(view.getStatus()).isEqualTo(Et3CoverageView.SHOWN);
        assertThat(view.getItems()).containsExactly(item);
        assertThat(warnings.get(2)).isEqualTo("Missing: I am owed holiday pay.");
        verify(client, times(2)).check(any());
    }

    @Test
    void viewDoesNotCallTheCheckerWhenTheEt3TextIsEmpty() {
        Et3CoverageView view = service.view(new CaseData(), "1756969501994958");

        assertThat(view.getStatus()).isEqualTo(Et3CoverageView.EMPTY);
        verify(client, never()).check(any());
    }

    @Test
    void viewTellsThePageToContinueWhenTheCheckerDoesNotRespond() {
        CaseData caseData = new CaseData();
        caseData.setEt3ResponseContestClaimDetails("The respondent denies the claim.");
        when(client.check(any())).thenThrow(new Et3CoverageException("The coverage checker did not respond."));

        Et3CoverageView view = service.view(caseData, "1756969501994958");

        assertThat(view.getStatus()).isEqualTo(Et3CoverageView.UNAVAILABLE);
    }
}
