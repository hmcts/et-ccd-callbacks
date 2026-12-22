package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.ClaimantRequestType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageRequest.Discrimination;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageRequest.Owed;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageRequest.Section8;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.AGE;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.ARREARS;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.BREACH_OF_CONTRACT;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.DISABILITY;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.ETHNICITY;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.GENDER_REASSIGNMENT;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.HOLIDAY_PAY;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.MARRIAGE_OR_CIVIL_PARTNERSHIP;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.NOTICE_PAY;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.OTHER_PAYMENTS;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.PREGNANCY_OR_MATERNITY;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.RACE;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.REDUNDANCY_PAY;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.RELIGION_OR_BELIEF;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.SEX;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.SEXUAL_ORIENTATION;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.UNFAIR_DISMISSAL;
import static uk.gov.hmcts.ecm.common.constants.ClaimTypesConstants.WHISTLE_BLOWING;

/**
 * Maps ET1 section 8 and the ET3 contest-claim text onto the checker request.
 */
public final class Et3CoverageCaseMapper {

    private static final String LOCAL_MATCHER = "local_llm";
    private static final String BREACH_TEXT = "Breach of contract.";

    private Et3CoverageCaseMapper() {
    }

    /**
     * Builds the checker request. Breach of contract has no section 8 box in the checker, so it is sent as other text.
     *
     * @param caseData the case open in ExUI
     * @return the request body
     */
    public static Et3CoverageRequest toRequest(CaseData caseData) {
        List<String> claims = claimTypes(caseData);
        ClaimantRequestType requests = caseData.getClaimantRequests();
        List<String> grounds = requests == null ? List.of() : list(requests.getDiscriminationClaims());
        List<String> payments = requests == null ? List.of() : list(requests.getPayClaims());
        Section8 section8 = new Section8();
        section8.setUnfairDismissal(claims.contains(UNFAIR_DISMISSAL));
        section8.setWhistleblowing(claims.contains(WHISTLE_BLOWING));
        section8.setRedundancyPay(payments.contains(REDUNDANCY_PAY));
        section8.setDiscrimination(discrimination(grounds));
        section8.setOwed(owed(payments));
        section8.setOtherClaimText(otherClaimText(claims, requests));
        section8.setBackgroundText(requests == null ? "" : text(requests.getClaimDescription()));
        Et3CoverageRequest request = new Et3CoverageRequest();
        request.setCaseData(true);
        request.setMatcher(LOCAL_MATCHER);
        request.setEt3Text(contestClaimText(caseData));
        request.setEt1Section8(section8);
        return request;
    }

    /**
     * Limits the contest text to one respondent. Section 8 stays as built from the ET1.
     *
     * @param request the request built from the case
     * @param contestText that respondent's contest explanation
     */
    static void useThisContestText(Et3CoverageRequest request, String contestText) {
        request.setEt3Text(contestText == null ? "" : contestText.trim());
    }

    /**
     * True when the ET1 has at least one claim the coverage checker can compare with the ET3.
     *
     * @param caseData the case open in ExUI
     * @return whether any ET1 claim type or section 8 text is present
     */
    public static boolean hasEt1Claims(CaseData caseData) {
        if (caseData == null) {
            return false;
        }
        if (!claimTypes(caseData).isEmpty()) {
            return true;
        }
        ClaimantRequestType requests = caseData.getClaimantRequests();
        if (requests == null) {
            return false;
        }
        return !list(requests.getDiscriminationClaims()).isEmpty()
                || !list(requests.getPayClaims()).isEmpty()
                || !text(requests.getOtherClaim()).isBlank()
                || !text(requests.getClaimDescription()).isBlank();
    }

    private static Discrimination discrimination(List<String> grounds) {
        Discrimination discrimination = new Discrimination();
        discrimination.setAge(grounds.contains(AGE));
        discrimination.setRace(grounds.contains(RACE) || grounds.contains(ETHNICITY));
        discrimination.setGenderReassignment(grounds.contains(GENDER_REASSIGNMENT));
        discrimination.setDisability(grounds.contains(DISABILITY));
        discrimination.setPregnancyOrMaternity(grounds.contains(PREGNANCY_OR_MATERNITY));
        discrimination.setMarriageOrCivilPartnership(grounds.contains(MARRIAGE_OR_CIVIL_PARTNERSHIP));
        discrimination.setSexualOrientation(grounds.contains(SEXUAL_ORIENTATION));
        discrimination.setSex(grounds.contains(SEX));
        discrimination.setReligionOrBelief(grounds.contains(RELIGION_OR_BELIEF));
        return discrimination;
    }

    private static Owed owed(List<String> payments) {
        Owed owed = new Owed();
        owed.setNoticePay(payments.contains(NOTICE_PAY));
        owed.setHolidayPay(payments.contains(HOLIDAY_PAY));
        owed.setArrearsOfPay(payments.contains(ARREARS));
        owed.setOtherPayments(payments.contains(OTHER_PAYMENTS));
        return owed;
    }

    private static String otherClaimText(List<String> claims, ClaimantRequestType requests) {
        String other = requests == null ? "" : text(requests.getOtherClaim());
        if (!claims.contains(BREACH_OF_CONTRACT) || other.toLowerCase(Locale.ROOT).contains("breach of contract")) {
            return other;
        }
        if (other.isBlank()) {
            return BREACH_TEXT;
        }
        return BREACH_TEXT + " " + other;
    }

    private static List<String> claimTypes(CaseData caseData) {
        List<String> claims = new ArrayList<>();
        claims.addAll(list(caseData.getTypesOfClaim()));
        claims.addAll(list(caseData.getTypeOfClaim()));
        return claims;
    }

    private static List<String> list(List<String> values) {
        return values == null ? List.of() : values;
    }

    /**
     * Contest-claim text from the open ET3 form, or from the respondent after submit clears that form.
     *
     * @param caseData the case open in ExUI
     * @return the explanation, or an empty string when none was stored
     */
    static String contestClaimText(CaseData caseData) {
        if (caseData == null) {
            return "";
        }
        String formText = text(caseData.getEt3ResponseContestClaimDetails()).trim();
        if (!formText.isBlank()) {
            return formText;
        }
        if (caseData.getRespondentCollection() == null) {
            return "";
        }
        StringBuilder stored = new StringBuilder();
        for (RespondentSumTypeItem item : caseData.getRespondentCollection()) {
            appendContestText(stored, item);
        }
        return stored.toString();
    }

    private static void appendContestText(StringBuilder stored, RespondentSumTypeItem item) {
        if (item == null || item.getValue() == null) {
            return;
        }
        RespondentSumType respondent = item.getValue();
        String details = text(respondent.getEt3ResponseContestClaimDetails()).trim();
        if (details.isBlank()) {
            return;
        }
        if (!stored.isEmpty()) {
            stored.append('\n');
        }
        stored.append(details);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
