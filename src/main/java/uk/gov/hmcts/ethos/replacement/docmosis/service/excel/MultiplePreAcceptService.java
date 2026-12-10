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
    public static final String CASES_NOT_VETTED_ERROR =
            "Cases must be in Vetted state before they can be accepted or rejected. "
                    + "Please complete ET1 Vetting or wait for the batch update to finish.";

    private final MultipleHelperService multipleHelperService;
    private final MultipleVettingCaseRepository multipleVettingCaseRepository;

    public void bulkPreAcceptLogic(String userToken, MultipleDetails multipleDetails, List<String> errors) {
        MultipleData multipleData = multipleDetails.getCaseData();

        if (ET1_ONLINE_CASE_SOURCE.equals(multipleData.getMultipleSource())) {
            boolean accepting = multipleData.getPreAcceptCase() != null
                    && YES.equals(multipleData.getPreAcceptCase().getCaseAccepted());
            List<String> eligibleCaseRefs = findEligibleSingleCaseRefs(multipleDetails, accepting);

            if (CollectionUtils.isNotEmpty(eligibleCaseRefs)) {
                multipleData.setState(UPDATING_STATE);
                log.info("Send accept/reject updates to {} eligible single case(s) for multiple {}",
                        eligibleCaseRefs.size(), multipleData.getMultipleReference());

                if (accepting) {
                    log.info("Accepting cases");
                    multipleData.setPreAcceptDone(YES);
                    preAcceptLogic(userToken, multipleDetails, eligibleCaseRefs, errors);
                } else {
                    log.info("Rejecting cases");
                    rejectLogic(userToken, multipleDetails, eligibleCaseRefs, errors);
                }
            } else if (hasUnvettedSubmittedCases(multipleDetails)) {
                log.info(CASES_NOT_VETTED_ERROR);
                errors.add(CASES_NOT_VETTED_ERROR);
            } else {
                log.info(ALL_CASES_ACCEPTED_OR_CLOSED_ERROR);
                errors.add(ALL_CASES_ACCEPTED_OR_CLOSED_ERROR);
            }
        } else {
            log.info(ALL_CASES_ACCEPTED_OR_CLOSED_ERROR);
            errors.add(ALL_CASES_ACCEPTED_OR_CLOSED_ERROR);
        }

        log.info("Resetting mid fields");
        MultiplesHelper.resetMidFields(multipleData);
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
