package uk.gov.hmcts.ethos.replacement.docmosis.service.multiples;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ecm.common.helpers.UtilHelper;
import uk.gov.hmcts.ecm.common.model.servicebus.datamodel.Et1VettingDataModel;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.DocumentInfo;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.et.common.model.multiples.MultipleDetails;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.Et1VettingHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.MultiplesHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.DocumentManagementService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.Et1VettingService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.ReportDataService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.excel.MultipleHelperService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.excel.SingleCasesReadingService;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.MONTH_STRING_DATE_FORMAT;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.DocumentHelper.setDocumentNumbers;

@Slf4j
@Service
@RequiredArgsConstructor
public class MultipleEt1VettingService {

    public static final String LEAD_CASE_NOT_FOUND_ERROR =
            "Could not find lead case for this multiple. Please check the lead case reference.";
    public static final String VETTING_IN_PROGRESS_ERROR =
            "ET1 Vetting is currently in progress for this multiple. "
                    + "Please wait for the background update to finish.";

    private final Et1VettingService et1VettingService;
    private final MultipleVettingCaseRepository multipleVettingCaseRepository;
    private final SingleCasesReadingService singleCasesReadingService;
    private final DocumentManagementService documentManagementService;
    private final ReportDataService reportDataService;
    private final MultipleHelperService multipleHelperService;

    public void initialiseEt1Vetting(MultipleDetails multipleDetails, String userToken, List<String> errors) {
        MultipleData multipleData = multipleDetails.getCaseData();
        if (multipleVettingCaseRepository.isVettingInProgress(multipleData.getMultipleReference())) {
            errors.add(VETTING_IN_PROGRESS_ERROR);
            return;
        }
        Optional<CaseDetails> leadCaseDetails = retrieveLeadCaseDetails(userToken, multipleDetails);
        if (leadCaseDetails.isEmpty() || leadCaseDetails.get().getCaseData() == null) {
            errors.add(LEAD_CASE_NOT_FOUND_ERROR);
            return;
        }
        et1VettingService.initialiseMultipleEt1Vetting(
                multipleData, leadCaseDetails.get(), multipleDetails.getCaseId());
    }

    public void processJurisdictionCodes(MultipleDetails multipleDetails, String userToken, List<String> errors) {
        MultipleData multipleData = multipleDetails.getCaseData();
        Optional<CaseDetails> leadCaseDetails = retrieveLeadCaseDetails(userToken, multipleDetails);
        if (leadCaseDetails.isEmpty() || leadCaseDetails.get().getCaseData() == null) {
            errors.add(LEAD_CASE_NOT_FOUND_ERROR);
            return;
        }
        CaseData leadCaseData = leadCaseDetails.get().getCaseData();
        List<String> validationErrors = et1VettingService.validateJurisdictionCodes(
                multipleData, leadCaseData.getJurCodesCollection());
        errors.addAll(validationErrors);
        if (validationErrors.isEmpty()) {
            multipleData.setTrackAllocation(et1VettingService.populateEt1TrackAllocationHtml(
                    multipleData, leadCaseData.getJurCodesCollection()));
        }
        et1VettingService.populateTribunalOfficeFields(multipleData);
    }

    public void processHearingVenue(MultipleDetails multipleDetails, String userToken, List<String> errors) {
        MultipleData multipleData = multipleDetails.getCaseData();
        Optional<CaseDetails> leadCaseDetails = retrieveLeadCaseDetails(userToken, multipleDetails);
        if (leadCaseDetails.isEmpty() || leadCaseDetails.get().getCaseData() == null) {
            errors.add(LEAD_CASE_NOT_FOUND_ERROR);
            return;
        }
        CaseData leadCaseData = leadCaseDetails.get().getCaseData();
        multipleData.setEt1AddressDetails(et1VettingService.getAddressesHtml(leadCaseData));
        et1VettingService.populateHearingVenue(multipleData, leadCaseData.getSuggestedHearingVenues());
    }

    public void aboutToSubmit(MultipleDetails multipleDetails, String userToken, List<String> errors) {
        MultipleData multipleData = multipleDetails.getCaseData();
        if (multipleVettingCaseRepository.isVettingInProgress(multipleData.getMultipleReference())) {
            errors.add(VETTING_IN_PROGRESS_ERROR);
            return;
        }
        Optional<CaseDetails> leadCaseDetails = retrieveLeadCaseDetails(userToken, multipleDetails);
        if (leadCaseDetails.isEmpty() || leadCaseDetails.get().getCaseData() == null) {
            errors.add(LEAD_CASE_NOT_FOUND_ERROR);
            return;
        }

        CaseData leadCaseData = leadCaseDetails.get().getCaseData();
        et1VettingService.setEraFieldsForMultiple(multipleData, leadCaseData);
        multipleData.setEt1VettingCompletedBy(reportDataService.getUserFullName(userToken));
        multipleData.setEt1DateCompleted(
                LocalDate.now().format(DateTimeFormatter.ofPattern(MONTH_STRING_DATE_FORMAT)));

        CaseData shellVettingCaseData = Et1VettingHelper.buildVettingCaseDataForShellDocument(multipleData);
        String multipleCaseTypeId = multipleDetails.getCaseTypeId();
        DocumentInfo shellDocInfo = et1VettingService.generateEt1VettingDocument(
                shellVettingCaseData, userToken, multipleCaseTypeId);
        multipleData.setEt1VettingDocument(documentManagementService.addDocumentToDocumentField(shellDocInfo));
        Et1VettingHelper.addEt1VettingToDocTab(multipleData);
        setDocumentNumbers(multipleData);
        et1VettingService.clearEt1FieldsFromCaseData(multipleData);
    }

    public boolean queueSingleCaseVetting(MultipleDetails multipleDetails, String userToken) {
        MultipleData multipleData = multipleDetails.getCaseData();
        String singleCaseTypeId = UtilHelper.getCaseTypeId(multipleDetails.getCaseTypeId());
        List<String> eligibleCaseRefs = multipleVettingCaseRepository.findEligibleSingleCaseRefsForVetting(
                singleCaseTypeId, multipleData.getMultipleReference());

        if (CollectionUtils.isEmpty(eligibleCaseRefs)) {
            log.info("No unvetted Submitted single cases found for multiple {}",
                    multipleData.getMultipleReference());
            return true;
        }

        Et1VettingDataModel dataModel = Et1VettingDataModel.builder()
                .multipleCaseId(multipleDetails.getCaseId())
                .build();
        String idempotencyKeyPrefix = buildVettingIdempotencyKey(multipleDetails);
        log.info("Queueing ET1 vetting updates for {} eligible single case(s) in multiple {}",
                eligibleCaseRefs.size(), multipleData.getMultipleReference());
        List<String> errors = new ArrayList<>();
        multipleHelperService.sendEt1VettingToSinglesWithConfirmation(
                userToken, multipleDetails, eligibleCaseRefs, dataModel, idempotencyKeyPrefix, errors);
        if (!errors.isEmpty()) {
            log.error("Failed to queue ET1 vetting updates for multiple {}: {}",
                    multipleData.getMultipleReference(), errors);
            return false;
        }
        return true;
    }

    static String buildVettingIdempotencyKey(MultipleDetails multipleDetails) {
        String caseId = StringUtils.defaultIfBlank(multipleDetails.getCaseId(), "unknown");
        UploadedDocumentType vettingDoc = multipleDetails.getCaseData() != null
                ? multipleDetails.getCaseData().getEt1VettingDocument()
                : null;
        String docUrl = vettingDoc != null
                ? StringUtils.defaultIfBlank(vettingDoc.getDocumentUrl(), vettingDoc.getDocumentBinaryUrl())
                : null;
        String token = extractDocumentToken(docUrl);
        if (StringUtils.isBlank(token)) {
            token = multipleDetails.getCaseData() != null
                    ? StringUtils.defaultIfBlank(multipleDetails.getCaseData().getEt1DateCompleted(), "default")
                    : "default";
        }
        return "et1-vetting:" + caseId + ":" + token;
    }

    private static String extractDocumentToken(String docUrl) {
        if (StringUtils.isBlank(docUrl)) {
            return null;
        }
        String normalized = docUrl.endsWith("/binary")
                ? docUrl.substring(0, docUrl.length() - "/binary".length())
                : docUrl;
        int lastSlash = normalized.lastIndexOf('/');
        return lastSlash >= 0 && lastSlash < normalized.length() - 1
                ? normalized.substring(lastSlash + 1)
                : normalized;
    }

    private Optional<CaseDetails> retrieveLeadCaseDetails(String userToken, MultipleDetails multipleDetails) {
        MultipleData multipleData = multipleDetails.getCaseData();
        String singleCaseTypeId = UtilHelper.getCaseTypeId(multipleDetails.getCaseTypeId());
        String leadEthosRef = resolveLeadEthosCaseRef(multipleData);

        Optional<CaseDetails> fromDb = multipleVettingCaseRepository.findLeadCase(
                singleCaseTypeId, multipleData.getMultipleReference(), leadEthosRef);
        if (fromDb.isPresent()) {
            fromDb.get().setJurisdiction(multipleDetails.getJurisdiction());
            return fromDb;
        }

        if (StringUtils.isBlank(leadEthosRef)) {
            log.warn("No lead case reference found on multiple {}", multipleDetails.getCaseId());
            return Optional.empty();
        }

        SubmitEvent leadEvent = singleCasesReadingService.retrieveSingleCase(
                userToken,
                multipleDetails.getCaseTypeId(),
                leadEthosRef,
                multipleData.getMultipleSource());
        if (leadEvent == null || leadEvent.getCaseData() == null) {
            return Optional.empty();
        }
        return Optional.of(toLeadCaseDetails(leadEvent, multipleDetails));
    }

    private String resolveLeadEthosCaseRef(MultipleData multipleData) {
        if (StringUtils.isNotBlank(multipleData.getLeadEthosCaseRef())) {
            return multipleData.getLeadEthosCaseRef();
        }
        return MultiplesHelper.getCurrentLead(multipleData.getLeadCase());
    }

    private CaseDetails toLeadCaseDetails(SubmitEvent leadEvent, MultipleDetails multipleDetails) {
        CaseDetails leadCaseDetails = new CaseDetails();
        leadCaseDetails.setCaseId(String.valueOf(leadEvent.getCaseId()));
        leadCaseDetails.setCaseTypeId(UtilHelper.getCaseTypeId(multipleDetails.getCaseTypeId()));
        leadCaseDetails.setJurisdiction(multipleDetails.getJurisdiction());
        leadCaseDetails.setState(leadEvent.getState());
        leadCaseDetails.setCaseData(leadEvent.getCaseData());
        return leadCaseDetails;
    }
}
