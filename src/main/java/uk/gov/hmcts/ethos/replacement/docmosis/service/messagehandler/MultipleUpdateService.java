package uk.gov.hmcts.ethos.replacement.docmosis.service.messagehandler;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ecm.common.client.CcdClient;
import uk.gov.hmcts.ecm.common.helpers.UtilHelper;
import uk.gov.hmcts.ecm.common.model.helper.TribunalOffice;
import uk.gov.hmcts.ecm.common.model.servicebus.UpdateCaseMsg;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.CreationSingleDataModel;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.et.common.model.multiples.SubmitMultipleEvent;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.MultipleErrors;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.MultipleFailureNoteHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.AdminUserService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.multiples.MultipleVettingCaseRepository;

import java.io.IOException;
import java.util.List;

import static uk.gov.hmcts.ecm.common.model.helper.Constants.ERRORED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.MIGRATION_CASE_SOURCE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.OPEN_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.TRANSFERRED_STATE;

/**
 * Service for updating multiple cases.
 * Migrated from et-message-handler.
 */
@Slf4j
@Service("messageHandlerMultipleUpdateService")
public class MultipleUpdateService {

    private final CcdClient ccdClient;
    private final AdminUserService adminUserService;
    private final MultipleVettingCaseRepository multipleVettingCaseRepository;

    @Autowired
    public MultipleUpdateService(CcdClient ccdClient,
                                 AdminUserService adminUserService,
                                 MultipleVettingCaseRepository multipleVettingCaseRepository) {
        this.ccdClient = ccdClient;
        this.adminUserService = adminUserService;
        this.multipleVettingCaseRepository = multipleVettingCaseRepository;
    }

    public void sendUpdateToMultipleLogic(UpdateCaseMsg updateCaseMsg, List<MultipleErrors> multipleErrorsList)
        throws IOException {
        if (updateCaseMsg.getDataModelParent() instanceof Et1VettingDataModel
            && CollectionUtils.isEmpty(multipleErrorsList)) {
            log.info("ET1 vetting batch completed with no errors for multiple {}; skipping shell state update",
                updateCaseMsg.getMultipleRef());
            return;
        }

        String accessToken = adminUserService.getAdminUserToken();

        List<SubmitMultipleEvent> submitMultipleEvents = retrieveMultipleCase(accessToken, updateCaseMsg);
        if (CollectionUtils.isNotEmpty(submitMultipleEvents)) {
            if (updateCaseMsg.getDataModelParent() instanceof CreationSingleDataModel) {
                handleMultipleTransfer(submitMultipleEvents.getFirst(), updateCaseMsg, accessToken, multipleErrorsList);
            } else {
                sendUpdate(submitMultipleEvents.getFirst(), accessToken, updateCaseMsg, multipleErrorsList, OPEN_STATE);
            }
        } else {
            log.warn("No submit events found for {}", updateCaseMsg.getMultipleRef());
        }
    }

    private List<SubmitMultipleEvent> retrieveMultipleCase(String authToken,
                                                           UpdateCaseMsg updateCaseMsg) throws IOException {

        return ccdClient.retrieveMultipleCasesElasticSearchWithRetries(authToken,
                                                        updateCaseMsg.getCaseTypeId(),
                                                        updateCaseMsg.getMultipleRef());
    }

    private void handleMultipleTransfer(SubmitMultipleEvent submitMultipleEvent, UpdateCaseMsg updateCaseMsg,
                                        String accessToken, List<MultipleErrors> multipleErrorsList)
        throws IOException {
        CreationSingleDataModel creationSingleDataModel = (CreationSingleDataModel) updateCaseMsg.getDataModelParent();
        if (creationSingleDataModel.isTransferSameCountry()) {
            sendUpdate(submitMultipleEvent, accessToken, updateCaseMsg, multipleErrorsList, OPEN_STATE);
        } else {
            sendUpdate(submitMultipleEvent, accessToken, updateCaseMsg, multipleErrorsList, TRANSFERRED_STATE);
            sendMultipleCreation(accessToken, updateCaseMsg, multipleErrorsList);
        }
    }

    private void sendUpdate(SubmitMultipleEvent submitMultipleEvent, String accessToken, UpdateCaseMsg updateCaseMsg,
                            List<MultipleErrors> multipleErrorsList, String multipleState) throws IOException {

        var multipleReference = updateCaseMsg.getMultipleRef();
        log.info("Update multiple {} to transferred", multipleReference);

        String caseTypeId = updateCaseMsg.getCaseTypeId();
        String jurisdiction = updateCaseMsg.getJurisdiction();
        String caseId = String.valueOf(submitMultipleEvent.getCaseId());

        CCDRequest returnedRequest = ccdClient.startBulkAmendEventForCase(accessToken,
                                                                          caseTypeId,
                                                                          jurisdiction,
                                                                          caseId);

        var multipleData = new MultipleData();
        if (CollectionUtils.isNotEmpty(multipleErrorsList)) {
            if (MultipleFailureNoteHelper.tracksFailureInMultipleNote(updateCaseMsg.getDataModelParent())) {
                String existingNote = resolveCurrentMultipleNote(submitMultipleEvent);
                String updatedNote = MultipleFailureNoteHelper.appendFailuresToMultipleNote(
                        existingNote, updateCaseMsg.getDataModelParent(), multipleErrorsList);
                multipleData.setMultipleNote(updatedNote);
                if (!(updateCaseMsg.getDataModelParent() instanceof Et1VettingDataModel)) {
                    multipleData.setState(multipleState);
                }
                log.warn("Multiple {} completed with {} failed case update(s); details added to multipleNote",
                        multipleReference, multipleErrorsList.size());
            } else {
                log.info("Updating multiple {} STATE to {}", multipleReference, ERRORED_STATE);
                multipleData.setState(ERRORED_STATE);
            }
        } else {
            if (multipleState.equals(TRANSFERRED_STATE)) {
                var dataModel = (CreationSingleDataModel)updateCaseMsg.getDataModelParent();
                var officeCT = dataModel.getOfficeCT();
                var reasonForCT = dataModel.getReasonForCT();
                var positionTypeCT = dataModel.getPositionTypeCT();
                multipleData.setLinkedMultipleCT("Transferred to " + officeCT);
                multipleData.setReasonForCT(reasonForCT);
                multipleData.setPositionType(positionTypeCT);
            }

            log.info("Updating multiple {} STATE to {}", multipleReference, multipleState);
            multipleData.setState(multipleState);
        }

        ccdClient.submitMultipleEventForCase(accessToken,
                                             multipleData,
                                             caseTypeId,
                                             jurisdiction,
                                             returnedRequest,
                                             caseId);
    }

    private String resolveCurrentMultipleNote(SubmitMultipleEvent submitMultipleEvent) {
        if (multipleVettingCaseRepository != null && submitMultipleEvent.getCaseId() > 0) {
            var fromDb = multipleVettingCaseRepository.findMultipleNoteByCaseId(submitMultipleEvent.getCaseId());
            if (fromDb.isPresent()) {
                return fromDb.get();
            }
        }
        return submitMultipleEvent.getCaseData() != null
                ? submitMultipleEvent.getCaseData().getMultipleNote()
                : null;
    }

    private void sendMultipleCreation(String accessToken, UpdateCaseMsg updateCaseMsg,
                                      List<MultipleErrors> multipleErrorsList) throws IOException {

        if (!CollectionUtils.isEmpty(multipleErrorsList)) {
            return;
        }

        var dataModel = (CreationSingleDataModel)updateCaseMsg.getDataModelParent();
        var multipleReference = updateCaseMsg.getMultipleRef();
        var managingOffice = dataModel.getOfficeCT();
        log.info("Create new multiple for transfer of {} to {}", multipleReference, managingOffice);

        String caseTypeId = TribunalOffice.getCaseTypeId(managingOffice);
        String jurisdiction = updateCaseMsg.getJurisdiction();
        var multipleData = new MultipleData();

        //Used to pull the information for the old multiple on the new multiple creation
        multipleData.setLinkedMultipleCT(updateCaseMsg.getCaseTypeId());

        multipleData.setMultipleSource(MIGRATION_CASE_SOURCE);
        multipleData.setMultipleReference(multipleReference);
        multipleData.setManagingOffice(managingOffice);
        String multipleCaseTypeId = UtilHelper.getBulkCaseTypeId(caseTypeId);

        CCDRequest returnedRequest = ccdClient.startCaseMultipleCreation(accessToken,
                                                                         multipleCaseTypeId,
                                                                         jurisdiction);

        ccdClient.submitMultipleCreation(accessToken,
                                         multipleData,
                                         multipleCaseTypeId,
                                         jurisdiction,
                                         returnedRequest);
    }
}
