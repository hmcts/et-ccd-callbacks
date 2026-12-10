package uk.gov.hmcts.ethos.replacement.docmosis.service.messagehandler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.ecm.common.model.helper.TribunalOffice;
import uk.gov.hmcts.ecm.common.model.servicebus.UpdateCaseMsg;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.CreationSingleDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.PreAcceptDataModel;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.et.common.model.multiples.SubmitMultipleEvent;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.MultipleErrors;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.MessageHandlerTestHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.AdminUserService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.multiples.MultipleVettingCaseRepository;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_BULK_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ERRORED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.MIGRATION_CASE_SOURCE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.OPEN_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.TRANSFERRED_STATE;

@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
class MultipleUpdateServiceTest {

    @InjectMocks
    private MultipleUpdateService multipleUpdateService;
    @Mock
    private CcdClient ccdClient;
    @Mock
    private AdminUserService adminUserService;
    @Mock
    private MultipleVettingCaseRepository multipleVettingCaseRepository;
    @Captor
    private ArgumentCaptor<MultipleData> multipleDataArgumentCaptor;
    @Captor
    private ArgumentCaptor<MultipleData> creationMultipleDataArgumentCaptor;

    private List<SubmitMultipleEvent> submitMultipleEvents;
    private SubmitMultipleEvent submitMultipleEvent;
    private UpdateCaseMsg updateCaseMsg;
    private static final String USER_TOKEN = "Token";

    @BeforeEach
    void setUp() {
        submitMultipleEvent = new SubmitMultipleEvent();
        MultipleData multipleData = new MultipleData();
        multipleData.setMultipleReference("4100001");
        submitMultipleEvent.setCaseData(multipleData);
        submitMultipleEvents = new ArrayList<>(Collections.singletonList(submitMultipleEvent));
        updateCaseMsg = MessageHandlerTestHelper.generateUpdateCaseMsg();

        when(adminUserService.getAdminUserToken()).thenReturn(USER_TOKEN);
    }

    @Test
    void testMultipleTransferSameCountry() throws IOException {
        updateCaseMsg = MessageHandlerTestHelper.generateCreationSingleCaseMsg();
        ((CreationSingleDataModel)updateCaseMsg.getDataModelParent()).setTransferSameCountry(true);
        var caseId = "12345";
        submitMultipleEvent.setCaseId(Long.parseLong(caseId));

        when(ccdClient.retrieveMultipleCasesElasticSearchWithRetries(USER_TOKEN, updateCaseMsg.getCaseTypeId(),
                                                                     updateCaseMsg.getMultipleRef()))
            .thenReturn(submitMultipleEvents);
        var ccdRequest = new CCDRequest();
        when(ccdClient.startBulkAmendEventForCase(USER_TOKEN, updateCaseMsg.getCaseTypeId(),
                                                  updateCaseMsg.getJurisdiction(), caseId)).thenReturn(ccdRequest);

        var multipleErrorsList = new ArrayList<MultipleErrors>();

        multipleUpdateService.sendUpdateToMultipleLogic(updateCaseMsg, multipleErrorsList);

        assertTrue(multipleErrorsList.isEmpty());
        verify(ccdClient).startBulkAmendEventForCase(USER_TOKEN, updateCaseMsg.getCaseTypeId(),
                                                     updateCaseMsg.getJurisdiction(), caseId);
        verify(ccdClient).submitMultipleEventForCase(eq(USER_TOKEN),
                                                     multipleDataArgumentCaptor.capture(),
                                                     eq(updateCaseMsg.getCaseTypeId()),
                                                     eq(updateCaseMsg.getJurisdiction()), eq(ccdRequest), eq(caseId));
        var actualMultipleData = multipleDataArgumentCaptor.getValue();
        assertEquals(OPEN_STATE, actualMultipleData.getState());
        assertNull(actualMultipleData.getLinkedMultipleCT());

        verify(ccdClient, never()).startCaseMultipleCreation(anyString(), anyString(), anyString());
    }

    @Test
    @SuppressWarnings({"PMD.LawOfDemeter"})
    void testMultipleTransferDifferentCountry() throws IOException {
        updateCaseMsg = MessageHandlerTestHelper.generateCreationSingleCaseMsg();
        String newManagingOffice = TribunalOffice.MANCHESTER.getOfficeName();
        CreationSingleDataModel dataModel = (CreationSingleDataModel)updateCaseMsg.getDataModelParent();
        dataModel.setOfficeCT(newManagingOffice);
        dataModel.setTransferSameCountry(false);
        String caseId = "12345";
        submitMultipleEvent.setCaseId(Long.parseLong(caseId));

        when(ccdClient.retrieveMultipleCasesElasticSearchWithRetries(USER_TOKEN, updateCaseMsg.getCaseTypeId(),
                                                                     updateCaseMsg.getMultipleRef()))
            .thenReturn(submitMultipleEvents);
        var ccdRequest = new CCDRequest();
        when(ccdClient.startBulkAmendEventForCase(USER_TOKEN, updateCaseMsg.getCaseTypeId(),
                                                  updateCaseMsg.getJurisdiction(), caseId)).thenReturn(ccdRequest);

        var creationCCDRequest = new CCDRequest();
        when(ccdClient.startCaseMultipleCreation(USER_TOKEN, ENGLANDWALES_BULK_CASE_TYPE_ID,
                                                 updateCaseMsg.getJurisdiction())).thenReturn(creationCCDRequest);

        var multipleErrorsList = new ArrayList<MultipleErrors>();

        multipleUpdateService.sendUpdateToMultipleLogic(updateCaseMsg, multipleErrorsList);

        assertTrue(multipleErrorsList.isEmpty());
        verify(ccdClient).startBulkAmendEventForCase(USER_TOKEN, updateCaseMsg.getCaseTypeId(),
                                                     updateCaseMsg.getJurisdiction(), caseId);
        verify(ccdClient).submitMultipleEventForCase(eq(USER_TOKEN),
                                                     multipleDataArgumentCaptor.capture(),
                                                     eq(updateCaseMsg.getCaseTypeId()),
                                                     eq(updateCaseMsg.getJurisdiction()), eq(ccdRequest), eq(caseId));
        var actualMultipleData = multipleDataArgumentCaptor.getValue();
        assertEquals(TRANSFERRED_STATE, actualMultipleData.getState());
        assertEquals("Transferred to " + newManagingOffice, actualMultipleData.getLinkedMultipleCT());
        assertEquals(dataModel.getReasonForCT(), actualMultipleData.getReasonForCT());
        assertEquals(dataModel.getPositionTypeCT(), actualMultipleData.getPositionType());

        verify(ccdClient, times(1)).submitMultipleCreation(eq(USER_TOKEN), creationMultipleDataArgumentCaptor.capture(),
                                                           eq(ENGLANDWALES_BULK_CASE_TYPE_ID),
                                                           eq(updateCaseMsg.getJurisdiction()),
                                                           eq(creationCCDRequest));
        actualMultipleData = creationMultipleDataArgumentCaptor.getValue();
        assertEquals(newManagingOffice, actualMultipleData.getManagingOffice());
        assertEquals(updateCaseMsg.getCaseTypeId(), actualMultipleData.getLinkedMultipleCT());
        assertEquals(MIGRATION_CASE_SOURCE, actualMultipleData.getMultipleSource());
        assertEquals(updateCaseMsg.getMultipleRef(), actualMultipleData.getMultipleReference());
    }

    @Test
    void sendUpdateToMultipleLogic() throws IOException {
        when(ccdClient.retrieveMultipleCasesElasticSearchWithRetries(anyString(),
                                                                     anyString(),
                                                                     anyString())).thenReturn(submitMultipleEvents);

        when(ccdClient.submitMultipleEventForCase(anyString(), any(), anyString(),
                                                  anyString(), any(), anyString())).thenReturn(submitMultipleEvent);
        multipleUpdateService.sendUpdateToMultipleLogic(updateCaseMsg, new ArrayList<>());

        verifyMocks();
    }

    @Test
    void sendUpdateToMultipleLogicEmptyES() throws IOException {
        when(ccdClient.retrieveMultipleCasesElasticSearchWithRetries(anyString(),
                                                                     anyString(),
                                                                     anyString())).thenReturn(new ArrayList<>());

        multipleUpdateService.sendUpdateToMultipleLogic(updateCaseMsg, new ArrayList<>());

        verify(ccdClient).retrieveMultipleCasesElasticSearchWithRetries(USER_TOKEN, updateCaseMsg.getCaseTypeId(),
                                                                        updateCaseMsg.getMultipleRef());
        verifyNoMoreInteractions(ccdClient);
    }

    @Test
    void sendUpdateToMultipleLogicNullES() throws IOException {
        when(ccdClient.retrieveMultipleCasesElasticSearchWithRetries(anyString(), anyString(),
                                                                     anyString())).thenReturn(null);

        multipleUpdateService.sendUpdateToMultipleLogic(updateCaseMsg, new ArrayList<>());

        verify(ccdClient).retrieveMultipleCasesElasticSearchWithRetries(USER_TOKEN, updateCaseMsg.getCaseTypeId(),
                                                                        updateCaseMsg.getMultipleRef());
        verifyNoMoreInteractions(ccdClient);
    }

    @Test
    void sendUpdateToMultipleLogicWithErrors() throws IOException {
        when(ccdClient.retrieveMultipleCasesElasticSearchWithRetries(anyString(),
                                                                     anyString(),
                                                                     anyString())).thenReturn(submitMultipleEvents);

        when(ccdClient.submitMultipleEventForCase(anyString(), any(),
                                                  anyString(), anyString(), any(),
                                                  anyString())).thenReturn(submitMultipleEvent);
        MultipleErrors multipleErrors = new MultipleErrors();
        multipleErrors.setDescription(ERRORED_STATE);
        multipleUpdateService.sendUpdateToMultipleLogic(updateCaseMsg, new ArrayList<>(Collections.singletonList(
            multipleErrors)));

        verify(ccdClient).retrieveMultipleCasesElasticSearchWithRetries(USER_TOKEN, updateCaseMsg.getCaseTypeId(),
                                                                        updateCaseMsg.getMultipleRef());
        verify(ccdClient).startBulkAmendEventForCase(eq(USER_TOKEN),
                                                     eq(updateCaseMsg.getCaseTypeId()),
                                                     eq(updateCaseMsg.getJurisdiction()),
                                                     any());
        verify(ccdClient).submitMultipleEventForCase(eq(USER_TOKEN),
                                                     multipleDataArgumentCaptor.capture(),
                                                     eq(updateCaseMsg.getCaseTypeId()),
                                                     eq(updateCaseMsg.getJurisdiction()),
                                                     any(),
                                                     any());
        assertEquals(ERRORED_STATE, multipleDataArgumentCaptor.getValue().getState());
    }

    @Test
    void sendUpdateToMultipleLogic_vettingSuccessSkipsShellUpdate() throws IOException {
        updateCaseMsg.setDataModelParent(Et1VettingDataModel.builder().build());

        multipleUpdateService.sendUpdateToMultipleLogic(updateCaseMsg, List.of());

        verifyNoMoreInteractions(ccdClient);
    }

    @Test
    void sendUpdateToMultipleLogic_vettingFailuresAppendToLiveMultipleNoteWithoutChangingState() throws IOException {
        submitMultipleEvent.setCaseId(1_700_000_000_000_001L);
        submitMultipleEvent.getCaseData().setMultipleNote("Stale ES note");
        updateCaseMsg.setDataModelParent(Et1VettingDataModel.builder().build());

        when(multipleVettingCaseRepository.findMultipleNoteByCaseId(1_700_000_000_000_001L))
            .thenReturn(Optional.of("Live DB note from concurrent accept/reject"));
        when(ccdClient.retrieveMultipleCasesElasticSearchWithRetries(anyString(), anyString(), anyString()))
            .thenReturn(submitMultipleEvents);
        when(ccdClient.submitMultipleEventForCase(anyString(), any(), anyString(), anyString(), any(), anyString()))
            .thenReturn(submitMultipleEvent);

        MultipleErrors vettingError = new MultipleErrors();
        vettingError.setEthoscaseref("6000082/2026");
        vettingError.setDescription(
            "6000082/2026 failed on vetting (case could not be found) - please vet this case manually.");

        multipleUpdateService.sendUpdateToMultipleLogic(updateCaseMsg, List.of(vettingError));

        verify(ccdClient).submitMultipleEventForCase(
            eq(USER_TOKEN),
            multipleDataArgumentCaptor.capture(),
            eq(updateCaseMsg.getCaseTypeId()),
            eq(updateCaseMsg.getJurisdiction()),
            any(),
            any());

        MultipleData submitted = multipleDataArgumentCaptor.getValue();
        assertNull(submitted.getState());
        assertEquals(
            "Live DB note from concurrent accept/reject\n\n"
                + "ET1 Vetting failed for the following case(s):\n"
                + "- 6000082/2026 failed on vetting (case could not be found) - please vet this case manually.",
            submitted.getMultipleNote());
    }

    @Test
    void sendUpdateToMultipleLogic_preAcceptFailuresAppendToMultipleNoteAndKeepOpenState() throws IOException {
        updateCaseMsg.setDataModelParent(PreAcceptDataModel.builder().build());

        when(ccdClient.retrieveMultipleCasesElasticSearchWithRetries(anyString(), anyString(), anyString()))
            .thenReturn(submitMultipleEvents);
        when(ccdClient.submitMultipleEventForCase(anyString(), any(), anyString(), anyString(), any(), anyString()))
            .thenReturn(submitMultipleEvent);

        MultipleErrors acceptError = new MultipleErrors();
        acceptError.setEthoscaseref("6000083/2026");
        acceptError.setDescription(
            "6000083/2026 failed on accept (case is not in a valid state or failed validation)"
                + " - please accept this case manually.");

        multipleUpdateService.sendUpdateToMultipleLogic(updateCaseMsg, List.of(acceptError));

        verify(ccdClient).submitMultipleEventForCase(
            eq(USER_TOKEN),
            multipleDataArgumentCaptor.capture(),
            eq(updateCaseMsg.getCaseTypeId()),
            eq(updateCaseMsg.getJurisdiction()),
            any(),
            any());

        MultipleData submitted = multipleDataArgumentCaptor.getValue();
        assertEquals(OPEN_STATE, submitted.getState());
        assertEquals(
            "Accept/Reject failed for the following case(s):\n"
                + "- 6000083/2026 failed on accept (case is not in a valid state or failed validation)"
                + " - please accept this case manually.",
            submitted.getMultipleNote());
    }

    @Test
    void sendUpdateToMultipleTransferredLogic() throws IOException {
        when(ccdClient.retrieveMultipleCasesElasticSearchWithRetries(anyString(),
                                                                     anyString(),
                                                                     anyString())).thenReturn(submitMultipleEvents);

        updateCaseMsg = MessageHandlerTestHelper.generateCreationSingleCaseMsg();

        multipleUpdateService.sendUpdateToMultipleLogic(updateCaseMsg, new ArrayList<>());

        verify(ccdClient).retrieveMultipleCasesElasticSearchWithRetries(USER_TOKEN, updateCaseMsg.getCaseTypeId(),
                                                                        updateCaseMsg.getMultipleRef());
        verify(ccdClient).startBulkAmendEventForCase(eq(USER_TOKEN),
                                                     eq(updateCaseMsg.getCaseTypeId()),
                                                     eq(updateCaseMsg.getJurisdiction()),
                                                     any());
        verify(ccdClient).submitMultipleEventForCase(eq(USER_TOKEN),
                                                     any(),
                                                     eq(updateCaseMsg.getCaseTypeId()),
                                                     eq(updateCaseMsg.getJurisdiction()),
                                                     any(),
                                                     any());

    }

    private void verifyMocks() throws IOException {
        verify(ccdClient).retrieveMultipleCasesElasticSearchWithRetries(USER_TOKEN, updateCaseMsg.getCaseTypeId(),
                                                                        updateCaseMsg.getMultipleRef());
        verify(ccdClient).startBulkAmendEventForCase(eq(USER_TOKEN),
                                                     eq(updateCaseMsg.getCaseTypeId()),
                                                     eq(updateCaseMsg.getJurisdiction()),
                                                     any());
        verify(ccdClient).submitMultipleEventForCase(eq(USER_TOKEN),
                                                     any(),
                                                     eq(updateCaseMsg.getCaseTypeId()),
                                                     eq(updateCaseMsg.getJurisdiction()),
                                                     any(),
                                                     any());
        verifyNoMoreInteractions(ccdClient);
    }
}
