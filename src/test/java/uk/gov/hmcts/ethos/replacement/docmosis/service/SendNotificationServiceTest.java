package uk.gov.hmcts.ethos.replacement.docmosis.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;
import uk.gov.hmcts.ecm.common.exceptions.DocumentManagementException;
import uk.gov.hmcts.ecm.common.idam.models.UserDetails;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.CaseUserAssignment;
import uk.gov.hmcts.et.common.model.ccd.DocumentInfo;
import uk.gov.hmcts.et.common.model.ccd.items.BFActionTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.BFActionType;
import uk.gov.hmcts.et.common.model.ccd.types.ClaimantType;
import uk.gov.hmcts.et.common.model.ccd.types.Organisation;
import uk.gov.hmcts.et.common.model.ccd.types.RepresentedTypeC;
import uk.gov.hmcts.et.common.model.ccd.types.SendNotificationType;
import uk.gov.hmcts.et.common.model.ccd.types.citizenhub.HubLinksStatuses;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.ClaimantSolicitorRole;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.SolicitorRole;
import uk.gov.hmcts.ethos.replacement.docmosis.service.hearings.HearingSelectionService;
import uk.gov.hmcts.ethos.replacement.docmosis.test.utils.LoggerTestUtils;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.EmailUtils;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.BOTH_PARTIES;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_STARTED_YET;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_VIEWED_YET;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.RESPONDENT_ONLY;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SCOTLAND_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SEND_NOTIFICATION_RESPONSE_REQUIRED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.TRIBUNAL;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CCD_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_EXPECTED_ROLE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_SHOULD_CHECK_ACCESS;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CLAIMANT_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CREATOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_DEFENDANT;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.WELSH_LANGUAGE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.WELSH_LANGUAGE_PARAM;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.NotificationTestConstants.PERSONALISATION_ROLES_RESPONDENT_SOLICITOR_STRING_VALUE;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.SendNotificationService.CASE_MANAGEMENT_ORDERS_REQUESTS;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.SendNotificationService.EMPLOYER_CONTRACT_CLAIM;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.SendNotificationService.NOTICE_OF_EMPLOYER_CONTRACT_CLAIM;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.TornadoService.NOTIFICATION_SUMMARY_PDF;
import static uk.gov.hmcts.reform.et.syaapi.constants.ManageCaseRoleConstants.CASE_USER_ROLE_DEFENDANT;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(SpringExtension.class)
class SendNotificationServiceTest {

    @Mock
    private HearingSelectionService hearingSelectionService;
    @MockitoBean
    private FeatureToggleService featureToggleService;
    @MockitoBean
    private CaseAccessService caseAccessService;
    @MockitoBean
    private AdminUserService adminUserService;
    @Mock
    private TornadoService tornadoService;
    @MockitoBean
    private EmailNotificationService emailNotificationService;
    private CaseData caseData;
    private CaseDetails caseDetails;
    private SendNotificationService sendNotificationService;

    private EmailService emailService;

    @Captor
    ArgumentCaptor<Map<String, String>> personalisationCaptor;
    private static final String CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID =
            "claimantSendNotificationTemplateId";
    private static final String RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID =
            "respondentSendNotificationTemplateId";
    private static final String BUNDLES_SUBMITTED_NOTIFICATION_FOR_CLAIMANT_TEMPLATE_ID =
            "bundlesSubmittedNotificationForClaimantTemplateId";
    private static final String BUNDLES_SUBMITTED_NOTIFICATION_FOR_TRIBUNAL_TEMPLATE_ID =
            "bundlesSubmittedNotificationForTribunalTemplateId";
    private static final String BUNDLES_CLAIMANT_SUBMITTED_NOTIFICATION_FOR_RESPONDENT_TEMPLATE_ID =
            "bundlesClaimantSubmittedNotificationForRespondentTemplateId";
    private static final String BUNDLES_CLAIMANT_SUBMITTED_NOTIFICATION_FOR_TRIBUNAL_TEMPLATE_ID =
            "bundlesClaimantSubmittedNotificationForTribunalTemplateId";
    private static final String ERROR_MSG_PARTY_TO_NOTIFY_MUST_INCLUDE_SELECTED =
        "Select the party or parties to notify must include the party or parties who must respond";

    private static final String CLAIMANT = "claimant";
    private static final String CLAIMANT_ONLY = "Claimant only";
    private static final String CLAIMANT_EMAIL = "claimant@email.com";
    private static final String CLAIMANT_REPRESENTATIVE_1_EMAIL = "claimantRep@email.com";
    private static final String CLAIMANT_REPRESENTATIVE_2_EMAIL = "claimant.rep@example.com";
    private static final String RESPONDENT = "respondent";
    private static final String RESPONDENT_EMAIL = "respondent@email.com";
    private static final String RESPONDENT_REPRESENTATIVE_EMAIL = "respondentRep@email.com";
    private static final String SHARED_REPRESENTATIVE_1_EMAIL = "shared1@example.com";
    private static final String SHARED_REPRESENTATIVE_2_EMAIL = "shared2@example.com";
    private static final String PORTAL_EMAIL = "portal@email.com";
    private static final String REPRESENTATIVE_EMAIL = "rep@example.com";
    private static final String TRIBUNAL_EMAIL = "tribunal_hmcts@email.com";
    private static final String DUMMY_ADMIN_USER_TOKEN = "DUMMY_ADMIN_USER_TOKEN";
    private static final String ORGANISATION_ID = "orgId";
    private static final String CASE_ID = "1234567890123456";
    private static final String DEFENDANT_USER_ID = "defendant-user-id";
    private static final String ETHOS_CASE_REFERENCE = "6000001/2026";
    private static final String EXUI_URL = "exuiUrl";
    private static final String CITIZEN_URL = "citizenUrl";
    private static final String PERSONALISATION_KEY_EXUI_HEARING_DOCUMENT_LINK = "exuiHearingDocumentsLink";
    private static final String PERSONALISATION_KEY_RESPONDENT_NAMES = "respondentNames";
    private static final String CASE_DETAILS_URL = "http://localhost:3455/cases/case-details/";
    private static final String TITLE = "title";
    private static final String PERSONALISATION_KEY_ENVIRONMENT_URL = "environmentUrl";
    private static final String PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE = "sendNotificationTitle";
    private static final String PERSONALISATION_KEY_CASE_NUMBER = "caseNumber";
    private static final String PERSONALISATION_KEY_HEARING_DATE = "hearingDate";
    private static final String HEARING_DATE = "2020-01-02";
    private static final String SEND_NOTIFICATION_SUBJECT = "Employer Contract Claim";
    private static final String SOME_USER_ID = "someUserId";
    private static final String OTHER_SUBJECT = "OTHER_SUBJECT";
    private static final String DASH_NOTIFICATIONS = "#Notifications";
    private static final String MY_HMCTS = "MyHMCTS";
    private static final String HEARING_DOCUMENTS = "#Hearing%20Documents";
    private static final String USER_TOKEN = "userToken";

    @BeforeEach
     void setUp() {
        emailService = spy(new EmailUtils());
        sendNotificationService = new SendNotificationService(hearingSelectionService,
                emailService, featureToggleService, caseAccessService, tornadoService, emailNotificationService);
        ReflectionTestUtils.setField(sendNotificationService,
                RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID,
                "respondentSendNotificationTemplateId");
        ReflectionTestUtils.setField(sendNotificationService,
                CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID,
                "claimantSendNotificationTemplateId");
        ReflectionTestUtils.setField(sendNotificationService,
                BUNDLES_SUBMITTED_NOTIFICATION_FOR_CLAIMANT_TEMPLATE_ID,
                "bundlesSubmittedNotificationForClaimantTemplateId");
        ReflectionTestUtils.setField(sendNotificationService,
                BUNDLES_SUBMITTED_NOTIFICATION_FOR_TRIBUNAL_TEMPLATE_ID,
                "bundlesSubmittedNotificationForTribunalTemplateId");
        ReflectionTestUtils.setField(sendNotificationService,
                BUNDLES_CLAIMANT_SUBMITTED_NOTIFICATION_FOR_RESPONDENT_TEMPLATE_ID,
                "bundlesClaimantSubmittedNotificationForRespondentTemplateId");
        ReflectionTestUtils.setField(sendNotificationService,
                BUNDLES_CLAIMANT_SUBMITTED_NOTIFICATION_FOR_TRIBUNAL_TEMPLATE_ID,
                "bundlesClaimantSubmittedNotificationForTribunalTemplateId");

        caseDetails = CaseDataBuilder.builder().withEthosCaseReference(ETHOS_CASE_REFERENCE)
                .withClaimantType(CLAIMANT_EMAIL)
                .withRespondent("Name", YES, HEARING_DATE, RESPONDENT_EMAIL, false)
                .withRespondentRepresentative("Name", "Sally", RESPONDENT_REPRESENTATIVE_EMAIL)
                .withRepresentativeClaimantType("Mr Claimant Represent", CLAIMANT_REPRESENTATIVE_1_EMAIL)
                .buildAsCaseDetails(SCOTLAND_CASE_TYPE_ID);

        caseDetails.setCaseId(CASE_ID);

        caseData = caseDetails.getCaseData();
        caseData.setClaimant(CLAIMANT);
        caseData.setRespondent(RESPONDENT);
        caseData.setTargetHearingDate(HEARING_DATE);

        caseData.setSendNotificationTitle(TITLE);
        caseData.setSendNotificationLetter("no");
        caseData.setSendNotificationUploadDocument(new ArrayList<>());
        caseData.setSendNotificationSubject(List.of("Hearing", "Judgment"));
        caseData.setSendNotificationAdditionalInfo("info");
        caseData.setSendNotificationNotify("Both parties");
        caseData.setSendNotificationSelectHearing(null);
        caseData.setSendNotificationCaseManagement("");
        caseData.setSendNotificationResponseTribunal("no");
        caseData.setSendNotificationWhoCaseOrder("Judge");
        caseData.setSendNotificationSelectParties("Both parties");
        caseData.setSendNotificationFullName("John Doe");
        caseData.setSendNotificationFullName2("John Doe");
        caseData.setSendNotificationDecision("Other");
        caseData.setSendNotificationDetails("details");
        caseData.setSendNotificationRequestMadeBy("Judge");
        caseData.setNotificationSentFrom("60001");

        //ensures that the case is for system user
        caseDetails.getCaseData().setEt1OnlineSubmission(YES);
        caseDetails.getCaseData().setHubLinksStatuses(new HubLinksStatuses());
    }

    @Test
    void testCreateSendNotification() {

        sendNotificationService.createSendNotification(caseData);
        SendNotificationType sendNotificationType = caseData.getSendNotificationCollection().getFirst().getValue();

        assertEquals(TITLE, sendNotificationType.getSendNotificationTitle());
        assertEquals("no", sendNotificationType.getSendNotificationLetter());
        assertEquals(0, sendNotificationType.getSendNotificationUploadDocument().size());
        assertEquals("[Hearing, Judgment]", sendNotificationType.getSendNotificationSubject().toString());
        assertEquals("info", sendNotificationType.getSendNotificationAdditionalInfo());
        assertEquals("Both parties", sendNotificationType.getSendNotificationNotify());
        assertNull(sendNotificationType.getSendNotificationSelectHearing());
        assertEquals("", sendNotificationType.getSendNotificationCaseManagement());
        assertEquals("no", sendNotificationType.getSendNotificationResponseTribunal());
        assertEquals("Judge", sendNotificationType.getSendNotificationWhoCaseOrder());
        assertEquals("Both parties", sendNotificationType.getSendNotificationSelectParties());
        assertEquals("John Doe", sendNotificationType.getSendNotificationFullName());
        assertEquals("John Doe", sendNotificationType.getSendNotificationFullName2());
        assertEquals("Other", sendNotificationType.getSendNotificationDecision());
        assertEquals("details", sendNotificationType.getSendNotificationDetails());
        assertEquals("Judge", sendNotificationType.getSendNotificationRequestMadeBy());
        assertEquals(NOT_VIEWED_YET, sendNotificationType.getNotificationState());
        assertEquals(YES, sendNotificationType.getSendNotificationResponseTribunalTable());
        assertEquals("Hearing, Judgment", sendNotificationType.getSendNotificationSubjectString());
        assertEquals("0", sendNotificationType.getSendNotificationResponsesCount());
        assertEquals(TRIBUNAL, sendNotificationType.getSendNotificationSentBy());
        assertEquals("60001", sendNotificationType.getNotificationSentFrom());
    }

    @Test
    void testCreateSendNotificationWhenRespondentShouldBeNotified() {
        caseData.setSendNotificationSelectParties(RESPONDENT_ONLY);
        sendNotificationService.createSendNotification(caseData);
        SendNotificationType sendNotificationType = caseData.getSendNotificationCollection().getFirst().getValue();
        assertEquals(NOT_VIEWED_YET, sendNotificationType.getNotificationState());
    }

    @Test
    void testCreateSendNotificationWhenClaimantShouldBeNotified() {
        caseData.setSendNotificationSubject(List.of(CASE_MANAGEMENT_ORDERS_REQUESTS));
        caseData.setSendNotificationSelectParties(CLAIMANT_ONLY);
        caseData.setSendNotificationResponseTribunal(SEND_NOTIFICATION_RESPONSE_REQUIRED);
        sendNotificationService.createSendNotification(caseData);
        SendNotificationType sendNotificationType = caseData.getSendNotificationCollection().getFirst().getValue();
        assertEquals(NOT_STARTED_YET, sendNotificationType.getNotificationState());
    }

    @Test
    void testCreateSendNotificationWhenRespondentOnlyRequired() {
        caseData.setSendNotificationSubject(List.of(CASE_MANAGEMENT_ORDERS_REQUESTS));
        caseData.setSendNotificationSelectParties(RESPONDENT_ONLY);
        caseData.setSendNotificationResponseTribunal(SEND_NOTIFICATION_RESPONSE_REQUIRED);
        sendNotificationService.createSendNotification(caseData);
        SendNotificationType sendNotificationType = caseData.getSendNotificationCollection().getFirst().getValue();
        assertEquals(NOT_VIEWED_YET, sendNotificationType.getNotificationState());
    }

    @Test
    void testCreateSendNotificationWhenCmoAndNoResponseRequired() {
        caseData.setSendNotificationSubject(List.of(CASE_MANAGEMENT_ORDERS_REQUESTS));
        caseData.setSendNotificationSelectParties(RESPONDENT_ONLY);
        sendNotificationService.createSendNotification(caseData);
        SendNotificationType sendNotificationType = caseData.getSendNotificationCollection().getFirst().getValue();
        assertEquals(NOT_VIEWED_YET, sendNotificationType.getNotificationState());
    }

    @Test
    void testClearSendNotificationFields() {
        sendNotificationService.clearSendNotificationFields(caseData);

        assertNull(caseData.getSendNotificationTitle());
        assertNull(caseData.getSendNotificationLetter());
        assertNull(caseData.getSendNotificationUploadDocument());
        assertNull(caseData.getSendNotificationSubject());
        assertNull(caseData.getSendNotificationAdditionalInfo());
        assertNull(caseData.getSendNotificationNotify());
        assertNull(caseData.getSendNotificationSelectHearing());
        assertNull(caseData.getSendNotificationCaseManagement());
        assertNull(caseData.getSendNotificationResponseTribunal());
        assertNull(caseData.getSendNotificationWhoCaseOrder());
        assertNull(caseData.getSendNotificationSelectParties());
        assertNull(caseData.getSendNotificationFullName());
        assertNull(caseData.getSendNotificationFullName2());
        assertNull(caseData.getSendNotificationDecision());
        assertNull(caseData.getSendNotificationDetails());
        assertNull(caseData.getSendNotificationRequestMadeBy());
    }

    @Test
    void testPopulateHearingSelection() {
        sendNotificationService.populateHearingSelection(caseData);
        verify(hearingSelectionService, times(1)).getHearingSelectionSortedByDateTime(any());
    }

    @Test
    void sendNotifyEmails_bothParties() {
        caseData.setSendNotificationNotify(BOTH_PARTIES);
        CaseUserAssignment caseUserAssignment = new CaseUserAssignment();
        caseUserAssignment.setCaseId(CASE_ID);
        caseUserAssignment.setOrganisationId(ORGANISATION_ID);
        caseUserAssignment.setCaseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(caseUserAssignment));

        sendNotificationService.sendNotifyEmails(caseDetails);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(eq(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID), any(), personalisationCaptor.capture());
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID), any(), personalisationCaptor.capture());
        Map<String, String> persVal = personalisationCaptor.getValue();
        assertThat(persVal).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL, EXUI_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void sendNotifyEmails_noClaimantEmail_onlySendsRespondentEmail() {
        caseData.setSendNotificationNotify(BOTH_PARTIES);
        caseData.getClaimantType().setClaimantEmailAddress(null);
        CaseUserAssignment caseUserAssignment = new CaseUserAssignment();
        caseUserAssignment.setCaseId(CASE_ID);
        caseUserAssignment.setOrganisationId(ORGANISATION_ID);
        caseUserAssignment.setCaseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(caseUserAssignment));

        sendNotificationService.sendNotifyEmails(caseDetails);
        verify(emailService, times(1))
                .sendEmail(eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID), any(), personalisationCaptor.capture());
        Map<String, String> valueMe = personalisationCaptor.getValue();
        assertThat(valueMe).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL, EXUI_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void sendNotifyEmails_noRespondentEmail_onlySendsClaimantEmail() {
        caseData.setSendNotificationNotify(BOTH_PARTIES);
        caseData.getRespondentCollection().forEach(o -> o.getValue().setRespondentEmail(null));
        caseData.getRepCollection().forEach(o -> o.getValue().setRepresentativeEmailAddress(null));
        CaseUserAssignment caseUserAssignment = new CaseUserAssignment();
        caseUserAssignment.setCaseId(CASE_ID);
        caseUserAssignment.setOrganisationId(ORGANISATION_ID);
        caseUserAssignment.setCaseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(caseUserAssignment));
        sendNotificationService.sendNotifyEmails(caseDetails);
        Map<String, String> personalisation = Map.of(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE,
                PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE,
                PERSONALISATION_KEY_ENVIRONMENT_URL, CITIZEN_URL + CASE_ID,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_CREATOR + ","
                        + PERSONALISATION_ROLE_CLAIMANT_SOLICITOR);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID, CLAIMANT_EMAIL, personalisation);
    }

    @Test
    void sendNotifyEmails_EccToBothParties() {
        when(featureToggleService.isEccEnabled()).thenReturn(true);
        caseData.setSendNotificationSubject(List.of(SEND_NOTIFICATION_SUBJECT));
        caseData.setSendNotificationNotify(BOTH_PARTIES);
        CaseUserAssignment caseUserAssignment = new CaseUserAssignment();
        caseUserAssignment.setCaseId(CASE_ID);
        caseUserAssignment.setOrganisationId(ORGANISATION_ID);
        caseUserAssignment.setCaseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(caseUserAssignment));

        sendNotificationService.sendNotifyEmails(caseDetails);
        Map<String, String> claimantPersonalisation = Map.of(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE,
                PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE,
                PERSONALISATION_KEY_ENVIRONMENT_URL, CITIZEN_URL + CASE_ID,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_CREATOR + ","
                        + PERSONALISATION_ROLE_CLAIMANT_SOLICITOR);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID,
                CLAIMANT_EMAIL, claimantPersonalisation);
        Map<String, String> respondentPersonalisation = Map.of(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE,
                PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE,
                PERSONALISATION_KEY_ENVIRONMENT_URL, EXUI_URL + CASE_ID,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_DEFENDANT + ","
                        + PERSONALISATION_ROLES_RESPONDENT_SOLICITOR_STRING_VALUE);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID,
                RESPONDENT_REPRESENTATIVE_EMAIL, respondentPersonalisation);
    }

    @Test
    void sendNotifyEmails_EccDisabled() {
        when(featureToggleService.isEccEnabled()).thenReturn(false);
        caseData.setSendNotificationSubject(List.of(SEND_NOTIFICATION_SUBJECT));
        caseData.setSendNotificationNotify(BOTH_PARTIES);
        sendNotificationService.sendNotifyEmails(caseDetails);
        verify(emailService, times(LoggerTestUtils.INTEGER_ZERO))
                .sendEmail(eq(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID), any(), any());
        verify(emailService, times(LoggerTestUtils.INTEGER_ZERO))
                .sendEmail(eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID), any(), any());
    }

    @Test
    void sendNotifyEmails_claimantOnly() {
        caseData.setSendNotificationNotify(CLAIMANT_ONLY);
        CaseUserAssignment caseUserAssignment = new CaseUserAssignment();
        caseUserAssignment.setCaseId(CASE_ID);
        caseUserAssignment.setOrganisationId(ORGANISATION_ID);
        caseUserAssignment.setCaseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(caseUserAssignment));

        sendNotificationService.sendNotifyEmails(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(eq(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID),
                any(), personalisationCaptor.capture());
        Map<String, String> persVal = personalisationCaptor.getValue();
        assertThat(persVal).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL, CITIZEN_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void sendNotifyEmails_ClaimantNotRepresented() {
        caseData.setSendNotificationSubject(List.of(OTHER_SUBJECT));
        when(featureToggleService.isEccEnabled()).thenReturn(true);
        caseData.setSendNotificationNotify(CLAIMANT_ONLY);
        ClaimantType mockClaimantType = mock(ClaimantType.class);
        mockClaimantType.setClaimantEmailAddress(CLAIMANT_EMAIL);
        caseData.setClaimantType(mockClaimantType);
        when(caseData.getClaimantType().getClaimantEmailAddress()).thenReturn(CLAIMANT_EMAIL);

        CaseUserAssignment caseUserAssignment = mock(CaseUserAssignment.class);
        when(caseUserAssignment.getCaseRole()).thenReturn(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseUserAssignment.getUserId()).thenReturn(SOME_USER_ID);
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(new CaseUserAssignment()));

        sendNotificationService.sendNotifyEmails(caseDetails);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(eq(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(CLAIMANT_EMAIL),
                personalisationCaptor.capture());
        Map<String, String> persVal = personalisationCaptor.getValue();
        assertThat(persVal).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL, CITIZEN_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void sendNotifyEmails_ClaimantRepresented() {
        caseDetails.getCaseData().setSendNotificationSubject(List.of(OTHER_SUBJECT));
        when(featureToggleService.isEccEnabled()).thenReturn(true);
        caseDetails.getCaseData().setSendNotificationNotify(CLAIMANT_ONLY);
        caseDetails.getCaseData().setCaseSource(MY_HMCTS);
        caseDetails.getCaseData().setClaimantRepresentedQuestion(YES);
        RepresentedTypeC representedTypeC = new RepresentedTypeC();
        representedTypeC.setNameOfRepresentative("testRep");
        representedTypeC.setRepresentativeEmailAddress(REPRESENTATIVE_EMAIL);
        Organisation org = Organisation.builder().organisationID("myHmctsOrgId").organisationName("testOrg").build();
        representedTypeC.setMyHmctsOrganisation(org);
        caseDetails.getCaseData().setRepresentativeClaimantType(representedTypeC);
        when(emailService.getClaimantRepExuiCaseNotificationsLink(anyString()))
                .thenReturn(CASE_DETAILS_URL
                        + caseDetails.getCaseId() + DASH_NOTIFICATIONS);
        CaseUserAssignment mockAssignment = CaseUserAssignment
                .builder()
                .userId("claimantSolicitorUserId")
                .caseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel())
                .build();

        when(caseAccessService.getCaseUserAssignmentsById(anyString())).thenReturn(
                List.of(mockAssignment));

        UserDetails userDetails = mock(UserDetails.class);
        when(adminUserService.getAdminUserToken()).thenReturn(DUMMY_ADMIN_USER_TOKEN);
        when(adminUserService.getUserDetails(eq(DUMMY_ADMIN_USER_TOKEN), anyString())).thenReturn(userDetails);
        when(userDetails.getEmail()).thenReturn(REPRESENTATIVE_EMAIL);
        when(emailNotificationService.getCaseClaimantSolicitorEmails(List.of(mockAssignment)))
                .thenReturn(List.of(REPRESENTATIVE_EMAIL));

        personalisationCaptor.getAllValues().clear();
        sendNotificationService.sendNotifyEmails(caseDetails);
        Map<String, String> personalisation = Map.of(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE,
                PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE,
                PERSONALISATION_KEY_ENVIRONMENT_URL, CASE_DETAILS_URL + CASE_ID + DASH_NOTIFICATIONS,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_CLAIMANT_SOLICITOR);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID,
                REPRESENTATIVE_EMAIL, personalisation);
    }

    @Test
    void sendNotifyEmails_ClaimantRepresented_WithSharedList() {
        caseDetails.getCaseData().setSendNotificationSubject(List.of(OTHER_SUBJECT));
        when(featureToggleService.isEccEnabled()).thenReturn(true);
        caseDetails.getCaseData().setSendNotificationNotify(CLAIMANT_ONLY);
        caseDetails.getCaseData().setCaseSource(MY_HMCTS);
        caseDetails.getCaseData().setClaimantRepresentedQuestion(YES);
        RepresentedTypeC representedTypeC = new RepresentedTypeC();
        representedTypeC.setNameOfRepresentative("testRep");
        representedTypeC.setRepresentativeEmailAddress(REPRESENTATIVE_EMAIL);
        Organisation org = Organisation.builder().organisationID("myHmctsOrgId").organisationName("testOrg").build();
        representedTypeC.setMyHmctsOrganisation(org);
        caseDetails.getCaseData().setRepresentativeClaimantType(representedTypeC);
        when(emailService.getClaimantRepExuiCaseNotificationsLink(anyString()))
                .thenReturn("http://localhost:3455/cases/case-details/"
                        + caseDetails.getCaseId() + "#Notifications");

        CaseUserAssignment assignment1 = CaseUserAssignment.builder()
                .userId("claimantSolicitorUserId")
                .caseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel())
                .build();

        CaseUserAssignment assignment2 = CaseUserAssignment.builder()
                .userId("sharedListUserId")
                .caseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel())
                .build();

        CaseUserAssignment assignment3 = CaseUserAssignment.builder()
                .userId("sharedListUserId2")
                .caseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel())
                .build();

        List<CaseUserAssignment> assignments = List.of(assignment1, assignment2, assignment3);

        when(caseAccessService.getCaseUserAssignmentsById(anyString())).thenReturn(assignments);

        UserDetails userDetails = mock(UserDetails.class);
        when(adminUserService.getAdminUserToken()).thenReturn(DUMMY_ADMIN_USER_TOKEN);
        when(adminUserService.getUserDetails(eq(DUMMY_ADMIN_USER_TOKEN), anyString())).thenAnswer(invocation -> {
            String userId = invocation.getArgument(1);
            String email = switch (userId) {
                case "claimantSolicitorUserId" -> CLAIMANT_REPRESENTATIVE_2_EMAIL;
                case "sharedListUserId" -> SHARED_REPRESENTATIVE_1_EMAIL;
                case "sharedListUserId2" -> SHARED_REPRESENTATIVE_2_EMAIL;
                default -> "";
            };
            when(userDetails.getEmail()).thenReturn(email);
            return userDetails;
        });
        when(emailNotificationService.getCaseClaimantSolicitorEmails(assignments))
                .thenReturn(List.of(CLAIMANT_REPRESENTATIVE_2_EMAIL,
                        SHARED_REPRESENTATIVE_1_EMAIL,
                        SHARED_REPRESENTATIVE_2_EMAIL));

        personalisationCaptor.getAllValues().clear();
        sendNotificationService.sendNotifyEmails(caseDetails);
        Map<String, String> personalisation = Map.of(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE,
                PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE,
                PERSONALISATION_KEY_ENVIRONMENT_URL, CASE_DETAILS_URL + CASE_ID + DASH_NOTIFICATIONS,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_CLAIMANT_SOLICITOR);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID,
                CLAIMANT_REPRESENTATIVE_2_EMAIL, personalisation);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID,
                SHARED_REPRESENTATIVE_1_EMAIL, personalisation);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID,
                SHARED_REPRESENTATIVE_2_EMAIL, personalisation);
    }

    @Test
    void sendNotifyEmails_ClaimantRepresented_NoEmail() {
        caseDetails.getCaseData().setSendNotificationSubject(List.of(OTHER_SUBJECT));
        caseDetails.getCaseData().setSendNotificationNotify(CLAIMANT_ONLY);
        when(featureToggleService.isEccEnabled()).thenReturn(true);
        caseDetails.getCaseData().setCaseSource(MY_HMCTS);
        caseDetails.getCaseData().setClaimantRepresentedQuestion(YES);
        RepresentedTypeC representedTypeC = new RepresentedTypeC();
        representedTypeC.setNameOfRepresentative("testRep");
        representedTypeC.setRepresentativeEmailAddress(null);
        Organisation org = Organisation.builder().organisationID("myHmctsOrgId").organisationName("testOrg").build();
        representedTypeC.setMyHmctsOrganisation(org);
        caseDetails.getCaseData().setRepresentativeClaimantType(representedTypeC);

        sendNotificationService.sendNotifyEmails(caseDetails);
        verify(emailService, times(LoggerTestUtils.INTEGER_ZERO)).sendEmail(anyString(), anyString(), anyMap());
    }

    @Test
    void sendNotifyEmails_ClaimantNotRepresented_NonSystemUser() {
        caseDetails.getCaseData().setSendNotificationSubject(List.of(OTHER_SUBJECT));
        caseDetails.getCaseData().setSendNotificationNotify(CLAIMANT_ONLY);
        when(featureToggleService.isEccEnabled()).thenReturn(true);
        caseDetails.getCaseData().setCaseSource("ET1Online");
        caseDetails.getCaseData().setClaimantRepresentedQuestion(YES);
        caseDetails.getCaseData().setEt1OnlineSubmission(null);
        caseDetails.getCaseData().setHubLinksStatuses(null);
        caseDetails.getCaseData().setRepresentativeClaimantType(null);

        sendNotificationService.sendNotifyEmails(caseDetails);
        verify(emailService, times(LoggerTestUtils.INTEGER_ZERO)).sendEmail(anyString(), anyString(), anyMap());
    }

    @Test
    void sendNotifyEmails_respondentOnly() {
        caseData.setSendNotificationNotify(RESPONDENT_ONLY);
        CaseUserAssignment caseUserAssignment = new CaseUserAssignment();
        caseUserAssignment.setCaseId(CASE_ID);
        caseUserAssignment.setOrganisationId(ORGANISATION_ID);
        caseUserAssignment.setCaseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(caseUserAssignment));
        sendNotificationService.sendNotifyEmails(caseDetails);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID),
                any(), personalisationCaptor.capture());
        Map<String, String> persVal = personalisationCaptor.getValue();
        assertThat(persVal).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL, EXUI_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void sendNotifyEmails_respondentOnly_withSharedList() {
        caseData.setSendNotificationNotify(RESPONDENT_ONLY);
        caseData.setCcdID(CASE_ID);

        CaseUserAssignment assignment1 = CaseUserAssignment.builder()
                .userId("respondentSolicitorUserId")
                .caseRole(SolicitorRole.SOLICITORA.getCaseRoleLabel())
                .build();

        CaseUserAssignment assignment2 = CaseUserAssignment.builder()
                .userId("sharedListUserId")
                .caseRole(SolicitorRole.SOLICITORB.getCaseRoleLabel())
                .build();

        CaseUserAssignment assignment3 = CaseUserAssignment.builder()
                .userId("sharedListUserId2")
                .caseRole(SolicitorRole.SOLICITORC.getCaseRoleLabel())
                .build();

        List<CaseUserAssignment> assignments = List.of(assignment1, assignment2, assignment3);

        when(caseAccessService.getCaseUserAssignmentsById(anyString())).thenReturn(assignments);

        UserDetails userDetails = mock(UserDetails.class);
        when(adminUserService.getAdminUserToken()).thenReturn(DUMMY_ADMIN_USER_TOKEN);
        when(adminUserService.getUserDetails(eq(DUMMY_ADMIN_USER_TOKEN), anyString())).thenAnswer(invocation -> {
            String userId = invocation.getArgument(1);
            String email = switch (userId) {
                case "respondentSolicitorUserId" -> RESPONDENT_REPRESENTATIVE_EMAIL;
                case "sharedListUserId" -> SHARED_REPRESENTATIVE_1_EMAIL;
                case "sharedListUserId2" -> SHARED_REPRESENTATIVE_2_EMAIL;
                default -> "";
            };
            when(userDetails.getEmail()).thenReturn(email);
            return userDetails;
        });
        when(emailNotificationService.getRespondentSolicitorEmails(assignments))
                .thenReturn(Set.of(RESPONDENT_REPRESENTATIVE_EMAIL,
                        SHARED_REPRESENTATIVE_1_EMAIL,
                        SHARED_REPRESENTATIVE_2_EMAIL));

        sendNotificationService.sendNotifyEmails(caseDetails);
        Map<String, String> personalisation = Map.of(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE,
                PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE,
                PERSONALISATION_KEY_ENVIRONMENT_URL, EXUI_URL + CASE_ID,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_DEFENDANT + ","
                        + PERSONALISATION_ROLES_RESPONDENT_SOLICITOR_STRING_VALUE);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID,
                RESPONDENT_REPRESENTATIVE_EMAIL, personalisation);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID,
                SHARED_REPRESENTATIVE_1_EMAIL, personalisation);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID,
                SHARED_REPRESENTATIVE_2_EMAIL, personalisation);
        // Should send to all emails in the shared list
        verify(emailService, times(3))
                .sendEmail(eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID), any(), personalisationCaptor.capture());
        Map<String, String> persVal = personalisationCaptor.getValue();
        assertThat(persVal).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL, EXUI_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES)
                .containsEntry(PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_DEFENDANT + ","
                + PERSONALISATION_ROLES_RESPONDENT_SOLICITOR_STRING_VALUE);
    }

    @Test
    void sendNotifyEmails_respondentOnly_unrepresentedWithPortalAccess() {
        givenUnrepresentedRespondentWithPortalAccess();
        caseData.setSendNotificationNotify(RESPONDENT_ONLY);
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(defendantAssignment()));
        sendNotificationService.sendNotifyEmails(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(RESPONDENT_EMAIL),
                personalisationCaptor.capture());
        assertThat(personalisationCaptor.getValue()).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL,
                        syrNotificationLink())
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
        verify(emailService, never()).sendEmail(eq(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID), any(), any());
    }

    @Test
    void sendNotifyEmails_respondentOnly_unrepresentedWelshPreferenceUsesWelshLink() {
        givenUnrepresentedRespondentWithPortalAccess();
        caseData.setSendNotificationNotify(RESPONDENT_ONLY);
        caseData.getRespondentCollection().getFirst().getValue().setEt3ResponseLanguagePreference(WELSH_LANGUAGE);
        when(featureToggleService.isWelshEnabled()).thenReturn(true);
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(defendantAssignment()));
        sendNotificationService.sendNotifyEmails(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(RESPONDENT_EMAIL),
                personalisationCaptor.capture());
        assertThat(personalisationCaptor.getValue()).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL,
                        syrNotificationLink() + WELSH_LANGUAGE_PARAM)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void sendNotifyEmails_respondentOnly_welshPreferenceIgnoredWhenWelshDisabled() {
        givenUnrepresentedRespondentWithPortalAccess();
        caseData.setSendNotificationNotify(RESPONDENT_ONLY);
        caseData.getRespondentCollection().getFirst().getValue().setEt3ResponseLanguagePreference(WELSH_LANGUAGE);
        when(featureToggleService.isWelshEnabled()).thenReturn(false);
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(defendantAssignment()));
        sendNotificationService.sendNotifyEmails(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(RESPONDENT_EMAIL),
                personalisationCaptor.capture());
        assertThat(personalisationCaptor.getValue()).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL,
                        syrNotificationLink())
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void sendNotifyEmails_bothParties_unrepresentedWithPortalAccess() {
        givenUnrepresentedRespondentWithPortalAccess();
        caseData.setSendNotificationNotify(BOTH_PARTIES);
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(defendantAssignment()));
        sendNotificationService.sendNotifyEmails(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                eq(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(CLAIMANT_EMAIL),
                personalisationCaptor.capture());
        assertThat(personalisationCaptor.getValue()).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL,
                        CITIZEN_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(RESPONDENT_EMAIL),
                personalisationCaptor.capture());
        assertThat(personalisationCaptor.getAllValues().get(LoggerTestUtils.INTEGER_ONE))
                .containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL, syrNotificationLink())
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void sendNotifyEmails_bothParties_unrepresentedUsesPortalEmailWithoutDefendantRole() {
        givenUnrepresentedRespondentWithPortalAccess();
        caseData.setSendNotificationNotify(BOTH_PARTIES);
        caseData.getRespondentCollection().getFirst().getValue().setRespondentEmail(null);
        caseData.getRespondentCollection().getFirst().getValue()
                .setResponseRespondentEmail(PORTAL_EMAIL);
        CaseUserAssignment claimantAssignment = new CaseUserAssignment();
        claimantAssignment.setCaseId(CASE_ID);
        claimantAssignment.setUserId("claimant-user-id");
        claimantAssignment.setCaseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(claimantAssignment));
        sendNotificationService.sendNotifyEmails(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                eq(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(CLAIMANT_EMAIL),
                personalisationCaptor.capture());
        assertThat(personalisationCaptor.getValue()).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL,
                        CITIZEN_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(PORTAL_EMAIL),
                personalisationCaptor.capture());
        assertThat(personalisationCaptor.getAllValues().get(LoggerTestUtils.INTEGER_ONE))
                .containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL, syrNotificationLink())
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void sendNotifyEmails_respondentOnly_unrepresentedWithoutPortalAccess() {
        givenUnrepresentedRespondentWithPortalAccess();
        caseData.getRespondentCollection().getFirst().getValue().setIdamId(null);
        caseData.setSendNotificationNotify(RESPONDENT_ONLY);
        CaseUserAssignment claimantAssignment = new CaseUserAssignment();
        claimantAssignment.setCaseId(CASE_ID);
        claimantAssignment.setCaseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(claimantAssignment));
        sendNotificationService.sendNotifyEmails(caseDetails);
        verify(emailService, never()).sendEmail(anyString(), anyString(), anyMap());
    }

    @Test
    void sendNotifyEmails_bothParties_unrepresentedWithoutPortalAccess_stillEmailsClaimant() {
        givenUnrepresentedRespondentWithPortalAccess();
        caseData.getRespondentCollection().getFirst().getValue().setIdamId(null);
        caseData.setSendNotificationNotify(BOTH_PARTIES);
        CaseUserAssignment claimantAssignment = new CaseUserAssignment();
        claimantAssignment.setCaseId(CASE_ID);
        claimantAssignment.setCaseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(claimantAssignment));

        sendNotificationService.sendNotifyEmails(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                eq(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(CLAIMANT_EMAIL),
                personalisationCaptor.capture());
        assertThat(personalisationCaptor.getValue()).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL,
                        CITIZEN_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);

        verify(emailService, never()).sendEmail(eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID), any(), any());
    }

    @Test
    void sendNotifyEmails_respondentOnly_representedRespondentIsNotEmailed() {
        caseData.setSendNotificationNotify(RESPONDENT_ONLY);
        caseData.getRespondentCollection().getFirst().getValue().setIdamId(DEFENDANT_USER_ID);
        caseData.getRespondentCollection().getFirst().getValue()
                .setResponseRespondentEmail(PORTAL_EMAIL);
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(defendantAssignment()));
        sendNotificationService.sendNotifyEmails(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(RESPONDENT_REPRESENTATIVE_EMAIL),
                personalisationCaptor.capture());
        assertThat(personalisationCaptor.getValue()).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL,
                        EXUI_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);

        verify(emailService, never()).sendEmail(
                eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(RESPONDENT_EMAIL),
                any());

        verify(emailService, never()).sendEmail(
                eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(PORTAL_EMAIL),
                any());
    }

    @Test
    void sendNotifyEmails_claimantOnly_doesNotEmailUnrepresentedRespondent() {
        givenUnrepresentedRespondentWithPortalAccess();
        caseData.setSendNotificationNotify(CLAIMANT_ONLY);
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(defendantAssignment()));
        sendNotificationService.sendNotifyEmails(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                eq(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID),
                eq(CLAIMANT_EMAIL),
                personalisationCaptor.capture());
        assertThat(personalisationCaptor.getValue()).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL,
                        CITIZEN_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);

        verify(emailService, never()).sendEmail(
                eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID), any(), any());
    }

    @Test
    void sendNotifyEmails_respondentOnly_unrepresentedWithPortalAccessButNoEmail() {
        givenUnrepresentedRespondentWithPortalAccess();
        caseData.setSendNotificationNotify(RESPONDENT_ONLY);
        caseData.getRespondentCollection().getFirst().getValue().setRespondentEmail(null);
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(defendantAssignment()));
        sendNotificationService.sendNotifyEmails(caseDetails);
        verify(emailService, never()).sendEmail(anyString(), anyString(), anyMap());
    }

    @Test
    void sendNotifyEmails_claimantOnly_hearing() {
        caseData.setSendNotificationNotify(CLAIMANT_ONLY);
        caseData.setSendNotificationSubject(List.of("Hearing"));
        CaseUserAssignment caseUserAssignment = new CaseUserAssignment();
        caseUserAssignment.setCaseId(CASE_ID);
        caseUserAssignment.setOrganisationId(ORGANISATION_ID);
        caseUserAssignment.setCaseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(caseUserAssignment));
        sendNotificationService.sendNotifyEmails(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(eq(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID),
                        any(), personalisationCaptor.capture());
        assertThat(personalisationCaptor.getValue()).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL,
                        CITIZEN_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);

    }

    @Test
    void sendNotifyEmails_bothParties_hearing() {
        caseData.setSendNotificationNotify(BOTH_PARTIES);
        caseData.setSendNotificationSubject(List.of("Hearing"));
        CaseUserAssignment caseUserAssignment = new CaseUserAssignment();
        caseUserAssignment.setCaseId(CASE_ID);
        caseUserAssignment.setOrganisationId(ORGANISATION_ID);
        caseUserAssignment.setCaseRole(ClaimantSolicitorRole.CLAIMANTSOLICITOR.getCaseRoleLabel());
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(caseUserAssignment));
        sendNotificationService.sendNotifyEmails(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(eq(RESPONDENT_SEND_NOTIFICATION_TEMPLATE_ID),
                        any(), personalisationCaptor.capture());
        assertThat(personalisationCaptor.getAllValues().getFirst()).containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL,
                        EXUI_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(eq(CLAIMANT_SEND_NOTIFICATION_TEMPLATE_ID),
                        any(), personalisationCaptor.capture());
        assertThat(personalisationCaptor.getAllValues().get(LoggerTestUtils.INTEGER_ONE))
                .containsEntry(PERSONALISATION_KEY_ENVIRONMENT_URL, CITIZEN_URL + CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SEND_NOTIFICATION_TITLE, TITLE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void sendNotifyEmailsToAdminAndClaimant() {
        sendNotificationService.notify(caseDetails);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(eq(BUNDLES_SUBMITTED_NOTIFICATION_FOR_CLAIMANT_TEMPLATE_ID),
                        any(), personalisationCaptor.capture());
        assertThat(personalisationCaptor.getValue())
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(CLAIMANT, CLAIMANT)
                .containsEntry(PERSONALISATION_KEY_RESPONDENT_NAMES, RESPONDENT)
                .containsEntry(PERSONALISATION_KEY_HEARING_DATE, HEARING_DATE)
                .containsEntry(PERSONALISATION_KEY_EXUI_HEARING_DOCUMENT_LINK, EXUI_URL + CASE_ID + HEARING_DOCUMENTS);
    }

    @Test
    void sendNotifyEmailsToRespondentAndTribunalWhenClaimantSubmitsBundles() {
        caseDetails.getCaseData().setTribunalCorrespondenceEmail(TRIBUNAL_EMAIL);
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of());
        sendNotificationService.notifyClaimantBundlesSubmitted(caseDetails);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(eq(BUNDLES_CLAIMANT_SUBMITTED_NOTIFICATION_FOR_RESPONDENT_TEMPLATE_ID),
                        eq(RESPONDENT_REPRESENTATIVE_EMAIL), personalisationCaptor.capture());
        assertThat(personalisationCaptor.getAllValues().getFirst())
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(CLAIMANT, CLAIMANT)
                .containsEntry(PERSONALISATION_KEY_RESPONDENT_NAMES, RESPONDENT)
                .containsEntry(PERSONALISATION_KEY_HEARING_DATE, HEARING_DATE)
                .containsEntry(PERSONALISATION_KEY_EXUI_HEARING_DOCUMENT_LINK, EXUI_URL + CASE_ID);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(eq(BUNDLES_CLAIMANT_SUBMITTED_NOTIFICATION_FOR_TRIBUNAL_TEMPLATE_ID),
                        eq(TRIBUNAL_EMAIL), personalisationCaptor.capture());
        assertThat(personalisationCaptor.getAllValues().get(LoggerTestUtils.INTEGER_ONE))
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(CLAIMANT, CLAIMANT)
                .containsEntry(PERSONALISATION_KEY_RESPONDENT_NAMES, RESPONDENT)
                .containsEntry(PERSONALISATION_KEY_HEARING_DATE, HEARING_DATE)
                .containsEntry(PERSONALISATION_KEY_EXUI_HEARING_DOCUMENT_LINK, EXUI_URL + CASE_ID + HEARING_DOCUMENTS);
    }

    @Test
    void sendNotifyEmailsToUnrepresentedRespondentWhenClaimantSubmitsBundles() {

        caseDetails = CaseDataBuilder.builder().withEthosCaseReference(ETHOS_CASE_REFERENCE)
                .withClaimantType(CLAIMANT_EMAIL)
                .withRespondent("Name", YES, HEARING_DATE, RESPONDENT_EMAIL, false)
                .buildAsCaseDetails(SCOTLAND_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);
        caseData = caseDetails.getCaseData();
        caseData.setClaimant(CLAIMANT);
        caseData.setTribunalCorrespondenceEmail(TRIBUNAL_EMAIL);
        caseData.setRespondent(RESPONDENT);
        caseData.setTargetHearingDate(HEARING_DATE);
        caseData.getRespondentCollection().getFirst().getValue().setIdamId(DEFENDANT_USER_ID);
        caseData.getRespondentCollection().getFirst().setId(DEFENDANT_USER_ID);
        CaseUserAssignment defendantAssignment = CaseUserAssignment.builder()
                .userId(DEFENDANT_USER_ID)
                .caseRole(CASE_USER_ROLE_DEFENDANT)
                .build();
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of(defendantAssignment));
        sendNotificationService.notifyClaimantBundlesSubmitted(caseDetails);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(eq(BUNDLES_CLAIMANT_SUBMITTED_NOTIFICATION_FOR_RESPONDENT_TEMPLATE_ID),
                        eq(RESPONDENT_EMAIL), personalisationCaptor.capture());
        assertThat(personalisationCaptor.getAllValues().getFirst())
                .containsEntry(PERSONALISATION_KEY_EXUI_HEARING_DOCUMENT_LINK, "syrUrl" + CASE_ID + "/"
                        + caseDetails.getCaseData().getRespondentCollection().getFirst().getId())
                .containsEntry(PERSONALISATION_KEY_HEARING_DATE, HEARING_DATE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(CLAIMANT, CLAIMANT)
                .containsEntry(PERSONALISATION_KEY_RESPONDENT_NAMES, RESPONDENT);

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(eq(BUNDLES_CLAIMANT_SUBMITTED_NOTIFICATION_FOR_TRIBUNAL_TEMPLATE_ID),
                        eq(TRIBUNAL_EMAIL), personalisationCaptor.capture());
        assertThat(personalisationCaptor.getAllValues().get(LoggerTestUtils.INTEGER_ONE))
                .containsEntry(PERSONALISATION_KEY_EXUI_HEARING_DOCUMENT_LINK, EXUI_URL + CASE_ID + HEARING_DOCUMENTS)
                .containsEntry(PERSONALISATION_KEY_HEARING_DATE, HEARING_DATE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(CLAIMANT, CLAIMANT)
                .containsEntry(PERSONALISATION_KEY_RESPONDENT_NAMES, RESPONDENT);
    }

    @Test
    void doesNotSendEmailToUnrepresentedRespondentWithoutPortalAccessWhenClaimantSubmitsBundles() {
        caseDetails = CaseDataBuilder.builder().withEthosCaseReference(ETHOS_CASE_REFERENCE)
                .withClaimantType(CLAIMANT_EMAIL)
                .withRespondent("Name", YES, HEARING_DATE, RESPONDENT_EMAIL, false)
                .buildAsCaseDetails(SCOTLAND_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);
        caseData = caseDetails.getCaseData();
        caseData.setClaimant(CLAIMANT);
        caseData.setRespondent(RESPONDENT);
        caseData.setTargetHearingDate(HEARING_DATE);
        caseData.setTribunalCorrespondenceEmail(TRIBUNAL_EMAIL);
        when(caseAccessService.getCaseUserAssignmentsById(any())).thenReturn(List.of());
        sendNotificationService.notifyClaimantBundlesSubmitted(caseDetails);

        verify(emailService, never()).sendEmail(eq(BUNDLES_CLAIMANT_SUBMITTED_NOTIFICATION_FOR_RESPONDENT_TEMPLATE_ID),
                eq(RESPONDENT_EMAIL), any());

        verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                .sendEmail(eq(BUNDLES_CLAIMANT_SUBMITTED_NOTIFICATION_FOR_TRIBUNAL_TEMPLATE_ID),
                        eq(TRIBUNAL_EMAIL), personalisationCaptor.capture());
        assertThat(personalisationCaptor.getAllValues().getFirst())
                .containsEntry(PERSONALISATION_KEY_EXUI_HEARING_DOCUMENT_LINK, EXUI_URL + CASE_ID + HEARING_DOCUMENTS)
                .containsEntry(PERSONALISATION_KEY_HEARING_DATE, HEARING_DATE)
                .containsEntry(PERSONALISATION_KEY_CASE_NUMBER, ETHOS_CASE_REFERENCE)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID)
                .containsEntry(CLAIMANT, CLAIMANT)
                .containsEntry(PERSONALISATION_KEY_RESPONDENT_NAMES, RESPONDENT);
    }

    @Test
    void testCreateNotificationSummarySuccess() throws Exception {
        DocumentInfo expectedDocumentInfo = new DocumentInfo();
        expectedDocumentInfo.setDescription("Notification 1 Summary");
        expectedDocumentInfo.setMarkUp("<a href=\"http://dm-store/documents/123-456-789/binary\">Document</a>");
        expectedDocumentInfo.setUrl("http://dm-store/documents/123-456-789/binary");

        when(tornadoService.generateEventDocument(caseData, USER_TOKEN,
                SCOTLAND_CASE_TYPE_ID, NOTIFICATION_SUMMARY_PDF))
                .thenReturn(expectedDocumentInfo);

        DocumentInfo result = sendNotificationService.createNotificationSummary(
                caseData, USER_TOKEN, SCOTLAND_CASE_TYPE_ID);

        verify(tornadoService, times(1)).generateEventDocument(
                caseData, USER_TOKEN, SCOTLAND_CASE_TYPE_ID,
                NOTIFICATION_SUMMARY_PDF);
        assertSame(expectedDocumentInfo, result);
        assertEquals("<a href=\"http://dm-store/documents/123-456-789/binary\">Notification 1 Summary</a>",
                result.getMarkUp());
    }

    @Test
    void testCreateNotificationSummaryWithMarkUpReplacement() throws Exception {
        DocumentInfo documentInfo = new DocumentInfo();
        documentInfo.setDescription("Notification 1 Summary");
        documentInfo.setMarkUp("<a href=\"http://dm-store/documents/123-456-789/binary\">Document</a>");

        when(tornadoService.generateEventDocument(any(), anyString(), anyString(), anyString()))
                .thenReturn(documentInfo);

        DocumentInfo result = sendNotificationService.createNotificationSummary(
                caseData, USER_TOKEN, SCOTLAND_CASE_TYPE_ID);

        assertEquals("<a href=\"http://dm-store/documents/123-456-789/binary\">Notification 1 Summary</a>",
                result.getMarkUp());
    }

    @Test
    void testCreateNotificationSummaryThrowsDocumentManagementException() throws Exception {
        when(tornadoService.generateEventDocument(any(), anyString(), anyString(), anyString()))
                .thenThrow(new RuntimeException("Tornado down"));

        DocumentManagementException exception = assertThrows(DocumentManagementException.class,
                () -> sendNotificationService.createNotificationSummary(caseData, USER_TOKEN, SCOTLAND_CASE_TYPE_ID));

        assertTrue(exception.getMessage().contains("Failed to generate document for case id: " + ETHOS_CASE_REFERENCE));
        verify(tornadoService, times(LoggerTestUtils.INTEGER_ONE)).generateEventDocument(
                caseData, USER_TOKEN, SCOTLAND_CASE_TYPE_ID, NOTIFICATION_SUMMARY_PDF);
    }

    @Test
    void testCreateBfActionWhenEccQuestionIsNoticeOfEmployerContractClaim() {
        caseData.setSendNotificationSubject(List.of(EMPLOYER_CONTRACT_CLAIM));
        caseData.setSendNotificationEccQuestion(NOTICE_OF_EMPLOYER_CONTRACT_CLAIM);
        caseData.setBfActions(null);
        
        sendNotificationService.createBfAction(caseData);
        
        assertNotNull(caseData.getBfActions());
        assertEquals(1, caseData.getBfActions().size());
        
        BFActionTypeItem bfActionItem = caseData.getBfActions().getFirst();
        assertNotNull(bfActionItem.getId());
        
        BFActionType bfAction = bfActionItem.getValue();
        assertNotNull(bfAction);
        assertEquals(NO, bfAction.getLetters());
        assertEquals(LocalDate.now().toString(), bfAction.getDateEntered());
        assertEquals("Other action", bfAction.getCwActions());
        assertEquals("ECC served", bfAction.getAllActions());
        assertEquals(LocalDate.now().plusDays(29).toString(), bfAction.getBfDate());
    }

    @Test
    void testCreateBfActionWhenBothEccConditionsAreMet() {
        caseData.setSendNotificationSubject(List.of(EMPLOYER_CONTRACT_CLAIM, "Other Subject"));
        caseData.setSendNotificationEccQuestion(NOTICE_OF_EMPLOYER_CONTRACT_CLAIM);
        caseData.setBfActions(null);
        
        sendNotificationService.createBfAction(caseData);
        
        assertNotNull(caseData.getBfActions());
        assertEquals(1, caseData.getBfActions().size());
    }

    @Test
    void testCreateBfActionShouldNotCreateWhenNeitherConditionIsMet() {
        caseData.setSendNotificationSubject(List.of("Hearing", "Other Subject"));
        caseData.setSendNotificationEccQuestion("Other Question");
        caseData.setBfActions(null);
        
        sendNotificationService.createBfAction(caseData);
        
        assertNull(caseData.getBfActions());
    }

    @Test
    void testCreateBfActionShouldNotCreateWhenSubjectIsNullButEccQuestionMatches() {
        caseData.setSendNotificationSubject(null);
        caseData.setSendNotificationEccQuestion(NOTICE_OF_EMPLOYER_CONTRACT_CLAIM);
        caseData.setBfActions(null);
        
        sendNotificationService.createBfAction(caseData);
        
        assertNull(caseData.getBfActions());
    }

    @Test
    void testCreateBfActionShouldNotCreateWhenSubjectDoesNotContainEcc() {
        caseData.setSendNotificationSubject(List.of("Hearing", "Judgment"));
        caseData.setBfActions(null);
        
        sendNotificationService.createBfAction(caseData);
        
        assertNull(caseData.getBfActions());
    }

    @Test
    void testCreateBfActionShouldNotCreateWhenEccQuestionNotNoticeOFEcc() {
        caseData.setSendNotificationSubject(List.of(EMPLOYER_CONTRACT_CLAIM));
        caseData.setSendNotificationEccQuestion("Acceptance of Employer Contract Claim");
        caseData.setBfActions(null);

        sendNotificationService.createBfAction(caseData);

        assertNull(caseData.getBfActions());
    }

    @Test
    void testCreateBfActionAppendsToExistingBfActions() {
        BFActionType existingBfAction = new BFActionType();
        existingBfAction.setCwActions("Existing action");
        existingBfAction.setAllActions("Existing all action");
        BFActionTypeItem existingBfActionItem = new BFActionTypeItem();
        existingBfActionItem.setId("existing-id");
        existingBfActionItem.setValue(existingBfAction);
        
        List<BFActionTypeItem> existingActions = new ArrayList<>();
        existingActions.add(existingBfActionItem);

        caseData.setSendNotificationSubject(List.of(EMPLOYER_CONTRACT_CLAIM));
        caseData.setSendNotificationEccQuestion(NOTICE_OF_EMPLOYER_CONTRACT_CLAIM);
        caseData.setBfActions(existingActions);
        
        sendNotificationService.createBfAction(caseData);
        
        assertNotNull(caseData.getBfActions());
        assertEquals(2, caseData.getBfActions().size()); // Should have 2 actions now
        
        BFActionTypeItem firstAction = caseData.getBfActions().getFirst();
        assertEquals("existing-id", firstAction.getId());
        assertEquals("Existing action", firstAction.getValue().getCwActions());
        
        BFActionTypeItem newAction = caseData.getBfActions().get(1);
        assertNotNull(newAction.getId());
        assertEquals("Other action", newAction.getValue().getCwActions());
        assertEquals("ECC served", newAction.getValue().getAllActions());
    }

    @Test
    void testCreateBfActionBfActionTypeItemHasValidUuid() {
        caseData.setSendNotificationSubject(List.of(EMPLOYER_CONTRACT_CLAIM));
        caseData.setSendNotificationEccQuestion(NOTICE_OF_EMPLOYER_CONTRACT_CLAIM);
        caseData.setBfActions(null);
        
        sendNotificationService.createBfAction(caseData);
        
        BFActionTypeItem bfActionItem = caseData.getBfActions().getFirst();
        assertNotNull(bfActionItem.getId());
        assertTrue(bfActionItem.getId().matches(
                "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"));
    }

    @Test
    void validateInput_shouldReturnNoError_whenPartyToRespondIsNull() {
        caseData.setSendNotificationSelectParties(null);
        caseData.setSendNotificationNotify(CLAIMANT_ONLY);
        List<String> errors = sendNotificationService.validateInput(caseData);
        assertThat(errors).isEmpty();
    }

    @Test
    void validateInput_shouldReturnNoError_whenPartyToNotifyIsBothParties() {
        caseData.setSendNotificationSelectParties(CLAIMANT_ONLY);
        caseData.setSendNotificationNotify(BOTH_PARTIES);
        List<String> errors = sendNotificationService.validateInput(caseData);
        assertThat(errors).isEmpty();
    }

    @Test
    void validateInput_shouldReturnNoError_whenPartyToNotifyMatchesPartyToRespond() {
        caseData.setSendNotificationSelectParties(CLAIMANT_ONLY);
        caseData.setSendNotificationNotify(CLAIMANT_ONLY);
        List<String> errors = sendNotificationService.validateInput(caseData);
        assertThat(errors).isEmpty();
    }

    @Test
    void validateInput_shouldReturnError_whenPartyToRespondIsBothPartyButPartyToNotifyNot() {
        caseData.setSendNotificationSelectParties(BOTH_PARTIES);
        caseData.setSendNotificationNotify(CLAIMANT_ONLY);
        List<String> errors = sendNotificationService.validateInput(caseData);
        assertThat(errors).hasSize(1);
        assertThat(errors.getFirst()).isEqualTo(ERROR_MSG_PARTY_TO_NOTIFY_MUST_INCLUDE_SELECTED);
    }

    @Test
    void validateInput_shouldReturnError_whenPartyToNotifyDoesNotMatchPartyToRespond() {
        caseData.setSendNotificationSelectParties(CLAIMANT_ONLY);
        caseData.setSendNotificationNotify(RESPONDENT_ONLY);
        List<String> errors = sendNotificationService.validateInput(caseData);
        assertThat(errors).hasSize(1);
        assertThat(errors.getFirst()).isEqualTo(ERROR_MSG_PARTY_TO_NOTIFY_MUST_INCLUDE_SELECTED);
    }

    private void givenUnrepresentedRespondentWithPortalAccess() {
        caseDetails = CaseDataBuilder.builder().withEthosCaseReference(ETHOS_CASE_REFERENCE)
                .withClaimantType(CLAIMANT_EMAIL)
                .withRespondent("Name", YES, HEARING_DATE, RESPONDENT_EMAIL, false)
                .buildAsCaseDetails(SCOTLAND_CASE_TYPE_ID);
        caseDetails.setCaseId(CASE_ID);
        caseData = caseDetails.getCaseData();
        caseData.setClaimant(CLAIMANT);
        caseData.setSendNotificationTitle(TITLE);
        caseData.setSendNotificationSubject(List.of("Hearing"));
        caseData.setEt1OnlineSubmission(YES);
        caseData.setHubLinksStatuses(new HubLinksStatuses());
        caseData.getRespondentCollection().getFirst().setId("respondent-1");
        caseData.getRespondentCollection().getFirst().getValue().setIdamId(DEFENDANT_USER_ID);
    }

    private CaseUserAssignment defendantAssignment() {
        return CaseUserAssignment.builder()
                .userId(DEFENDANT_USER_ID)
                .caseRole(CASE_USER_ROLE_DEFENDANT)
                .build();
    }

    private String syrNotificationLink() {
        return "syrUrl/case-details/" + CASE_ID + "/respondent-1";
    }
}
