package uk.gov.hmcts.ethos.replacement.docmosis.tasks;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;
import uk.gov.hmcts.ccd.sdk.impl.PostgresAdvisoryLock;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.types.CasePreAcceptType;
import uk.gov.hmcts.ethos.replacement.docmosis.service.AdminUserService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.EmailService;
import uk.gov.hmcts.reform.authorisation.generators.AuthTokenGenerator;
import uk.gov.hmcts.reform.ccd.client.CoreCaseDataApi;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.EMPLOYMENT;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SCOTLAND_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(SpringExtension.class)
class DataQualityTaskTest {

    private static final String ADMIN_TOKEN = "AdminToken";
    private static final String CASE_ID = "1234567890123456";
    private static final String CASE_ID_2 = "9876543210987654";
    private static final String REFORM_CASE_ID = "1111222233334444";
    private static final String ET_CASE_TYPE_ID = "ET_EnglandWales";
    private static final String ECM_CASE_TYPE_ID = "Manchester";
    private static final String ECM_SCOTLAND_CASE_TYPE_ID = "Scotland";
    private static final String MIGRATED_STATE = "Migrated";
    private static final String REFORM_CASE_LINK =
        "<a href=\"/cases/case-details/" + REFORM_CASE_ID + "\">1800001/2025</a>";
    private static final String FIX_CASE_API_EVENT_ID = "fixCaseAPI";
    private static final String ACCEPTED_DATE = "2025-04-10";
    private static final String REJECTED_DATE = "2025-04-12";

    private DataQualityTask dataQualityTask;

    @MockitoBean
    private AdminUserService adminUserService;

    @MockitoBean
    private CcdClient ccdClient;

    @MockitoBean
    private uk.gov.hmcts.ecm.compat.common.client.CcdClient ecmCcdClient;

    @MockitoBean
    private CoreCaseDataApi coreCaseDataApi;

    @MockitoBean
    private AuthTokenGenerator authTokenGenerator;

    @MockitoBean
    private EmailService emailService;

    @MockitoBean
    private PostgresAdvisoryLock advisoryLock;

    @Captor
    private ArgumentCaptor<CaseData> etCaseDataCaptor;

    @Captor
    private ArgumentCaptor<uk.gov.hmcts.ecm.common.model.ccd.CaseData> ecmCaseDataCaptor;

    @BeforeEach
    void setUp() {
        dataQualityTask = new DataQualityTask(adminUserService, ccdClient, ecmCcdClient, coreCaseDataApi,
            authTokenGenerator, emailService, advisoryLock);
        when(adminUserService.getAdminUserToken()).thenReturn(ADMIN_TOKEN);
        when(advisoryLock.runIfAcquired(eq("et-data-quality"), eq("task"), any(Runnable.class)))
            .thenAnswer(invocation -> {
                Runnable operation = invocation.getArgument(2);
                operation.run();
                return true;
            });
        ReflectionTestUtils.setField(dataQualityTask, "enabled", true);
        ReflectionTestUtils.setField(dataQualityTask, "serviceOwnerEmail", "service.owner@example.com");
        ReflectionTestUtils.setField(dataQualityTask, "dataQualityReportTemplateId", "report-template-id");
        setEtCase();
    }

    @Test
    void run_doesNothing_whenCasesToUpdateIsEmptyOrNull() {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", null);
        dataQualityTask.run();
        verify(coreCaseDataApi, never()).getCase(any(), any(), any());

        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", "");
        dataQualityTask.run();
        verify(coreCaseDataApi, never()).getCase(any(), any(), any());

        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", " , ");
        dataQualityTask.run();
        verify(coreCaseDataApi, never()).getCase(any(), any(), any());
    }

    @Test
    void processCaseUpdate_skipsCase_whenUnknownCaseType() throws Exception {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", CASE_ID);
        mockGetCase(CASE_ID, "UnknownCaseTypeId");

        dataQualityTask.run();

        verify(ccdClient, never()).startEventForCase(any(), any(), any(), any(), any());
        verify(ecmCcdClient, never()).startEventForCase(any(), any(), any(), any(), any());
    }

    @Test
    void processCaseUpdate_recordsFailure_whenCoreCaseDataApiThrows() throws Exception {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", CASE_ID);
        when(coreCaseDataApi.getCase(eq(ADMIN_TOKEN), any(), eq(CASE_ID)))
            .thenThrow(new RuntimeException("CCD Get Case Error"));

        dataQualityTask.run();

        verify(ccdClient, never()).startEventForCase(any(), any(), any(), any(), any());
        verify(emailService).sendEmail(eq("report-template-id"), eq("service.owner@example.com"), any());
    }

    @Test
    void processCaseUpdate_recordsFailure_whenCcdClientThrows() throws Exception {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", CASE_ID);
        mockGetCase(CASE_ID, ET_CASE_TYPE_ID);
        when(ccdClient.startEventForCase(ADMIN_TOKEN, ET_CASE_TYPE_ID, EMPLOYMENT, CASE_ID, FIX_CASE_API_EVENT_ID))
            .thenThrow(new IOException("CCD Start Event Error"));

        dataQualityTask.run();

        verify(ccdClient, never()).submitEventForCase(any(), any(), any(), any(), any(), any());
        verify(emailService).sendEmail(eq("report-template-id"), eq("service.owner@example.com"), any());
    }

    @Test
    void updatePreAcceptCase_et_setsCaseAcceptedNoAndCopiesDateAcceptedToDateRejected() throws Exception {
        CaseData caseData = buildEtCaseData(YES, ACCEPTED_DATE, null, null);
        caseData.setStateAPI("Accepted");
        mockEtStartEvent(ET_CASE_TYPE_ID, CASE_ID, caseData);

        dataQualityTask.run();

        verify(ccdClient).submitEventForCase(eq(ADMIN_TOKEN), etCaseDataCaptor.capture(),
            eq(ET_CASE_TYPE_ID), eq(EMPLOYMENT), any(), eq(CASE_ID));
        CaseData submittedData = etCaseDataCaptor.getValue();
        assertNull(submittedData.getStateAPI());
        assertEquals(NO, submittedData.getPreAcceptCase().getCaseAccepted());
        assertEquals(ACCEPTED_DATE, submittedData.getPreAcceptCase().getDateRejected());
        assertNull(submittedData.getPreAcceptCase().getDateAccepted());
        assertEquals(List.of(DataQualityTask.REJECT_REASON_CASE_INPUT_IN_ERROR),
            submittedData.getPreAcceptCase().getRejectReason());
    }

    @Test
    void updatePreAcceptCase_etScotland_updatesCase() throws Exception {
        mockGetCase(CASE_ID, SCOTLAND_CASE_TYPE_ID);
        CaseData caseData = buildEtCaseData(YES, ACCEPTED_DATE, null, null);
        mockEtStartEvent(SCOTLAND_CASE_TYPE_ID, CASE_ID, caseData);

        dataQualityTask.run();

        verify(ccdClient).submitEventForCase(eq(ADMIN_TOKEN), etCaseDataCaptor.capture(),
            eq(SCOTLAND_CASE_TYPE_ID), eq(EMPLOYMENT), any(), eq(CASE_ID));
        assertEquals(NO, etCaseDataCaptor.getValue().getPreAcceptCase().getCaseAccepted());
        assertEquals(ACCEPTED_DATE, etCaseDataCaptor.getValue().getPreAcceptCase().getDateRejected());
        assertEquals(List.of(DataQualityTask.REJECT_REASON_CASE_INPUT_IN_ERROR),
            etCaseDataCaptor.getValue().getPreAcceptCase().getRejectReason());
    }

    @Test
    void updatePreAcceptCase_ecm_setsCaseAcceptedNoAndCopiesDateAcceptedToDateRejected() throws Exception {
        setEcmCase();
        uk.gov.hmcts.ecm.common.model.ccd.CaseData ecmCaseData = buildEcmCaseData(YES, ACCEPTED_DATE, null, null);
        ecmCaseData.setStateAPI("Accepted");
        when(ecmCcdClient.startEventForCase(ADMIN_TOKEN, ECM_CASE_TYPE_ID, EMPLOYMENT, CASE_ID, FIX_CASE_API_EVENT_ID))
            .thenReturn(buildEcmCcdRequest(ecmCaseData));

        dataQualityTask.run();

        verify(ecmCcdClient).submitEventForCase(eq(ADMIN_TOKEN), ecmCaseDataCaptor.capture(),
            eq(ECM_CASE_TYPE_ID), eq(EMPLOYMENT), any(), eq(CASE_ID));
        uk.gov.hmcts.ecm.common.model.ccd.CaseData submittedData = ecmCaseDataCaptor.getValue();
        assertNull(submittedData.getStateAPI());
        assertEquals(NO, submittedData.getPreAcceptCase().getCaseAccepted());
        assertEquals(ACCEPTED_DATE, submittedData.getPreAcceptCase().getDateRejected());
        assertNull(submittedData.getPreAcceptCase().getDateAccepted());
        assertEquals(List.of(DataQualityTask.REJECT_REASON_CASE_INPUT_IN_ERROR),
            submittedData.getPreAcceptCase().getRejectReason());
    }

    @Test
    void updatePreAcceptCase_doesNotSubmit_whenPreAcceptCaseIsNull() throws Exception {
        CaseData caseData = new CaseData();
        mockEtStartEvent(ET_CASE_TYPE_ID, CASE_ID, caseData);

        dataQualityTask.run();

        verify(ccdClient, never()).submitEventForCase(any(), any(), any(), any(), any(), any());
    }

    @Test
    void updatePreAcceptCase_doesNotSubmit_whenAlreadyRejectedWithCaseInputInError() throws Exception {
        CaseData caseData = buildEtCaseData(
            NO, null, REJECTED_DATE, List.of(DataQualityTask.REJECT_REASON_CASE_INPUT_IN_ERROR));
        mockEtStartEvent(ET_CASE_TYPE_ID, CASE_ID, caseData);

        dataQualityTask.run();

        verify(ccdClient, never()).submitEventForCase(any(), any(), any(), any(), any(), any());
    }

    @Test
    void updatePreAcceptCase_preservesExistingDateRejected_whenDateAcceptedIsNull() throws Exception {
        CaseData caseData = buildEtCaseData(YES, null, REJECTED_DATE, null);
        mockEtStartEvent(ET_CASE_TYPE_ID, CASE_ID, caseData);

        dataQualityTask.run();

        verify(ccdClient).submitEventForCase(eq(ADMIN_TOKEN), etCaseDataCaptor.capture(),
            eq(ET_CASE_TYPE_ID), eq(EMPLOYMENT), any(), eq(CASE_ID));
        assertEquals(REJECTED_DATE, etCaseDataCaptor.getValue().getPreAcceptCase().getDateRejected());
        assertEquals(NO, etCaseDataCaptor.getValue().getPreAcceptCase().getCaseAccepted());
        assertEquals(List.of(DataQualityTask.REJECT_REASON_CASE_INPUT_IN_ERROR),
            etCaseDataCaptor.getValue().getPreAcceptCase().getRejectReason());
    }

    @Test
    void run_processesBothEtAndEcmCasesInSameBatch() throws Exception {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", CASE_ID + "," + CASE_ID_2);
        mockGetCase(CASE_ID, ET_CASE_TYPE_ID);
        mockGetCase(CASE_ID_2, ECM_CASE_TYPE_ID);

        mockEtStartEvent(ET_CASE_TYPE_ID, CASE_ID, buildEtCaseData(YES, ACCEPTED_DATE, null, null));
        when(ecmCcdClient.startEventForCase(
            ADMIN_TOKEN, ECM_CASE_TYPE_ID, EMPLOYMENT, CASE_ID_2, FIX_CASE_API_EVENT_ID))
            .thenReturn(buildEcmCcdRequest(buildEcmCaseData(YES, ACCEPTED_DATE, null, null)));

        dataQualityTask.run();

        verify(ccdClient).submitEventForCase(
            eq(ADMIN_TOKEN), any(CaseData.class), eq(ET_CASE_TYPE_ID), eq(EMPLOYMENT), any(), eq(CASE_ID));
        verify(ecmCcdClient).submitEventForCase(
            eq(ADMIN_TOKEN), any(uk.gov.hmcts.ecm.common.model.ccd.CaseData.class),
            eq(ECM_CASE_TYPE_ID), eq(EMPLOYMENT), any(), eq(CASE_ID_2));
    }

    @Test
    void dryRun_doesNotSubmitButUploadsAndEmailsReport() throws Exception {
        CaseData caseData = buildEtCaseData(YES, ACCEPTED_DATE, null, null);
        mockEtStartEvent(ET_CASE_TYPE_ID, CASE_ID, caseData);
        ReflectionTestUtils.setField(dataQualityTask, "dryRun", true);

        dataQualityTask.run();

        verify(ccdClient, never()).submitEventForCase(any(), any(), any(), any(), any(), any());
        verify(emailService).sendEmail(eq("report-template-id"), eq("service.owner@example.com"), any());
    }

    @Test
    void liveRun_submitsCorrectionAndEmailsReport() throws Exception {
        CaseData caseData = buildEtCaseData(YES, ACCEPTED_DATE, null, null);
        mockEtStartEvent(ET_CASE_TYPE_ID, CASE_ID, caseData);

        dataQualityTask.run();

        verify(ccdClient).submitEventForCase(any(), any(), any(), any(), any(), any());
        verify(emailService).sendEmail(eq("report-template-id"), eq("service.owner@example.com"), any());
    }

    @Test
    void updatePreAcceptCase_migratedEcm_resolvesAndUpdatesReformCase() throws Exception {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", CASE_ID);
        mockGetCase(CASE_ID, ECM_CASE_TYPE_ID, MIGRATED_STATE, Map.of("reformCaseLink", REFORM_CASE_LINK));
        mockGetCase(REFORM_CASE_ID, ET_CASE_TYPE_ID);
        CaseData reformCaseData = buildEtCaseData(YES, ACCEPTED_DATE, null, null);
        reformCaseData.setStateAPI("Accepted");
        mockEtStartEvent(ET_CASE_TYPE_ID, REFORM_CASE_ID, reformCaseData);

        dataQualityTask.run();

        verify(ecmCcdClient, never()).startEventForCase(any(), any(), any(), any(), any());
        verify(ccdClient).submitEventForCase(eq(ADMIN_TOKEN), etCaseDataCaptor.capture(),
            eq(ET_CASE_TYPE_ID), eq(EMPLOYMENT), any(), eq(REFORM_CASE_ID));
        CaseData submittedData = etCaseDataCaptor.getValue();
        assertNull(submittedData.getStateAPI());
        assertEquals(NO, submittedData.getPreAcceptCase().getCaseAccepted());
        assertEquals(ACCEPTED_DATE, submittedData.getPreAcceptCase().getDateRejected());
        assertNull(submittedData.getPreAcceptCase().getDateAccepted());
        assertEquals(List.of(DataQualityTask.REJECT_REASON_CASE_INPUT_IN_ERROR),
            submittedData.getPreAcceptCase().getRejectReason());
    }

    @Test
    void updatePreAcceptCase_migratedScotlandEcm_resolvesAndUpdatesScotlandReformCase() throws Exception {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", CASE_ID);
        mockGetCase(CASE_ID, ECM_SCOTLAND_CASE_TYPE_ID, MIGRATED_STATE, Map.of("reformCaseLink", REFORM_CASE_LINK));
        mockGetCase(REFORM_CASE_ID, SCOTLAND_CASE_TYPE_ID);
        CaseData reformCaseData = buildEtCaseData(YES, ACCEPTED_DATE, null, null);
        reformCaseData.setStateAPI("Accepted");
        mockEtStartEvent(SCOTLAND_CASE_TYPE_ID, REFORM_CASE_ID, reformCaseData);

        dataQualityTask.run();

        verify(ecmCcdClient, never()).startEventForCase(any(), any(), any(), any(), any());
        verify(ccdClient).submitEventForCase(eq(ADMIN_TOKEN), etCaseDataCaptor.capture(),
            eq(SCOTLAND_CASE_TYPE_ID), eq(EMPLOYMENT), any(), eq(REFORM_CASE_ID));
        assertNull(etCaseDataCaptor.getValue().getStateAPI());
        assertEquals(NO, etCaseDataCaptor.getValue().getPreAcceptCase().getCaseAccepted());
    }

    @Test
    void processCaseUpdate_migratedEcm_recordsFailure_whenReformCaseLinkMissing() throws Exception {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", CASE_ID);
        mockGetCase(CASE_ID, ECM_CASE_TYPE_ID, MIGRATED_STATE, null);

        dataQualityTask.run();

        verify(ecmCcdClient, never()).startEventForCase(any(), any(), any(), any(), any());
        verify(ccdClient, never()).startEventForCase(any(), any(), any(), any(), any());
        verify(emailService).sendEmail(eq("report-template-id"), eq("service.owner@example.com"), any());
    }

    @Test
    void processCaseUpdate_migratedEcm_recordsFailure_whenReformCaseLinkInvalid() throws Exception {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", CASE_ID);
        mockGetCase(CASE_ID, ECM_CASE_TYPE_ID, MIGRATED_STATE,
            Map.of("reformCaseLink", "<a href=\"/cases/case-details/1234\">1800001/2025</a>"));

        dataQualityTask.run();

        verify(ecmCcdClient, never()).startEventForCase(any(), any(), any(), any(), any());
        verify(ccdClient, never()).startEventForCase(any(), any(), any(), any(), any());
        verify(emailService).sendEmail(eq("report-template-id"), eq("service.owner@example.com"), any());
    }

    @Test
    void processCaseUpdate_migratedEcm_recordsFailure_whenResolvedCaseIsNotReformType() throws Exception {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", CASE_ID);
        mockGetCase(CASE_ID, ECM_CASE_TYPE_ID, MIGRATED_STATE, Map.of("reformCaseLink", REFORM_CASE_LINK));
        mockGetCase(REFORM_CASE_ID, ECM_CASE_TYPE_ID);

        dataQualityTask.run();

        verify(ecmCcdClient, never()).startEventForCase(any(), any(), any(), any(), any());
        verify(ccdClient, never()).startEventForCase(any(), any(), any(), any(), any());
        verify(emailService).sendEmail(eq("report-template-id"), eq("service.owner@example.com"), any());
    }

    @Test
    void run_whenDisabled_skipsExecution() {
        ReflectionTestUtils.setField(dataQualityTask, "enabled", false);

        dataQualityTask.run();

        verify(advisoryLock, never()).runIfAcquired(any(), any(), any(Runnable.class));
        verify(adminUserService, never()).getAdminUserToken();
        verify(coreCaseDataApi, never()).getCase(any(), any(), any());
    }

    @Test
    void run_whenLockNotAcquired_skipsExecution() {
        when(advisoryLock.runIfAcquired(eq("et-data-quality"), eq("task"), any(Runnable.class)))
            .thenReturn(false);

        dataQualityTask.run();

        verify(advisoryLock).runIfAcquired(eq("et-data-quality"), eq("task"), any(Runnable.class));
        verify(adminUserService, never()).getAdminUserToken();
        verify(coreCaseDataApi, never()).getCase(any(), any(), any());
    }

    @Test
    void dataSourceConstructor_createsTask() {
        DataSource dataSource = mock(DataSource.class);
        DataQualityTask task = new DataQualityTask(adminUserService, ccdClient, ecmCcdClient, coreCaseDataApi,
            authTokenGenerator, emailService, dataSource);
        assertNotNull(task);
    }

    private void setEtCase() {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", CASE_ID);
        mockGetCase(CASE_ID, ET_CASE_TYPE_ID);
    }

    private void setEcmCase() {
        ReflectionTestUtils.setField(dataQualityTask, "casesToUpdate", CASE_ID);
        mockGetCase(CASE_ID, ECM_CASE_TYPE_ID);
    }

    private void mockGetCase(String caseId, String caseTypeId) {
        mockGetCase(caseId, caseTypeId, null, null);
    }

    private void mockGetCase(String caseId, String caseTypeId, String state, Map<String, Object> data) {
        uk.gov.hmcts.reform.ccd.client.model.CaseDetails reformCaseDetails =
            uk.gov.hmcts.reform.ccd.client.model.CaseDetails.builder()
                .caseTypeId(caseTypeId)
                .state(state)
                .data(data)
                .build();
        when(coreCaseDataApi.getCase(eq(ADMIN_TOKEN), any(), eq(caseId)))
            .thenReturn(reformCaseDetails);
    }

    private void mockEtStartEvent(String caseTypeId, String caseId, CaseData caseData) throws IOException {
        when(ccdClient.startEventForCase(ADMIN_TOKEN, caseTypeId, EMPLOYMENT, caseId, FIX_CASE_API_EVENT_ID))
            .thenReturn(buildEtCcdRequest(caseData));
    }

    private CCDRequest buildEtCcdRequest(CaseData caseData) {
        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseData(caseData);
        caseDetails.setJurisdiction(EMPLOYMENT);
        CCDRequest ccdRequest = new CCDRequest();
        ccdRequest.setCaseDetails(caseDetails);
        return ccdRequest;
    }

    private uk.gov.hmcts.ecm.common.model.ccd.CCDRequest buildEcmCcdRequest(
            uk.gov.hmcts.ecm.common.model.ccd.CaseData caseData) {
        uk.gov.hmcts.ecm.common.model.ccd.CaseDetails caseDetails =
            new uk.gov.hmcts.ecm.common.model.ccd.CaseDetails();
        caseDetails.setCaseData(caseData);
        caseDetails.setJurisdiction(EMPLOYMENT);
        uk.gov.hmcts.ecm.common.model.ccd.CCDRequest ccdRequest =
            new uk.gov.hmcts.ecm.common.model.ccd.CCDRequest();
        ccdRequest.setCaseDetails(caseDetails);
        return ccdRequest;
    }

    private CaseData buildEtCaseData(String caseAccepted, String dateAccepted,
                                     String dateRejected, List<String> rejectReason) {
        CasePreAcceptType preAccept = new CasePreAcceptType();
        preAccept.setCaseAccepted(caseAccepted);
        preAccept.setDateAccepted(dateAccepted);
        preAccept.setDateRejected(dateRejected);
        preAccept.setRejectReason(rejectReason);
        CaseData caseData = new CaseData();
        caseData.setEthosCaseReference("6000001/2025");
        caseData.setPreAcceptCase(preAccept);
        return caseData;
    }

    private uk.gov.hmcts.ecm.common.model.ccd.CaseData buildEcmCaseData(String caseAccepted, String dateAccepted,
                                                                        String dateRejected,
                                                                        List<String> rejectReason) {
        uk.gov.hmcts.ecm.common.model.ccd.types.CasePreAcceptType preAccept =
            new uk.gov.hmcts.ecm.common.model.ccd.types.CasePreAcceptType();
        preAccept.setCaseAccepted(caseAccepted);
        preAccept.setDateAccepted(dateAccepted);
        preAccept.setDateRejected(dateRejected);
        preAccept.setRejectReason(rejectReason);
        uk.gov.hmcts.ecm.common.model.ccd.CaseData caseData =
            new uk.gov.hmcts.ecm.common.model.ccd.CaseData();
        caseData.setEthosCaseReference("1800001/2025");
        caseData.setPreAcceptCase(preAccept);
        return caseData;
    }
}
