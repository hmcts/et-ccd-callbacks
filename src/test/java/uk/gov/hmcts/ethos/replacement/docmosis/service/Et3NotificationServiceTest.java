package uk.gov.hmcts.ethos.replacement.docmosis.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.types.Organisation;
import uk.gov.hmcts.ethos.replacement.docmosis.test.utils.LoggerTestUtils;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.EmailUtils;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
class Et3NotificationServiceTest {
    private Et3NotificationService et3NotificationService;
    private EmailService emailService;
    private CaseData caseData;
    private CaseDetails caseDetails;

    private static final String RESPONDENT_UNREPRESENTED_EMAIL_ADDRESS = "respondent@unrepresented.com";
    private static final String RESPONDENT_REPRESENTATIVE_EMAIL_ADDRESS = "res@rep.com";
    private static final String CLAIMANT_REPRESENTED_EMAIL_ADDRESS = "claimant@represented.com";
    private static final String CLAIMANT_UNREPRESENTED_EMAIL_ADDRESS = "claimant@unrepresented.com";

    private static final String PERSONALISATION_KEY_LINK_TO_EXUI = "linkToExUI";
    private static final String PERSONALISATION_VALUE_LINK_TO_EXUI = "exuiUrl1234567890123456";
    private static final String PERSONALISATION_KEY_LINK_TO_CITIZEN_HUB = "linkToCitizenHub";
    private static final String PERSONALISATION_VALUE_LINK_TO_CITIZEN_HUB = "citizenUrl1234567890123456";
    private static final String PERSONALISATION_KEY_CCD_ID = "ccdId";
    private static final String PERSONALISATION_KEY_CASE_ID = "caseId";
    private static final String CCD_ID = "1234567890123456";

    @Captor
    ArgumentCaptor<Map<String, Object>> personalisation;

    @BeforeEach
    void setUp() {
        emailService = spy(new EmailUtils());
        et3NotificationService = new Et3NotificationService(emailService);

        caseDetails = CaseDataBuilder.builder()
            .withEthosCaseReference("12345/6789")
            .withClaimantType("claimant@unrepresented.com")
            .withRepresentativeClaimantType("Claimant Rep", "claimant@represented.com")
            .withClaimantIndType("Claimant", "LastName", "Mr", "Mr")
            .withRespondentWithAddress("Respondent Unrepresented",
                "32 Sweet Street", "14 House", null,
                "Manchester", "M11 4ED", "United Kingdom",
                null, "respondent@unrepresented.com")
            .withRespondentWithAddress("Respondent Represented",
                "32 Sweet Street", "14 House", null,
                "Manchester", "M11 4ED", "United Kingdom",
                null)
            .withRespondentRepresentative("Respondent Represented", "Rep LastName", "res@rep.com")
            .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);

        caseDetails.setCaseId(CCD_ID);
        caseData = caseDetails.getCaseData();
        caseData.setClaimant("Claimant LastName");
    }

    @Test
    void sendNotifications_shouldSendNotifications() {
        et3NotificationService.sendNotifications(caseDetails);

        // Should not send email to unrepresented respondent
        verify(emailService, times(LoggerTestUtils.INTEGER_ZERO)).sendEmail(any(),
                eq(RESPONDENT_UNREPRESENTED_EMAIL_ADDRESS), any());
        // Should send email to represented respondent
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(any(),
                eq(RESPONDENT_REPRESENTATIVE_EMAIL_ADDRESS), personalisation.capture());
        assertThat(personalisation.getValue()).containsEntry(PERSONALISATION_KEY_LINK_TO_EXUI,
                PERSONALISATION_VALUE_LINK_TO_EXUI);
        assertThat(personalisation.getValue()).containsEntry(PERSONALISATION_KEY_CCD_ID, CCD_ID);
        assertThat(personalisation.getValue()).containsEntry(PERSONALISATION_KEY_CASE_ID, CCD_ID);
    }

    @Test
    void et3NotificationService_shouldSendNotificationsToClaimantRep() {
        Organisation organisation = Organisation.builder().organisationID("Claimant Rep").build();
        caseDetails.getCaseData().setCaseSource("MyHMCTS");
        caseDetails.getCaseData().setClaimantRepresentedQuestion(YES);
        caseDetails.getCaseData().getRepresentativeClaimantType().setMyHmctsOrganisation(organisation);
        et3NotificationService.sendNotifications(caseDetails);
        verify(emailService, times(1)).sendEmail(any(), eq(CLAIMANT_REPRESENTED_EMAIL_ADDRESS),
                personalisation.capture());
        assertThat(personalisation.getValue()).containsEntry(PERSONALISATION_KEY_LINK_TO_EXUI,
                PERSONALISATION_VALUE_LINK_TO_EXUI);
        assertThat(personalisation.getValue()).containsEntry(PERSONALISATION_KEY_CCD_ID, CCD_ID);
        assertThat(personalisation.getValue()).containsEntry(PERSONALISATION_KEY_CASE_ID, CCD_ID);
    }

    @Test
    void et3NotificationService_shouldSendNotificationsToClaimant() {
        caseDetails.getCaseData().setEt1OnlineSubmission(YES);
        et3NotificationService.sendNotifications(caseDetails);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(any(),
                eq(CLAIMANT_UNREPRESENTED_EMAIL_ADDRESS), personalisation.capture());
        assertThat(personalisation.getValue()).containsEntry(PERSONALISATION_KEY_LINK_TO_CITIZEN_HUB,
                PERSONALISATION_VALUE_LINK_TO_CITIZEN_HUB);
        assertThat(personalisation.getValue()).containsEntry(PERSONALISATION_KEY_CCD_ID, CCD_ID);
        assertThat(personalisation.getValue()).containsEntry(PERSONALISATION_KEY_CASE_ID, CCD_ID);
    }

    @Test
    void sendNotifications_shouldHandleMissingEmails() {
        caseData.getRepresentativeClaimantType().setRepresentativeEmailAddress(null);
        caseData.getRepCollection().getFirst().getValue().setRepresentativeEmailAddress(null);
        caseData.getRespondentCollection().getFirst().getValue().setRespondentEmail(null);
        et3NotificationService.sendNotifications(caseDetails);
        verify(emailService, times(LoggerTestUtils.INTEGER_ZERO)).sendEmail(any(), any(), any());
    }
}