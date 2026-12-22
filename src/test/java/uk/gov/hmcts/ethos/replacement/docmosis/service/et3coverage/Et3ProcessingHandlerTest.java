package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.Et3ProcessingRun;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.Et3ProcessingRunRepository;
import uk.gov.hmcts.ethos.replacement.docmosis.service.AdminUserService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.ai.AiGatewayClient;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@ExtendWith(MockitoExtension.class)
class Et3ProcessingHandlerTest {

    @Mock
    private CcdClient ccdClient;
    @Mock
    private AdminUserService adminUserService;
    @Mock
    private AiGatewayClient aiGatewayClient;
    @Mock
    private Et3CoverageClient coverageClient;
    @Mock
    private Et3StatementExtractor statementExtractor;
    @Mock
    private Et3ProcessingRunStore runStore;

    @Test
    void recordsALocalCheckerRunWithoutSubmittingACaseEvent() throws Exception {
        AiGatewayProperties gateway = new AiGatewayProperties();
        gateway.setEnabled(false);
        final Et3ProcessingHandler handler = handler(gateway);
        when(adminUserService.getAdminUserToken()).thenReturn("token");
        when(ccdClient.retrieveCase(anyString(), anyString(), anyString(), eq("42"))).thenReturn(submittedCase());
        when(statementExtractor.extract(any(), anyString(), eq("42"))).thenReturn(Et3Statement.none());
        when(coverageClient.check(any())).thenReturn(new Et3CoverageReport());
        when(runStore.append(any())).thenReturn(true);

        boolean completed = handler.process(42L, "ET_EnglandWales");

        assertThat(completed).isTrue();
        assertThat(handler.getJobType()).isEqualTo(AiJobType.ET3_PROCESSING);
        ArgumentCaptor<Et3ProcessingRun> stored = ArgumentCaptor.forClass(Et3ProcessingRun.class);
        verify(runStore).append(stored.capture());
        Et3ProcessingAssessment assessment = new ObjectMapper()
                .readValue(stored.getValue().getReportJson(), Et3ProcessingAssessment.class);
        assertThat(assessment.getRespondentName()).isEqualTo("Northbridge Stores Ltd");
        assertThat(assessment.getSuggestions().getEt3IsThereAnEt3Response()).isEqualTo(YES);
        assertThat(stored.getValue().getRunId()).hasSize(36);
        verify(ccdClient).retrieveCase(anyString(), anyString(), anyString(), eq("42"));
        verify(coverageClient).check(any());
    }

    @Test
    void storesProcessingAnswersWhenTheEt1HasNoClaimDetails() throws Exception {
        AiGatewayProperties gateway = new AiGatewayProperties();
        gateway.setEnabled(false);
        final Et3ProcessingHandler handler = handler(gateway);
        SubmitEvent submitEvent = submittedCase();
        submitEvent.getCaseData().setTypesOfClaim(null);
        when(adminUserService.getAdminUserToken()).thenReturn("token");
        when(ccdClient.retrieveCase(anyString(), anyString(), anyString(), eq("42"))).thenReturn(submitEvent);
        when(statementExtractor.extract(any(), anyString(), eq("42"))).thenReturn(Et3Statement.none());
        when(runStore.append(any())).thenReturn(true);

        boolean completed = handler.process(42L, "ET_EnglandWales");

        assertThat(completed).isTrue();
        ArgumentCaptor<Et3ProcessingRun> stored = ArgumentCaptor.forClass(Et3ProcessingRun.class);
        verify(runStore).append(stored.capture());
        Et3ProcessingAssessment assessment = new ObjectMapper()
                .readValue(stored.getValue().getReportJson(), Et3ProcessingAssessment.class);
        assertThat(assessment.getSuggestions().getEt3IsThereAnEt3Response()).isEqualTo(YES);
        verify(coverageClient, never()).check(any());
    }

    @Test
    void storesProcessingAnswersWhenTheCoverageCheckerDoesNotRespond() throws Exception {
        AiGatewayProperties gateway = new AiGatewayProperties();
        gateway.setEnabled(false);
        final Et3ProcessingHandler handler = handler(gateway);
        when(adminUserService.getAdminUserToken()).thenReturn("token");
        when(ccdClient.retrieveCase(anyString(), anyString(), anyString(), eq("42"))).thenReturn(submittedCase());
        when(statementExtractor.extract(any(), anyString(), eq("42"))).thenReturn(Et3Statement.none());
        when(coverageClient.check(any())).thenThrow(new Et3CoverageException("The coverage checker did not respond."));
        when(runStore.append(any())).thenReturn(true);

        boolean completed = handler.process(42L, "ET_EnglandWales");

        assertThat(completed).isTrue();
        ArgumentCaptor<Et3ProcessingRun> stored = ArgumentCaptor.forClass(Et3ProcessingRun.class);
        verify(runStore).append(stored.capture());
        Et3ProcessingAssessment assessment = new ObjectMapper()
                .readValue(stored.getValue().getReportJson(), Et3ProcessingAssessment.class);
        assertThat(assessment.getSuggestions().getEt3IsThereAnEt3Response()).isEqualTo(YES);
        assertThat(assessment.getCoverage()).isNull();
    }

    @Test
    void keepsTheSameRunIdWhenTheSameResponseIsProcessedAgain() throws Exception {
        AiGatewayProperties gateway = new AiGatewayProperties();
        gateway.setEnabled(false);
        final Et3ProcessingHandler handler = handler(gateway);
        when(adminUserService.getAdminUserToken()).thenReturn("token");
        when(ccdClient.retrieveCase(anyString(), anyString(), anyString(), eq("42"))).thenReturn(submittedCase());
        when(statementExtractor.extract(any(), anyString(), eq("42"))).thenReturn(Et3Statement.none());
        when(coverageClient.check(any())).thenReturn(new Et3CoverageReport());
        when(runStore.append(any())).thenReturn(true);

        handler.process(42L, "ET_EnglandWales");
        handler.process(42L, "ET_EnglandWales");

        ArgumentCaptor<Et3ProcessingRun> stored = ArgumentCaptor.forClass(Et3ProcessingRun.class);
        verify(runStore, times(2)).append(stored.capture());
        assertThat(stored.getAllValues().get(0).getRunId()).isEqualTo(stored.getAllValues().get(1).getRunId());
    }

    @Test
    void keepsARepeatedRunIdFromAddingASecondRow() {
        Et3ProcessingRun run = Et3ProcessingRun.create(
                "run-1", 42L, java.time.Instant.parse("2026-12-17T18:00:00Z"),
                Et3ProcessingPrompt.VERSION, "local_checker", null, "{}");
        Et3ProcessingRunRepository repository = mock(Et3ProcessingRunRepository.class);
        when(repository.existsById(run.getRunId())).thenReturn(true);
        Et3ProcessingRunStore store = new Et3ProcessingRunStore(repository);

        boolean stored = store.append(run);

        assertThat(stored).isFalse();
        verify(repository, never()).save(any());
    }

    private static SubmitEvent submittedCase() {
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Northbridge Stores Ltd");
        respondent.setResponseReceived(YES);
        respondent.setEt3ResponseContestClaimDetails("The claim is denied because the hours were correct.");
        RespondentSumTypeItem item = new RespondentSumTypeItem();
        item.setValue(respondent);
        CaseData caseData = new CaseData();
        caseData.setTypesOfClaim(List.of("Unfair dismissal"));
        caseData.setRespondentCollection(List.of(item));
        SubmitEvent submitEvent = new SubmitEvent();
        submitEvent.setCaseData(caseData);
        return submitEvent;
    }

    private Et3ProcessingHandler handler(AiGatewayProperties gateway) throws IOException {
        return new Et3ProcessingHandler(
                ccdClient,
                adminUserService,
                aiGatewayClient,
                gateway,
                coverageClient,
                statementExtractor,
                new Et3ProcessingPrompt(),
                runStore,
                new ObjectMapper());
    }

}
