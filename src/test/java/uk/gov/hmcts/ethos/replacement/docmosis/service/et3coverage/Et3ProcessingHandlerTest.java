package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.ethos.replacement.docmosis.config.ai.AiGatewayProperties;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.AiJobType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ai.Et3ProcessingRun;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.repository.ai.Et3ProcessingRunRepository;
import uk.gov.hmcts.ethos.replacement.docmosis.service.AdminUserService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.ai.AiGatewayClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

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
        Et3ProcessingHandler handler = handler(gateway);
        SubmitEvent submitEvent = new SubmitEvent();
        submitEvent.setCaseData(new CaseData());
        when(adminUserService.getAdminUserToken()).thenReturn("token");
        when(ccdClient.retrieveCase(anyString(), anyString(), anyString(), eq("42"))).thenReturn(submitEvent);
        when(statementExtractor.extract(any(), anyString(), eq("42"))).thenReturn(Et3Statement.none());
        when(coverageClient.check(any())).thenReturn(new Et3CoverageReport());
        when(runStore.append(any())).thenReturn(true);

        boolean completed = handler.process(42L, "ET_EnglandWales");

        assertThat(completed).isTrue();
        assertThat(handler.getJobType()).isEqualTo(AiJobType.ET3_PROCESSING);
        verify(runStore).append(any(Et3ProcessingRun.class));
        verify(ccdClient).retrieveCase(anyString(), anyString(), anyString(), eq("42"));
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

    private Et3ProcessingHandler handler(AiGatewayProperties gateway) throws Exception {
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
