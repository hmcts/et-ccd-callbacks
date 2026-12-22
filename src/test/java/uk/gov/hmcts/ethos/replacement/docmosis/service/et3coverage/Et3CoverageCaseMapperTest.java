package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import org.junit.jupiter.api.Test;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.ClaimantRequestType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import java.util.List;
import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.AGE;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.BREACH_OF_CONTRACT;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.ETHNICITY;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.HOLIDAY_PAY;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.UNFAIR_DISMISSAL;

class Et3CoverageCaseMapperTest {

    @Test
    void mapsParentAndChildClaimsFromSection8() {
        CaseData caseData = new CaseData();
        caseData.setTypesOfClaim(List.of(UNFAIR_DISMISSAL, BREACH_OF_CONTRACT));
        ClaimantRequestType requests = new ClaimantRequestType();
        requests.setDiscriminationClaims(List.of(AGE, ETHNICITY));
        requests.setPayClaims(List.of(HOLIDAY_PAY));
        requests.setClaimDescription("On 4 June 2024 a manager said the claimant was too old.");
        requests.setOtherClaim("A written pay statement was not provided.");
        caseData.setClaimantRequests(requests);
        caseData.setEt3ResponseContestClaimDetails("The respondent denies age discrimination.");

        Et3CoverageRequest request = Et3CoverageCaseMapper.toRequest(caseData);

        assertThat(request.isCaseData()).isTrue();
        assertThat(request.getMatcher()).isEqualTo("local_llm");
        assertThat(request.getEt3Text()).isEqualTo("The respondent denies age discrimination.");
        assertThat(request.getEt1Section8().isUnfairDismissal()).isTrue();
        assertThat(request.getEt1Section8().getDiscrimination().isAge()).isTrue();
        assertThat(request.getEt1Section8().getDiscrimination().isRace()).isTrue();
        assertThat(request.getEt1Section8().getDiscrimination().isDisability()).isFalse();
        assertThat(request.getEt1Section8().getOwed().isHolidayPay()).isTrue();
        assertThat(request.getEt1Section8().isRedundancyPay()).isFalse();
        assertThat(request.getEt1Section8().getBackgroundText()).contains("too old");
        assertThat(request.getEt1Section8().getOtherClaimText()).startsWith("Breach of contract.");
        assertThat(request.getEt1Section8().getOtherClaimText()).contains("pay statement");
    }

    @Test
    void readsContestTextStoredOnTheRespondentAfterSubmit() {
        CaseData caseData = new CaseData();
        RespondentSumType respondent = new RespondentSumType();
        respondent.setEt3ResponseContestClaimDetails("The respondent denies the holiday pay claim.");
        RespondentSumTypeItem item = new RespondentSumTypeItem();
        item.setValue(respondent);
        caseData.setRespondentCollection(List.of(item));

        Et3CoverageRequest request = Et3CoverageCaseMapper.toRequest(caseData);

        assertThat(request.getEt3Text()).isEqualTo("The respondent denies the holiday pay claim.");
    }

    @Test
    void hasEt1ClaimsWhenAClaimTypeOrSection8TextIsPresent() {
        CaseData withType = new CaseData();
        withType.setTypesOfClaim(List.of(UNFAIR_DISMISSAL));
        CaseData withDescription = new CaseData();
        ClaimantRequestType requests = new ClaimantRequestType();
        requests.setClaimDescription("The claimant was dismissed.");
        withDescription.setClaimantRequests(requests);

        assertThat(Et3CoverageCaseMapper.hasEt1Claims(null)).isFalse();
        assertThat(Et3CoverageCaseMapper.hasEt1Claims(new CaseData())).isFalse();
        assertThat(Et3CoverageCaseMapper.hasEt1Claims(withType)).isTrue();
        assertThat(Et3CoverageCaseMapper.hasEt1Claims(withDescription)).isTrue();
    }
}
