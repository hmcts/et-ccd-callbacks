package uk.gov.hmcts.ethos.replacement.docmosis.service;

import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;
import uk.gov.hmcts.ecm.common.helpers.UtilHelper;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicValueType;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.PseStatusTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.ClaimantType;
import uk.gov.hmcts.et.common.model.ccd.types.DocumentType;
import uk.gov.hmcts.et.common.model.ccd.types.PseStatusType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondNotificationType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.et.common.model.ccd.types.SendNotificationType;
import uk.gov.hmcts.et.common.model.ccd.types.SendNotificationTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.ethos.replacement.docmosis.service.hearings.HearingSelectionService;
import uk.gov.hmcts.ethos.replacement.docmosis.test.utils.LoggerTestUtils;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.EmailUtils;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.BOTH_PARTIES;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.CASE_MANAGEMENT_ORDER;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.CLAIMANT_ONLY;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_STARTED_YET;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_VIEWED_YET;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.RESPONDENT_ONLY;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SUBMITTED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CCD_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_EXPECTED_ROLE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_SHOULD_CHECK_ACCESS;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CLAIMANT_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CREATOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_DEFENDANT;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.NotificationTestConstants.PERSONALISATION_ROLES_RESPONDENT_SOLICITOR_STRING_VALUE;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(SpringExtension.class)
class RespondNotificationServiceTest {

    private static final String CLAIMANT_EMAIL = "claimant@test.com";
    private static final String CLAIMANT_NAME = "Claimant";
    private static final String ETHOS_CASE_REFERENCE = "6000001/2026";
    private static final String CASE_ID = "1234567890123456";
    private static final String RESPONDENT_EMAIL = "repondent@test.com";

    private static final String ERROR_MSG_PARTY_TO_NOTIFY_MUST_INCLUDE_SELECTED =
        "Select the party or parties to notify must include the party or parties who must respond";

    private static final String REPRESENTATIVE_EMAIL = "rep@gmail.com";
    private static final String RESPONSE_TEMPLATE_ID = "responseTemplateId";
    private static final String NO_RESPONSE_TEMPLATE_ID = "noResponseTemplateId";
    private static final String RESPONDENT_REPRESENTATIVE_NAME = "Respondent Representative Name";
    private static final String RESPONDENT_REPRESENTATIVE_REPRESENTATIVE_LAST_NAME =
            "Respondent Representative LastName";
    private static final String NOTIFICATION_TITLE = "TEST";
    private static final String EXUI_CASE_LINK = "exuiCaseLink";
    private static final String CITIZEN_CASE_LINK = "citizenCaseLink";

    private CaseDetails caseDetails;
    private CaseData caseData;

    @Mock
    private HearingSelectionService hearingSelectionService;
    @MockitoBean
    private FeatureToggleService featureToggleService;
    @Mock
    private TornadoService tornadoService;
    @MockitoBean
    private CaseAccessService caseAccessService;
    @MockitoBean
    EmailNotificationService emailNotificationService;

    private EmailService emailService;
    private RespondNotificationService respondNotificationService;

    @BeforeEach
    void setUp() {
        emailService = spy(new EmailUtils());
        doNothing().when(emailService).sendEmail(anyString(), anyString(), anyMap());

        SendNotificationService sendNotificationService =
            new SendNotificationService(hearingSelectionService, emailService,
                    featureToggleService, caseAccessService, tornadoService, emailNotificationService);

        respondNotificationService = new RespondNotificationService(emailService, sendNotificationService);

        caseDetails = new CaseDetails();
        caseData = new CaseData();
        caseDetails.setCaseId(String.valueOf(UUID.randomUUID()));
    }

    private DocumentType createDocument(String name, String description) {
        UploadedDocumentType uploadedDocumentType = new UploadedDocumentType();
        uploadedDocumentType.setDocumentBinaryUrl(
            "http://dm-store:8080/documents/6fbf9470-f735-484a-9790-5b246b646fe2/binary");
        uploadedDocumentType.setDocumentFilename(name);
        uploadedDocumentType.setDocumentUrl("http://dm-store:8080/documents/6fbf9470-f735-484a-9790-5b246b646fe2");

        DocumentType documentType = new DocumentType();
        documentType.setUploadedDocument(uploadedDocumentType);
        documentType.setShortDescription(description);

        return documentType;
    }

    @Test
    void testCreateAndClearRespondNotification() {
        caseData.setRespondNotificationTitle("title");
        caseData.setRespondNotificationAdditionalInfo("info");
        caseData.setRespondNotificationPartyToNotify(CLAIMANT_ONLY);
        caseData.setRespondNotificationCmoOrRequest(CASE_MANAGEMENT_ORDER);
        caseData.setRespondNotificationResponseRequired(NO);
        caseData.setRespondNotificationWhoRespond(CLAIMANT_ONLY);

        caseData.setRespondNotificationFullName("John Doe");
        caseData.setClaimantType(new ClaimantType());
        caseData.setClaimant(CLAIMANT_NAME);
        caseData.setEthosCaseReference(ETHOS_CASE_REFERENCE);

        String uuid = String.valueOf(UUID.randomUUID());
        DynamicValueType dynamicValueType = DynamicValueType.create(uuid, "sendNotification");
        caseData.setSelectNotificationDropdown(DynamicFixedListType.of(dynamicValueType));

        SendNotificationType notificationType = new SendNotificationType();
        notificationType.setSendNotificationTitle(NOTIFICATION_TITLE);
        SendNotificationTypeItem sendNotificationTypeItem = new SendNotificationTypeItem();
        sendNotificationTypeItem.setId(uuid);
        sendNotificationTypeItem.setValue(notificationType);
        caseData.setSendNotificationCollection(List.of(sendNotificationTypeItem));
        caseDetails.setCaseData(caseData);

        respondNotificationService.handleAboutToSubmit(caseDetails);
        var sendNotificationType = caseDetails.getCaseData().getSendNotificationCollection().getFirst().getValue();
        var respondNotificationType = sendNotificationType.getRespondNotificationTypeCollection().getFirst().getValue();

        assertEquals("title", respondNotificationType.getRespondNotificationTitle());
        assertEquals("info", respondNotificationType.getRespondNotificationAdditionalInfo());
        assertEquals(CLAIMANT_ONLY, respondNotificationType.getRespondNotificationPartyToNotify());
        assertEquals(CASE_MANAGEMENT_ORDER, respondNotificationType.getRespondNotificationCmoOrRequest());
        assertEquals(NO, respondNotificationType.getRespondNotificationResponseRequired());
        assertEquals(CLAIMANT_ONLY, respondNotificationType.getRespondNotificationWhoRespond());
        assertEquals("John Doe", respondNotificationType.getRespondNotificationFullName());
        assertEquals(NOT_VIEWED_YET, respondNotificationType.getState());
        assertEquals(NOT_VIEWED_YET, sendNotificationType.getNotificationState());

        assertNull(caseData.getRespondNotificationTitle());
        assertNull(caseData.getRespondNotificationAdditionalInfo());
        assertNull(caseData.getRespondNotificationUploadDocument());
        assertNull(caseData.getRespondNotificationCmoOrRequest());
        assertNull(caseData.getRespondNotificationResponseRequired());
        assertNull(caseData.getRespondNotificationWhoRespond());
        assertNull(caseData.getRespondNotificationCaseManagementMadeBy());
        assertNull(caseData.getRespondNotificationFullName());
        assertNull(caseData.getRespondNotificationPartyToNotify());
    }

    @Test
    void testCreateAndClearRespondNotification_withClaimantResponseDue() {
        caseData.setRespondNotificationTitle("title");
        caseData.setRespondNotificationAdditionalInfo("info");
        caseData.setRespondNotificationPartyToNotify(CLAIMANT_ONLY);
        caseData.setRespondNotificationCmoOrRequest(CASE_MANAGEMENT_ORDER);
        caseData.setRespondNotificationResponseRequired(YES);
        caseData.setRespondNotificationWhoRespond(CLAIMANT_ONLY);

        caseData.setRespondNotificationFullName("John Doe");
        caseData.setClaimantType(new ClaimantType());
        caseData.setClaimant(CLAIMANT_NAME);
        caseData.setEthosCaseReference(ETHOS_CASE_REFERENCE);

        String uuid = String.valueOf(UUID.randomUUID());
        DynamicValueType dynamicValueType = DynamicValueType.create(uuid, "sendNotification");
        caseData.setSelectNotificationDropdown(DynamicFixedListType.of(dynamicValueType));

        SendNotificationType notificationType = new SendNotificationType();
        notificationType.setSendNotificationTitle(NOTIFICATION_TITLE);
        SendNotificationTypeItem sendNotificationTypeItem = new SendNotificationTypeItem();
        sendNotificationTypeItem.setId(uuid);
        sendNotificationTypeItem.setValue(notificationType);
        caseData.setSendNotificationCollection(List.of(sendNotificationTypeItem));
        caseDetails.setCaseData(caseData);

        respondNotificationService.handleAboutToSubmit(caseDetails);
        var sendNotificationType = caseDetails.getCaseData().getSendNotificationCollection().getFirst().getValue();
        var respondNotificationType = sendNotificationType.getRespondNotificationTypeCollection().getFirst().getValue();

        assertEquals("title", respondNotificationType.getRespondNotificationTitle());
        assertEquals("info", respondNotificationType.getRespondNotificationAdditionalInfo());
        assertEquals(CLAIMANT_ONLY, respondNotificationType.getRespondNotificationPartyToNotify());
        assertEquals(CASE_MANAGEMENT_ORDER, respondNotificationType.getRespondNotificationCmoOrRequest());
        assertEquals(YES, respondNotificationType.getRespondNotificationResponseRequired());
        assertEquals(CLAIMANT_ONLY, respondNotificationType.getRespondNotificationWhoRespond());
        assertEquals("John Doe", respondNotificationType.getRespondNotificationFullName());
        assertEquals(YES, respondNotificationType.getIsClaimantResponseDue());
        assertEquals(NOT_STARTED_YET, respondNotificationType.getState());
        assertEquals(NOT_STARTED_YET, sendNotificationType.getNotificationState());

        assertNull(caseData.getRespondNotificationTitle());
        assertNull(caseData.getRespondNotificationAdditionalInfo());
        assertNull(caseData.getRespondNotificationUploadDocument());
        assertNull(caseData.getRespondNotificationCmoOrRequest());
        assertNull(caseData.getRespondNotificationResponseRequired());
        assertNull(caseData.getRespondNotificationWhoRespond());
        assertNull(caseData.getRespondNotificationCaseManagementMadeBy());
        assertNull(caseData.getRespondNotificationFullName());
        assertNull(caseData.getRespondNotificationPartyToNotify());
    }

    @Test
    void testCreateAndClearRespondNotification_withRespondentState_RespondRequired() {
        caseDetails.setCaseData(getCaseDataWithRespondentState());
        caseDetails.getCaseData().setRespondNotificationResponseRequired(YES);
        caseDetails.getCaseData().setRespondNotificationWhoRespond(BOTH_PARTIES);
        caseDetails.getCaseData().setRespondNotificationFullName("John Doe");

        respondNotificationService.handleAboutToSubmit(caseDetails);

        SendNotificationType sendNotificationType =
                caseDetails.getCaseData().getSendNotificationCollection().getFirst().getValue();
        PseStatusType pseStatusType = sendNotificationType.getRespondentState().getFirst().getValue();
        assertEquals(NOT_STARTED_YET, pseStatusType.getNotificationState());
        assertEquals(
                UtilHelper.formatCurrentDate(LocalDate.now()),
                UtilHelper.formatCurrentDate(
                        LocalDateTime.parse(pseStatusType.getDateTime()).toLocalDate()
        ));
    }

    @Test
    void testCreateAndClearRespondNotification_withRespondentState_ViewOnly() {
        caseDetails.setCaseData(getCaseDataWithRespondentState());
        caseDetails.getCaseData().setRespondNotificationResponseRequired(NO);

        respondNotificationService.handleAboutToSubmit(caseDetails);

        SendNotificationType sendNotificationType =
                caseDetails.getCaseData().getSendNotificationCollection().getFirst().getValue();
        PseStatusType pseStatusType = sendNotificationType.getRespondentState().getFirst().getValue();
        assertEquals(NOT_VIEWED_YET, pseStatusType.getNotificationState());
        assertEquals(
                UtilHelper.formatCurrentDate(LocalDate.now()),
                UtilHelper.formatCurrentDate(
                        LocalDateTime.parse(pseStatusType.getDateTime()).toLocalDate()
                ));
    }

    private CaseData getCaseDataWithRespondentState() {
        caseData = new CaseData();
        caseData.setRespondNotificationTitle("title");
        caseData.setRespondNotificationPartyToNotify(BOTH_PARTIES);
        caseData.setRespondNotificationCmoOrRequest(CASE_MANAGEMENT_ORDER);

        caseData.setClaimantType(new ClaimantType());
        caseData.setClaimant(CLAIMANT_NAME);
        caseData.setRespondentCollection(new ArrayList<>());
        caseData.setEthosCaseReference(ETHOS_CASE_REFERENCE);

        String uuid = String.valueOf(UUID.randomUUID());
        DynamicValueType dynamicValueType = DynamicValueType.create(uuid, "sendNotification");
        caseData.setSelectNotificationDropdown(DynamicFixedListType.of(dynamicValueType));

        PseStatusTypeItem pseStatusTypeItem = PseStatusTypeItem.builder()
                .id(String.valueOf(UUID.randomUUID()))
                .value(PseStatusType.builder()
                        .userIdamId("userId")
                        .notificationState(SUBMITTED)
                        .dateTime("dateTime")
                        .build())
                .build();
        SendNotificationTypeItem sendNotificationTypeItem = SendNotificationTypeItem.builder()
                .id(uuid)
                .value(SendNotificationType.builder()
                        .sendNotificationTitle("title")
                        .respondentState(List.of(pseStatusTypeItem))
                        .build())
                .build();
        caseData.setSendNotificationCollection(List.of(sendNotificationTypeItem));

        return caseData;
    }

    @Test
    void testGetRespondNotificationMarkdownRequiredFields() {
        SendNotificationType notificationType = createNotificationType();

        SendNotificationTypeItem notificationTypeItem = new SendNotificationTypeItem();
        String uuid = UUID.randomUUID().toString();
        notificationTypeItem.setId(uuid);
        notificationTypeItem.setValue(notificationType);

        List<SendNotificationTypeItem> notificationTypeItems = new ArrayList<>();
        notificationTypeItems.add(notificationTypeItem);
        caseData.setSelectNotificationDropdown(DynamicFixedListType.of(DynamicValueType.create(uuid, "")));
        caseData.setSendNotificationCollection(notificationTypeItems);

        String result = respondNotificationService.getNotificationMarkDown(caseData);

        String expected = """
            |  | |\r
            | --- | --- |\r
            | Subject | title |\r
            | Notification | Judgment |\r
            | Hearing |  |\r
            | Date Sent | 01-JAN-1970 |\r
            | Sent By | Tribunal  |\r
            | Case management order or request |  |\r
            | Response due | no |\r
            | Party or parties to respond | Both parties |\r
            | Additional Information |  |\r
             | Document | | \r
            | Description | |\r
            | Case management order made by |  |\r
            | Name |  |\r
            | Sent to | Both parties |\r
            \r
            """;

        assertEquals(expected, result);
    }

    @Test
    void testGetRespondNotificationMarkdownRequiredFieldsWithResponse() {
        List<DocumentTypeItem> documentTypeItems = new ArrayList<>();
        DocumentTypeItem documentTypeItem = new DocumentTypeItem();
        documentTypeItem.setValue(createDocument("TEST.PDF", NOTIFICATION_TITLE));
        documentTypeItems.add(documentTypeItem);

        RespondNotificationType respondNotificationType = createRespondNotificationType(documentTypeItems);

        var respondNotificationTypeItem = new GenericTypeItem<RespondNotificationType>();
        respondNotificationTypeItem.setValue(respondNotificationType);
        var respondNotificationTypeItemList = new ArrayList<GenericTypeItem<RespondNotificationType>>();
        respondNotificationTypeItemList.add(respondNotificationTypeItem);

        SendNotificationType notificationType = createNotificationType(respondNotificationTypeItemList);

        SendNotificationTypeItem notificationTypeItem = new SendNotificationTypeItem();
        String uuid = UUID.randomUUID().toString();
        notificationTypeItem.setId(uuid);
        notificationTypeItem.setValue(notificationType);

        List<SendNotificationTypeItem> notificationTypeItems = new ArrayList<>();
        notificationTypeItems.add(notificationTypeItem);
        caseData.setSelectNotificationDropdown(DynamicFixedListType.of(DynamicValueType.create(uuid, "")));
        caseData.setSendNotificationCollection(notificationTypeItems);

        String result = respondNotificationService.getNotificationMarkDown(caseData);

        String expected = """
            |  | |\r
            | --- | --- |\r
            | Subject | title |\r
            | Notification | Judgment |\r
            | Hearing |  |\r
            | Date Sent | 01-JAN-1970 |\r
            | Sent By | Tribunal  |\r
            | Case management order or request |  |\r
            | Response due | no |\r
            | Party or parties to respond | Both parties |\r
            | Additional Information |  |\r
             | Document | | \r
            | Description | |\r
            | Case management order made by |  |\r
            | Name |  |\r
            | Sent to | Both parties |\r
            \r
            |  | |\r
            | --- | --- |\r
            | Response 1 | |\r
            | Response from | Tribunal |\r
            | Response date | 02-JAN-1970 |\r
             | Supporting material | <a href="/documents/6fbf9470-f735-484a-9790-5b246b646fe2/binary" \
            target="_blank">TEST.PDF</a>\r
            | What's your response to the tribunal? | TEST - INFO\r
            | Do you want to copy correspondence to the other party to satisfy the Rules of Procedure? | Yes |\r
            """;
        assertEquals(expected, result);
    }

    private static @NonNull SendNotificationType createNotificationType() {
        SendNotificationType notificationType = new SendNotificationType();
        notificationType.setDate("01-JAN-1970");
        notificationType.setSendNotificationTitle("title");
        notificationType.setSendNotificationLetter("no");
        notificationType.setSendNotificationSubject(List.of("Judgment"));
        notificationType.setSendNotificationNotify(BOTH_PARTIES);
        notificationType.setSendNotificationCaseManagement("");
        notificationType.setSendNotificationResponseTribunal("no");
        notificationType.setSendNotificationSelectParties(BOTH_PARTIES);
        return notificationType;
    }

    private static @NonNull SendNotificationType createNotificationType(
            ArrayList<GenericTypeItem<RespondNotificationType>> respondNotificationTypeItemList) {
        SendNotificationType notificationType = new SendNotificationType();
        notificationType.setRespondNotificationTypeCollection(respondNotificationTypeItemList);
        notificationType.setDate("01-JAN-1970");
        notificationType.setSendNotificationTitle("title");
        notificationType.setSendNotificationLetter("no");
        notificationType.setSendNotificationSubject(List.of("Judgment"));
        notificationType.setSendNotificationNotify(BOTH_PARTIES);
        notificationType.setSendNotificationCaseManagement("");
        notificationType.setSendNotificationResponseTribunal("no");
        notificationType.setSendNotificationSelectParties(BOTH_PARTIES);
        return notificationType;
    }

    private static @NonNull RespondNotificationType createRespondNotificationType(
            List<DocumentTypeItem> documentTypeItems) {
        RespondNotificationType respondNotificationType = new RespondNotificationType();
        respondNotificationType.setRespondNotificationDate("02-JAN-1970");
        respondNotificationType.setRespondNotificationTitle(NOTIFICATION_TITLE);
        respondNotificationType.setRespondNotificationAdditionalInfo("INFO");
        respondNotificationType.setRespondNotificationUploadDocument(documentTypeItems);
        respondNotificationType.setRespondNotificationCmoOrRequest(CASE_MANAGEMENT_ORDER);
        respondNotificationType.setRespondNotificationResponseRequired(YES);
        respondNotificationType.setRespondNotificationWhoRespond(BOTH_PARTIES);
        respondNotificationType.setRespondNotificationCaseManagementMadeBy("Judge");
        respondNotificationType.setRespondNotificationFullName("John Doe");
        respondNotificationType.setRespondNotificationPartyToNotify(BOTH_PARTIES);
        return respondNotificationType;
    }

    @Test
    void testGetRespondNotificationMarkdownAllFields() {
        List<DocumentTypeItem> documentTypeItems = new ArrayList<>();
        DocumentTypeItem documentTypeItem = new DocumentTypeItem();
        documentTypeItem.setValue(createDocument("TEST.PDF", NOTIFICATION_TITLE));
        documentTypeItems.add(documentTypeItem);
        documentTypeItem = new DocumentTypeItem();
        documentTypeItem.setValue(createDocument("TEST2.DOC", "TEST DOC"));
        documentTypeItems.add(documentTypeItem);

        SendNotificationType notificationType = new SendNotificationType();
        notificationType.setDate("01-JAN-1970");
        notificationType.setSendNotificationTitle("title");
        notificationType.setSendNotificationLetter("no");
        notificationType.setSendNotificationUploadDocument(documentTypeItems);
        notificationType.setSendNotificationSubject(List.of("Hearing",
            "Case management orders / requests", "Judgment"));
        notificationType.setSendNotificationAdditionalInfo("info");
        notificationType.setSendNotificationNotify(BOTH_PARTIES);
        notificationType.setSendNotificationCaseManagement("Request");
        notificationType.setSendNotificationResponseTribunal("no");
        notificationType.setSendNotificationWhoCaseOrder("Judge");
        notificationType.setSendNotificationSelectParties(BOTH_PARTIES);
        notificationType.setSendNotificationFullName("John Doe");
        notificationType.setSendNotificationFullName2("John Doe");
        notificationType.setSendNotificationDetails("details");
        notificationType.setSendNotificationRequestMadeBy("Judge");
        
        DynamicFixedListType dynamicFixedListType = mock(DynamicFixedListType.class);
        when(dynamicFixedListType.getSelectedLabel()).thenReturn("1: Hearing - Barnstaple - 16 May 2022 01:00");
        notificationType.setSendNotificationSelectHearing(dynamicFixedListType);

        String uuid = UUID.randomUUID().toString();
        SendNotificationTypeItem notificationTypeItem = new SendNotificationTypeItem();
        notificationTypeItem.setId(uuid);
        notificationTypeItem.setValue(notificationType);

        List<SendNotificationTypeItem> notificationTypeItems = new ArrayList<>();
        notificationTypeItems.add(notificationTypeItem);

        caseData.setSelectNotificationDropdown(DynamicFixedListType.of(DynamicValueType.create(uuid, "")));
        caseData.setSendNotificationCollection(notificationTypeItems);

        String result = respondNotificationService.getNotificationMarkDown(caseData);

        String expected = """
            |  | |\r
            | --- | --- |\r
            | Subject | title |\r
            | Notification | Hearing, Case management orders / requests, Judgment |\r
            | Hearing | 1: Hearing - Barnstaple - 16 May 2022 01:00 |\r
            | Date Sent | 01-JAN-1970 |\r
            | Sent By | Tribunal  |\r
            | Case management order or request | Request |\r
            | Response due | no |\r
            | Party or parties to respond | Both parties |\r
            | Additional Information | info |\r
             | Document |<a href="/documents/6fbf9470-f735-484a-9790-5b246b646fe2/binary" \
            target="_blank">TEST.PDF</a>|\r
            | Description |TEST|\r
            | Document |<a href="/documents/6fbf9470-f735-484a-9790-5b246b646fe2/binary" \
            target="_blank">TEST2.DOC</a>|\r
            | Description |TEST DOC|\r
            | Case management order made by | Judge |\r
            | Name | John Doe |\r
            | Sent to | Both parties |\r
            \r
            """;
        assertEquals(expected, result);
    }

    private void setUpNotifyEmail() {
        RespondentSumType respondentSumType = new RespondentSumType();
        respondentSumType.setRespondentName(RESPONDENT_REPRESENTATIVE_NAME);
        respondentSumType.setRespondentEmail(RESPONDENT_EMAIL);

        caseDetails.setCaseId(CASE_ID);
        caseData =
            CaseDataBuilder.builder()
                .withEthosCaseReference(ETHOS_CASE_REFERENCE)
                .withClaimant(CLAIMANT_NAME)
                .withClaimantType(CLAIMANT_EMAIL)
                .withRespondent(respondentSumType)
                .withRespondentRepresentative(RESPONDENT_REPRESENTATIVE_NAME,
                        RESPONDENT_REPRESENTATIVE_REPRESENTATIVE_LAST_NAME, REPRESENTATIVE_EMAIL)
                .build();
        caseData.setSendNotificationTitle(NOTIFICATION_TITLE);
        ReflectionTestUtils.setField(respondNotificationService,
                NO_RESPONSE_TEMPLATE_ID, NO_RESPONSE_TEMPLATE_ID);
        ReflectionTestUtils.setField(respondNotificationService,
                RESPONSE_TEMPLATE_ID, RESPONSE_TEMPLATE_ID);

    }

    @Test
    void sendNotifyEmailsNoResponseBothParties() {
        setUpNotifyEmail();

        caseData.setRespondNotificationPartyToNotify(BOTH_PARTIES);
        caseData.setRespondNotificationResponseRequired(NO);
        caseData.setEt1OnlineSubmission(YES);
        caseDetails.setCaseData(caseData);
        SendNotificationType sendNotification = SendNotificationType.builder().sendNotificationTitle(NOTIFICATION_TITLE)
                .build();
        when(emailService.getCitizenCaseLink(caseDetails.getCaseId())).thenReturn(CITIZEN_CASE_LINK + CASE_ID);
        when(emailService.getExuiCaseLink(caseDetails.getCaseId())).thenReturn(EXUI_CASE_LINK + CASE_ID);
        respondNotificationService.sendNotifyEmails(caseDetails, sendNotification);
        Map<String, String> expectedMapClaimant = Map.of(
                "caseNumber", ETHOS_CASE_REFERENCE,
                "environmentUrl", CITIZEN_CASE_LINK + CASE_ID,
                "claimant", CLAIMANT_NAME,
                "respondents", RESPONDENT_REPRESENTATIVE_NAME,
                "notificationTitle", NOTIFICATION_TITLE,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_CREATOR + ","
                        + PERSONALISATION_ROLE_CLAIMANT_SOLICITOR);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(NO_RESPONSE_TEMPLATE_ID, CLAIMANT_EMAIL,
                expectedMapClaimant);
        Map<String, String> expectedMapRepresentative = Map.of(
                "caseNumber", ETHOS_CASE_REFERENCE,
                "environmentUrl", EXUI_CASE_LINK + CASE_ID,
                "claimant", CLAIMANT_NAME,
                "respondents", RESPONDENT_REPRESENTATIVE_NAME,
                "notificationTitle", NOTIFICATION_TITLE,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_DEFENDANT + ","
                        + PERSONALISATION_ROLES_RESPONDENT_SOLICITOR_STRING_VALUE);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(NO_RESPONSE_TEMPLATE_ID,
                REPRESENTATIVE_EMAIL, expectedMapRepresentative);
    }

    @Test
    void sendNotifyEmailsNoResponseClaimantOnly() {
        setUpNotifyEmail();

        caseData.setRespondNotificationPartyToNotify(CLAIMANT_ONLY);
        caseData.setRespondNotificationResponseRequired(NO);
        caseData.setEt1OnlineSubmission(YES);
        caseDetails.setCaseData(caseData);
        SendNotificationType sendNotification = SendNotificationType.builder().sendNotificationTitle(NOTIFICATION_TITLE)
                .build();
        when(emailService.getCitizenCaseLink(caseDetails.getCaseId())).thenReturn(CITIZEN_CASE_LINK + CASE_ID);
        respondNotificationService.sendNotifyEmails(caseDetails, sendNotification);
        Map<String, String> expectedMapClaimant = Map.of(
                "caseNumber", ETHOS_CASE_REFERENCE,
                "environmentUrl", CITIZEN_CASE_LINK + CASE_ID,
                "claimant", CLAIMANT_NAME,
                "respondents", RESPONDENT_REPRESENTATIVE_NAME,
                "notificationTitle", NOTIFICATION_TITLE,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_CREATOR + ","
                        + PERSONALISATION_ROLE_CLAIMANT_SOLICITOR);
        verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(NO_RESPONSE_TEMPLATE_ID, CLAIMANT_EMAIL,
                expectedMapClaimant);
        verify(emailService, times(LoggerTestUtils.INTEGER_ZERO)).sendEmail(eq(NO_RESPONSE_TEMPLATE_ID),
            eq(RESPONDENT_EMAIL), any());

    }

    @Test
    void sendNotifyEmailsNoResponseClaimantOnlyMissingEmail() {
        setUpNotifyEmail();

        caseData.setRespondNotificationPartyToNotify(CLAIMANT_ONLY);
        caseData.setRespondNotificationResponseRequired(NO);
        caseData.getClaimantType().setClaimantEmailAddress(null);
        caseDetails.setCaseData(caseData);
        SendNotificationType sendNotification = SendNotificationType.builder().sendNotificationTitle(NOTIFICATION_TITLE)
                .build();
        respondNotificationService.sendNotifyEmails(caseDetails, sendNotification);
        verify(emailService, times(0)).sendEmail(eq(NO_RESPONSE_TEMPLATE_ID),
            eq(CLAIMANT_EMAIL), any());
        verify(emailService, times(0)).sendEmail(eq(NO_RESPONSE_TEMPLATE_ID),
            eq(RESPONDENT_EMAIL), any());

    }

    @Test
    void sendNotifyEmailsResponseRequiredRespondentOnly() {
        setUpNotifyEmail();

        caseData.setRespondNotificationPartyToNotify(RESPONDENT_ONLY);
        caseData.setRespondNotificationResponseRequired(YES);
        caseDetails.setCaseData(caseData);
        SendNotificationType sendNotification = SendNotificationType.builder().sendNotificationTitle(NOTIFICATION_TITLE)
                .build();
        respondNotificationService.sendNotifyEmails(caseDetails, sendNotification);
        verify(emailService, times(0)).sendEmail(eq(RESPONSE_TEMPLATE_ID),
            eq(CLAIMANT_EMAIL), any());
        verify(emailService, times(0)).sendEmail(eq(RESPONSE_TEMPLATE_ID),
            eq(RESPONDENT_EMAIL), any());
        verify(emailService, times(1)).sendEmail(eq(RESPONSE_TEMPLATE_ID),
            eq(REPRESENTATIVE_EMAIL), any());

    }

    @Test
    void sendNotifyEmailsResponseRequiredRespondentOnlyMissingEmail() {
        setUpNotifyEmail();

        caseData.setRespondNotificationPartyToNotify(RESPONDENT_ONLY);
        caseData.setRespondNotificationResponseRequired(YES);
        caseData.getRespondentCollection().getFirst().getValue().setRespondentEmail(null);
        caseDetails.setCaseData(caseData);
        SendNotificationType sendNotification = SendNotificationType.builder().sendNotificationTitle(NOTIFICATION_TITLE)
                .build();
        respondNotificationService.sendNotifyEmails(caseDetails, sendNotification);
        verify(emailService, times(0)).sendEmail(eq(RESPONSE_TEMPLATE_ID),
            eq(CLAIMANT_EMAIL), any());
        verify(emailService, times(0)).sendEmail(eq(RESPONSE_TEMPLATE_ID),
            eq(RESPONDENT_EMAIL), any());

    }

    @Test
    void validateInput_shouldReturnNoError_whenPartyToRespondIsNull() {
        caseData.setRespondNotificationWhoRespond(null);
        caseData.setRespondNotificationPartyToNotify(CLAIMANT_ONLY);
        List<String> errors = respondNotificationService.validateInput(caseData);
        assertThat(errors).isEmpty();
    }

    @Test
    void validateInput_shouldReturnNoError_whenPartyToNotifyIsBothParties() {
        caseData.setRespondNotificationWhoRespond(CLAIMANT_ONLY);
        caseData.setRespondNotificationPartyToNotify(BOTH_PARTIES);
        List<String> errors = respondNotificationService.validateInput(caseData);
        assertThat(errors).isEmpty();
    }

    @Test
    void validateInput_shouldReturnError_whenPartyToNotifyDoesNotMatchPartyToRespond() {
        caseData.setRespondNotificationWhoRespond(CLAIMANT_ONLY);
        caseData.setRespondNotificationPartyToNotify(RESPONDENT_ONLY);
        List<String> errors = respondNotificationService.validateInput(caseData);
        assertThat(errors).hasSize(1);
        assertThat(errors.getFirst()).isEqualTo(ERROR_MSG_PARTY_TO_NOTIFY_MUST_INCLUDE_SELECTED);
    }
}
