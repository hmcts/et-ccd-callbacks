package uk.gov.hmcts.ethos.replacement.docmosis.service.excel;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ecm.common.model.servicebus.CreateUpdatesDto;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.DataModelParent;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.ccd.types.CasePreAcceptType;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.et.common.model.multiples.MultipleDetails;
import uk.gov.hmcts.et.common.model.multiples.MultipleObject;
import uk.gov.hmcts.et.common.model.multiples.SubmitMultipleEvent;
import uk.gov.hmcts.et.common.model.multiples.items.SubMultipleTypeItem;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.FilterExcelType;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.MultiplesHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.PersistentQHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.FeatureToggleService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.UserIdamService;
import uk.gov.hmcts.ethos.replacement.docmosis.servicebus.CreateUpdatesBusSender;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.SortedMap;

import static com.google.common.base.Strings.isNullOrEmpty;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.TRANSFERRED_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@Slf4j
@RequiredArgsConstructor
@Service("multipleHelperService")
public class MultipleHelperService {

    private final SingleCasesReadingService singleCasesReadingService;
    private final MultipleCasesReadingService multipleCasesReadingService;
    private final ExcelReadingService excelReadingService;
    private final ExcelDocManagementService excelDocManagementService;
    private final MultipleCasesSendingService multipleCasesSendingService;
    private final CreateUpdatesBusSender createUpdatesBusSender;
    private final UserIdamService userIdamService;
    private final FeatureToggleService featureToggleService;

    @Value("${ccd_gateway_base_url}")
    private String ccdGatewayBaseUrl;

    public void addLeadMarkUp(String userToken, String multipleCaseTypeId, MultipleData multipleData,
                              String newLeadCase, String caseId) {

        if (caseId.isEmpty()) {
            SubmitEvent submitEvent = singleCasesReadingService.retrieveSingleCase(
                    userToken,
                    multipleCaseTypeId,
                    newLeadCase,
                    multipleData.getMultipleSource());

            if (submitEvent != null) {
                String leadCaseId = String.valueOf(submitEvent.getCaseId());
                multipleData.setLeadCase(MultiplesHelper.generateMarkUp(
                        ccdGatewayBaseUrl,
                        leadCaseId,
                        newLeadCase));
                if (featureToggleService.isMultiplesEnabled()) {
                    multipleData.setLeadCaseId(leadCaseId);
                    multipleData.setLeadEthosCaseRef(newLeadCase); 
                }

                if (featureToggleService.isMul2Enabled()) {
                    multipleData.setNextListedDate(submitEvent.getCaseData().getNextListedDate());
                }

            } else {
                log.info("No lead case found for: " + newLeadCase);
            }

        } else {
            multipleData.setLeadCase(MultiplesHelper.generateMarkUp(
                    ccdGatewayBaseUrl,
                    caseId,
                    newLeadCase));
            if (featureToggleService.isMultiplesEnabled()) {
                multipleData.setLeadCaseId(caseId);
                multipleData.setLeadEthosCaseRef(newLeadCase);
            }
        }
    }

    public void validateExternalMultipleAndSubMultiple(String userToken, String caseTypeId, String multipleRef,
                                                       String subMultipleName, List<String> errors) {

        List<SubmitMultipleEvent> multipleEvents =
                multipleCasesReadingService.retrieveMultipleCases(
                        userToken,
                        caseTypeId,
                        multipleRef);

        if (multipleEvents.isEmpty()) {
            errors.add("Multiple " + multipleRef + " does not exist");
        } else {

            SubmitMultipleEvent multipleEvent = multipleEvents.get(0);

            if (multipleEvent.getState().equals(TRANSFERRED_STATE)) {
                errors.add("Multiple " + multipleRef
                        + " has been transferred. The case cannot be moved to this multiple");
            } else {
                validateSubMultiple(subMultipleName,
                        multipleEvent.getCaseData().getSubMultipleCollection(),
                        errors,
                        multipleRef);
            }
        }
    }

    public void validateSubMultiple(String subMultipleName,
                                    List<SubMultipleTypeItem> subMultiples,
                                    List<String> errors,
                                    String multipleReference) {

        if (!isNullOrEmpty(subMultipleName) && !doesSubMultipleExist(subMultiples, subMultipleName)) {

            errors.add("Sub multiple " + subMultipleName + " does not exist in " + multipleReference);

        }

    }

    private boolean doesSubMultipleExist(List<SubMultipleTypeItem> subMultiples, String subMultipleName) {

        if (subMultiples != null) {

            return subMultiples
                    .stream()
                    .anyMatch(p -> p.getValue().getSubMultipleName().equals(subMultipleName));

        } else {

            return false;

        }

    }

    public void moveCasesAndSendUpdateToMultiple(String userToken, String newSubMultipleName,
                                                 String jurisdiction, String caseTypeId,
                                                 String newMultipleCaseId, MultipleData newMultipleData,
                                                 List<String> casesFiltered, List<String> errors) {

        if (isNullOrEmpty(newSubMultipleName)) {

            log.info("Moving single cases without sub multiples");

            readUpdatedExcelAndAddCasesInMultiple(userToken, newMultipleData, errors,
                    casesFiltered, "", caseTypeId);

        } else {

            log.info("Moving single cases with sub multiples");

            readUpdatedExcelAndAddCasesInMultiple(userToken, newMultipleData, errors,
                    casesFiltered, newSubMultipleName, caseTypeId);

        }

        log.info("Send update to the multiple with new excel");

        multipleCasesSendingService.sendUpdateToMultiple(userToken, caseTypeId, jurisdiction,
                newMultipleData, newMultipleCaseId);

    }

    private void readUpdatedExcelAndAddCasesInMultiple(String userToken, MultipleData newMultipleData,
                                                       List<String> errors, List<String> multipleObjectsFiltered,
                                                       String newSubMultipleName, String caseTypeId) {

        SortedMap<String, Object> multipleObjects =
                excelReadingService.readExcel(
                        userToken,
                        MultiplesHelper.getExcelBinaryUrl(newMultipleData),
                        errors,
                        newMultipleData,
                        FilterExcelType.ALL);

        List<MultipleObject> newMultipleObjectsUpdated = addCasesInMultiple(multipleObjectsFiltered,
                multipleObjects, newSubMultipleName);

        MultipleDetails multipleDetails = new MultipleDetails();
        multipleDetails.setCaseData(newMultipleData);
        multipleDetails.setCaseId(caseTypeId);
        excelDocManagementService.generateAndUploadExcel(newMultipleObjectsUpdated, userToken, multipleDetails);

    }

    private List<MultipleObject> addCasesInMultiple(List<String> multipleObjectsFiltered,
                                                    SortedMap<String, Object> multipleObjects,
                                                    String newSubMultipleName) {

        List<MultipleObject> multipleObjectsToBeAdded = new ArrayList<>();
        List<MultipleObject> newMultipleObjectsUpdated = new ArrayList<>();

        for (String ethosCaseReference : multipleObjectsFiltered) {

            multipleObjectsToBeAdded.add(MultiplesHelper.createMultipleObject(ethosCaseReference, newSubMultipleName));

        }

        multipleObjects.forEach((key, value) -> newMultipleObjectsUpdated.add((MultipleObject) value));

        newMultipleObjectsUpdated.addAll(multipleObjectsToBeAdded);

        return newMultipleObjectsUpdated;

    }

    public void sendCreationUpdatesToSinglesWithoutConfirmation(String userToken,
                                                                String caseTypeId,
                                                                String jurisdiction,
                                                                MultipleData updatedMultipleData,
                                                                List<String> errors,
                                                                List<String> multipleObjectsFiltered,
                                                                String leadId,
                                                                String multipleReferenceLinkMarkUp) {

        String username = userIdamService.getUserDetails(userToken).getEmail();
        PersistentQHelper.sendSingleUpdatesPersistentQ(caseTypeId,
                jurisdiction, username, multipleObjectsFiltered,
                PersistentQHelper.getCreationDataModel(leadId,
                        updatedMultipleData.getMultipleReference(),
                        multipleReferenceLinkMarkUp),
                errors, updatedMultipleData.getMultipleReference(), NO, createUpdatesBusSender,
                String.valueOf(multipleObjectsFiltered.size()),
                multipleReferenceLinkMarkUp
        );
    }

    public void sendDetachUpdatesToSinglesWithoutConfirmation(String userToken, MultipleDetails multipleDetails,
                                                              List<String> errors,
                                                              SortedMap<String, Object> multipleObjects) {
        List<String> multipleObjectsFiltered = new ArrayList<>(multipleObjects.keySet());
        MultipleData multipleData = multipleDetails.getCaseData();
        String username = userIdamService.getUserDetails(userToken).getEmail();

        PersistentQHelper.sendSingleUpdatesPersistentQ(multipleDetails.getCaseTypeId(),
                multipleDetails.getJurisdiction(),
                username,
                multipleObjectsFiltered,
                PersistentQHelper.getDetachDataModel(),
                errors,
                multipleData.getMultipleReference(),
                NO,
                createUpdatesBusSender,
                String.valueOf(multipleObjectsFiltered.size()),
                getFullLinkMarkUp(multipleDetails.getCaseId(), multipleData.getMultipleReference()));

    }

    public void sendUpdatesToSinglesWithConfirmation(String userToken, MultipleDetails multipleDetails,
                                                     List<String> errors, SortedMap<String, Object> multipleObjects,
                                                     CaseData caseData) {

        List<String> multipleObjectsFiltered = new ArrayList<>(multipleObjects.keySet());
        MultipleData multipleData = multipleDetails.getCaseData();
        String username = userIdamService.getUserDetails(userToken).getEmail();

        PersistentQHelper.sendSingleUpdatesPersistentQ(multipleDetails.getCaseTypeId(),
                multipleDetails.getJurisdiction(),
                username,
                multipleObjectsFiltered,
                PersistentQHelper.getUpdateDataModel(multipleDetails.getCaseData(), caseData),
                errors,
                multipleData.getMultipleReference(),
                YES,
                createUpdatesBusSender,
                String.valueOf(multipleObjectsFiltered.size()),
                getFullLinkMarkUp(multipleDetails.getCaseId(), multipleData.getMultipleReference()));
    }

    public void sendPreAcceptToSinglesWithConfirmation(String userToken, MultipleDetails multipleDetails,
                                                       List<String> errors) {

        MultipleData multipleData = multipleDetails.getCaseData();
        CasePreAcceptType casePreAcceptType = multipleData.getPreAcceptCase();

        sendTaskToSinglesWithConfirmation(userToken, multipleDetails,
                PersistentQHelper.getPreAcceptDataModel(casePreAcceptType.getDateAccepted()),
                errors,
                YES);

    }

    public void sendPreAcceptToSinglesWithConfirmation(String userToken, MultipleDetails multipleDetails,
                                                       List<String> ethosCaseRefCollection,
                                                       List<String> errors) {
        MultipleData multipleData = multipleDetails.getCaseData();
        CasePreAcceptType casePreAcceptType = multipleData.getPreAcceptCase();

        sendTaskToSinglesWithConfirmation(userToken, multipleDetails,
                ethosCaseRefCollection,
                PersistentQHelper.getPreAcceptDataModel(casePreAcceptType.getDateAccepted()),
                errors,
                YES);
    }

    public void sendRejectToSinglesWithConfirmation(String userToken, MultipleDetails multipleDetails,
                                                    List<String> errors) {

        MultipleData multipleData = multipleDetails.getCaseData();
        CasePreAcceptType casePreAcceptType = multipleData.getPreAcceptCase();

        sendTaskToSinglesWithConfirmation(userToken, multipleDetails,
                PersistentQHelper.getRejectDataModel(casePreAcceptType.getDateRejected(),
                        casePreAcceptType.getRejectReason()),
                errors,
                YES);

    }

    public void sendRejectToSinglesWithConfirmation(String userToken, MultipleDetails multipleDetails,
                                                    List<String> ethosCaseRefCollection,
                                                    List<String> errors) {
        MultipleData multipleData = multipleDetails.getCaseData();
        CasePreAcceptType casePreAcceptType = multipleData.getPreAcceptCase();

        sendTaskToSinglesWithConfirmation(userToken, multipleDetails,
                ethosCaseRefCollection,
                PersistentQHelper.getRejectDataModel(casePreAcceptType.getDateRejected(),
                        casePreAcceptType.getRejectReason()),
                errors,
                YES);
    }

    public void sendCloseToSinglesWithoutConfirmation(String userToken, MultipleDetails multipleDetails,
                                                      List<String> errors) {

        MultipleData multipleData = multipleDetails.getCaseData();

        sendTaskToSinglesWithConfirmation(userToken, multipleDetails,
                PersistentQHelper.getCloseDataModel(multipleData),
                errors,
                NO);

    }

    public void sendEt1VettingToSinglesWithConfirmation(String userToken, MultipleDetails multipleDetails,
                                                        List<String> ethosCaseRefCollection,
                                                        Et1VettingDataModel et1VettingDataModel,
                                                        String idempotencyKeyPrefix,
                                                        List<String> errors) {
        if (ethosCaseRefCollection.isEmpty()) {
            log.warn("Case Ref collection is empty");
            return;
        }
        MultipleData multipleData = multipleDetails.getCaseData();
        String username = userIdamService.getUserDetails(userToken).getEmail();
        CreateUpdatesDto createUpdatesDto = CreateUpdatesDto.builder()
                .caseTypeId(multipleDetails.getCaseTypeId())
                .jurisdiction(multipleDetails.getJurisdiction())
                .multipleRef(multipleData.getMultipleReference())
                .multipleReferenceLinkMarkUp(
                        getFullLinkMarkUp(multipleDetails.getCaseId(), multipleData.getMultipleReference()))
                .username(username)
                .confirmation(YES)
                .ethosCaseRefCollection(ethosCaseRefCollection)
                .build();

        createUpdatesBusSender.sendUpdatesToQueueIdempotently(
                createUpdatesDto,
                et1VettingDataModel,
                idempotencyKeyPrefix,
                errors,
                String.valueOf(ethosCaseRefCollection.size()));
    }

    private void sendTaskToSinglesWithConfirmation(String userToken, MultipleDetails multipleDetails,
                                                   DataModelParent dataModelParent,
                                                   List<String> errors, String confirmation) {

        MultipleData multipleData = multipleDetails.getCaseData();
        List<String> ethosCaseRefCollection = getEthosCaseRefCollection(userToken, multipleData, errors);
        sendTaskToSinglesWithConfirmation(userToken, multipleDetails, ethosCaseRefCollection,
                dataModelParent, errors, confirmation);
    }

    private void sendTaskToSinglesWithConfirmation(String userToken, MultipleDetails multipleDetails,
                                                   List<String> ethosCaseRefCollection,
                                                   DataModelParent dataModelParent,
                                                   List<String> errors, String confirmation) {

        MultipleData multipleData = multipleDetails.getCaseData();
        String username = userIdamService.getUserDetails(userToken).getEmail();

        PersistentQHelper.sendSingleUpdatesPersistentQ(multipleDetails.getCaseTypeId(),
                multipleDetails.getJurisdiction(),
                username,
                ethosCaseRefCollection,
                dataModelParent,
                errors,
                multipleData.getMultipleReference(),
                confirmation,
                createUpdatesBusSender,
                String.valueOf(ethosCaseRefCollection.size()),
                getFullLinkMarkUp(multipleDetails.getCaseId(), multipleData.getMultipleReference()));

    }

    public void sendResetMultipleStateWithoutConfirmation(String userToken, String caseTypeId, String jurisdiction,
                                                          MultipleData multipleData, List<String> errors,
                                                          String parentMultipleCaseId) {

        String caseToSend = MultiplesHelper.getCurrentLead(multipleData.getLeadCase());
        String username = userIdamService.getUserDetails(userToken).getEmail();

        PersistentQHelper.sendSingleUpdatesPersistentQ(caseTypeId,
                jurisdiction,
                username,
                new ArrayList<>(Collections.singletonList(caseToSend)),
                PersistentQHelper.getResetStateModel(),
                errors,
                multipleData.getMultipleReference(),
                NO,
                createUpdatesBusSender,
                "1",
                getFullLinkMarkUp(parentMultipleCaseId, multipleData.getMultipleReference())
        );

    }

    public List<String> getEthosCaseRefCollection(String userToken, MultipleData newMultipleData, List<String> errors) {

        SortedMap<String, Object> multipleObjects =
                excelReadingService.readExcel(
                        userToken,
                        MultiplesHelper.getExcelBinaryUrl(newMultipleData),
                        errors,
                        newMultipleData,
                        FilterExcelType.ALL);

        return new ArrayList<>(multipleObjects.keySet());

    }

    public String getLeadCaseFromExcel(String userToken, MultipleData newMultipleData, List<String> errors) {

        List<String> ethosCaseRefCollection = getEthosCaseRefCollection(userToken, newMultipleData, errors);

        return ethosCaseRefCollection.isEmpty() ? "" : ethosCaseRefCollection.get(0);

    }

    private void sendUpdatesToSinglesLogicCheckingLead(String userToken, MultipleDetails multipleDetails,
                                                       List<String> errors, String newLeadCase,
                                                       SortedMap<String, Object> multipleObjects) {
        String multipleRef = multipleDetails.getCaseData().getMultipleReference();
        String oldLeadCase = MultiplesHelper.getCurrentLead(multipleDetails.getCaseData().getLeadCase());
        boolean leadCaseChanged = !oldLeadCase.equals(newLeadCase);

        if (leadCaseChanged && StringUtils.isNotBlank(oldLeadCase)) {
            log.info("Multiple {}: Sending update to {} as this is no longer the lead case", multipleRef, oldLeadCase);

            String multipleReferenceLink = getFullLinkMarkUp(multipleDetails.getCaseId(),
                    multipleDetails.getCaseData().getMultipleReference());
            sendCreationUpdatesToSinglesWithoutConfirmation(userToken,
                    multipleDetails.getCaseTypeId(),
                    multipleDetails.getJurisdiction(),
                    multipleDetails.getCaseData(),
                    errors,
                    new ArrayList<>(Collections.singletonList(oldLeadCase)),
                    newLeadCase,
                    multipleReferenceLink);
        }

        if (multipleObjects.keySet().isEmpty() || leadCaseChanged) {
            log.info("Multiple {}: Sending update to {} as this is the new lead case", multipleRef, newLeadCase);
            addLeadMarkUp(userToken, multipleDetails.getCaseTypeId(), multipleDetails.getCaseData(), newLeadCase, "");
        }
    }

    private String getFullLinkMarkUp(String caseId, String multipleReference) {
        return MultiplesHelper.generateMarkUp(ccdGatewayBaseUrl, caseId, multipleReference);
    }

    public void sendUpdatesToSinglesLogic(String userToken, MultipleDetails multipleDetails, List<String> errors,
                                          String newLeadCase, SortedMap<String, Object> multipleObjects,
                                          List<String> newEthosCaseRefCollection) {

        sendUpdatesToSinglesLogicCheckingLead(userToken, multipleDetails, errors, newLeadCase, multipleObjects);

        MultipleData multipleData = multipleDetails.getCaseData();
        sendCreationUpdatesToSinglesWithoutConfirmation(userToken, multipleDetails.getCaseTypeId(),
                multipleDetails.getJurisdiction(), multipleData, errors,
                newEthosCaseRefCollection, newLeadCase,
                getFullLinkMarkUp(multipleDetails.getCaseId(), multipleData.getMultipleReference()));
    }
}
