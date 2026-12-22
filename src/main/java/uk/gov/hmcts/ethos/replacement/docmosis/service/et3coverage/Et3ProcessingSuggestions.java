package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import uk.gov.hmcts.ecm.common.model.helper.TribunalOffice;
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
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.TableMarkupConstants.TABLE_STRING;

/**
 * Fills the ET3 Processing answers that already follow from the submitted response, and adds one
 * note when the coverage check needs the caseworker's attention.
 */
public final class Et3ProcessingSuggestions {

    public static final String MARKDOWN_MARK = "| <h2>ET3 processing</h2>| |";
    private static final int RESPONSE_WINDOW_DAYS = 28;
    private static final int DETAIL_LIMIT = 400;
    private static final String ADVISORY =
            "Advisory only. It does not accept, reject, or refer the response.";
    private static final String NOT_SUGGESTED = "Not suggested";
    private static final String NOT_YET_ANSWERED = "Not yet answered";
    private static final String UNAVAILABLE =
            "The ET3 processing check is not available. Review the ET3 yourself.";
    private static final String RULE_27 =
            "Are there any issues identified for the judge's initial consideration - "
                    + "prospects of claim / response arguable? (Rule 27)";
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
     * Markdown table of the suggested processing answers for the dates page.
     *
     * @param assessment the assessment for the selected respondent, which may be null
     * @param caseData the event case data, used for the as-is location and Rule 27 answers
     * @return markdown for the processing table
     */
    public static String markdown(Et3ProcessingAssessment assessment, CaseData caseData) {
        StringBuilder markdown = new StringBuilder();
        markdown.append(MARKDOWN_MARK).append("\r\n").append(TABLE_STRING);
        markdown.append("| ").append(ADVISORY).append("| |\r\n");
        if (assessment == null || assessment.getSuggestions() == null) {
            markdown.append("| ").append(UNAVAILABLE).append("| |\r\n");
        } else {
            Et3VettingType suggestions = assessment.getSuggestions();
            appendAnswer(markdown, "Is there an ET3 response?", suggestions.getEt3IsThereAnEt3Response());
            appendAnswer(markdown, "Did we receive the ET3 response in time?", suggestions.getEt3ResponseInTime());
            appendAnswer(markdown, "Do we have the respondent's name?", suggestions.getEt3DoWeHaveRespondentsName());
            appendAnswer(markdown, "Does the respondent's name match?", suggestions.getEt3DoesRespondentsNameMatch());
            appendAnswer(markdown, "Do we have the respondent's address?",
                    suggestions.getEt3DoWeHaveRespondentsAddress());
            appendAnswer(markdown, "Does the respondent's address match?",
                    suggestions.getEt3DoesRespondentsAddressMatch());
            appendAnswer(markdown, "Is the case listed for hearing?", suggestions.getEt3IsCaseListedForHearing());
            appendAnswer(markdown, "Does the respondent wish to contest any part of the claim?",
                    suggestions.getEt3ContestClaim());
            appendDetail(markdown, "Contest claim details", suggestions.getEt3ContestClaimGiveDetails());
            appendAnswer(markdown, "Is there an Employer's Contract Claim in section 7 of the ET3 response?",
                    suggestions.getEt3ContractClaimSection7());
            appendDetail(markdown, "Employer's Contract Claim details",
                    suggestions.getEt3ContractClaimSection7Details());
            appendDetail(markdown, "Additional information",
                    firstPresent(assessment.getIssueNote(), suggestions.getEt3AdditionalInformation()));
        }
        appendAsIsAnswers(markdown, caseData);
        return markdown.toString();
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

    private static void appendAsIsAnswers(StringBuilder markdown, CaseData caseData) {
        if (caseData == null) {
            return;
        }
        appendAnswer(markdown, "Is this location correct?", shownAsIs(caseData.getEt3IsThisLocationCorrect()));
        appendDetail(markdown, regionalOfficeLabel(caseData), caseData.getEt3RegionalOffice());
        appendDetail(markdown, "Why should we change the office?", caseData.getEt3WhyWeShouldChangeTheOffice());
        appendAnswer(markdown, RULE_27, shownAsIs(caseData.getEt3Rule26()));
        appendDetail(markdown, "Give details", caseData.getEt3Rule26Details());
        appendAnswer(markdown, "What is the decision on this ET3 response?",
                shownAsIs(caseData.getEt3ProcessingDecision()));
        appendDetail(markdown, "Decision note", caseData.getEt3ProcessingDecisionNote());
    }

    private static String regionalOfficeLabel(CaseData caseData) {
        String managingOffice = caseData.getManagingOffice();
        if (!isBlank(managingOffice) && TribunalOffice.SCOTLAND_OFFICES.stream()
                .anyMatch(office -> office.getOfficeName().equals(managingOffice))) {
            return "Scotland regional office";
        }
        return "England & Wales regional office";
    }

    private static String shownAsIs(String answer) {
        return isBlank(answer) ? NOT_YET_ANSWERED : answer.trim();
    }

    private static void appendAnswer(StringBuilder markdown, String question, String answer) {
        markdown.append("| ").append(question).append("| ").append(shownAnswer(answer)).append("|\r\n");
    }

    private static void appendDetail(StringBuilder markdown, String question, String detail) {
        if (isBlank(detail)) {
            return;
        }
        markdown.append("| ").append(question).append("| ").append(shownDetail(detail)).append("|\r\n");
    }

    private static String shownAnswer(String answer) {
        return isBlank(answer) ? NOT_SUGGESTED : answer.trim();
    }

    private static String shownDetail(String detail) {
        String cleaned = detail.replace("|", "/").replaceAll("\\s+", " ").trim();
        if (cleaned.length() > DETAIL_LIMIT) {
            return cleaned.substring(0, DETAIL_LIMIT - 3) + "...";
        }
        return cleaned;
    }

    private static String firstPresent(String first, String second) {
        return isBlank(first) ? second : first;
    }
}
