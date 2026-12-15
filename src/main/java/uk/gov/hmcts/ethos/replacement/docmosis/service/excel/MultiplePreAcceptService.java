package uk.gov.hmcts.ethos.replacement.docmosis.service.excel;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ecm.common.helpers.UtilHelper;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.et.common.model.multiples.MultipleDetails;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.MultiplesHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.FeatureToggleService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.multiples.MultipleVettingCaseRepository;

import java.util.List;

import static uk.gov.hmcts.ecm.common.model.helper.Constants.ET1_ONLINE_CASE_SOURCE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.UPDATING_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@Slf4j
@RequiredArgsConstructor
@Service("multiplePreAcceptService")
public class MultiplePreAcceptService {

    public static final String ALL_CASES_ACCEPTED_OR_CLOSED_ERROR =
            "Either all cases are in Accepted/Rejected state or are closed.";
    public static final String SHELL_NOT_VETTED_ERROR =
            "The multiple must be vetted before cases can be accepted or rejected. "
                    + "Please complete ET1 Vetting (Multiple) first.";
    public static final String CASES_NOT_VETTED_ERROR =
            "All claimant cases must be in Vetted state before they can be accepted or rejected. "
                    + "Please complete ET1 Vetting or wait for the batch update to finish.";
    public static final String VETTING_IN_PROGRESS_ERROR =
            "ET1 Vetting is still in progress for this multiple. "
                    + "Please wait for the background update to finish before accepting or rejecting.";

    private final MultipleHelperService multipleHelperService;
    private final MultipleVettingCaseRepository multipleVettingCaseRepository;
    private final FeatureToggleService featureToggleService;

    public void bulkPreAcceptLogic(String userToken, MultipleDetails multipleDetails, List<String> errors) {
        MultipleData multipleData = multipleDetails.getCaseData();

        if (!featureToggleService.isMultiplesEnabled()) {
            legacyBulkPreAcceptLogic(userToken, multipleDetails, errors);
        } else if (ET1_ONLINE_CASE_SOURCE.equals(multipleData.getMultipleSource())) {
            vettedBulkPreAcceptLogic(userToken, multipleDetails, errors);
        } else {
            log.info(ALL_CASES_ACCEPTED_OR_CLOSED_ERROR);
            errors.add(ALL_CASES_ACCEPTED_OR_CLOSED_ERROR);
        }

        log.info("Resetting mid fields");
        MultiplesHelper.resetMidFields(multipleData);
    }

    private void vettedBulkPreAcceptLogic(String userToken, MultipleDetails multipleDetails, List<String> errors) {
        MultipleData multipleData = multipleDetails.getCaseData();
        String multipleRef = multipleData.getMultipleReference();

        if (multipleVettingCaseRepository.isVettingInProgress(multipleRef)) {
            log.info(VETTING_IN_PROGRESS_ERROR);
            errors.add(VETTING_IN_PROGRESS_ERROR);
            return;
        }

        if (!isShellVetted(multipleDetails)) {
            log.info(SHELL_NOT_VETTED_ERROR);
            errors.add(SHELL_NOT_VETTED_ERROR);
            return;
        }

        if (hasUnvettedSubmittedCases(multipleDetails)) {
            log.info(CASES_NOT_VETTED_ERROR);
            errors.add(CASES_NOT_VETTED_ERROR);
            return;
        }

        boolean accepting = multipleData.getPreAcceptCase() != null
                && YES.equals(multipleData.getPreAcceptCase().getCaseAccepted());
        List<String> eligibleCaseRefs = findEligibleSingleCaseRefs(multipleDetails, accepting);

        if (CollectionUtils.isNotEmpty(eligibleCaseRefs)) {
            multipleData.setState(UPDATING_STATE);
            log.info("Send accept/reject updates to {} eligible single case(s) for multiple {}",
                    eligibleCaseRefs.size(), multipleRef);

            if (accepting) {
                log.info("Accepting cases");
                multipleData.setPreAcceptDone(YES);
                preAcceptLogic(userToken, multipleDetails, eligibleCaseRefs, errors);
            } else {
                log.info("Rejecting cases");
                rejectLogic(userToken, multipleDetails, eligibleCaseRefs, errors);
            }
        } else {
            log.info(ALL_CASES_ACCEPTED_OR_CLOSED_ERROR);
            errors.add(ALL_CASES_ACCEPTED_OR_CLOSED_ERROR);
        }
    }

    private void legacyBulkPreAcceptLogic(String userToken, MultipleDetails multipleDetails, List<String> errors) {
        MultipleData multipleData = multipleDetails.getCaseData();
        if (ET1_ONLINE_CASE_SOURCE.equals(multipleData.getMultipleSource())
                && !checkPreAcceptAlreadyDone(multipleData)) {
            multipleData.setState(UPDATING_STATE);
            log.info("Send updates to single cases");

            if (multipleData.getPreAcceptCase() != null
                    && YES.equals(multipleData.getPreAcceptCase().getCaseAccepted())) {
                log.info("Accepting cases");
                multipleData.setPreAcceptDone(YES);
                multipleHelperService.sendPreAcceptToSinglesWithConfirmation(userToken, multipleDetails, errors);
            } else {
                log.info("Rejecting cases");
                multipleHelperService.sendRejectToSinglesWithConfirmation(userToken, multipleDetails, errors);
            }
        } else {
            log.info(ALL_CASES_ACCEPTED_OR_CLOSED_ERROR);
            errors.add(ALL_CASES_ACCEPTED_OR_CLOSED_ERROR);
        }
    }

    private boolean checkPreAcceptAlreadyDone(MultipleData multipleData) {
        return YES.equals(multipleData.getPreAcceptDone());
    }

    private List<String> findEligibleSingleCaseRefs(MultipleDetails multipleDetails, boolean accepting) {
        String multipleCaseTypeId = multipleDetails.getCaseTypeId();
        String multipleRef = multipleDetails.getCaseData().getMultipleReference();
        if (StringUtils.isBlank(multipleCaseTypeId) || StringUtils.isBlank(multipleRef)) {
            return List.of();
        }
        String singleCaseTypeId = UtilHelper.getCaseTypeId(multipleCaseTypeId);
        return multipleVettingCaseRepository.findEligibleSingleCaseRefsForPreAccept(
                singleCaseTypeId, multipleRef, accepting);
    }

    private boolean isShellVetted(MultipleDetails multipleDetails) {
        String caseId = multipleDetails.getCaseId();
        if (StringUtils.isNotBlank(caseId)) {
            try {
                long multipleCaseId = Long.parseLong(caseId.trim());
                return multipleVettingCaseRepository.isShellVetted(multipleCaseId);
            } catch (NumberFormatException ex) {
                log.warn("Invalid multiple case ID {} when checking shell vetting state", caseId);
            }
        }
        MultipleData multipleData = multipleDetails.getCaseData();
        return StringUtils.isNotBlank(multipleData.getEt1VettingCompletedBy())
                || multipleData.getEt1VettingDocument() != null;
    }

    private boolean hasUnvettedSubmittedCases(MultipleDetails multipleDetails) {
        String multipleCaseTypeId = multipleDetails.getCaseTypeId();
        String multipleRef = multipleDetails.getCaseData().getMultipleReference();
        if (StringUtils.isBlank(multipleCaseTypeId) || StringUtils.isBlank(multipleRef)) {
            return false;
        }
        String singleCaseTypeId = UtilHelper.getCaseTypeId(multipleCaseTypeId);
        return multipleVettingCaseRepository.hasSubmittedSingleCases(singleCaseTypeId, multipleRef);
    }

    private void preAcceptLogic(String userToken, MultipleDetails multipleDetails,
                                List<String> eligibleCaseRefs, List<String> errors) {
        multipleHelperService.sendPreAcceptToSinglesWithConfirmation(
                userToken, multipleDetails, eligibleCaseRefs, errors);
    }

    private void rejectLogic(String userToken, MultipleDetails multipleDetails,
                             List<String> eligibleCaseRefs, List<String> errors) {
        multipleHelperService.sendRejectToSinglesWithConfirmation(
                userToken, multipleDetails, eligibleCaseRefs, errors);
    }
}
