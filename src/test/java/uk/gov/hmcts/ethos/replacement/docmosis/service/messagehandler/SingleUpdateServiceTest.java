package uk.gov.hmcts.ethos.replacement.docmosis.service.messagehandler;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.ecm.common.helpers.UtilHelper;
import uk.gov.hmcts.ecm.common.model.servicebus.UpdateCaseMsg;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.SendNotificationDataModel;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicValueType;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.DocumentInfo;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.ccd.items.VettingJurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.SendNotificationTypeMultiple;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.et.common.model.ccd.types.VettingJurisdictionCodesType;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.et.common.model.multiples.SubmitMultipleEvent;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.MessageHandlerTestHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.DocumentManagementService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.Et1VettingService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.FeatureToggleService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.multiples.MultipleVettingCaseRepository;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ACCEPTED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.MULTIPLE_CASE_TYPE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(SpringExtension.class)
class SingleUpdateServiceTest {

    @InjectMocks
    private SingleUpdateService singleUpdateService;
    @Mock
    private CcdClient ccdClient;
    @Mock
    private Et1VettingService et1VettingService;
    @Mock
    private DocumentManagementService documentManagementService;
    @Mock
    private FeatureToggleService featureToggleService;
    @Mock
    private MultipleVettingCaseRepository multipleVettingCaseRepository;

    private SubmitEvent submitEvent;
    private List<SubmitMultipleEvent> submitMultipleEvents;
    private UpdateCaseMsg updateCaseMsg;
    private String userToken;
    private CCDRequest returnedRequest;

    @BeforeEach
    void setUp() {
        submitEvent = new SubmitEvent();
        CaseData caseData = new CaseData();
        caseData.setEthosCaseReference("4150002/2020");
        caseData.setEcmCaseType(MULTIPLE_CASE_TYPE);
        caseData.setMultipleReference("4150002");
        caseData.setMultipleReferenceLinkMarkUp("MultipleReferenceLinkMarkUp");
        submitEvent.setCaseData(caseData);
        submitEvent.setState(ACCEPTED_STATE);

        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseData(caseData);
        returnedRequest = new CCDRequest();
        returnedRequest.setCaseDetails(caseDetails);

        SubmitMultipleEvent submitMultipleEvent = new SubmitMultipleEvent();
        MultipleData multipleData = new MultipleData();
        multipleData.setMultipleReference("4150002");
        submitMultipleEvent.setCaseData(multipleData);
        submitMultipleEvent.setCaseId(1_649_258_182_799_287L);
        submitMultipleEvents = new ArrayList<>(Collections.singletonList(submitMultipleEvent));

        updateCaseMsg = MessageHandlerTestHelper.generateUpdateCaseMsg();
        userToken = "accessToken";
        
        ReflectionTestUtils.setField(singleUpdateService, "ccdGatewayBaseUrl", "http://ccd-gateway");
    }

    @Test
    void sendUpdate() throws IOException {
        when(ccdClient.startEventForCaseAPIRole(anyString(), anyString(), anyString(), any()))
            .thenReturn(returnedRequest);
        when(ccdClient.submitEventForCase(anyString(), any(), anyString(), anyString(), any(), anyString()))
            .thenReturn(submitEvent);
        singleUpdateService.sendUpdate(submitEvent, userToken, updateCaseMsg);

        verify(ccdClient).startEventForCaseAPIRole(
            eq(userToken),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any()
        );
        verify(ccdClient).submitEventForCase(
            eq(userToken),
            any(),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any(),
            any()
        );
        verifyNoMoreInteractions(ccdClient);
    }

    @Test
    void sendPreAcceptToSingleLogic() throws IOException {
        when(featureToggleService.isMultiplesEnabled()).thenReturn(true);
        updateCaseMsg = MessageHandlerTestHelper.generatePreAcceptCaseMsg();
        when(ccdClient.startEventForCase(anyString(), anyString(), anyString(), any(), anyString()))
            .thenReturn(returnedRequest);
        when(ccdClient.submitEventForCase(anyString(), any(), anyString(), anyString(), any(), anyString()))
            .thenReturn(submitEvent);
        singleUpdateService.sendUpdate(submitEvent, userToken, updateCaseMsg);

        verify(ccdClient).startEventForCase(
            eq(userToken),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any(),
            eq("preAcceptMultipleApi")
        );
        verify(ccdClient).submitEventForCase(
            eq(userToken),
            any(),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any(),
            any()
        );
        verifyNoMoreInteractions(ccdClient);
    }

    @Test
    void sendPreAcceptToSingleLogicWhenMultiplesFlagDisabled() throws IOException {
        when(featureToggleService.isMultiplesEnabled()).thenReturn(false);
        updateCaseMsg = MessageHandlerTestHelper.generatePreAcceptCaseMsg();
        when(ccdClient.startEventForCasePreAcceptBulkSingle(anyString(), anyString(), anyString(), any()))
            .thenReturn(returnedRequest);
        when(ccdClient.submitEventForCase(anyString(), any(), anyString(), anyString(), any(), anyString()))
            .thenReturn(submitEvent);
        singleUpdateService.sendUpdate(submitEvent, userToken, updateCaseMsg);

        verify(ccdClient).startEventForCasePreAcceptBulkSingle(
            eq(userToken),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any()
        );
        verify(ccdClient).submitEventForCase(
            eq(userToken),
            any(),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any(),
            any()
        );
        verifyNoMoreInteractions(ccdClient);
    }

    @Test
    void sendDisposeToSingleLogic() throws IOException {
        updateCaseMsg = MessageHandlerTestHelper.generateCloseCaseMsg();
        when(ccdClient.startDisposeEventForCase(anyString(), anyString(), anyString(), any()))
            .thenReturn(returnedRequest);
        when(ccdClient.submitEventForCase(anyString(), any(), anyString(), anyString(), any(), anyString()))
            .thenReturn(submitEvent);
        singleUpdateService.sendUpdate(submitEvent, userToken, updateCaseMsg);

        verify(ccdClient).startDisposeEventForCase(
            eq(userToken),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any()
        );
        verify(ccdClient).submitEventForCase(
            eq(userToken),
            any(),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any(),
            any()
        );
        verifyNoMoreInteractions(ccdClient);
    }

    @Test
    void updateMultipleReferenceLinkMarkUp() throws IOException {
        submitEvent.getCaseData().setMultipleReferenceLinkMarkUp(null);
        when(ccdClient.startEventForCaseAPIRole(anyString(), anyString(), anyString(), any()))
            .thenReturn(returnedRequest);
        when(ccdClient.submitEventForCase(anyString(), any(), anyString(), anyString(), any(), anyString()))
            .thenReturn(submitEvent);
        when(ccdClient.retrieveMultipleCasesElasticSearchWithRetries(anyString(), anyString(), anyString()))
            .thenReturn(submitMultipleEvents);
        singleUpdateService.sendUpdate(submitEvent, userToken, updateCaseMsg);

        verify(ccdClient).startEventForCaseAPIRole(
            eq(userToken),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any()
        );
        verify(ccdClient).submitEventForCase(
            eq(userToken),
            any(),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any(),
            any()
        );
        verify(ccdClient).retrieveMultipleCasesElasticSearchWithRetries(
            eq(userToken),
            eq(updateCaseMsg.getCaseTypeId()),
            any()
        );
        verifyNoMoreInteractions(ccdClient);
    }

    @Test
    void sendUpdateForSendNotification() throws IOException {
        when(ccdClient.startEventForCase(anyString(), anyString(), anyString(), any(), anyString()))
            .thenReturn(returnedRequest);

        SendNotificationTypeMultiple sendNotification = new SendNotificationTypeMultiple();
        sendNotification.setSendNotificationNotify("Lead case");

        updateCaseMsg.setDataModelParent(SendNotificationDataModel.builder()
                                             .sendNotification(sendNotification)
                                             .build());

        singleUpdateService.sendUpdate(submitEvent, userToken, updateCaseMsg);

        verify(ccdClient).startEventForCase(
            eq(userToken),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any(),
            eq("sendNotificationMultiple")
        );
    }

    @Test
    void sendUpdateForEt1VettingLoadsShellDataGeneratesIndividualPdfAndSubmits() throws IOException {
        when(ccdClient.startEventForCase(anyString(), anyString(), anyString(), any(), anyString()))
            .thenReturn(returnedRequest);

        MultipleData shellData = new MultipleData();
        shellData.setEt1VettingCompletedBy("Case Worker");
        shellData.setTrackType("Open");
        shellData.setEt1VettingEra(YES);
        shellData.setEt1HearingVenues(DynamicFixedListType.of(DynamicValueType.create("Manchester", "Manchester")));
        VettingJurisdictionCodesType jurCode = new VettingJurisdictionCodesType();
        jurCode.setEt1VettingJurCodeList("DAG");
        VettingJurCodesTypeItem jurItem = new VettingJurCodesTypeItem();
        jurItem.setValue(jurCode);
        shellData.setVettingJurisdictionCodeCollection(List.of(jurItem));

        long multipleCaseId = 1_649_258_182_799_287L;
        when(multipleVettingCaseRepository.findMultipleDataByCaseId(multipleCaseId))
            .thenReturn(Optional.of(shellData));

        DocumentInfo docInfo = DocumentInfo.builder()
            .url("http://dm-store/documents/single/binary")
            .description("ET1 Vetting - Claimant.pdf")
            .build();
        UploadedDocumentType uploadedDoc = UploadedDocumentType.builder()
            .documentBinaryUrl("http://dm-store/documents/single/binary")
            .documentUrl("http://dm-store/documents/single")
            .documentFilename("ET1 Vetting - Claimant.pdf")
            .build();
        when(et1VettingService.generateEt1VettingDocument(any(CaseData.class), eq(userToken), anyString()))
            .thenReturn(docInfo);
        when(documentManagementService.addDocumentToDocumentField(docInfo)).thenReturn(uploadedDoc);

        updateCaseMsg.setDataModelParent(Et1VettingDataModel.builder()
            .multipleCaseId(String.valueOf(multipleCaseId))
            .build());

        singleUpdateService.sendUpdate(submitEvent, userToken, updateCaseMsg);

        CaseData updatedData = submitEvent.getCaseData();
        assertThat(updatedData.getEt1VettingCompletedBy()).isEqualTo("Case Worker");
        assertThat(updatedData.getTrackType()).isEqualTo("Open");
        assertThat(updatedData.getAdditionalCaseInfoType().getEra()).isEqualTo(YES);
        assertThat(updatedData.getSuggestedHearingVenues().getValue().getCode()).isEqualTo("Manchester");
        assertThat(updatedData.getJurCodesCollection()).hasSize(1);
        assertThat(updatedData.getJurCodesCollection().getFirst().getValue().getJuridictionCodesList())
            .isEqualTo("DAG");

        verify(multipleVettingCaseRepository).findMultipleDataByCaseId(multipleCaseId);
        verify(ccdClient).startEventForCase(
            eq(userToken),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any(),
            eq("et1VettingMultipleApi")
        );
        verify(et1VettingService).generateEt1VettingDocument(
            eq(updatedData),
            eq(userToken),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId()))
        );
        verify(documentManagementService).addDocumentToDocumentField(docInfo);
        verify(ccdClient).submitEventForCase(
            eq(userToken),
            eq(updatedData),
            eq(UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId())),
            eq(updateCaseMsg.getJurisdiction()),
            any(),
            any()
        );
    }

    @Test
    void sendUpdateForEt1VettingThrowsWhenShellNotFoundOrCaseIdInvalid() throws IOException {
        when(ccdClient.startEventForCase(anyString(), anyString(), anyString(), any(), anyString()))
            .thenReturn(returnedRequest);

        updateCaseMsg.setDataModelParent(Et1VettingDataModel.builder().multipleCaseId("1700000000000001").build());
        when(multipleVettingCaseRepository.findMultipleDataByCaseId(1_700_000_000_000_001L))
            .thenReturn(Optional.empty());
        assertThatThrownBy(() -> singleUpdateService.sendUpdate(submitEvent, userToken, updateCaseMsg))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("Multiple shell case data not found");

        updateCaseMsg.setDataModelParent(Et1VettingDataModel.builder().multipleCaseId("not-a-number").build());
        assertThatThrownBy(() -> singleUpdateService.sendUpdate(submitEvent, userToken, updateCaseMsg))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("Invalid multiple case ID");

        updateCaseMsg.setDataModelParent(Et1VettingDataModel.builder().build());
        assertThatThrownBy(() -> singleUpdateService.sendUpdate(submitEvent, userToken, updateCaseMsg))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("Multiple case ID is missing");
    }
}
