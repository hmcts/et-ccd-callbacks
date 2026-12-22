package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import org.junit.jupiter.api.Test;
import uk.gov.hmcts.et.common.model.ccd.Address;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.types.Et3VettingType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageReport.Item;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.HEARING_STATUS_LISTED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.MSL_HEARING_FORMAT_VIDEO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

class Et3ProcessingSuggestionsTest {

    @Test
    void suggestsInTimeContestAndAnIssueNote() {
        CaseData caseData = new CaseData();
        caseData.setClaimServedDate("2026-01-01");
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Northbridge Stores Ltd");
        respondent.setResponseReceived(YES);
        respondent.setResponseReceivedDate("2026-01-20");
        respondent.setEt3ResponseRespondentContestClaim(YES);
        respondent.setEt3ResponseContestClaimDetails("The dismissal was for conduct.");
        Et3CoverageReport report = new Et3CoverageReport();
        Item missing = new Item();
        missing.setLabel("missing");
        report.setItems(List.of(missing));

        Et3ProcessingAssessment assessment = Et3ProcessingSuggestions.assess(caseData, respondent, report);

        assertThat(assessment.getRespondentName()).isEqualTo("Northbridge Stores Ltd");
        assertThat(assessment.getSuggestions().getEt3IsThereAnEt3Response()).isEqualTo(YES);
        assertThat(assessment.getSuggestions().getEt3ResponseInTime()).isEqualTo(YES);
        assertThat(assessment.getSuggestions().getEt3ContestClaim()).isEqualTo(YES);
        assertThat(assessment.getSuggestions().getEt3ContestClaimGiveDetails())
                .isEqualTo("The dismissal was for conduct.");
        assertThat(assessment.getIssueNote()).contains("caseworker's attention");
    }

    @Test
    void leavesAnAnswerTheCaseworkerAlreadyGave() {
        CaseData caseData = new CaseData();
        caseData.setEt3ContestClaim(NO);
        caseData.setClaimServedDate("2026-01-01");
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Northbridge Stores Ltd");
        respondent.setResponseReceivedDate("2026-03-01");
        respondent.setEt3ResponseRespondentContestClaim(YES);
        Et3ProcessingAssessment assessment = Et3ProcessingSuggestions.assess(caseData, respondent, null);

        Et3ProcessingSuggestions.applyIfBlank(caseData, assessment);

        assertThat(caseData.getEt3ContestClaim()).isEqualTo(NO);
        assertThat(caseData.getEt3ResponseInTime()).isEqualTo(NO);
    }

    @Test
    void readsWhetherTheEt3ResponseWasReceived() {
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Northbridge Stores Ltd");
        respondent.setResponseReceived(NO);

        Et3VettingType suggestions = Et3ProcessingSuggestions.assess(new CaseData(), respondent, null).getSuggestions();

        assertThat(suggestions.getEt3IsThereAnEt3Response()).isEqualTo(NO);
    }

    @Test
    void keepsTheFullContestDetails() {
        String details = "The respondent denies the claim. ".repeat(20);
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Northbridge Stores Ltd");
        respondent.setResponseReceived(YES);
        respondent.setEt3ResponseContestClaimDetails(details);

        Et3VettingType suggestions = Et3ProcessingSuggestions.assess(new CaseData(), respondent, null).getSuggestions();

        assertThat(suggestions.getEt3ContestClaimGiveDetails()).isEqualTo(details.trim());
    }

    @Test
    void suggestsNameAddressAndThatTheCaseIsNotListed() {
        CaseData caseData = new CaseData();
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("O'Brien Stores Ltd.");
        respondent.setResponseRespondentName("o’brien stores ltd");
        respondent.setRespondentAddress(address("32 Bridge Road", null, "Erith", "DA8 2DE"));
        respondent.setResponseRespondentAddress(address("32 Bridge Road", "", "Erith", "DA82DE"));

        Et3VettingType suggestions = Et3ProcessingSuggestions.assess(caseData, respondent, null).getSuggestions();

        assertThat(suggestions.getEt3DoWeHaveRespondentsName()).isEqualTo(YES);
        assertThat(suggestions.getEt3DoesRespondentsNameMatch()).isEqualTo(YES);
        assertThat(suggestions.getEt3DoWeHaveRespondentsAddress()).isEqualTo(YES);
        assertThat(suggestions.getEt3DoesRespondentsAddressMatch()).isEqualTo(YES);
        assertThat(suggestions.getEt3IsCaseListedForHearing()).isEqualTo(NO);
        assertThat(suggestions.getEt3IsThisLocationCorrect()).isNull();
        assertThat(suggestions.getEt3Rule26()).isNull();
    }

    @Test
    void suggestsNoWhenTheNameOrAddressDiffers() {
        CaseData caseData = new CaseData();
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Northbridge Stores Ltd");
        respondent.setResponseRespondentName("Northbridge Stores Limited");
        respondent.setRespondentAddress(address("32 Bridge Road", null, "Erith", "DA8 2DE"));
        respondent.setResponseRespondentAddress(address("34 Bridge Road", null, "Erith", "DA8 2DE"));

        Et3VettingType suggestions = Et3ProcessingSuggestions.assess(caseData, respondent, null).getSuggestions();

        assertThat(suggestions.getEt3DoesRespondentsNameMatch()).isEqualTo(NO);
        assertThat(suggestions.getEt3DoesRespondentsAddressMatch()).isEqualTo(NO);
    }

    @Test
    void leavesTheMatchBlankWhenTheEt3ResponseHasNoNameOrAddress() {
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Northbridge Stores Ltd");
        respondent.setRespondentAddress(address("32 Bridge Road", null, "Erith", "DA8 2DE"));

        Et3VettingType suggestions = Et3ProcessingSuggestions.assess(new CaseData(), respondent, null).getSuggestions();

        assertThat(suggestions.getEt3DoWeHaveRespondentsName()).isEqualTo(NO);
        assertThat(suggestions.getEt3DoWeHaveRespondentsAddress()).isEqualTo(NO);
        assertThat(suggestions.getEt3DoesRespondentsNameMatch()).isNull();
        assertThat(suggestions.getEt3DoesRespondentsAddressMatch()).isNull();
    }

    @Test
    void suggestsTheCaseIsListedWhenAHearingIsListed() {
        CaseData caseData = CaseDataBuilder.builder()
                .withHearing("1", "test", "Judy", List.of(MSL_HEARING_FORMAT_VIDEO), "2", "Days", "Sit Alone")
                .withHearingSession(0, "2021-12-25T00:00:00.000", HEARING_STATUS_LISTED, false)
                .build();
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Northbridge Stores Ltd");

        Et3VettingType suggestions = Et3ProcessingSuggestions.assess(caseData, respondent, null).getSuggestions();

        assertThat(suggestions.getEt3IsCaseListedForHearing()).isEqualTo(YES);
    }

    @Test
    void markdownShowsTheSuggestedAnswersAndLeavesOfficeAndRule27ToTheCaseworker() {
        CaseData caseData = new CaseData();
        caseData.setClaimServedDate("2026-01-01");
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Northbridge Stores Ltd");
        respondent.setResponseReceived(YES);
        respondent.setResponseReceivedDate("2026-01-20");
        respondent.setResponseRespondentName("Northbridge Stores Ltd");
        respondent.setEt3ResponseRespondentContestClaim(YES);
        respondent.setEt3ResponseContestClaimDetails("The dismissal was for | conduct.");
        Et3ProcessingAssessment assessment = Et3ProcessingSuggestions.assess(caseData, respondent, null);

        caseData.setEt3IsThisLocationCorrect("Yes");
        caseData.setEt3Rule26(NO);
        caseData.setEt3ProcessingDecision("Request more information");
        caseData.setEt3ProcessingDecisionNote("Ask the respondent representative for the missing dates.");

        String markdown = Et3ProcessingSuggestions.markdown(assessment, caseData);

        assertThat(markdown).contains("| <h2>ET3 processing</h2>| |");
        assertThat(markdown).contains("| Is there an ET3 response?| Yes|");
        assertThat(markdown).contains("| Did we receive the ET3 response in time?| Yes|");
        assertThat(markdown).contains("| Does the respondent's name match?| Yes|");
        assertThat(markdown).contains("| Contest claim details| The dismissal was for / conduct.|");
        assertThat(markdown).contains("| Is this location correct?| Yes|");
        assertThat(markdown).contains("Rule 27)| No|");
        assertThat(markdown).contains("| What is the decision on this ET3 response?| Request more information|");
        assertThat(markdown).contains("| Decision note| Ask the respondent representative for the missing dates.|");
        assertThat(markdown).contains("| Does the respondent's address match?| Not suggested|");
    }

    @Test
    void markdownShowsTheAsIsQuestionsAsNotYetAnswered() {
        String markdown = Et3ProcessingSuggestions.markdown(null, new CaseData());

        assertThat(markdown).contains("| Is this location correct?| Not yet answered|");
        assertThat(markdown).contains("Rule 27)| Not yet answered|");
        assertThat(markdown).contains("| What is the decision on this ET3 response?| Not yet answered|");
    }

    @Test
    void markdownSaysWhenTheAssessmentIsMissing() {
        assertThat(Et3ProcessingSuggestions.markdown(null, null))
                .contains("The ET3 processing check is not available. Review the ET3 yourself.");
    }

    @Test
    void leavesANameMatchTheCaseworkerAlreadyGave() {
        CaseData caseData = new CaseData();
        caseData.setEt3DoesRespondentsNameMatch(NO);
        RespondentSumType respondent = new RespondentSumType();
        respondent.setRespondentName("Northbridge Stores Ltd");
        respondent.setResponseRespondentName("Northbridge Stores Ltd");
        Et3ProcessingAssessment assessment = Et3ProcessingSuggestions.assess(caseData, respondent, null);

        Et3ProcessingSuggestions.applyIfBlank(caseData, assessment);

        assertThat(caseData.getEt3DoesRespondentsNameMatch()).isEqualTo(NO);
        assertThat(caseData.getEt3DoWeHaveRespondentsName()).isEqualTo(YES);
    }

    private static Address address(String line1, String line2, String town, String postcode) {
        Address address = new Address();
        address.setAddressLine1(line1);
        address.setAddressLine2(line2);
        address.setPostTown(town);
        address.setPostCode(postcode);
        return address;
    }
}
