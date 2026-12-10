package uk.gov.hmcts.ethos.replacement.docmosis.service.messagehandler;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.ecm.common.helpers.UtilHelper;
import uk.gov.hmcts.ecm.common.model.servicebus.UpdateCaseMsg;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.CloseDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.PreAcceptDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.RejectDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.SendNotificationDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.UpdateDataModel;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.DocumentInfo;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.et.common.model.multiples.SubmitMultipleEvent;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.Et1VettingHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.MultiplesHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.DocumentManagementService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.Et1VettingService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.FeatureToggleService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.multiples.MultipleVettingCaseRepository;

import java.io.IOException;
import java.util.List;

import static com.google.common.base.Strings.isNullOrEmpty;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.DocumentHelper.setDocumentNumbers;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.FlagsImageHelper.buildFlagsImageFileName;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.JurisdictionCodeHelper.populateJurCodesCollectionIds;

/**
 * Service for updating single cases.
 * Migrated from et-message-handler.
 */
@Slf4j
@RequiredArgsConstructor
@Service
public class SingleUpdateService {

    private final CcdClient ccdClient;
    private final Et1VettingService et1VettingService;
    private final DocumentManagementService documentManagementService;
    private final FeatureToggleService featureToggleService;
    private final MultipleVettingCaseRepository multipleVettingCaseRepository;

    @Value("${ccd_gateway_base_url}")
    private String ccdGatewayBaseUrl;

    private static final String MULTIPLE_SEND_NOTIFICATION_EVENT = "sendNotificationMultiple";
    private static final String MULTIPLE_ET1_VETTING_EVENT = "et1VettingMultipleApi";
    private static final String MULTIPLE_PRE_ACCEPT_EVENT = "preAcceptMultipleApi";

    public void sendUpdate(SubmitEvent submitEvent, String accessToken,
                           UpdateCaseMsg updateCaseMsg) throws IOException {

        var caseTypeId = UtilHelper.getCaseTypeId(updateCaseMsg.getCaseTypeId());
        var jurisdiction = updateCaseMsg.getJurisdiction();
        var caseId = String.valueOf(submitEvent.getCaseId());

        updateMultipleReferenceLinkMarkUp(submitEvent, accessToken, updateCaseMsg);

        CCDRequest returnedRequest = getReturnedRequest(accessToken, caseTypeId,
                                                        jurisdiction, caseId, updateCaseMsg);

        submitEvent.setCaseData(returnedRequest.getCaseDetails().getCaseData());

        updateCaseMsg.runTask(submitEvent);

        if (updateCaseMsg.getDataModelParent() instanceof Et1VettingDataModel et1VettingDataModel) {
            applyMultipleEt1Vetting(submitEvent.getCaseData(), et1VettingDataModel, accessToken, caseTypeId);
        }

        ccdClient.submitEventForCase(
            accessToken,
            submitEvent.getCaseData(),
            caseTypeId,
            jurisdiction,
            returnedRequest,
            caseId
        );
    }

    private void applyMultipleEt1Vetting(CaseData caseData,
                                         Et1VettingDataModel et1VettingDataModel,
                                         String accessToken,
                                         String caseTypeId) {
        MultipleData shellData = loadMultipleShellData(et1VettingDataModel);
        log.info("Applying multiple ET1 vetting data to case {}", caseData.getEthosCaseReference());
        Et1VettingHelper.applyMultipleVettingToSingleCase(shellData, caseData);
        generateAndAttachSingleCaseEt1VettingDocument(caseData, accessToken, caseTypeId);
    }

    private MultipleData loadMultipleShellData(Et1VettingDataModel et1VettingDataModel) {
        long multipleCaseId = parseMultipleCaseId(et1VettingDataModel.getMultipleCaseId());
        return multipleVettingCaseRepository.findMultipleDataByCaseId(multipleCaseId)
                .orElseThrow(() -> new IllegalStateException(
                        "Multiple shell case data not found for ET1 vetting: " + multipleCaseId));
    }

    private long parseMultipleCaseId(String multipleCaseId) {
        if (isNullOrEmpty(multipleCaseId)) {
            throw new IllegalStateException("Multiple case ID is missing for ET1 vetting");
        }
        try {
            return Long.parseLong(multipleCaseId.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalStateException("Invalid multiple case ID for ET1 vetting: " + multipleCaseId, ex);
        }
    }

    private void generateAndAttachSingleCaseEt1VettingDocument(CaseData caseData,
                                                               String accessToken,
                                                               String caseTypeId) {
        DocumentInfo documentInfo = et1VettingService.generateEt1VettingDocument(caseData, accessToken, caseTypeId);
        caseData.setEt1VettingDocument(documentManagementService.addDocumentToDocumentField(documentInfo));
        Et1VettingHelper.addEt1VettingToDocTab(caseData);
        setDocumentNumbers(caseData);
        populateJurCodesCollectionIds(caseData);
        buildFlagsImageFileName(caseTypeId, caseData);
    }

    private CCDRequest getReturnedRequest(String accessToken, String caseTypeId, String jurisdiction,
                                          String caseId, UpdateCaseMsg updateCaseMsg) throws IOException {

        if (updateCaseMsg.getDataModelParent() instanceof PreAcceptDataModel
            || updateCaseMsg.getDataModelParent() instanceof RejectDataModel) {
            if (featureToggleService.isMultiplesEnabled()) {
                return ccdClient.startEventForCase(
                    accessToken,
                    caseTypeId,
                    jurisdiction,
                    caseId,
                    MULTIPLE_PRE_ACCEPT_EVENT
                );
            }
            return ccdClient.startEventForCasePreAcceptBulkSingle(
                accessToken,
                caseTypeId,
                jurisdiction,
                caseId
            );
        } else if (updateCaseMsg.getDataModelParent() instanceof UpdateDataModel updateDataModel
            && YES.equals(updateDataModel.getIsRespondentRepRemovalUpdate())) {
            return ccdClient.startEventForCase(
                accessToken,
                caseTypeId,
                jurisdiction,
                caseId
            );
        } else if (updateCaseMsg.getDataModelParent() instanceof CloseDataModel) {
            return ccdClient.startDisposeEventForCase(
                accessToken,
                caseTypeId,
                jurisdiction,
                caseId
            );
        } else if (updateCaseMsg.getDataModelParent() instanceof SendNotificationDataModel) {
            return ccdClient.startEventForCase(
                accessToken,
                caseTypeId,
                jurisdiction,
                caseId,
                MULTIPLE_SEND_NOTIFICATION_EVENT
            );
        } else if (updateCaseMsg.getDataModelParent() instanceof Et1VettingDataModel) {
            return ccdClient.startEventForCase(
                accessToken,
                caseTypeId,
                jurisdiction,
                caseId,
                MULTIPLE_ET1_VETTING_EVENT
            );
        } else {
            return ccdClient.startEventForCaseAPIRole(
                accessToken,
                caseTypeId,
                jurisdiction,
                caseId
            );
        }
    }

    private void updateMultipleReferenceLinkMarkUp(SubmitEvent submitEvent, String accessToken,
                                                   UpdateCaseMsg updateCaseMsg) throws IOException {

        if (isNullOrEmpty(submitEvent.getCaseData().getMultipleReferenceLinkMarkUp())) {
            List<SubmitMultipleEvent> submitMultipleEvents = retrieveMultipleCase(accessToken, updateCaseMsg);
            if (!submitMultipleEvents.isEmpty()) {
                submitEvent.getCaseData().setMultipleReferenceLinkMarkUp(
                    MultiplesHelper.generateMarkUp(
                        ccdGatewayBaseUrl,
                        String.valueOf(submitMultipleEvents.getFirst().getCaseId()),
                        submitEvent.getCaseData().getMultipleReference()
                    ));
            }
        }
    }

    private List<SubmitMultipleEvent> retrieveMultipleCase(String authToken,
                                                           UpdateCaseMsg updateCaseMsg) throws IOException {

        return ccdClient.retrieveMultipleCasesElasticSearchWithRetries(
            authToken,
            updateCaseMsg.getCaseTypeId(),
            updateCaseMsg.getMultipleRef()
        );
    }

}
