package uk.gov.hmcts.ethos.replacement.docmosis.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.JurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.AdditionalCaseInfoType;
import uk.gov.hmcts.et.common.model.ccd.types.CasePreAcceptType;
import uk.gov.hmcts.et.common.model.ccd.types.JurCodesType;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_ALLOCATED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

class EtRetainAndDisposeClosedCaseRulesTest {

    private EtRetainAndDisposeClosedCaseRules rules;

    @BeforeEach
    void setUp() {
        rules = new EtRetainAndDisposeClosedCaseRules();
    }

    @Test
    void rejectedClosedCase_isEligible() {
        CaseData caseData = caseDataWithPreAccept(NO);

        assertThat(rules.isEligibleForDisposal(caseData)).isTrue();
    }

    @Test
    void acceptedClosedCase_withValidJurCodes_isEligible() {
        CaseData caseData = caseDataWithPreAccept(YES);
        caseData.setJurCodesCollection(List.of(jurCode("BOC", "Successful at hearing", "2023-01-15")));

        assertThat(rules.isEligibleForDisposal(caseData)).isTrue();
    }

    @Test
    void acceptedClosedCase_withNotAllocatedOutcome_isNotEligible() {
        CaseData caseData = caseDataWithPreAccept(YES);
        caseData.setJurCodesCollection(List.of(jurCode("BOC", NOT_ALLOCATED, "2023-01-15")));

        assertThat(rules.isEligibleForDisposal(caseData)).isFalse();
    }

    @Test
    void acceptedClosedCase_withMissingDisposalDate_isNotEligible() {
        CaseData caseData = caseDataWithPreAccept(YES);
        caseData.setJurCodesCollection(List.of(jurCode("BOC", "Dismissed at hearing", null)));

        assertThat(rules.isEligibleForDisposal(caseData)).isFalse();
    }

    @Test
    void acceptedClosedCase_withEmptyJurCodes_isNotEligible() {
        CaseData caseData = caseDataWithPreAccept(YES);
        caseData.setJurCodesCollection(List.of());

        assertThat(rules.isEligibleForDisposal(caseData)).isFalse();
    }

    @Test
    void acceptedClosedCase_withOneInvalidJurisdictionAmongMany_isNotEligible() {
        CaseData caseData = caseDataWithPreAccept(YES);
        caseData.setJurCodesCollection(List.of(
            jurCode("BOC", "Successful at hearing", "2023-01-15"),
            jurCode("WA", "Dismissed at hearing", null)
        ));

        assertThat(rules.isEligibleForDisposal(caseData)).isFalse();
    }

    @Test
    void acceptedClosedCase_withMultipleValidJurisdictions_isEligible() {
        CaseData caseData = caseDataWithPreAccept(YES);
        caseData.setJurCodesCollection(List.of(
            jurCode("BOC", "Successful at hearing", "2023-01-15"),
            jurCode("WA", "Dismissed at hearing", "2023-01-16")
        ));

        assertThat(rules.isEligibleForDisposal(caseData)).isTrue();
    }

    @Test
    void rejectedClosedCase_withLiveAppealYes_isNotEligible() {
        CaseData caseData = caseDataWithPreAccept(NO);
        caseData.setAdditionalCaseInfoType(liveAppeal(YES));

        assertThat(rules.isEligibleForDisposal(caseData)).isFalse();
    }

    @Test
    void acceptedClosedCase_withLiveAppealYes_isNotEligible() {
        CaseData caseData = caseDataWithPreAccept(YES);
        caseData.setJurCodesCollection(List.of(jurCode("BOC", "Successful at hearing", "2023-01-15")));
        caseData.setAdditionalCaseInfoType(liveAppeal(YES));

        assertThat(rules.isEligibleForDisposal(caseData)).isFalse();
    }

    @Test
    void rejectedClosedCase_withLiveAppealNo_isEligible() {
        CaseData caseData = caseDataWithPreAccept(NO);
        caseData.setAdditionalCaseInfoType(liveAppeal(NO));

        assertThat(rules.isEligibleForDisposal(caseData)).isTrue();
    }

    @Test
    void rejectedClosedCase_withInterventionRequiredYes_isNotEligible() {
        CaseData caseData = caseDataWithPreAccept(NO);
        caseData.setAdditionalCaseInfoType(interventionRequired(YES));

        assertThat(rules.isEligibleForDisposal(caseData)).isFalse();
    }

    @Test
    void acceptedClosedCase_withInterventionRequiredYes_isNotEligible() {
        CaseData caseData = caseDataWithPreAccept(YES);
        caseData.setJurCodesCollection(List.of(jurCode("BOC", "Successful at hearing", "2023-01-15")));
        caseData.setAdditionalCaseInfoType(interventionRequired(YES));

        assertThat(rules.isEligibleForDisposal(caseData)).isFalse();
    }

    @Test
    void rejectedClosedCase_withInterventionRequiredNo_isEligible() {
        CaseData caseData = caseDataWithPreAccept(NO);
        caseData.setAdditionalCaseInfoType(interventionRequired(NO));

        assertThat(rules.isEligibleForDisposal(caseData)).isTrue();
    }

    @Test
    void missingPreAcceptCase_isNotEligible() {
        assertThat(rules.isEligibleForDisposal(new CaseData())).isFalse();
    }

    @Test
    void nullCaseData_isNotEligible() {
        assertThat(rules.isEligibleForDisposal(null)).isFalse();
    }

    private static CaseData caseDataWithPreAccept(String caseAccepted) {
        CasePreAcceptType preAccept = new CasePreAcceptType();
        preAccept.setCaseAccepted(caseAccepted);
        CaseData caseData = new CaseData();
        caseData.setPreAcceptCase(preAccept);
        return caseData;
    }

    private static AdditionalCaseInfoType liveAppeal(String value) {
        AdditionalCaseInfoType additionalCaseInfo = new AdditionalCaseInfoType();
        additionalCaseInfo.setAdditionalLiveAppeal(value);
        return additionalCaseInfo;
    }

    private static AdditionalCaseInfoType interventionRequired(String value) {
        AdditionalCaseInfoType additionalCaseInfo = new AdditionalCaseInfoType();
        additionalCaseInfo.setInterventionRequired(value);
        return additionalCaseInfo;
    }

    private static JurCodesTypeItem jurCode(String code, String outcome, String disposalDate) {
        JurCodesType value = new JurCodesType();
        value.setJuridictionCodesList(code);
        value.setJudgmentOutcome(outcome);
        value.setDisposalDate(disposalDate);
        JurCodesTypeItem item = new JurCodesTypeItem();
        item.setValue(value);
        return item;
    }
}