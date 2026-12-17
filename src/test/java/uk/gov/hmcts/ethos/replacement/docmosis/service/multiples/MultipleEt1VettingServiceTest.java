package uk.gov.hmcts.ethos.replacement.docmosis.service.multiples;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicValueType;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.DocumentInfo;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.ccd.items.JurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.JurCodesType;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.et.common.model.multiples.MultipleDetails;
import uk.gov.hmcts.ethos.replacement.docmosis.service.DocumentManagementService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.Et1VettingService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.ReportDataService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.excel.MultipleHelperService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.excel.SingleCasesReadingService;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_BULK_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ET1_ONLINE_CASE_SOURCE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.OPEN_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@ExtendWith(MockitoExtension.class)
class MultipleEt1VettingServiceTest {

    private static final String USER_TOKEN = "Bearer test-token";
    private static final String MULTIPLE_CASE_ID = "1700000000000001";
    private static final String LEAD_REF = "6000001/2026";
    private static final String CHILD_REF = "6000002/2026";
    private static final String MULTIPLE_REF = "6000001";

    @Mock
    private Et1VettingService et1VettingService;
    @Mock
    private MultipleVettingCaseRepository multipleVettingCaseRepository;
    @Mock
    private SingleCasesReadingService singleCasesReadingService;
    @Mock
    private DocumentManagementService documentManagementService;
    @Mock
    private ReportDataService reportDataService;
    @Mock
    private MultipleHelperService multipleHelperService;

    @InjectMocks
    private MultipleEt1VettingService multipleEt1VettingService;

    private MultipleDetails multipleDetails;
    private CaseDetails leadCaseDetails;
    private SubmitEvent leadSubmitEvent;

    @BeforeEach
    void setUp() {
        MultipleData multipleData = new MultipleData();
        multipleData.setMultipleReference(MULTIPLE_REF);
        multipleData.setMultipleSource(ET1_ONLINE_CASE_SOURCE);
        multipleData.setLeadEthosCaseRef(LEAD_REF);
        multipleData.setManagingOffice("Manchester");
        multipleData.setState(OPEN_STATE);

        multipleDetails = new MultipleDetails();
        multipleDetails.setCaseId(MULTIPLE_CASE_ID);
        multipleDetails.setCaseTypeId(ENGLANDWALES_BULK_CASE_TYPE_ID);
        multipleDetails.setJurisdiction("EMPLOYMENT");
        multipleDetails.setCaseData(multipleData);

        CaseData leadCaseData = new CaseData();
        leadCaseData.setEthosCaseReference(LEAD_REF);
        leadCaseData.setClaimant("Jane Doe");
        leadCaseData.setManagingOffice("Manchester");
        JurCodesType jurCodesType = new JurCodesType();
        jurCodesType.setJuridictionCodesList("ADT");
        JurCodesTypeItem jurItem = new JurCodesTypeItem();
        jurItem.setValue(jurCodesType);
        leadCaseData.setJurCodesCollection(List.of(jurItem));
        leadCaseData.setSuggestedHearingVenues(
                DynamicFixedListType.of(DynamicValueType.create("Manchester", "Manchester")));

        leadCaseDetails = new CaseDetails();
        leadCaseDetails.setCaseId("1700000000000002");
        leadCaseDetails.setCaseTypeId(ENGLANDWALES_CASE_TYPE_ID);
        leadCaseDetails.setState("Submitted");
        leadCaseDetails.setCaseData(leadCaseData);

        leadSubmitEvent = new SubmitEvent();
        leadSubmitEvent.setCaseId(1_700_000_000_000_002L);
        leadSubmitEvent.setState("Submitted");
        leadSubmitEvent.setCaseData(leadCaseData);
    }

    @Test
    void initialiseEt1Vetting_loadsLeadFromDbWithoutElasticSearch() {
        when(multipleVettingCaseRepository.findLeadCase(ENGLANDWALES_CASE_TYPE_ID, MULTIPLE_REF, LEAD_REF))
                .thenReturn(Optional.of(leadCaseDetails));

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.initialiseEt1Vetting(multipleDetails, USER_TOKEN, errors);

        assertThat(errors).isEmpty();
        verify(et1VettingService).initialiseMultipleEt1Vetting(
                multipleDetails.getCaseData(), leadCaseDetails, MULTIPLE_CASE_ID);
        verifyNoInteractions(singleCasesReadingService);
    }

    @Test
    void initialiseEt1Vetting_fallsBackToElasticSearchWhenNotInDb() {
        multipleDetails.getCaseData().setLeadEthosCaseRef(null);
        multipleDetails.getCaseData().setLeadCase("<a href=\"/cases/123\">" + LEAD_REF + "</a>");
        when(multipleVettingCaseRepository.findLeadCase(ENGLANDWALES_CASE_TYPE_ID, MULTIPLE_REF, LEAD_REF))
                .thenReturn(Optional.empty());
        when(singleCasesReadingService.retrieveSingleCase(
                USER_TOKEN, ENGLANDWALES_BULK_CASE_TYPE_ID, LEAD_REF, ET1_ONLINE_CASE_SOURCE))
                .thenReturn(leadSubmitEvent);

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.initialiseEt1Vetting(multipleDetails, USER_TOKEN, errors);

        assertThat(errors).isEmpty();
        verify(et1VettingService).initialiseMultipleEt1Vetting(any(), any(), eq(MULTIPLE_CASE_ID));
    }

    @Test
    void initialiseEt1Vetting_leadNotFoundAddsError() {
        when(multipleVettingCaseRepository.findLeadCase(any(), any(), any())).thenReturn(Optional.empty());
        when(singleCasesReadingService.retrieveSingleCase(any(), any(), any(), any())).thenReturn(null);

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.initialiseEt1Vetting(multipleDetails, USER_TOKEN, errors);

        assertThat(errors).containsExactly(MultipleEt1VettingService.LEAD_CASE_NOT_FOUND_ERROR);
        verify(et1VettingService, never()).initialiseMultipleEt1Vetting(any(), any(), any());
    }

    @Test
    void processJurisdictionCodes_validatesAndPopulatesTrack() {
        when(multipleVettingCaseRepository.findLeadCase(ENGLANDWALES_CASE_TYPE_ID, MULTIPLE_REF, LEAD_REF))
                .thenReturn(Optional.of(leadCaseDetails));
        when(et1VettingService.validateJurisdictionCodes(
                multipleDetails.getCaseData(), leadCaseDetails.getCaseData().getJurCodesCollection()))
                .thenReturn(List.of());
        when(et1VettingService.populateEt1TrackAllocationHtml(
                multipleDetails.getCaseData(), leadCaseDetails.getCaseData().getJurCodesCollection()))
                .thenReturn("<p>Standard</p>");

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.processJurisdictionCodes(multipleDetails, USER_TOKEN, errors);

        assertThat(errors).isEmpty();
        assertThat(multipleDetails.getCaseData().getTrackAllocation()).isEqualTo("<p>Standard</p>");
        verify(et1VettingService).populateTribunalOfficeFields(multipleDetails.getCaseData());
    }

    @Test
    void processJurisdictionCodes_validationErrorsSkipsTrackAllocation() {
        when(multipleVettingCaseRepository.findLeadCase(ENGLANDWALES_CASE_TYPE_ID, MULTIPLE_REF, LEAD_REF))
                .thenReturn(Optional.of(leadCaseDetails));
        when(et1VettingService.validateJurisdictionCodes(any(), any()))
                .thenReturn(List.of("Duplicate code"));

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.processJurisdictionCodes(multipleDetails, USER_TOKEN, errors);

        assertThat(errors).containsExactly("Duplicate code");
        verify(et1VettingService, never()).populateEt1TrackAllocationHtml(any(), any());
        verify(et1VettingService).populateTribunalOfficeFields(multipleDetails.getCaseData());
    }

    @Test
    void processHearingVenue_populatesAddressesAndVenues() {
        when(multipleVettingCaseRepository.findLeadCase(ENGLANDWALES_CASE_TYPE_ID, MULTIPLE_REF, LEAD_REF))
                .thenReturn(Optional.of(leadCaseDetails));
        when(et1VettingService.getAddressesHtml(leadCaseDetails.getCaseData())).thenReturn("<p>Addresses</p>");

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.processHearingVenue(multipleDetails, USER_TOKEN, errors);

        assertThat(errors).isEmpty();
        assertThat(multipleDetails.getCaseData().getEt1AddressDetails()).isEqualTo("<p>Addresses</p>");
        verify(et1VettingService).populateHearingVenue(
                multipleDetails.getCaseData(), leadCaseDetails.getCaseData().getSuggestedHearingVenues());
    }

    @Test
    void aboutToSubmit_savesShellPdfAndClearsTransientFields() {
        multipleDetails.getCaseData().setEt1VettingCanServeClaimYesOrNo(YES);
        when(multipleVettingCaseRepository.findLeadCase(ENGLANDWALES_CASE_TYPE_ID, MULTIPLE_REF, LEAD_REF))
                .thenReturn(Optional.of(leadCaseDetails));
        when(reportDataService.getUserFullName(USER_TOKEN)).thenReturn("Case Worker");

        DocumentInfo shellDocInfo = DocumentInfo.builder()
                .url("http://dm-store/documents/shell/binary")
                .description("ET1 Vetting - 6000001.pdf")
                .build();
        when(et1VettingService.generateEt1VettingDocument(
                any(CaseData.class), eq(USER_TOKEN), eq(ENGLANDWALES_BULK_CASE_TYPE_ID)))
                .thenReturn(shellDocInfo);

        UploadedDocumentType shellUploaded = UploadedDocumentType.builder()
                .documentBinaryUrl("http://dm-store/documents/shell/binary")
                .documentUrl("http://dm-store/documents/shell")
                .documentFilename("ET1 Vetting - 6000001.pdf")
                .build();
        when(documentManagementService.addDocumentToDocumentField(shellDocInfo)).thenReturn(shellUploaded);

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.aboutToSubmit(multipleDetails, USER_TOKEN, errors);

        assertThat(errors).isEmpty();
        MultipleData resultData = multipleDetails.getCaseData();
        assertThat(resultData.getEt1VettingCompletedBy()).isEqualTo("Case Worker");
        assertThat(resultData.getEt1DateCompleted()).isNotBlank();
        assertThat(resultData.getEt1VettingDocument()).isEqualTo(shellUploaded);
        assertThat(resultData.getDocumentCollection()).hasSize(1);
        assertThat(resultData.getState()).isEqualTo(OPEN_STATE);

        ArgumentCaptor<CaseData> shellPdfCaptor = ArgumentCaptor.forClass(CaseData.class);
        verify(et1VettingService).generateEt1VettingDocument(
                shellPdfCaptor.capture(), eq(USER_TOKEN), eq(ENGLANDWALES_BULK_CASE_TYPE_ID));
        assertThat(shellPdfCaptor.getValue().getEthosCaseReference()).isEqualTo(MULTIPLE_REF);
        assertThat(shellPdfCaptor.getValue().getClaimant()).isEqualTo(MULTIPLE_REF);

        verify(et1VettingService).setEraFieldsForMultiple(resultData, leadCaseDetails.getCaseData());
        verify(et1VettingService).clearEt1FieldsFromCaseData(resultData);
        verifyNoInteractions(multipleHelperService);
    }

    @Test
    void initialiseEt1Vetting_blockedWhenVettingAlreadyInProgress() {
        when(multipleVettingCaseRepository.isVettingInProgress(MULTIPLE_REF)).thenReturn(true);

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.initialiseEt1Vetting(multipleDetails, USER_TOKEN, errors);

        assertThat(errors).containsExactly(MultipleEt1VettingService.VETTING_IN_PROGRESS_ERROR);
        verify(et1VettingService, never()).initialiseMultipleEt1Vetting(any(), any(), any());
    }

    @Test
    void aboutToSubmit_blockedWhenVettingAlreadyInProgress() {
        when(multipleVettingCaseRepository.isVettingInProgress(MULTIPLE_REF)).thenReturn(true);

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.aboutToSubmit(multipleDetails, USER_TOKEN, errors);

        assertThat(errors).containsExactly(MultipleEt1VettingService.VETTING_IN_PROGRESS_ERROR);
        verifyNoInteractions(et1VettingService);
    }

    @Test
    void queueSingleCaseVetting_queuesThinPointerWithDeterministicIdempotencyKey() {
        multipleDetails.getCaseData().setEt1VettingDocument(UploadedDocumentType.builder()
                .documentUrl("http://dm-store/documents/abc-123")
                .documentBinaryUrl("http://dm-store/documents/abc-123/binary")
                .build());
        List<String> eligibleRefs = List.of(LEAD_REF, CHILD_REF);
        when(multipleVettingCaseRepository.findEligibleSingleCaseRefsForVetting(
                ENGLANDWALES_CASE_TYPE_ID, MULTIPLE_REF))
                .thenReturn(eligibleRefs);

        boolean result = multipleEt1VettingService.queueSingleCaseVetting(multipleDetails, USER_TOKEN);

        assertThat(result).isTrue();
        ArgumentCaptor<Et1VettingDataModel> modelCaptor = ArgumentCaptor.forClass(Et1VettingDataModel.class);
        ArgumentCaptor<String> keyCaptor = ArgumentCaptor.forClass(String.class);
        verify(multipleHelperService).sendEt1VettingToSinglesWithConfirmation(
                eq(USER_TOKEN), eq(multipleDetails), eq(eligibleRefs), modelCaptor.capture(),
                keyCaptor.capture(), anyList());
        assertThat(modelCaptor.getValue().getMultipleCaseId()).isEqualTo(MULTIPLE_CASE_ID);
        assertThat(keyCaptor.getValue()).isEqualTo("et1-vetting:" + MULTIPLE_CASE_ID + ":abc-123");
    }

    @Test
    void queueSingleCaseVetting_returnsFalseWhenQueueErrorsOccur() {
        List<String> eligibleRefs = List.of(LEAD_REF);
        when(multipleVettingCaseRepository.findEligibleSingleCaseRefsForVetting(
                ENGLANDWALES_CASE_TYPE_ID, MULTIPLE_REF))
                .thenReturn(eligibleRefs);
        doAnswer(invocation -> {
            List<String> errors = invocation.getArgument(5);
            errors.add("Failed to send the message to the queue");
            return null;
        }).when(multipleHelperService).sendEt1VettingToSinglesWithConfirmation(
                eq(USER_TOKEN), eq(multipleDetails), eq(eligibleRefs), any(), anyString(), anyList());

        assertThat(multipleEt1VettingService.queueSingleCaseVetting(multipleDetails, USER_TOKEN)).isFalse();
    }

    @Test
    void queueSingleCaseVetting_noEligibleCasesReturnsTrueWithoutQueueing() {
        when(multipleVettingCaseRepository.findEligibleSingleCaseRefsForVetting(
                ENGLANDWALES_CASE_TYPE_ID, MULTIPLE_REF))
                .thenReturn(List.of());

        assertThat(multipleEt1VettingService.queueSingleCaseVetting(multipleDetails, USER_TOKEN)).isTrue();
        verifyNoInteractions(multipleHelperService);
    }

    @Test
    void aboutToSubmit_missingLeadRefAddsError() {
        multipleDetails.getCaseData().setLeadEthosCaseRef(null);
        multipleDetails.getCaseData().setLeadCase(null);
        when(multipleVettingCaseRepository.findLeadCase(ENGLANDWALES_CASE_TYPE_ID, MULTIPLE_REF, ""))
                .thenReturn(Optional.empty());

        List<String> errors = new ArrayList<>();
        multipleEt1VettingService.aboutToSubmit(multipleDetails, USER_TOKEN, errors);

        assertThat(errors).containsExactly(MultipleEt1VettingService.LEAD_CASE_NOT_FOUND_ERROR);
        verifyNoInteractions(multipleHelperService);
    }
}
