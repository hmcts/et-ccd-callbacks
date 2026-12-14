package uk.gov.hmcts.ethos.replacement.docmosis.tasks;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.web.client.RestClientException;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.ecm.common.client.CcdSubmitEventParams;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.ethos.replacement.docmosis.service.AdminUserService;
import uk.gov.hmcts.ethos.replacement.docmosis.tasks.EcmMigrationRestoreStateTask.AffectedCase;

import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ACCEPTED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.CLOSED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.EMPLOYMENT;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.PENDING_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SCOTLAND_CASE_TYPE_ID;

@ExtendWith(MockitoExtension.class)
class EcmMigrationRestoreStateTaskTest {

    private static final String AUTH_TOKEN = "Bearer test-token";
    private static final long CASE_REF_1 = 1_700_000_000_000_001L;
    private static final long CASE_REF_2 = 1_700_000_000_000_002L;

    @Mock
    private AdminUserService adminUserService;
    @Mock
    private CcdClient ccdClient;
    @Mock
    private NamedParameterJdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        lenient().when(adminUserService.getAdminUserToken()).thenReturn(AUTH_TOKEN);
    }

    @Test
    void run_throwsWhenConcurrencyNotPositive() {
        EcmMigrationRestoreStateTask task = createTask(String.valueOf(CASE_REF_1), true, 0);

        assertThatThrownBy(task::run)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cron.ecmMigrationRestoreStateConcurrency");
    }

    @Test
    void run_doesNothingWhenNoCaseIdsConfigured() {
        EcmMigrationRestoreStateTask task = createTask("", true, 5);

        task.run();

        verify(adminUserService, never()).getAdminUserToken();
        verify(jdbcTemplate, never()).query(any(String.class), any(MapSqlParameterSource.class), any(RowMapper.class));
    }

    @Test
    void parseCaseReferences_handlesBlankDuplicatesAndWhitespace() {
        assertThat(EcmMigrationRestoreStateTask.parseCaseReferences("")).isEmpty();
        assertThat(EcmMigrationRestoreStateTask.parseCaseReferences(
                " 1700000000000001 , 1700000000000002 , 1700000000000001 "))
                .containsExactly(CASE_REF_1, CASE_REF_2);
    }

    @Test
    void run_dryRunDoesNotSubmitEvent() throws Exception {
        AffectedCase affected = new AffectedCase(CASE_REF_1, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, ACCEPTED_STATE);
        when(jdbcTemplate.query(
                eq(EcmMigrationRestoreStateTask.FIND_AFFECTED_CASES_BY_REFERENCES_SQL),
                any(MapSqlParameterSource.class),
                any(RowMapper.class)))
                .thenReturn(List.of(affected));

        CCDRequest request = buildCcdRequest(ENGLANDWALES_CASE_TYPE_ID, ACCEPTED_STATE);
        when(ccdClient.startEventForCase(
                AUTH_TOKEN, ENGLANDWALES_CASE_TYPE_ID, EMPLOYMENT, String.valueOf(CASE_REF_1),
                EcmMigrationRestoreStateTask.FIX_CASE_API))
                .thenReturn(request);

        EcmMigrationRestoreStateTask task = createTask(String.valueOf(CASE_REF_1), true, 2);
        task.run();

        verify(ccdClient, never()).submitEventForCase(any(CcdSubmitEventParams.class));
    }

    @Test
    void run_restoresStateViaFixCaseApiWithStateApiSet() throws Exception {
        AffectedCase affected = new AffectedCase(CASE_REF_1, SCOTLAND_CASE_TYPE_ID, CLOSED_STATE, ACCEPTED_STATE);
        when(jdbcTemplate.query(
                eq(EcmMigrationRestoreStateTask.FIND_AFFECTED_CASES_BY_REFERENCES_SQL),
                any(MapSqlParameterSource.class),
                any(RowMapper.class)))
                .thenReturn(List.of(affected));

        CCDRequest request = buildCcdRequest(SCOTLAND_CASE_TYPE_ID, ACCEPTED_STATE);
        when(ccdClient.startEventForCase(
                AUTH_TOKEN, SCOTLAND_CASE_TYPE_ID, EMPLOYMENT, String.valueOf(CASE_REF_1),
                EcmMigrationRestoreStateTask.FIX_CASE_API))
                .thenReturn(request);

        SubmitEvent submitEvent = new SubmitEvent();
        submitEvent.setState(CLOSED_STATE);
        when(ccdClient.submitEventForCase(any(CcdSubmitEventParams.class))).thenReturn(submitEvent);

        EcmMigrationRestoreStateTask task = createTask(CASE_REF_1 + "," + CASE_REF_2, false, 2);
        task.run();

        ArgumentCaptor<CcdSubmitEventParams> paramsCaptor = ArgumentCaptor.forClass(CcdSubmitEventParams.class);
        verify(ccdClient).submitEventForCase(paramsCaptor.capture());

        CcdSubmitEventParams captured = paramsCaptor.getValue();
        assertThat(captured.getCaseId()).isEqualTo(String.valueOf(CASE_REF_1));
        assertThat(captured.getCaseTypeId()).isEqualTo(SCOTLAND_CASE_TYPE_ID);
        assertThat(captured.getJurisdiction()).isEqualTo(EMPLOYMENT);
        assertThat(captured.getCaseData().getStateAPI()).isEqualTo(CLOSED_STATE);
        assertThat(captured.getEventSummary()).isEqualTo(EcmMigrationRestoreStateTask.RECTIFY_EVENT_SUMMARY);
    }

    @Test
    void run_skipsAllWhenNoReferencesMatchQuery() throws Exception {
        when(jdbcTemplate.query(
                eq(EcmMigrationRestoreStateTask.FIND_AFFECTED_CASES_BY_REFERENCES_SQL),
                any(MapSqlParameterSource.class),
                any(RowMapper.class)))
                .thenReturn(List.of());

        EcmMigrationRestoreStateTask task = createTask(String.valueOf(CASE_REF_1), false, 2);
        task.run();

        verify(ccdClient, never()).startEventForCase(any(), any(), any(), any(), any());
    }

    @Test
    void restoreCaseState_skipsUnsupportedPreviousState() throws Exception {
        EcmMigrationRestoreStateTask task = createTask(String.valueOf(CASE_REF_1), false, 2);
        EcmMigrationRestoreStateTask.RestoreSummary summary = new EcmMigrationRestoreStateTask.RestoreSummary();
        AffectedCase affected = new AffectedCase(CASE_REF_1, ENGLANDWALES_CASE_TYPE_ID, PENDING_STATE, ACCEPTED_STATE);

        task.restoreCaseState(AUTH_TOKEN, affected, summary);

        assertThat(summary.skipped.get()).isEqualTo(1);
        verify(ccdClient, never()).startEventForCase(any(), any(), any(), any(), any());
    }

    @Test
    void restoreCaseState_skipsWhenCurrentStateNoLongerMatchesChangedState() throws Exception {
        when(ccdClient.startEventForCase(
                AUTH_TOKEN, ENGLANDWALES_CASE_TYPE_ID, EMPLOYMENT, String.valueOf(CASE_REF_1),
                EcmMigrationRestoreStateTask.FIX_CASE_API))
                .thenReturn(buildCcdRequest(ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE));

        EcmMigrationRestoreStateTask task = createTask(String.valueOf(CASE_REF_1), false, 2);
        EcmMigrationRestoreStateTask.RestoreSummary summary = new EcmMigrationRestoreStateTask.RestoreSummary();
        AffectedCase affected = new AffectedCase(CASE_REF_1, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, ACCEPTED_STATE);
        task.restoreCaseState(AUTH_TOKEN, affected, summary);

        assertThat(summary.skipped.get()).isEqualTo(1);
        verify(ccdClient, never()).submitEventForCase(any(CcdSubmitEventParams.class));
    }

    @Test
    void restoreCaseState_recordsFailureWhenStartReturnsNull() throws Exception {
        when(ccdClient.startEventForCase(
                AUTH_TOKEN, ENGLANDWALES_CASE_TYPE_ID, EMPLOYMENT, String.valueOf(CASE_REF_1),
                EcmMigrationRestoreStateTask.FIX_CASE_API))
                .thenReturn(null);

        EcmMigrationRestoreStateTask task = createTask(String.valueOf(CASE_REF_1), false, 2);
        EcmMigrationRestoreStateTask.RestoreSummary summary = new EcmMigrationRestoreStateTask.RestoreSummary();
        AffectedCase affected = new AffectedCase(CASE_REF_1, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, ACCEPTED_STATE);
        task.restoreCaseState(AUTH_TOKEN, affected, summary);

        assertThat(summary.failed.get()).isEqualTo(1);
    }

    @Test
    void restoreCaseState_recordsFailureWhenReturnedStateDoesNotMatchExpected() throws Exception {
        when(ccdClient.startEventForCase(
                AUTH_TOKEN, ENGLANDWALES_CASE_TYPE_ID, EMPLOYMENT, String.valueOf(CASE_REF_1),
                EcmMigrationRestoreStateTask.FIX_CASE_API))
                .thenReturn(buildCcdRequest(ENGLANDWALES_CASE_TYPE_ID, ACCEPTED_STATE));

        SubmitEvent submitEvent = new SubmitEvent();
        submitEvent.setState(ACCEPTED_STATE);
        when(ccdClient.submitEventForCase(any(CcdSubmitEventParams.class))).thenReturn(submitEvent);

        EcmMigrationRestoreStateTask task = createTask(String.valueOf(CASE_REF_1), false, 2);
        EcmMigrationRestoreStateTask.RestoreSummary summary = new EcmMigrationRestoreStateTask.RestoreSummary();
        AffectedCase affected = new AffectedCase(CASE_REF_1, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, ACCEPTED_STATE);
        task.restoreCaseState(AUTH_TOKEN, affected, summary);

        assertThat(summary.failed.get()).isEqualTo(1);
        assertThat(summary.restored.get()).isZero();
    }

    @Test
    void restoreCaseState_recordsFailureOnIoOrRestClientException() throws Exception {
        when(ccdClient.startEventForCase(
                AUTH_TOKEN, ENGLANDWALES_CASE_TYPE_ID, EMPLOYMENT, String.valueOf(CASE_REF_1),
                EcmMigrationRestoreStateTask.FIX_CASE_API))
                .thenThrow(new IOException("network error"));
        when(ccdClient.startEventForCase(
                AUTH_TOKEN, ENGLANDWALES_CASE_TYPE_ID, EMPLOYMENT, String.valueOf(CASE_REF_2),
                EcmMigrationRestoreStateTask.FIX_CASE_API))
                .thenThrow(new RestClientException("ccd error"));

        EcmMigrationRestoreStateTask task = createTask(String.valueOf(CASE_REF_1), false, 2);
        EcmMigrationRestoreStateTask.RestoreSummary summary = new EcmMigrationRestoreStateTask.RestoreSummary();
        task.restoreCaseState(
                AUTH_TOKEN, new AffectedCase(CASE_REF_1, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, ACCEPTED_STATE),
                summary);
        task.restoreCaseState(
                AUTH_TOKEN, new AffectedCase(CASE_REF_2, ENGLANDWALES_CASE_TYPE_ID, CLOSED_STATE, ACCEPTED_STATE),
                summary);

        assertThat(summary.failed.get()).isEqualTo(2);
    }

    private EcmMigrationRestoreStateTask createTask(String caseIds, boolean dryRun, int concurrency) {
        return new EcmMigrationRestoreStateTask(
                adminUserService,
                ccdClient,
                jdbcTemplate,
                caseIds,
                dryRun,
                concurrency
        );
    }

    private static CCDRequest buildCcdRequest(String caseTypeId, String state) {
        CaseData caseData = new CaseData();
        caseData.setStateAPI(ACCEPTED_STATE);

        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseTypeId(caseTypeId);
        caseDetails.setJurisdiction(EMPLOYMENT);
        caseDetails.setState(state);
        caseDetails.setCaseData(caseData);

        CCDRequest request = new CCDRequest();
        request.setCaseDetails(caseDetails);
        return request;
    }
}
