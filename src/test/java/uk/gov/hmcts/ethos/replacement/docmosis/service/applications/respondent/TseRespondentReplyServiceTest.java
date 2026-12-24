package uk.gov.hmcts.ethos.replacement.docmosis.service.applications.respondent;

import lombok.SneakyThrows;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;
import uk.gov.hmcts.ecm.common.helpers.UtilHelper;
import uk.gov.hmcts.ecm.common.idam.models.UserDetails;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicValueType;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.DocumentInfo;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTseApplicationType;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTseApplicationTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.TseRespondTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.ClaimantHearingPreference;
import uk.gov.hmcts.et.common.model.ccd.types.DocumentType;
import uk.gov.hmcts.et.common.model.ccd.types.TseRespondType;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.HelperTest;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.applications.TseHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.DocumentManagementService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.EmailService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.FeatureToggleService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.TornadoService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.UserIdamService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.applications.TseService;
import uk.gov.hmcts.ethos.replacement.docmosis.test.utils.LoggerTestUtils;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.DocumentFixtures;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.EmailUtils;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.core.Is.is;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.CLAIMANT_TITLE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NOT_STARTED_YET;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.OPEN_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.RESPONDENT_TITLE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.UPDATED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.WAITING_FOR_THE_TRIBUNAL;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ecm.common.model.helper.DocumentConstants.WITHDRAWAL_SETTLED;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.APPLICATION_TYPE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.CASE_NUMBER;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.CLAIMANT;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.ENGLISH_LANGUAGE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.LINK_TO_CITIZEN_HUB;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.LINK_TO_DOCUMENT;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.LINK_TO_EXUI;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CCD_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_EXPECTED_ROLE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_SHOULD_CHECK_ACCESS;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CLAIMANT_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CREATOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.RESPONDENTS;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.SHORT_TEXT;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.WELSH_LANGUAGE;
import static uk.gov.hmcts.ethos.replacement.docmosis.utils.DocumentTypeItemUtil.createSupportingMaterial;
import static uk.gov.hmcts.ethos.replacement.docmosis.utils.TseApplicationUtil.getGenericTseApplicationTypeItem;

@ExtendWith(SpringExtension.class)
class TseRespondentReplyServiceTest {
    @MockitoBean
    private TornadoService tornadoService;
    @MockitoBean
    private UserIdamService userIdamService;
    @MockitoBean
    private TseService tseService;
    @MockitoBean
    private RespondentTellSomethingElseService respondentTellSomethingElseService;
    @MockitoBean
    private DocumentManagementService documentManagementService;
    @MockitoBean
    private TseRespondentReplyService tseRespondentReplyService;
    @MockitoBean
    private FeatureToggleService featureToggleService;

    private static final String TEST_CUI_URL = "citizenUrl";
    private static final String ETHOS_CASE_REFERENCE = "600001/2026";
    private static final String CASE_ID = "1234567890123456";
    private static final String WITHDRAW_MY_CLAIM = "Withdraw all/part of claim";
    private static final String WITHDRAW_MY_CLAIM_CY = "Tynnu’r cyfan/rhan o’r hawliad yn ôl";
    private static final String RESPONSE = "response";

    private static final String TSE_RESPONDENT_RESPONSE_TEMPLATE_ID_FIELD_NAME = "tseRespondentResponseTemplateId";
    private static final String TSE_RESPONDENT_RESPONSE_TEMPLATE_ID = "dec79c11-2c02-481d-aed8-6f013667cdf5";
    private static final String CY_TSE_RESPONDENT_RESPONSE_TEMPLATE_ID_FIELD_NAME = "cyTseRespondentResponseTemplateId";
    private static final String CY_TSE_RESPONDENT_RESPONSE_TEMPLATE_ID = "c7fc31e8-9370-405a-8b2e-cf5ce99f39b7";
    private static final String ACKNOWLEDGEMENT_RULE_92_NO_EMAIL_TEMPLATE_ID_FIELD_NAME =
            "acknowledgementRule92NoEmailTemplateId";
    private static final String ACKNOWLEDGEMENT_RULE_92_NO_EMAIL_TEMPLATE_ID = "d647a4c5-5859-42f6-96a6-30d57c0e98c2";
    private static final String ACKNOWLEDGEMENT_RULE_92_YES_EMAIL_TEMPLATE_ID_FIELD_NAME =
            "acknowledgementRule92YesEmailTemplateId";
    private static final String ACKNOWLEDGEMENT_RULE_92_YES_EMAIL_TEMPLATE_ID = "232f1fbe-3a7f-44cd-926b-bfa192c25ac4";
    private static final String REPLY_TO_TRIBUNAL_EMAIL_TO_TRIBUNAL_TEMPLATE_ID_FIELD_NAME =
            "replyToTribunalEmailToTribunalTemplateId";
    private static final String REPLY_TO_TRIBUNAL_EMAIL_TO_TRIBUNAL_TEMPLATE_ID =
            "c2f72be8-541c-4bcc-b213-42557976dc39";
    private static final String REPLY_TO_TRIBUNAL_EMAIL_TO_CLAIMANT_TEMPLATE_ID_FIELD_NAME =
            "replyToTribunalEmailToClaimantTemplateId";
    private static final String REPLY_TO_TRIBUNAL_EMAIL_TO_CLAIMANT_TEMPLATE_ID =
            "70aa4caa-f074-4abd-ab22-4f9fe570fb1e";
    private static final String REPLY_TO_TRIBUNAL_ACK_EMAIL_TO_LR_RULE_92_YES_TEMPLATE_ID_FIELD_NAME =
            "replyToTribunalAckEmailToLRRule92YesTemplateId";
    private static final String REPLY_TO_TRIBUNAL_ACK_EMAIL_TO_LR_RULE_92_YES_TEMPLATE_ID =
            "f75316e7-29b4-49e1-b04e-02241f69b649";
    private static final String REPLY_TO_TRIBUNAL_ACK_EMAIL_TO_LR_RULE_92_NO_TEMPLATE_ID_FIELD_NAME =
            "replyToTribunalAckEmailToLRRule92NoTemplateId";
    private static final String REPLY_TO_TRIBUNAL_ACK_EMAIL_TO_LR_RULE_92_NO_TEMPLATE_ID =
            "376fb37d-d563-42f2-89f0-3165a4777447";

    private EmailService emailService;
    private UserDetails userDetails;
    private CaseData caseData;
    private MockedStatic<TseHelper> mockStatic;
    private GenericTseApplicationType genericTseApplicationType;

    @BeforeEach
    void setUp() throws IOException {
        emailService = spy(new EmailUtils());
        tseRespondentReplyService = new TseRespondentReplyService(tornadoService, emailService, userIdamService,
                respondentTellSomethingElseService, tseService, documentManagementService, featureToggleService);

        userDetails = HelperTest.getUserDetails();
        when(featureToggleService.isWorkAllocationEnabled()).thenReturn(true);
        when(userIdamService.getUserDetails(anyString())).thenReturn(userDetails);
        when(tornadoService.generateEventDocumentBytes(any(), any(), any())).thenReturn(new byte[]{});
        doNothing().when(emailService).sendEmail(any(), any(), any());
        mockStatic = mockStatic(TseHelper.class, Mockito.CALLS_REAL_METHODS);
        caseData = CaseDataBuilder.builder()
                .withEthosCaseReference(ETHOS_CASE_REFERENCE)
                .withClaimantType("person@email.com")
                .withClaimant("claimant")
                .withRespondent("respondent", YES, "01-Jan-2003", false)
                .build();

        genericTseApplicationType = GenericTseApplicationType.builder().applicant(CLAIMANT_TITLE)
                .date("13 December 2022").dueDate("20 December 2022").type(WITHDRAW_MY_CLAIM)
                .copyToOtherPartyYesOrNo(YES).details("Text").applicationState("notStartedYet")
                .number("1").responsesCount("0").status(OPEN_STATE).build();

        GenericTseApplicationTypeItem genericTseApplicationTypeItem = GenericTseApplicationTypeItem.builder()
                .id(UUID.randomUUID().toString()).value(genericTseApplicationType).build();

        caseData.setGenericTseApplicationCollection(List.of(genericTseApplicationTypeItem));

        caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
        caseData.getTseRespondSelectApplication().setValue(DynamicValueType.create("1", ""));

        caseData.setClaimant("Claimant LastName");
        ReflectionTestUtils.setField(tseRespondentReplyService, TSE_RESPONDENT_RESPONSE_TEMPLATE_ID_FIELD_NAME,
                TSE_RESPONDENT_RESPONSE_TEMPLATE_ID);
        ReflectionTestUtils.setField(tseRespondentReplyService, CY_TSE_RESPONDENT_RESPONSE_TEMPLATE_ID_FIELD_NAME,
                CY_TSE_RESPONDENT_RESPONSE_TEMPLATE_ID);
        ReflectionTestUtils.setField(tseRespondentReplyService, ACKNOWLEDGEMENT_RULE_92_NO_EMAIL_TEMPLATE_ID_FIELD_NAME,
                ACKNOWLEDGEMENT_RULE_92_NO_EMAIL_TEMPLATE_ID);
        ReflectionTestUtils.setField(tseRespondentReplyService,
                ACKNOWLEDGEMENT_RULE_92_YES_EMAIL_TEMPLATE_ID_FIELD_NAME,
                ACKNOWLEDGEMENT_RULE_92_YES_EMAIL_TEMPLATE_ID);
        ReflectionTestUtils.setField(tseRespondentReplyService,
                REPLY_TO_TRIBUNAL_EMAIL_TO_TRIBUNAL_TEMPLATE_ID_FIELD_NAME,
                REPLY_TO_TRIBUNAL_EMAIL_TO_TRIBUNAL_TEMPLATE_ID);
        ReflectionTestUtils.setField(tseRespondentReplyService,
                REPLY_TO_TRIBUNAL_EMAIL_TO_CLAIMANT_TEMPLATE_ID_FIELD_NAME,
                REPLY_TO_TRIBUNAL_EMAIL_TO_CLAIMANT_TEMPLATE_ID);
        ReflectionTestUtils.setField(tseRespondentReplyService,
                REPLY_TO_TRIBUNAL_ACK_EMAIL_TO_LR_RULE_92_YES_TEMPLATE_ID_FIELD_NAME,
                REPLY_TO_TRIBUNAL_ACK_EMAIL_TO_LR_RULE_92_YES_TEMPLATE_ID);
        ReflectionTestUtils.setField(tseRespondentReplyService,
                REPLY_TO_TRIBUNAL_ACK_EMAIL_TO_LR_RULE_92_NO_TEMPLATE_ID_FIELD_NAME,
                REPLY_TO_TRIBUNAL_ACK_EMAIL_TO_LR_RULE_92_NO_TEMPLATE_ID);
    }

    @AfterEach
    void tearDown() {
        if (!mockStatic.isClosed()) {
            mockStatic.close();
        }
    }

    @ParameterizedTest
    @MethodSource("changeApplicationState")
    void changeApplicationState(String applicant, String respondentResponseRequired, String result) {
        genericTseApplicationType.setApplicant(applicant);
        genericTseApplicationType.setRespondentResponseRequired(respondentResponseRequired);

        tseRespondentReplyService.updateApplicationState(caseData);

        assertThat(genericTseApplicationType.getApplicationState()).isEqualTo(result);
    }

    private static Stream<Arguments> changeApplicationState() {
        return Stream.of(
                Arguments.of(CLAIMANT_TITLE, NO, UPDATED),
                Arguments.of(CLAIMANT_TITLE, YES, WAITING_FOR_THE_TRIBUNAL),
                Arguments.of(RESPONDENT_TITLE, NO, NOT_STARTED_YET),
                Arguments.of(RESPONDENT_TITLE, YES, UPDATED)

        );
    }

    @Nested
    class SaveReplyToApplication {
        @Test
        void savesReplyCorrectly() {
            caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
            caseData.getTseRespondSelectApplication().setValue(DynamicValueType.create("1", ""));

            caseData.setTseResponseText("ResponseText");
            caseData.setTseResponseSupportingMaterial(createSupportingMaterial());

            caseData.setTseResponseHasSupportingMaterial(YES);
            caseData.setTseResponseCopyToOtherParty(NO);
            caseData.setTseResponseCopyNoGiveDetails("It's a secret");

            tseRespondentReplyService.saveReplyToApplication(caseData, false);

            TseRespondType replyType = caseData.getGenericTseApplicationCollection().getFirst()
                    .getValue().getRespondCollection().getFirst().getValue();

            String dateNow = UtilHelper.formatCurrentDate(LocalDate.now());

            assertThat(replyType.getDate()).isEqualTo(dateNow);
            assertThat(replyType.getResponse()).isEqualTo("ResponseText");
            assertThat(replyType.getCopyNoGiveDetails()).isEqualTo("It's a secret");
            assertThat(replyType.getHasSupportingMaterial()).isEqualTo(YES);
            assertThat(replyType.getCopyToOtherParty()).isEqualTo(NO);
            assertThat(replyType.getFrom()).isEqualTo(RESPONDENT_TITLE);
            assertThat(replyType.getSupportingMaterial().getFirst().getValue().getUploadedDocument()
                    .getDocumentFilename()).isEqualTo("image.png");

            // WA properties
            String dateTimeParsedForTesting = UtilHelper.formatCurrentDate(
                LocalDateTime.parse(replyType.getDateTime()).toLocalDate()
            );
            assertThat(dateTimeParsedForTesting).isEqualTo(dateNow);
            assertThat(replyType.getApplicationType()).isEqualTo(WITHDRAW_MY_CLAIM);
        }

        @Test
        void saveReplyToApplication_withTribunalResponse_setRespondentResponseRequired() {
            GenericTseApplicationTypeItem genericTseApplicationTypeItem = getGenericTseApplicationTypeItem(NO);
            caseData.setGenericTseApplicationCollection(List.of(genericTseApplicationTypeItem));

            caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
            caseData.getTseRespondSelectApplication().setValue(DynamicValueType.create("1", ""));

            caseData.setTseResponseText("ResponseText");
            caseData.setTseResponseSupportingMaterial(createSupportingMaterial());

            caseData.setTseResponseHasSupportingMaterial(YES);
            caseData.setTseResponseCopyToOtherParty(NO);
            caseData.setTseResponseCopyNoGiveDetails("It's a secret");

            tseRespondentReplyService.saveReplyToApplication(caseData, true);

            String respondentResponseRequired = caseData.getGenericTseApplicationCollection().getFirst()
                    .getValue().getRespondentResponseRequired();

            assertThat(respondentResponseRequired).isEqualTo(NO);
        }
    }

    @ParameterizedTest
    @MethodSource("sendRespondingToApplicationEmails")
    void sendRespondingToApplicationEmails(String rule92) {
        mockStatic.close();
        caseData.setTseResponseCopyToOtherParty(rule92);
        caseData.setClaimantHearingPreference(new ClaimantHearingPreference());
        caseData.getClaimantHearingPreference().setContactLanguage(ENGLISH_LANGUAGE);
        when(featureToggleService.isWelshEnabled()).thenReturn(false);

        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(CASE_ID);
        caseDetails.setCaseData(caseData);

        tseRespondentReplyService.sendRespondingToApplicationEmails(caseDetails, "userToken");
        Map<String, Object> acknowledgementPersonalisation = Map.of(
                RESPONDENTS, "respondent",
                LINK_TO_EXUI, "exuiUrl1234567890123456",
                CASE_NUMBER, ETHOS_CASE_REFERENCE,
                SHORT_TEXT, WITHDRAW_MY_CLAIM,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                CLAIMANT, "Claimant LastName",
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, NO
        );
        if (YES.equals(rule92)) {
            Map<String, Object> claimantPersonalisation = new HashMap<>(Map.of(
                    RESPONDENTS, "respondent",
                    APPLICATION_TYPE, WITHDRAW_MY_CLAIM,
                    CASE_NUMBER, ETHOS_CASE_REFERENCE,
                    RESPONSE, StringUtils.EMPTY,
                    LINK_TO_DOCUMENT,
                    "{\"file\":\"\",\"filename\":null,\"confirm_email_before_download\":true,\"retention_period\""
                            + ":\"52 weeks\"}",
                    PERSONALISATION_KEY_CASE_ID, CASE_ID,
                    LINK_TO_CITIZEN_HUB, "citizenUrl1234567890123456",
                    CLAIMANT, "Claimant LastName",
                    PERSONALISATION_KEY_CCD_ID, CASE_ID
            ));
            claimantPersonalisation.put(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES);
            claimantPersonalisation.put(PERSONALISATION_KEY_EXPECTED_ROLE, List.of(PERSONALISATION_ROLE_CREATOR,
                    PERSONALISATION_ROLE_CLAIMANT_SOLICITOR));
            verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(TSE_RESPONDENT_RESPONSE_TEMPLATE_ID,
                    caseData.getClaimantType().getClaimantEmailAddress(), claimantPersonalisation);
            verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                    ACKNOWLEDGEMENT_RULE_92_YES_EMAIL_TEMPLATE_ID, userDetails.getEmail(),
                    acknowledgementPersonalisation);
        }

        if (NO.equals(rule92)) {
            verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                    ACKNOWLEDGEMENT_RULE_92_NO_EMAIL_TEMPLATE_ID, userDetails.getEmail(),
                    acknowledgementPersonalisation);
        }
    }

    private static Stream<Arguments> sendRespondingToApplicationEmails() {
        return Stream.of(
                Arguments.of(YES),
                Arguments.of(NO)
        );
    }

    @ParameterizedTest
    @MethodSource("sendRespondingToApplicationEmails")
    void sendRespondingToApplicationEmails_welshEnabled(String rule92) {
        mockStatic.close();
        caseData.setTseResponseCopyToOtherParty(rule92);
        caseData.setClaimantHearingPreference(new ClaimantHearingPreference());
        caseData.getClaimantHearingPreference().setContactLanguage(WELSH_LANGUAGE);
        when(featureToggleService.isWelshEnabled()).thenReturn(true);

        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(CASE_ID);
        caseDetails.setCaseData(caseData);

        tseRespondentReplyService.sendRespondingToApplicationEmails(caseDetails, "userToken");

        Map<String, Object> acknowledgementPersonalisation = new HashMap<>(Map.of(
                RESPONDENTS, "respondent",
                LINK_TO_EXUI, "exuiUrl1234567890123456",
                CASE_NUMBER, ETHOS_CASE_REFERENCE,
                SHORT_TEXT, WITHDRAW_MY_CLAIM,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                CLAIMANT, "Claimant LastName",
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, NO
        ));
        if (YES.equals(rule92)) {
            Map<String, Object> claimantPersonalisation = new HashMap<>(Map.of(
                    RESPONDENTS, "respondent",
                    APPLICATION_TYPE, WITHDRAW_MY_CLAIM_CY,
                    CASE_NUMBER, ETHOS_CASE_REFERENCE,
                    RESPONSE, StringUtils.EMPTY,
                    LINK_TO_DOCUMENT,
                    "{\"file\":\"\",\"filename\":null,\"confirm_email_before_download\":true,\"retention_period\""
                            + ":\"52 weeks\"}",
                    PERSONALISATION_KEY_CASE_ID, CASE_ID,
                    LINK_TO_CITIZEN_HUB, "citizenUrl1234567890123456?lng=cy",
                    CLAIMANT, "Claimant LastName",
                    PERSONALISATION_KEY_CCD_ID, CASE_ID
            ));
            claimantPersonalisation.put(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES);
            claimantPersonalisation.put(PERSONALISATION_KEY_EXPECTED_ROLE, List.of(PERSONALISATION_ROLE_CREATOR,
                    PERSONALISATION_ROLE_CLAIMANT_SOLICITOR));
            verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(CY_TSE_RESPONDENT_RESPONSE_TEMPLATE_ID,
                    caseData.getClaimantType().getClaimantEmailAddress(), claimantPersonalisation);
            verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                    ACKNOWLEDGEMENT_RULE_92_YES_EMAIL_TEMPLATE_ID, userDetails.getEmail(),
                    acknowledgementPersonalisation);
        }

        if (NO.equals(rule92)) {
            verify(emailService, times(LoggerTestUtils.INTEGER_ONE)).sendEmail(
                    ACKNOWLEDGEMENT_RULE_92_NO_EMAIL_TEMPLATE_ID, userDetails.getEmail(),
                    acknowledgementPersonalisation);
        }
    }

    @Test
    @SneakyThrows
    void addTseRespondentReplyPdfToDocCollection() {
        when(tornadoService.generateEventDocument(any(), anyString(), anyString(), anyString()))
                .thenReturn(new DocumentInfo());
        when(documentManagementService.addDocumentToDocumentField(any()))
                .thenReturn(DocumentFixtures.getUploadedDocumentType());
        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(CASE_ID);
        caseData.setTseResponseSupportingMaterial(createSupportingMaterial());
        caseDetails.setCaseData(caseData);
        caseDetails.setCaseTypeId(ENGLANDWALES_CASE_TYPE_ID);

        tseRespondentReplyService.addTseRespondentReplyPdfToDocCollection(caseData, "testUserToken",
                caseDetails.getCaseTypeId());

        assertThat(caseData.getDocumentCollection().size(), is(2));
        assertThat(caseData.getDocumentCollection().getFirst().getValue().getTopLevelDocuments(),
                is(WITHDRAWAL_SETTLED));
    }

    @ParameterizedTest
    @MethodSource("sendRespondingToTribunalEmails")
    void sendRespondingToTribunalEmails(String rule92) {
        mockStatic.close();
        caseData.setTseResponseCopyToOtherParty(rule92);

        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(CASE_ID);
        caseDetails.setCaseData(caseData);

        Map<String, String> claimantPersonalisation = Map.of(
                CASE_NUMBER, ETHOS_CASE_REFERENCE,
                LINK_TO_CITIZEN_HUB, TEST_CUI_URL + CASE_ID,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_CREATOR + ","
                        + PERSONALISATION_ROLE_CLAIMANT_SOLICITOR);

        tseRespondentReplyService.sendRespondingToTribunalEmails(caseDetails, "token");
        if (YES.equals(rule92)) {
            verify(emailService, times(LoggerTestUtils.INTEGER_ONE))
                    .sendEmail(REPLY_TO_TRIBUNAL_EMAIL_TO_CLAIMANT_TEMPLATE_ID,
                            caseData.getClaimantType().getClaimantEmailAddress(),
                            claimantPersonalisation);
        }

        Map<String, Object> acknowledgementPersonalisation = Map.of(CASE_NUMBER, ETHOS_CASE_REFERENCE,
                CLAIMANT, "Claimant LastName",
                RESPONDENTS, "respondent",
                SHORT_TEXT, "Withdraw all/part of claim",
                LINK_TO_EXUI, "exuiUrl1234567890123456",
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_CCD_ID, CASE_ID,
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, NO
        );
        String acknowledgementTemplateId = YES.equals(rule92)
                ? REPLY_TO_TRIBUNAL_ACK_EMAIL_TO_LR_RULE_92_YES_TEMPLATE_ID
                : REPLY_TO_TRIBUNAL_ACK_EMAIL_TO_LR_RULE_92_NO_TEMPLATE_ID;
        verify(emailService)
                .sendEmail(acknowledgementTemplateId, userDetails.getEmail(), acknowledgementPersonalisation);
    }

    private static Stream<Arguments> sendRespondingToTribunalEmails() {
        return Stream.of(
                Arguments.of(YES),
                Arguments.of(NO)
        );
    }

    @Test
    void resetReplyToApplicationPage_resetsData() {
        caseData.setTseResponseCopyToOtherParty(YES);
        caseData.setTseResponseCopyNoGiveDetails(YES);
        caseData.setTseResponseText(YES);
        caseData.setTseResponseIntro(YES);
        caseData.setTseResponseTable(YES);
        caseData.setTseResponseHasSupportingMaterial(YES);
        caseData.setTseResponseSupportingMaterial(createSupportingMaterial());
        caseData.setTseRespondingToTribunal(YES);
        caseData.setTseRespondingToTribunalText(YES);

        tseRespondentReplyService.resetReplyToApplicationPage(caseData);

        assertNull(caseData.getTseResponseText());
        assertNull(caseData.getTseResponseIntro());
        assertNull(caseData.getTseResponseTable());
        assertNull(caseData.getTseResponseHasSupportingMaterial());
        assertNull(caseData.getTseResponseSupportingMaterial());
        assertNull(caseData.getTseResponseCopyToOtherParty());
        assertNull(caseData.getTseResponseCopyNoGiveDetails());
        assertNull(caseData.getTseRespondingToTribunal());
        assertNull(caseData.getTseRespondingToTribunalText());
    }

    @Test
    void initialResReplyToTribunalTableMarkUp() {
        List<String[]> strings = new ArrayList<>();
        strings.add(new String[] {"applicationDetails", ""});
        when(tseService.getApplicationDetailsRows(any(), any(), anyBoolean())).thenReturn(strings);

        List<String[]> formattedApplicationResponses = new ArrayList<>();
        formattedApplicationResponses.add(new String[] {"responses", ""});
        when(tseService.formatApplicationResponses(any(), any(), anyBoolean()))
            .thenReturn(formattedApplicationResponses);

        tseRespondentReplyService.initialResReplyToTribunalTableMarkUp(caseData, "token");

        assertThat(caseData.getTseResponseTable(),
            is("|Application||\r\n|--|--|\r\n|applicationDetails||\r\n|responses||\r\n"));
        assertThat(caseData.getTseRespondingToTribunal(), is(YES));
    }

    @ParameterizedTest
    @MethodSource("validateInput")
    void validateInput(String responseText, String respondingToTribunalText,
                       String supportingMaterial, int expectedErrorCount) {
        caseData.setTseResponseText(responseText);
        caseData.setTseRespondingToTribunalText(respondingToTribunalText);
        caseData.setTseResponseHasSupportingMaterial(supportingMaterial);

        List<String> errors = tseRespondentReplyService.validateInput(caseData);

        assertThat(errors.size(), is(expectedErrorCount));
    }

    private static Stream<Arguments> validateInput() {
        return Stream.of(
                Arguments.of(null, null, YES, 0),
                Arguments.of("testResponseText", null, NO, 0),
                Arguments.of("testResponseText", null, YES, 0),
                Arguments.of(null, "respondingToTribunalText", NO, 0),
                Arguments.of(null, "respondingToTribunalText", YES, 0),
                Arguments.of(null, null, NO, 1)
        );
    }

    @ParameterizedTest
    @MethodSource("isRespondingToTribunal")
    void isRespondingToTribunal(boolean respondentResponseRequired, boolean isRespondingToTribunal) {
        caseData.setTseRespondSelectApplication(
                DynamicFixedListType.of(DynamicValueType.create("1", "test")));

        mockStatic.when(() -> TseHelper.getRespondentSelectedApplicationType(any()))
                .thenReturn(getApplicationType(respondentResponseRequired));

        assertThat(tseRespondentReplyService.isRespondingToTribunal(caseData), is(isRespondingToTribunal));
    }

    private static Stream<Arguments> isRespondingToTribunal() {
        return Stream.of(
                Arguments.of(true, true),
                Arguments.of(false, false)
        );
    }

    @Test
    void updateResponseDocsBinaryUrl() {
        UploadedDocumentType uploadedDocumentType = UploadedDocumentType.builder()
                .documentUrl("http://localhost:8080/documents/123")
                .documentBinaryUrl("http://localhost:8080/documents/123")
                .documentFilename("test.pdf")
                .build();
        DocumentType documentType = DocumentType.builder()
                .uploadedDocument(uploadedDocumentType)
                .build();

        TseRespondTypeItem tseRespondTypeItem = TseRespondTypeItem.builder()
                .id(UUID.randomUUID().toString())
                .value(TseRespondType.builder()
                        .supportingMaterial(Collections.singletonList(GenericTypeItem.<DocumentType>builder()
                                .value(documentType)
                                .build()))
                        .build())
                .build();

        GenericTseApplicationTypeItem genericTseApplicationTypeItem = GenericTseApplicationTypeItem.builder()
                .id(UUID.randomUUID().toString())
                .value(GenericTseApplicationType.builder()
                        .respondCollection(Collections.singletonList(tseRespondTypeItem))
                        .build())
                .build();

        caseData.setGenericTseApplicationCollection(Collections.singletonList(genericTseApplicationTypeItem));
        tseRespondentReplyService.updateResponseDocsBinaryUrl(caseData);
        assertThat(caseData.getGenericTseApplicationCollection().getFirst().getValue()
                .getRespondCollection().getFirst().getValue()
                .getSupportingMaterial().getFirst().getValue()
                .getUploadedDocument().getDocumentBinaryUrl()).endsWith("/binary");
    }

    private GenericTseApplicationType getApplicationType(boolean respondentResponseRequired) {
        return GenericTseApplicationType.builder()
                .respondentResponseRequired(respondentResponseRequired ? YES : NO).build();
    }
}
