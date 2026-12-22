package uk.gov.hmcts.ethos.replacement.docmosis.helpers;

import org.apache.tika.utils.StringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.hmcts.ecm.common.constants.PdfMapperConstants.YES;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CCD_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_EXPECTED_ROLE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_SHOULD_CHECK_ACCESS;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CLAIMANT_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CREATOR;

class NotificationHelperTest {
    private CaseData caseData;
    private CaseDetails caseDetails;

    private static final String PERSONALISATION_KEY_ETHOS_CASE_REFERENCE = "caseNumber";
    private static final String PERSONALISATION_KEY_EMAIL_ADDRESS = "emailAddress";
    private static final String PERSONALISATION_KEY_NAME = "name";

    private static final String ETHOS_CASE_REFERENCE = "12345/6789";
    private static final String EMAIL_CLAIMANT_UNREPRESENTED = "claimant@unrepresented.com";
    private static final String EMAIL_CLAIMANT_REPRESENTED = "claimant@represented.com";
    private static final String CLAIMANT_REPRESENTATIVE_NAME = "Claimant Representative";
    private static final String CLAIMANT_FIRST_NAME = "Claimant";
    private static final String CLAIMANT_LAST_NAME = "LastName";
    private static final String CLAIMANT_TITLE = "Mr";
    private static final String RESPONDENT_UNREPRESENTED_NAME = "Respondent Unrepresented";
    private static final String RESPONDENT_REPRESENTATIVE_FIRST_NAME = "Respondent Representative";
    private static final String RESPONDENT_REPRESENTATIVE_LAST_NAME = "Respondent Representative LastName";
    private static final String RESPONDENT_REPRESENTATIVE_EMAIL = "res@rep.com";
    private static final String RESPONDENT_UNREPRESENTED_EMAIL = "respondent@unrepresented.com";
    private static final String RESPONDENT_NAME = "R LastName";
    private static final String CASE_ID = "1234567890123456";

    @BeforeEach
    void setUp() {
        caseDetails = CaseDataBuilder.builder()
            .withEthosCaseReference(ETHOS_CASE_REFERENCE)
            .withClaimantType(EMAIL_CLAIMANT_UNREPRESENTED)
            .withRepresentativeClaimantType(CLAIMANT_REPRESENTATIVE_NAME, EMAIL_CLAIMANT_REPRESENTED)
            .withClaimantIndType(CLAIMANT_FIRST_NAME, CLAIMANT_LAST_NAME, CLAIMANT_TITLE, CLAIMANT_TITLE)
            .withClaimant(CLAIMANT_FIRST_NAME + StringUtils.SPACE + CLAIMANT_LAST_NAME)
            .withRespondentWithAddress(RESPONDENT_UNREPRESENTED_NAME,
                "32 Sweet Street", "14 House", null,
                "Manchester", "M11 4ED", "United Kingdom",
                null, RESPONDENT_UNREPRESENTED_EMAIL)
            .withRespondentWithAddress(RESPONDENT_REPRESENTATIVE_FIRST_NAME,
                "32 Sweet Street", "14 House", null,
                "Manchester", "M11 4ED", "United Kingdom",
                null)
            .withRespondentRepresentative(RESPONDENT_REPRESENTATIVE_FIRST_NAME, RESPONDENT_REPRESENTATIVE_LAST_NAME,
                    RESPONDENT_REPRESENTATIVE_EMAIL).buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);
        caseData = caseDetails.getCaseData();
        caseData.setClaimant(CLAIMANT_FIRST_NAME + StringUtils.SPACE + CLAIMANT_LAST_NAME);
    }

    @Test
    void getParties_withRepresentedClaimant_shouldReturnClaimantRep() {
        String actual = NotificationHelper.getParties(caseData);
        assertThat(actual).isEqualTo(CLAIMANT_REPRESENTATIVE_NAME + "," + StringUtils.SPACE
                + RESPONDENT_UNREPRESENTED_NAME + "," + StringUtils.SPACE + RESPONDENT_REPRESENTATIVE_LAST_NAME);
    }

    @Test
    void getParties_withUnrepresentedClaimant_shouldReturnClaimant() {
        caseData.setRepresentativeClaimantType(null);
        String actual = NotificationHelper.getParties(caseData);

        assertThat(actual).isEqualTo(CLAIMANT_FIRST_NAME + StringUtils.SPACE + CLAIMANT_LAST_NAME + ","
                + StringUtils.SPACE + RESPONDENT_UNREPRESENTED_NAME + "," + StringUtils.SPACE
                + RESPONDENT_REPRESENTATIVE_LAST_NAME);
    }

    @Test
    void buildMapForClaimant_withRepresentedClaimant_shouldReturnClaimantRepDetails() {
        Map<String, String> actual = NotificationHelper.buildMapForClaimantRepresentative(caseDetails);

        assertThat(actual).containsEntry(PERSONALISATION_KEY_EMAIL_ADDRESS, EMAIL_CLAIMANT_REPRESENTED)
                .containsEntry(PERSONALISATION_KEY_NAME, CLAIMANT_REPRESENTATIVE_NAME)
                .containsEntry(PERSONALISATION_KEY_ETHOS_CASE_REFERENCE, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, caseDetails.getCaseId())
                .containsEntry(PERSONALISATION_KEY_CCD_ID, caseDetails.getCaseId());
    }

    @Test
    void buildMapForClaimant_withRepresentedClaimantWithNoEmail_shouldReturnClaimantRepDetails() {
        caseData.getRepresentativeClaimantType().setRepresentativeEmailAddress(null);
        Map<String, String> actual = NotificationHelper.buildMapForClaimantRepresentative(caseDetails);

        assertThat(actual).containsEntry(PERSONALISATION_KEY_EMAIL_ADDRESS, StringUtils.EMPTY)
                .containsEntry(PERSONALISATION_KEY_NAME, CLAIMANT_REPRESENTATIVE_NAME)
                .containsEntry(PERSONALISATION_KEY_ETHOS_CASE_REFERENCE, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, caseDetails.getCaseId())
                .containsEntry(PERSONALISATION_KEY_CCD_ID, caseDetails.getCaseId());
    }

    @Test
    void buildMapForClaimant_withUnrepresentedClaimant_shouldReturnClaimantDetails() {
        caseData.setRepresentativeClaimantType(null);
        Map<String, String> actual = NotificationHelper.buildMapForClaimant(caseDetails);

        assertThat(actual).containsEntry(PERSONALISATION_KEY_EMAIL_ADDRESS, EMAIL_CLAIMANT_UNREPRESENTED)
                .containsEntry(PERSONALISATION_KEY_NAME, CLAIMANT_FIRST_NAME + StringUtils.SPACE + CLAIMANT_LAST_NAME)
                .containsEntry(PERSONALISATION_KEY_ETHOS_CASE_REFERENCE, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES)
                .containsEntry(PERSONALISATION_KEY_EXPECTED_ROLE,
                        PERSONALISATION_ROLE_CREATOR + "," + PERSONALISATION_ROLE_CLAIMANT_SOLICITOR);
    }

    @Test
    void buildMapForRespondent_withUnrepresentedRespondent_shouldReturnNull() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType unrepresentedRespondent = respondents.getFirst().getValue();
        Map<String, String> actual = NotificationHelper.buildMapForRespondent(caseDetails, unrepresentedRespondent);

        assertThat(actual).containsEntry(PERSONALISATION_KEY_EMAIL_ADDRESS, StringUtils.EMPTY)
                .containsEntry(PERSONALISATION_KEY_NAME, RESPONDENT_UNREPRESENTED_NAME)
                .containsEntry(PERSONALISATION_KEY_ETHOS_CASE_REFERENCE, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID);
    }

    @Test
    void buildMapForRespondent_withRespondentRepresentative_shouldReturnRepresentativeDetails() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType representedRespondent = respondents.get(1).getValue();
        Map<String, String> actual = NotificationHelper.buildMapForRespondent(caseDetails, representedRespondent);

        assertThat(actual).containsEntry(PERSONALISATION_KEY_EMAIL_ADDRESS, RESPONDENT_REPRESENTATIVE_EMAIL)
                .containsEntry(PERSONALISATION_KEY_NAME, RESPONDENT_NAME)
                .containsEntry(PERSONALISATION_KEY_ETHOS_CASE_REFERENCE, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID);
    }

    @Test
    void buildMapForRespondent_withRespondentRepresentativeWithNoEmail_shouldReturnRepresentativeDetails() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType representedRespondent = respondents.get(1).getValue();
        caseData.getRepCollection().getFirst().getValue().setRepresentativeEmailAddress(null);
        Map<String, String> actual = NotificationHelper.buildMapForRespondent(caseDetails, representedRespondent);

        assertThat(actual).containsEntry(PERSONALISATION_KEY_EMAIL_ADDRESS, StringUtils.EMPTY)
                .containsEntry(PERSONALISATION_KEY_NAME, RESPONDENT_NAME)
                .containsEntry(PERSONALISATION_KEY_ETHOS_CASE_REFERENCE, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID);
    }

    @Test
    void buildMapForRespondent_withUnrepresentedRespondentWithNoEmail_shouldReturnRepresentativeDetails() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType unrepresentedRespondent = respondents.getFirst().getValue();
        unrepresentedRespondent.setRespondentEmail(null);
        Map<String, String> actual = NotificationHelper.buildMapForRespondent(caseDetails, unrepresentedRespondent);

        assertThat(actual).containsEntry(PERSONALISATION_KEY_EMAIL_ADDRESS, StringUtils.EMPTY)
                .containsEntry(PERSONALISATION_KEY_NAME, RESPONDENT_UNREPRESENTED_NAME)
                .containsEntry(PERSONALISATION_KEY_ETHOS_CASE_REFERENCE, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID);
    }

    @Test
    void shouldGetRespondentEmailAddressWhenUnrepresented() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType unrepresentedRespondent = respondents.getFirst().getValue();
        String result = NotificationHelper.getEmailAddressForUnrepresentedRespondent(caseData, unrepresentedRespondent);

        assertThat(result).isEqualTo(RESPONDENT_UNREPRESENTED_EMAIL);
    }

    @Test
    void shouldReturnNullWhenRepresented() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType representedRespondent = respondents.getFirst().getValue();
        representedRespondent.setRespondentName(RESPONDENT_REPRESENTATIVE_FIRST_NAME);
        String result = NotificationHelper.getEmailAddressForUnrepresentedRespondent(caseData, representedRespondent);

        assertThat(result).isNull();
    }
}
