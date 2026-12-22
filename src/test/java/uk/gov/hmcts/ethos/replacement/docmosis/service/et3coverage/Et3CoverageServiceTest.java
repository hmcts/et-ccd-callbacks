package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.Et3VettingType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.Et3ProcessingRun;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Item;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Summary;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@ExtendWith(MockitoExtension.class)
class Et3CoverageServiceTest {

    private static final long CASE_REFERENCE = 1_756_969_501_994_958L;
    private static final String CASE_ID = "1756969501994958";

    @Mock
    private Et3CoverageClient client;
    @Mock
    private Et3StatementExtractor statementExtractor;
    @Mock
    private Et3ProcessingRunStore processingRuns;

    @InjectMocks
    private Et3CoverageService service;

    @BeforeEach
    void setUp() {
        lenient().when(statementExtractor.extract(any(), any(), any())).thenReturn(Et3Statement.none());
    }

    @Test
    void doesNotCallTheCheckerWhenTheEt3TextIsEmpty() {
        CaseData caseData = new CaseData();

        List<String> warnings = service.check(caseData, "1756969501994958", "token");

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
        withEt1Claim(caseData);
        when(client.check(any())).thenReturn(new Et3CoverageReport());

        List<String> warnings = service.check(caseData, "1756969501994958", "token");

        assertThat(warnings).isNotEmpty();
        verify(client).check(any());
    }

    @Test
    void returnsAdvisoryWarningsForEachLabel() {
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
        CaseData caseData = caseWithEt3("The respondent denies the holiday pay claim.");

        List<String> warnings = service.check(caseData, "1756969501994958", "token");

        assertThat(warnings).contains(
                "Advisory coverage check. It does not decide merits or write to the case.",
                "Addressed 0. Partially addressed 0. Missing 1. Unclear 0. Denied without explanation 0.");
        assertThat(warnings.get(2)).isEqualTo("Missing: I am owed holiday pay. Extra detail was provided.");
    }

    @Test
    void markdownBuildsATableAndSubmitReusesTheCheck() {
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
        CaseData caseData = caseWithEt3("The respondent denies the holiday pay claim.");

        String markdown = service.markdown(caseData, "1756969501994958", "token");
        List<String> warnings = service.check(caseData, "1756969501994958", "token");

        assertThat(markdown).contains("| <h2>Coverage check</h2>| |");
        assertThat(markdown).contains("|1. I am owed holiday pay.| Missing. Extra detail was provided.|");
        assertThat(warnings.get(2)).isEqualTo("Missing: I am owed holiday pay. Extra detail was provided.");
        verify(client, times(1)).check(any());
    }

    @Test
    void numbersEachClaimOnThePage() {
        Item first = new Item();
        first.setAllegationText("I was unfairly dismissed.");
        first.setLabel("addressed");
        Item second = new Item();
        second.setAllegationText("I am owed holiday pay.");
        second.setLabel("missing");
        Et3CoverageReport report = new Et3CoverageReport();
        report.setItems(List.of(first, second));
        when(client.check(any())).thenReturn(report);
        CaseData caseData = caseWithEt3("The respondent denies the claims.");

        String markdown = service.markdown(caseData, "1756969501994958", "token");

        assertThat(markdown).contains("|Addressed| 1 (1)|");
        assertThat(markdown).contains("|Missing| 1 (2)|");
        assertThat(markdown).contains("|Partially addressed| 0|");
        assertThat(markdown).contains("|1. I was unfairly dismissed.| Addressed|");
        assertThat(markdown).contains("|2. I am owed holiday pay.| Missing|");
    }

    @Test
    void showsTheStatementExcerptUnderTheClaim() {
        when(statementExtractor.extract(any(), any(), any())).thenReturn(new Et3Statement(
                "Notice pay: the claimant worked their notice and was paid in full.\n"
                        + "Holiday pay: 2 days are accepted.", false, 1, false));
        Et3CoverageReport report = new Et3CoverageReport();
        report.setItems(List.of(item("I am owed notice pay.", "addressed",
                "the claimant worked their notice and was paid in full.")));
        when(client.check(any())).thenReturn(report);
        CaseData caseData = new CaseData();
        withEt1Claim(caseData);

        String markdown = service.markdown(caseData, "1756969501994958", "token");

        assertThat(markdown).contains("|1. I am owed notice pay.| Addressed|\r\n"
                + "| ET3 (statement of case): \"the claimant worked their notice and was paid in full.\"| |");
    }

    @Test
    void showsTheTextBoxExcerptWhenTheQuoteIsNotInTheStatement() {
        Et3CoverageReport report = new Et3CoverageReport();
        report.setItems(List.of(item("I am owed holiday pay.", "denied_without_explanation",
                "The respondent denies | the holiday pay claim.")));
        when(client.check(any())).thenReturn(report);
        CaseData caseData = caseWithEt3("The respondent denies the holiday pay claim.");

        String markdown = service.markdown(caseData, "1756969501994958", "token");

        assertThat(markdown).contains("| ET3 (text box): \"The respondent denies / the holiday pay claim.\"| |");
    }

    @Test
    void shortensALongExcerpt() {
        Et3CoverageReport report = new Et3CoverageReport();
        report.setItems(List.of(item("I was unfairly dismissed.", "addressed", "a".repeat(500))));
        when(client.check(any())).thenReturn(report);
        CaseData caseData = caseWithEt3("The respondent denies the claims.");

        String markdown = service.markdown(caseData, "1756969501994958", "token");

        assertThat(markdown).contains("\"" + "a".repeat(397) + "...\"| |");
    }

    @Test
    void saysSoWhenTheCheckerFoundNoMatchingTextForAMissingClaim() {
        Et3CoverageReport report = new Et3CoverageReport();
        report.setItems(List.of(
                item("I am owed holiday pay.", "missing", null),
                item("I was unfairly dismissed.", "addressed", null)));
        when(client.check(any())).thenReturn(report);
        CaseData caseData = caseWithEt3("The respondent denies the claims.");

        String markdown = service.markdown(caseData, "1756969501994958", "token");

        assertThat(markdown).contains("|1. I am owed holiday pay.| Missing|\r\n"
                + "| ET3: the checker found no matching text.| |");
        assertThat(markdown).contains("|2. I was unfairly dismissed.| Addressed|\r\n");
        assertThat(markdown).doesNotContain("|2. I was unfairly dismissed.| Addressed|\r\n| ");
    }

    @Test
    void showsTheSentenceBehindTheExtraDetailTag() {
        Item tagged = item("I was unfairly dismissed.", "addressed", null);
        tagged.setExtraDetail(true);
        tagged.setExtraDetailText("The claimant owes | the cost of a laptop under a counterclaim.");
        Item taggedWithoutText = item("I am owed notice pay.", "addressed", null);
        taggedWithoutText.setExtraDetail(true);
        Item textWithoutTag = item("I am owed holiday pay.", "addressed", null);
        textWithoutTag.setExtraDetailText("Should not be shown.");
        Et3CoverageReport report = new Et3CoverageReport();
        report.setItems(List.of(tagged, taggedWithoutText, textWithoutTag));
        when(client.check(any())).thenReturn(report);
        CaseData caseData = caseWithEt3("The respondent answers the claims.");

        String markdown = service.markdown(caseData, "1756969501994958", "token");

        assertThat(markdown).contains("|1. I was unfairly dismissed.| Addressed. Extra detail was provided.|\r\n"
                + "| Extra detail: \"The claimant owes / the cost of a laptop under a counterclaim.\"| |");
        assertThat(markdown).contains("|2. I am owed notice pay.| Addressed. Extra detail was provided.|\r\n"
                + "|3. I am owed holiday pay.| Addressed|\r\n");
        assertThat(markdown).doesNotContain("Should not be shown.");
    }

    @Test
    void shortensALongExtraDetailSentence() {
        Item tagged = item("I was unfairly dismissed.", "addressed", null);
        tagged.setExtraDetail(true);
        tagged.setExtraDetailText("b".repeat(500));
        Et3CoverageReport report = new Et3CoverageReport();
        report.setItems(List.of(tagged));
        when(client.check(any())).thenReturn(report);
        CaseData caseData = caseWithEt3("The respondent answers the claims.");

        String markdown = service.markdown(caseData, "1756969501994958", "token");

        assertThat(markdown).contains("Extra detail: \"" + "b".repeat(397) + "...\"| |");
    }

    @Test
    void doesNotSendTheExcerptToTheCitizenPage() throws Exception {
        String checkerJson = "{\"degraded\":false,\"summary\":{\"addressed\":1},\"items\":[{\"allegationText\":"
                + "\"I was unfairly dismissed.\",\"label\":\"addressed\",\"extraDetail\":true,"
                + "\"extraDetailText\":\"The claimant owes the cost of a laptop.\","
                + "\"grounding\":{\"quote\":\"The dismissal was fair.\",\"et3ParagraphId\":\"p1\"}}]}";
        ObjectMapper mapper = new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

        Et3CoverageReport report = mapper.readValue(checkerJson, Et3CoverageReport.class);
        String citizenJson = mapper.writeValueAsString(Et3CoverageView.fromReport(report));

        assertThat(report.getItems().get(0).getGrounding().getQuote()).isEqualTo("The dismissal was fair.");
        assertThat(report.getItems().get(0).getExtraDetailText()).isEqualTo("The claimant owes the cost of a laptop.");
        assertThat(citizenJson).contains("I was unfairly dismissed.").contains("\"extraDetail\":true")
                .doesNotContain("grounding").doesNotContain("The dismissal was fair.")
                .doesNotContain("extraDetailText").doesNotContain("The claimant owes the cost of a laptop.");
    }

    private static Item item(String claim, String label, String quote) {
        Item item = new Item();
        item.setAllegationText(claim);
        item.setLabel(label);
        if (quote != null) {
            Et3CoverageReport.Grounding grounding = new Et3CoverageReport.Grounding();
            grounding.setQuote(quote);
            item.setGrounding(grounding);
        }
        return item;
    }

    @Test
    void clearCoverageMarkdownRemovesATableThatStartsTheField() {
        CaseData caseData = new CaseData();
        caseData.setEt3Date("| <h2>Coverage check</h2>| |\r\n|--|--|\r\n");

        Et3CoverageService.clearCoverageMarkdown(caseData);

        assertThat(caseData.getEt3Date()).isNull();
    }

    @Test
    void clearCoverageMarkdownRemovesTheProcessingAndCoverageTables() {
        CaseData caseData = new CaseData();
        caseData.setEt3Date("dates\r\n\r\n| <h2>ET3 processing</h2>| |\r\n\r\n| <h2>Coverage check</h2>| |");

        Et3CoverageService.clearCoverageMarkdown(caseData);

        assertThat(caseData.getEt3Date()).isEqualTo("dates");
    }

    @Test
    void processingMarkdownUsesTheCaseWhenNoRunIsStored() {
        CaseData caseData = selectedCase("Northbridge Stores Ltd");
        caseData.setClaimServedDate("2026-01-01");
        RespondentSumType respondent = caseData.getRespondentCollection().get(0).getValue();
        respondent.setResponseReceived(YES);
        respondent.setResponseReceivedDate("2026-01-20");
        respondent.setResponseRespondentName("Northbridge Stores Ltd");

        String markdown = service.processingMarkdown(caseData, CASE_ID);

        assertThat(markdown).contains("| Is there an ET3 response?| Yes|");
        assertThat(markdown).contains("| Did we receive the ET3 response in time?| Yes|");
        assertThat(markdown).contains("| Does the respondent's name match?| Yes|");
        assertThat(markdown).contains("| Is this location correct?| Not yet answered|");
    }

    @Test
    void applySuggestionsUsesTheCaseWhenNoRunIsStored() {
        CaseData caseData = selectedCase("Northbridge Stores Ltd");
        caseData.setClaimServedDate("2026-01-01");
        RespondentSumType respondent = caseData.getRespondentCollection().get(0).getValue();
        respondent.setResponseReceived(YES);
        respondent.setResponseReceivedDate("2026-01-20");
        respondent.setResponseRespondentName("Northbridge Stores Ltd");
        respondent.setEt3ResponseRespondentContestClaim(YES);
        respondent.setEt3ResponseContestClaimDetails("The hours were correct.");
        respondent.setEt3ResponseEmployerClaim(NO);

        service.applySuggestions(caseData, CASE_ID);

        assertThat(caseData.getEt3ContestClaim()).isEqualTo(YES);
        assertThat(caseData.getEt3ContestClaimGiveDetails()).isEqualTo("The hours were correct.");
        assertThat(caseData.getEt3ContractClaimSection7()).isEqualTo(NO);
        assertThat(caseData.getEt3DoesRespondentsNameMatch()).isEqualTo(YES);
        assertThat(caseData.getEt3ResponseInTime()).isEqualTo(YES);
        assertThat(caseData.getEt3IsThisLocationCorrect()).isNull();
        assertThat(caseData.getEt3Rule26()).isNull();
    }

    @Test
    void processingMarkdownRecalculatesInTimeWhenTheServedDateHasChanged() throws Exception {
        wireRuns();
        CaseData caseData = selectedCase("Northbridge Stores Ltd");
        caseData.setClaimServedDate("2026-01-01");
        RespondentSumType respondent = caseData.getRespondentCollection().get(0).getValue();
        respondent.setResponseReceived(YES);
        respondent.setResponseReceivedDate("2026-03-01");
        Et3ProcessingAssessment stored = assessment("Northbridge Stores Ltd", YES, "The hours were correct.");
        stored.getSuggestions().setEt3ResponseInTime(YES);
        when(processingRuns.history(CASE_REFERENCE)).thenReturn(List.of(run("run-1", stored, null)));

        service.applySuggestions(caseData, CASE_ID);
        String markdown = service.processingMarkdown(caseData, CASE_ID);

        assertThat(caseData.getEt3ResponseInTime()).isEqualTo(NO);
        assertThat(markdown).contains("| Did we receive the ET3 response in time?| No|");
        assertThat(markdown).contains("| Does the respondent wish to contest any part of the claim?| Yes|");
    }

    @Test
    void tellsTheCaseworkerWhenTheEt1ClaimDetailsAreMissing() {
        CaseData caseData = new CaseData();
        caseData.setEt3ResponseContestClaimDetails("The respondent denies the claim.");

        List<String> warnings = service.check(caseData, "1756969501994958", "token");
        String markdown = service.markdown(caseData, "1756969501994958", "token");

        assertThat(warnings).containsExactly(
                "The ET1 claim details are missing, so the coverage check was not run. Review the ET3 yourself.");
        assertThat(markdown).contains("The ET1 claim details are missing");
        verify(client, never()).check(any());
    }

    @Test
    void tellsTheCaseworkerToReviewWhenTheCheckerDoesNotRespond() {
        CaseData caseData = caseWithEt3("The respondent denies the claim.");
        when(client.check(any())).thenThrow(new Et3CoverageException("The coverage checker did not respond."));

        List<String> warnings = service.check(caseData, "1756969501994958", "token");

        assertThat(warnings).containsExactly("The coverage check could not be completed. Review the ET3 yourself.");
    }

    @Test
    void appliesTheStoredSuggestionAndLeavesAnAnswerAlreadyGiven() throws Exception {
        wireRuns();
        CaseData caseData = selectedCase("Northbridge Stores Ltd");
        caseData.setEt3ContestClaim(NO);
        Et3ProcessingAssessment assessment = assessment("Northbridge Stores Ltd", YES, "The hours were correct.");
        when(processingRuns.history(CASE_REFERENCE)).thenReturn(List.of(run("run-1", assessment, null)));

        service.applySuggestions(caseData, CASE_ID);

        assertThat(caseData.getEt3ContestClaim()).isEqualTo(NO);
        assertThat(caseData.getEt3ContestClaimGiveDetails()).isEqualTo("The hours were correct.");
        assertThat(service.processingMarkdown(caseData, CASE_ID))
                .contains("| Does the respondent wish to contest any part of the claim?| Yes|")
                .contains("| Contest claim details| The hours were correct.|");
    }

    @Test
    void ignoresADecisionRowAndAnEmptyCoverageReport() throws Exception {
        wireRuns();
        CaseData caseData = selectedCase("Northbridge Stores Ltd");
        caseData.setEt3ResponseContestClaimDetails("The respondent denies the claim.");
        Et3ProcessingRun decision = run("cw-1", new Et3ProcessingAssessment(), "{\"et3ContestClaim\":\"Yes\"}");
        Et3ProcessingAssessment older = assessment("Northbridge Stores Ltd", YES, "The hours were correct.");
        when(processingRuns.history(CASE_REFERENCE)).thenReturn(List.of(decision, run("run-1", older, null)));

        service.applySuggestions(caseData, CASE_ID);
        String markdown = service.markdown(caseData, CASE_ID, "token");

        assertThat(caseData.getEt3ContestClaimGiveDetails()).isEqualTo("The hours were correct.");
        assertThat(markdown).contains("Coverage check");
        verify(client, never()).check(any());
    }

    @Test
    void recordsTheCaseworkerAnswersOnceForTheSameDecision() throws Exception {
        wireRuns();
        CaseData caseData = selectedCase("Northbridge Stores Ltd");
        Et3VettingType answers = new Et3VettingType();
        answers.setEt3ContestClaim(YES);
        caseData.getRespondentCollection().get(0).getValue().setEt3Vetting(answers);
        when(processingRuns.history(CASE_REFERENCE)).thenReturn(List.of());
        when(processingRuns.append(any())).thenReturn(true);

        service.recordCaseworkerDecision(caseData, CASE_ID);
        service.recordCaseworkerDecision(caseData, CASE_ID);

        ArgumentCaptor<Et3ProcessingRun> stored = ArgumentCaptor.forClass(Et3ProcessingRun.class);
        verify(processingRuns, times(2)).append(stored.capture());
        assertThat(stored.getAllValues().get(0).getRunId()).isEqualTo(stored.getAllValues().get(1).getRunId());
        assertThat(stored.getValue().getDecisionJson()).contains("Yes");
        assertThat(stored.getValue().getRunId()).hasSizeLessThanOrEqualTo(36);
    }

    private void wireRuns() {
        ReflectionTestUtils.setField(service, "processingRuns", processingRuns);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper()
                .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false));
    }

    private static CaseData caseWithEt3(String contest) {
        CaseData caseData = new CaseData();
        caseData.setEt3ResponseContestClaimDetails(contest);
        withEt1Claim(caseData);
        return caseData;
    }

    private static void withEt1Claim(CaseData caseData) {
        caseData.setTypesOfClaim(List.of("Unfair dismissal"));
    }

    private static CaseData selectedCase(String respondentName) {
        CaseData caseData = new CaseData();
        caseData.setEt3ChooseRespondent(DynamicFixedListType.from(respondentName, respondentName, true));
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName(respondentName);
        RespondentSumTypeItem item = new RespondentSumTypeItem();
        item.setValue(respondent);
        caseData.setRespondentCollection(List.of(item));
        return caseData;
    }

    private static Et3ProcessingAssessment assessment(String name, String contest, String details) {
        Et3VettingType suggestions = new Et3VettingType();
        suggestions.setEt3ContestClaim(contest);
        suggestions.setEt3ContestClaimGiveDetails(details);
        Et3ProcessingAssessment assessment = new Et3ProcessingAssessment();
        assessment.setRespondentName(name);
        assessment.setSuggestions(suggestions);
        assessment.setCoverage(reportWithItem());
        return assessment;
    }

    private static Et3CoverageReport reportWithItem() {
        Et3CoverageReport report = new Et3CoverageReport();
        Item item = new Item();
        item.setAllegationText("I am owed holiday pay.");
        item.setLabel("addressed");
        report.setItems(List.of(item));
        return report;
    }

    private static Et3ProcessingRun run(String runId, Et3ProcessingAssessment assessment, String decisionJson)
            throws JsonProcessingException {
        String reportJson = new ObjectMapper().writeValueAsString(assessment);
        if (decisionJson == null) {
            return Et3ProcessingRun.create(runId, CASE_REFERENCE, Instant.parse("2026-12-21T09:00:00Z"),
                    Et3ProcessingPrompt.VERSION, "local_checker", null, reportJson);
        }
        return Et3ProcessingRun.decided(runId, CASE_REFERENCE, Instant.parse("2026-12-21T09:00:00Z"),
                Et3ProcessingPrompt.VERSION, reportJson, decisionJson);
    }

    @Test
    void viewReturnsLabelsWithoutCachingThemForALaterWarning() {
        Et3CoverageReport report = new Et3CoverageReport();
        Item item = new Item();
        item.setAllegationText("I am owed holiday pay.");
        item.setLabel("missing");
        report.setItems(List.of(item));
        when(client.check(any())).thenReturn(report);
        CaseData caseData = caseWithEt3("The respondent denies the holiday pay claim.");

        Et3CoverageView view = service.view(caseData, "1756969501994958");
        List<String> warnings = service.check(caseData, "1756969501994958", "token");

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
        CaseData caseData = caseWithEt3("The respondent denies the claim.");
        when(client.check(any())).thenThrow(new Et3CoverageException("The coverage checker did not respond."));

        Et3CoverageView view = service.view(caseData, "1756969501994958");

        assertThat(view.getStatus()).isEqualTo(Et3CoverageView.UNAVAILABLE);
        verify(statementExtractor, never()).extract(any(), any(), any());
    }

    @Test
    void sendsTheStatementWhenTheTextBoxIsEmpty() {
        CaseData caseData = new CaseData();
        withEt1Claim(caseData);
        when(statementExtractor.extract(any(), any(), any()))
                .thenReturn(new Et3Statement("The respondent denies age discrimination.", false, 2, false));
        when(client.check(any())).thenReturn(new Et3CoverageReport());

        List<String> warnings = service.check(caseData, "1756969501994958", "token");

        ArgumentCaptor<Et3CoverageRequest> captor = ArgumentCaptor.forClass(Et3CoverageRequest.class);
        verify(client).check(captor.capture());
        assertThat(captor.getValue().getEt3Text()).isEmpty();
        assertThat(captor.getValue().getEt3StatementText()).isEqualTo("The respondent denies age discrimination.");
        assertThat(captor.getValue().getEt3StatementPageCount()).isEqualTo(2);
        assertThat(captor.getValue().isEt3StatementTruncated()).isFalse();
        assertThat(warnings).contains("The statement of case was sent (2 pages).");
    }

    @Test
    void tellsTheCaseworkerWhenTheStatementCannotBeRead() {
        CaseData caseData = caseWithEt3("The respondent denies the claim.");
        when(statementExtractor.extract(any(), any(), any())).thenReturn(Et3Statement.couldNotRead());
        when(client.check(any())).thenReturn(new Et3CoverageReport());

        String markdown = service.markdown(caseData, "1756969501994958", "token");

        ArgumentCaptor<Et3CoverageRequest> captor = ArgumentCaptor.forClass(Et3CoverageRequest.class);
        verify(client).check(captor.capture());
        assertThat(captor.getValue().isEt3StatementUnreadable()).isTrue();
        assertThat(captor.getValue().getEt3StatementText()).isEmpty();
        assertThat(captor.getValue().getEt3Text()).isEqualTo("The respondent denies the claim.");
        assertThat(markdown).contains("The statement of case could not be read. The check used the text box only.");
    }

    @Test
    void doesNotCallTheCheckerWhenTheStatementCannotBeReadAndTheTextBoxIsEmpty() {
        CaseData caseData = new CaseData();
        when(statementExtractor.extract(any(), any(), any())).thenReturn(Et3Statement.couldNotRead());

        List<String> warnings = service.check(caseData, "1756969501994958", "token");

        assertThat(warnings).containsExactly(
                "The statement of case could not be read, and the text box is empty, "
                        + "so the coverage check was not run.");
        verify(client, never()).check(any());
    }
}
