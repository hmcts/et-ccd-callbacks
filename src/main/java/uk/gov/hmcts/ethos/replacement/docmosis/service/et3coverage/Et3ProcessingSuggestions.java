package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import uk.gov.hmcts.et.common.model.ccd.Address;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.types.Et3VettingType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.Et3VettingHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Item;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.function.Consumer;

import static com.google.common.base.Strings.isNullOrEmpty;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

/**
 * Fills the ET3 Processing answers that already follow from the submitted response, and adds one
 * note when the coverage check needs the caseworker's attention.
 */
public final class Et3ProcessingSuggestions {

    private static final int RESPONSE_WINDOW_DAYS = 28;
    private static final String ATTENTION =
            "For the caseworker's attention: the coverage check found claims that are missing, "
                    + "unclear, or denied without explanation. This is advisory. "
                    + "It does not accept, reject, or refer the response.";
    private static final String DEGRADED =
            "For the caseworker's attention: the coverage check could not label every claim. "
                    + "Review the ET3 yourself. This is advisory. "
                    + "It does not accept, reject, or refer the response.";

    private Et3ProcessingSuggestions() {
    }

    /**
     * Suggested answers for one submitted respondent.
     *
     * @param caseData the case, used for the served date
     * @param respondent the respondent being assessed
     * @param coverage the coverage result for that respondent, which may be null
     * @return suggestions and, when needed, one issue note
     */
    public static Et3ProcessingAssessment assess(CaseData caseData, RespondentSumType respondent,
                                                 Et3CoverageReport coverage) {
        Et3VettingType suggestions = new Et3VettingType();
        suggestions.setEt3IsThereAnEt3Response(YES.equals(respondent.getResponseReceived()) ? YES : NO);
        suggestions.setEt3ResponseInTime(responseInTime(caseData, respondent));
        suggestions.setEt3ContestClaim(blankToNull(respondent.getEt3ResponseRespondentContestClaim()));
        suggestions.setEt3ContestClaimGiveDetails(blankToNull(respondent.getEt3ResponseContestClaimDetails()));
        suggestions.setEt3ContractClaimSection7(blankToNull(respondent.getEt3ResponseEmployerClaim()));
        suggestions.setEt3ContractClaimSection7Details(blankToNull(respondent.getEt3ResponseEmployerClaimDetails()));
        suggestIdentity(suggestions, respondent);
        suggestions.setEt3IsCaseListedForHearing(Et3VettingHelper.listedForHearing(caseData));
        String issueNote = issueNote(coverage);
        suggestions.setEt3AdditionalInformation(issueNote);
        Et3ProcessingAssessment assessment = new Et3ProcessingAssessment();
        assessment.setRespondentName(respondent.getRespondentName() == null
                ? ""
                : respondent.getRespondentName().trim());
        assessment.setSuggestions(suggestions);
        assessment.setIssueNote(issueNote);
        assessment.setCoverage(coverage);
        return assessment;
    }

    /**
     * Copies suggested answers onto the open event where the caseworker has not already answered.
     *
     * @param caseData the event case data
     * @param assessment the stored assessment for the selected respondent
     */
    public static void applyIfBlank(CaseData caseData, Et3ProcessingAssessment assessment) {
        if (caseData == null || assessment == null || assessment.getSuggestions() == null) {
            return;
        }
        Et3VettingType suggestions = assessment.getSuggestions();
        if (isBlank(caseData.getEt3ContestClaim())) {
            caseData.setEt3ContestClaim(suggestions.getEt3ContestClaim());
        }
        if (isBlank(caseData.getEt3ContestClaimGiveDetails())) {
            caseData.setEt3ContestClaimGiveDetails(suggestions.getEt3ContestClaimGiveDetails());
        }
        if (isBlank(caseData.getEt3ContractClaimSection7())) {
            caseData.setEt3ContractClaimSection7(suggestions.getEt3ContractClaimSection7());
        }
        if (isBlank(caseData.getEt3ContractClaimSection7Details())) {
            caseData.setEt3ContractClaimSection7Details(suggestions.getEt3ContractClaimSection7Details());
        }
        if (isBlank(caseData.getEt3ResponseInTime())) {
            caseData.setEt3ResponseInTime(suggestions.getEt3ResponseInTime());
        }
        if (isBlank(caseData.getEt3AdditionalInformation())) {
            caseData.setEt3AdditionalInformation(suggestions.getEt3AdditionalInformation());
        }
        copyIfBlank(caseData.getEt3DoWeHaveRespondentsName(), suggestions.getEt3DoWeHaveRespondentsName(),
                caseData::setEt3DoWeHaveRespondentsName);
        copyIfBlank(caseData.getEt3DoWeHaveRespondentsAddress(), suggestions.getEt3DoWeHaveRespondentsAddress(),
                caseData::setEt3DoWeHaveRespondentsAddress);
        copyIfBlank(caseData.getEt3DoesRespondentsNameMatch(), suggestions.getEt3DoesRespondentsNameMatch(),
                caseData::setEt3DoesRespondentsNameMatch);
        copyIfBlank(caseData.getEt3DoesRespondentsAddressMatch(), suggestions.getEt3DoesRespondentsAddressMatch(),
                caseData::setEt3DoesRespondentsAddressMatch);
        copyIfBlank(caseData.getEt3IsCaseListedForHearing(), suggestions.getEt3IsCaseListedForHearing(),
                caseData::setEt3IsCaseListedForHearing);
    }

    private static void copyIfBlank(String current, String suggested, Consumer<String> setter) {
        if (isBlank(current)) {
            setter.accept(suggested);
        }
    }

    private static void suggestIdentity(Et3VettingType suggestions, RespondentSumType respondent) {
        boolean haveName = !isBlank(respondent.getResponseRespondentName());
        suggestions.setEt3DoWeHaveRespondentsName(haveName ? YES : NO);
        if (haveName && !isBlank(respondent.getRespondentName())) {
            suggestions.setEt3DoesRespondentsNameMatch(
                    sameText(respondent.getRespondentName(), respondent.getResponseRespondentName()) ? YES : NO);
        }
        boolean haveAddress = addressPresent(respondent.getResponseRespondentAddress());
        suggestions.setEt3DoWeHaveRespondentsAddress(haveAddress ? YES : NO);
        if (haveAddress && addressPresent(respondent.getRespondentAddress())) {
            suggestions.setEt3DoesRespondentsAddressMatch(
                    sameAddress(respondent.getRespondentAddress(), respondent.getResponseRespondentAddress())
                            ? YES : NO);
        }
    }

    private static boolean addressPresent(Address address) {
        return address != null && !isNullOrEmpty(address.toString());
    }

    private static boolean sameAddress(Address et1Address, Address responseAddress) {
        return sameText(et1Address.getAddressLine1(), responseAddress.getAddressLine1())
                && sameText(et1Address.getAddressLine2(), responseAddress.getAddressLine2())
                && sameText(et1Address.getAddressLine3(), responseAddress.getAddressLine3())
                && sameText(et1Address.getPostTown(), responseAddress.getPostTown())
                && samePostcode(et1Address.getPostCode(), responseAddress.getPostCode());
    }

    private static boolean sameText(String left, String right) {
        return normalise(left).equals(normalise(right));
    }

    private static boolean samePostcode(String left, String right) {
        return normalise(left).replace(" ", "").equals(normalise(right).replace(" ", ""));
    }

    private static String normalise(String value) {
        if (value == null) {
            return "";
        }
        String folded = value.replace('’', '\'').replace('‘', '\'');
        String collapsed = folded.trim().replaceAll("\\s+", " ").toLowerCase(Locale.UK);
        while (collapsed.endsWith(".")) {
            collapsed = collapsed.substring(0, collapsed.length() - 1).trim();
        }
        return collapsed;
    }

    private static String responseInTime(CaseData caseData, RespondentSumType respondent) {
        if (caseData == null || isBlank(caseData.getClaimServedDate())
                || isBlank(respondent.getResponseReceivedDate())) {
            return null;
        }
        try {
            LocalDate due = LocalDate.parse(caseData.getClaimServedDate()).plusDays(RESPONSE_WINDOW_DAYS);
            if (YES.equals(respondent.getExtensionRequested()) && YES.equals(respondent.getExtensionGranted())
                    && !isBlank(respondent.getExtensionDate())) {
                due = LocalDate.parse(respondent.getExtensionDate());
            }
            LocalDate received = LocalDate.parse(respondent.getResponseReceivedDate());
            return received.isAfter(due) ? NO : YES;
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    private static String issueNote(Et3CoverageReport coverage) {
        if (coverage == null) {
            return null;
        }
        if (coverage.isDegraded()) {
            return DEGRADED;
        }
        if (coverage.getItems() == null) {
            return null;
        }
        for (Item item : coverage.getItems()) {
            if (item != null && needsAttention(item.getLabel())) {
                return ATTENTION;
            }
        }
        return null;
    }

    private static boolean needsAttention(String label) {
        return "missing".equals(label) || "unclear".equals(label) || "denied_without_explanation".equals(label);
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
