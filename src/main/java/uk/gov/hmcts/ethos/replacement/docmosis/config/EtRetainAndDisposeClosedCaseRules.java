package uk.gov.hmcts.ethos.replacement.docmosis.config;

import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.JurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.JurCodesType;

import static org.apache.commons.lang3.StringUtils.isNotBlank;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_ALLOCATED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@Component
public class EtRetainAndDisposeClosedCaseRules {

    /**
     * Evaluates custom Java business logic for closed cases to determine if they should be disposed of.
     *
     * @param caseData deserialized case data
     * @return true if the closed case is eligible for disposal, false otherwise
     */
    public boolean isEligibleForDisposal(CaseData caseData) {
        if (caseData == null) {
            return false;
        }
        if (hasLiveAppeal(caseData) || hasInterventionRequired(caseData)) {
            return false;
        }
        if (isCaseRejected(caseData)) {
            return true;
        }
        if (isCaseAccepted(caseData)) {
            return shouldDisposeAcceptedClosedCase(caseData);
        }
        return false;
    }

    private boolean hasLiveAppeal(CaseData caseData) {
        return caseData.getAdditionalCaseInfoType() != null
            && YES.equals(caseData.getAdditionalCaseInfoType().getAdditionalLiveAppeal());
    }

    private boolean hasInterventionRequired(CaseData caseData) {
        return caseData.getAdditionalCaseInfoType() != null
            && YES.equals(caseData.getAdditionalCaseInfoType().getInterventionRequired());
    }

    private boolean isCaseRejected(CaseData caseData) {
        return caseData.getPreAcceptCase() != null
            && NO.equals(caseData.getPreAcceptCase().getCaseAccepted());
    }

    private boolean isCaseAccepted(CaseData caseData) {
        return caseData.getPreAcceptCase() != null
            && YES.equals(caseData.getPreAcceptCase().getCaseAccepted());
    }

    private boolean shouldDisposeAcceptedClosedCase(CaseData caseData) {
        if (CollectionUtils.isEmpty(caseData.getJurCodesCollection())) {
            return false;
        }
        return caseData.getJurCodesCollection().stream()
            .allMatch(this::isValidDisposedJurisdiction);
    }

    private boolean isValidDisposedJurisdiction(JurCodesTypeItem item) {
        if (item == null || item.getValue() == null) {
            return false;
        }
        JurCodesType jurCodesType = item.getValue();
        return isNotBlank(jurCodesType.getDisposalDate())
            && isNotBlank(jurCodesType.getJudgmentOutcome())
            && !NOT_ALLOCATED.equals(jurCodesType.getJudgmentOutcome());
    }
}