package uk.gov.hmcts.ethos.replacement.docmosis.helpers.applications;

import com.fasterxml.jackson.core.JsonProcessingException;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import uk.gov.hmcts.ecm.common.helpers.UtilHelper;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicValueType;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTseApplicationType;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTseApplicationTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.TseRespondTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.TseStatusTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.ClaimantHearingPreference;
import uk.gov.hmcts.et.common.model.ccd.types.DocumentType;
import uk.gov.hmcts.et.common.model.ccd.types.TseRespondType;
import uk.gov.hmcts.et.common.model.ccd.types.TseStatusType;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.ethos.replacement.docmosis.service.FeatureToggleService;
import uk.gov.hmcts.ethos.replacement.docmosis.test.utils.LoggerTestUtils;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.UploadedDocumentBuilder;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;
import uk.gov.hmcts.ethos.utils.TseApplicationBuilder;
import uk.gov.service.notify.NotificationClient;
import uk.gov.service.notify.NotificationClientException;
import uk.gov.service.notify.RetentionPeriodDuration;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.OPEN_STATE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.RESPONDENT_TITLE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.TSE_APP_POSTPONE_A_HEARING;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.UPDATED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.et.common.model.ccd.types.citizenhub.ClaimantTse.CY_RESPONDING_TO_APP_TYPE_MAP;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.ENGLISH_LANGUAGE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.EXUI_CASE_DETAILS_LINK;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.LINK_TO_DOCUMENT;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CCD_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CLAIMANT_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CREATOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_DEFENDANT;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.WELSH_LANGUAGE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.WELSH_LANGUAGE_PARAM;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.applications.TseHelper.getClaimantRepSelectedApplicationType;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.applications.TseHelper.getRespondentSelectedApplicationType;
import static uk.gov.hmcts.ethos.replacement.docmosis.utils.TseApplicationUtil.getGenericTseApplicationTypeItem;

@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
class TseHelperTest {
    private static final DynamicValueType SELECT_APPLICATION = DynamicValueType.create("1", "");

    private CaseData caseData;
    private GenericTseApplicationTypeItem genericTseApplicationTypeItem;
    @Mock
    private FeatureToggleService featureToggleService;

    private static final String TEST_CASE_ID = "1234567890123456";
    private static final String TEST_ETHOS_CASE_NUMBER = "6000001/2026";
    private static final String CLAIMANT_NAME = "First Last";
    private static final String RESPONDENT_NAME = "Respondent Name";
    private static final String RECEIVED_DATE = "13 December 2022";
    private static final String DUE_DATE = "20 December 2022";
    private static final String CLAIMANT_FIRST_NAMES = "First";
    private static final String CLAIMANT_LAST_NAME = "Last";
    private static final String APPLICATION_TYPE = "Withdraw my claim";
    private static final String APPLICATION_DETAILS = "Text";
    private static final String APPLICATION_NUMBER = "1";
    private static final String RESPONSE_COUNT = "0";
    private static final String DOCUMENT_UUID = "e67fae0a-7a75-4f45-abc8-6f9d2a79801f";
    private static final String TEST_DOCUMENT_NAME = "image.png";

    @BeforeEach
    void setUp() {
        caseData = CaseDataBuilder.builder()
            .withClaimantIndType(CLAIMANT_FIRST_NAMES, CLAIMANT_LAST_NAME)
            .withEthosCaseReference(TEST_ETHOS_CASE_NUMBER)
            .withClaimant(CLAIMANT_NAME)
            .withRespondent(RESPONDENT_NAME, YES, RECEIVED_DATE, false)
            .build();

        GenericTseApplicationType build = TseApplicationBuilder.builder().withApplicant(RESPONDENT_TITLE)
                .withDate(RECEIVED_DATE).withDue(DUE_DATE).withType(APPLICATION_TYPE)
                .withCopyToOtherPartyYesOrNo(YES).withDetails(APPLICATION_DETAILS).withNumber(APPLICATION_NUMBER)
                .withResponsesCount(RESPONSE_COUNT).withStatus(OPEN_STATE).build();

        genericTseApplicationTypeItem = new GenericTseApplicationTypeItem();
        genericTseApplicationTypeItem.setId(UUID.randomUUID().toString());
        genericTseApplicationTypeItem.setValue(build);
        caseData.setGenericTseApplicationCollection(List.of(genericTseApplicationTypeItem));
    }

    @Test
    void populateSelectApplicationDropdown_withEmptyList_doesNothing() {
        caseData.setGenericTseApplicationCollection(null);
        DynamicFixedListType actual = TseHelper.populateRespondentSelectApplication(caseData);
        assertNull(actual);
    }

    @Test
    void populateSelectApplicationDropdown_withAnApplication_returnsDynamicList() {
        DynamicFixedListType actual = TseHelper.populateRespondentSelectApplication(caseData);
        assertThat(actual).isNotNull();
        assertThat(actual.getListItems()).hasSize(LoggerTestUtils.INTEGER_ONE);
    }

    @Test
    void populateClaimantRepSelectApplicationDropdown_withEmptyList_doesNothing() {
        caseData.setGenericTseApplicationCollection(null);
        DynamicFixedListType actual = TseHelper.populateClaimantRepSelectApplication(caseData);
        assertNull(actual);
    }

    @Test
    void populateClaimantRepSelectApplicationDropdown_withAnApplication_returnsDynamicList() {
        DynamicFixedListType actual = TseHelper.populateClaimantRepSelectApplication(caseData);
        assertThat(actual).isNotNull();
        assertThat(actual.getListItems()).hasSize(LoggerTestUtils.INTEGER_ONE);
    }

    @ParameterizedTest
    @MethodSource("populateSelectApplicationDropdownHasTribunalResponse")
    void populateSelectApplicationDropdownHasTribunalResponse(String respondentResponseRequired,
                                                              int numberOfApplication) {
        genericTseApplicationTypeItem = getGenericTseApplicationTypeItem(
            respondentResponseRequired);
        caseData.setGenericTseApplicationCollection(List.of(genericTseApplicationTypeItem));

        DynamicFixedListType actual = TseHelper.populateRespondentSelectApplication(caseData);
        assertThat(actual).isNotNull();
        assertThat(actual.getListItems()).hasSize(numberOfApplication);
    }

    private static Stream<Arguments> populateSelectApplicationDropdownHasTribunalResponse() {
        return Stream.of(
            Arguments.of(NO, LoggerTestUtils.INTEGER_ZERO),
            Arguments.of(null, LoggerTestUtils.INTEGER_ZERO),
            Arguments.of(YES, LoggerTestUtils.INTEGER_ONE)
        );
    }

    @Test
    void populateSelectApplicationDropdown_withAnApplication_returnsEmpty() {
        GenericTseApplicationType build = TseApplicationBuilder.builder().withApplicant(RESPONDENT_TITLE)
            .withDate(RECEIVED_DATE).withDue("20 December 2022").withType("Order a witness to attend")
            .withDetails("Text").withNumber("1")
            .withResponsesCount("0").withStatus(OPEN_STATE).build();

        genericTseApplicationTypeItem = new GenericTseApplicationTypeItem();
        genericTseApplicationTypeItem.setId(UUID.randomUUID().toString());
        genericTseApplicationTypeItem.setValue(build);
        CaseData caseData1 = CaseDataBuilder.builder()
                .withClaimantIndType("First", "Last")
                .withEthosCaseReference(TEST_ETHOS_CASE_NUMBER)
                .withClaimant("First Last")
                .withRespondent("Respondent Name", YES, RECEIVED_DATE, false)
                .build();
        caseData1.setGenericTseApplicationCollection(List.of(genericTseApplicationTypeItem));

        DynamicFixedListType actual = TseHelper.populateRespondentSelectApplication(caseData1);
        assertThat(actual).isNotNull();
        assertThat(actual.getListItems()).hasSize(LoggerTestUtils.INTEGER_ZERO);
    }

    @Test
    void populateSelectApplicationDropdown_withRespondentReply_returnsNothing() {
        caseData.getGenericTseApplicationCollection().getFirst().getValue()
            .setRespondCollection(List.of(TseRespondTypeItem.builder()
                .id(UUID.randomUUID().toString())
                .value(TseRespondType.builder()
                    .from(RESPONDENT_TITLE)
                    .build())
                .build()));
        DynamicFixedListType actual = TseHelper.populateRespondentSelectApplication(caseData);
        assertThat(actual).isNotNull();
        assertThat(actual.getListItems()).hasSize(LoggerTestUtils.INTEGER_ZERO);
    }

    @Test
    void setDataForRespondingToApplication_withEmptyList_doesNothing() {
        caseData.setGenericTseApplicationCollection(null);
        TseHelper.setDataForRespondingToApplication(caseData, false);
        assertNull(caseData.getTseResponseIntro());
    }

    @Test
    void setDataForRespondingToApplication_withAGroupBApplication_restoresData() {
        caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
        caseData.getTseRespondSelectApplication().setValue(SELECT_APPLICATION);
        TseHelper.setDataForRespondingToApplication(caseData, false);
        String expected = """
            <p>The respondent has applied to <strong>Withdraw my claim</strong>.</p>
            <p>You do not need to respond to this application.</p>
            <p>If you have any objections or responses to their application you must send them to the tribunal as soon
            as possible and by <strong>20 December 2022</strong> at the latest.
            
            If you need more time to respond, you may request more time from the tribunal. If you do not respond or
            request more time to respond, the tribunal will consider the application without your response.</p>
            """;

        assertThat(caseData.getTseResponseIntro()).isEqualTo(expected);
    }

    @Test
    void setDataForRespondingToApplication_withAGroupAApplication_restoresData() {
        caseData.getGenericTseApplicationCollection().getFirst().getValue().setType(TSE_APP_POSTPONE_A_HEARING);
        caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
        caseData.getTseRespondSelectApplication().setValue(SELECT_APPLICATION);
        TseHelper.setDataForRespondingToApplication(caseData, false);
        String expected = """
            <p>The respondent has applied to <strong>Postpone a hearing</strong>.</p>
            
            <p>If you have any objections or responses to their application you must send them to the tribunal as soon
            as possible and by <strong>20 December 2022</strong> at the latest.
            
            If you need more time to respond, you may request more time from the tribunal. If you do not respond or
            request more time to respond, the tribunal will consider the application without your response.</p>
            """;

        assertThat(caseData.getTseResponseIntro()).isEqualTo(expected);
    }

    @Test
    void setDataForRespondingToApplication_withApplicationWithDocument_restoresData() {
        UploadedDocumentType documentType =
            UploadedDocumentBuilder.builder().withFilename(TEST_DOCUMENT_NAME).withUuid(DOCUMENT_UUID).build();
        caseData.getGenericTseApplicationCollection().getFirst().getValue().setDocumentUpload(documentType);
        caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
        caseData.getTseRespondSelectApplication().setValue(SELECT_APPLICATION);
        TseHelper.setDataForRespondingToApplication(caseData, false);
        String expected = """
            | | |\r
            |--|--|\r
            |Application date | 13 December 2022\r
            |Details of the application | Text\r
            Application file upload | <a href="/documents/e67fae0a-7a75-4f45-abc8-6f9d2a79801f/binary" target="_blank">image.png</a>""";

        assertThat(caseData.getTseResponseTable()).isEqualTo(expected);
    }

    @Test
    void getRespondentReplyDocumentRequest_generatesData() throws JsonProcessingException {
        caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
        caseData.getTseRespondSelectApplication().setValue(SELECT_APPLICATION);

        GenericTypeItem<DocumentType> item = getDocumentTypeItem();

        caseData.setTseResponseSupportingMaterial(List.of(item));
        caseData.setTseResponseCopyToOtherParty(YES);
        caseData.setTseResponseText("Text");
        String expectedDate = UtilHelper.formatCurrentDate(LocalDate.now());
        String replyDocumentRequest = TseHelper.getRespondentReplyDocumentRequest(caseData, "");
        String expected = "{\"accessKey\":\"\",\"templateName\":\"EM-TRB-EGW-ENG-01212.docx\","
            + "\"outputName\":\"Withdraw my claim Reply.pdf\",\"data\":{\"caseNumber\":\""
            + TEST_ETHOS_CASE_NUMBER
            + "\","
            + "\"type\":\"Withdraw my claim\",\"responseDate\":\"" + expectedDate + "\",\"supportingYesNo\":\"Yes\","
            + "\"documentCollection\":[{\"id\":\"78910\","
            + "\"value\":{\"typeOfDocument\":null,"
            + "\"uploadedDocument\":{\"document_binary_url\":\"http://dm-store:8080/documents/1234/binary"
            + "\",\"document_filename\":\"image.png\","
            + "\"document_url\":\"http://dm-store:8080/documents/1234\",\"category_id\":null,\"upload_timestamp\""
            + ":null,\"document_hash\":null},\"ownerDocument\":null,"
            + "\"creationDate\":null,\"shortDescription\":null,\"topLevelDocuments\":null,\"startingClaimDocuments\":"
            + "null,\"responseClaimDocuments\":null,\"initialConsiderationDocuments\":null,\"caseManagementDocuments\""
            + ":null,\"eccDocuments\":null,\"withdrawalSettledDocuments\":null,\"hearingsDocuments\":null,\""
            + "judgmentAndReasonsDocuments\":"
            + "null,\"reconsiderationDocuments\":null,\"miscDocuments\":null,\"documentType\":null,\""
            + "dateOfCorrespondence\":null,\"docNumber\":null,\"tornadoEmbeddedPdfUrl\":null,"
            + "\"excludeFromDcf\":null,\"documentIndex\":null}}],"
            + "\"copy\":\"Yes\","
            + "\"response\":\"Text\",\"respondentParty\":\"Respondent Representative\"}}";

        assertThat(replyDocumentRequest).isEqualTo(expected);
    }

    private static @NonNull GenericTypeItem<DocumentType> getDocumentTypeItem() {
        UploadedDocumentType docType = new UploadedDocumentType();
        docType.setDocumentBinaryUrl("http://dm-store:8080/documents/1234/binary");
        docType.setDocumentFilename(TEST_DOCUMENT_NAME);
        docType.setDocumentUrl("http://dm-store:8080/documents/1234");

        DocumentType documentType = new DocumentType();
        documentType.setUploadedDocument(docType);

        GenericTypeItem<DocumentType> item = new GenericTypeItem<>();
        item.setValue(documentType);
        item.setId("78910");
        return item;
    }

    @Test
    void getClaimantReplyDocumentRequest_generatesData() throws JsonProcessingException {
        caseData.setClaimantRepRespondSelectApplication(TseHelper.populateClaimantRepSelectApplication(caseData));
        caseData.getClaimantRepRespondSelectApplication().setValue(SELECT_APPLICATION);

        GenericTypeItem<DocumentType> item = getDocumentTypeItem();

        caseData.setClaimantRepResSupportingMaterial(List.of(item));
        caseData.setClaimantRepResponseCopyToOtherParty(YES);
        caseData.setClaimantRepResponseText("Text");
        String expectedDate = UtilHelper.formatCurrentDate(LocalDate.now());
        String replyDocumentRequest = TseHelper.getClaimantReplyDocumentRequest(caseData, "");
        String expected = "{\"accessKey\":\"\",\"templateName\":\"EM-TRB-EGW-ENG-01212.docx\","
                + "\"outputName\":\"Withdraw my claim Reply.pdf\",\"data\":{\"caseNumber\":\"1234\","
                + "\"type\":\"Withdraw my claim\",\"responseDate\":\""
                + expectedDate + "\",\"supportingYesNo\":\"Yes\","
                + "\"documentCollection\":[{\"id\":\"78910\","
                + "\"value\":{\"typeOfDocument\":null,"
                + "\"uploadedDocument\":{\"document_binary_url\":\"http://dm-store:8080/documents/1234/binary"
                + "\",\"document_filename\":\"image.png\","
                + "\"document_url\":\"http://dm-store:8080/documents/1234\",\"category_id\":null,\"upload_timestamp\""
                + ":null,\"document_hash\":null},\"ownerDocument\":null,"
                + "\"creationDate\":null,"
                + "\"shortDescription\":null,\"topLevelDocuments\":null,\"startingClaimDocuments\":"
                + "null,\"responseClaimDocuments\":null,"
                + "\"initialConsiderationDocuments\":null,\"caseManagementDocuments\""
                + ":null,\"eccDocuments\":null,\"withdrawalSettledDocuments\":null,"
                + "\"hearingsDocuments\":null,\"judgmentAndReasonsDocuments\":"
                + "null,\"reconsiderationDocuments\":null,\"miscDocuments\":null,\"documentType\":null,\""
                + "dateOfCorrespondence\":null,\"docNumber\":null,\"tornadoEmbeddedPdfUrl\":null,"
                + "\"excludeFromDcf\":null,\"documentIndex\":null}}],"
                + "\"copy\":\"Yes\","
                + "\"response\":\"Text\",\"respondentParty\":\"Claimant Representative\"}}";

        assertThat(replyDocumentRequest).isNotEqualTo(expected);
    }

    @Test
    void getPersonalisationForResponse_withResponse() throws NotificationClientException {
        caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
        caseData.getTseRespondSelectApplication().setValue(SELECT_APPLICATION);
        caseData.setTseResponseText("TseResponseText");
        caseData.setClaimantHearingPreference(new ClaimantHearingPreference());
        caseData.getClaimantHearingPreference().setContactLanguage(ENGLISH_LANGUAGE);

        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(TEST_CASE_ID);
        caseDetails.setCaseData(caseData);
        byte[] document = {};

        Map<String, Object> expected = new ConcurrentHashMap<>();
        expected.put("linkToCitizenHub", "citizenUrlCaseId");
        expected.put("caseNumber", TEST_ETHOS_CASE_NUMBER);
        expected.put("applicationType", "Withdraw my claim");
        expected.put("response", "TseResponseText");
        expected.put("claimant", "First Last");
        expected.put("respondents", "Respondent Name");
        expected.put("linkToDocument", NotificationClient.prepareUpload(
                document,
                true,
                new RetentionPeriodDuration(52, ChronoUnit.WEEKS)
        ));
        expected.put(PERSONALISATION_KEY_CASE_ID, caseDetails.getCaseId());
        expected.put(PERSONALISATION_KEY_CCD_ID, caseDetails.getCaseId());

        Map<String, Object> actual = TseHelper.getPersonalisationForResponse(
                caseDetails, document, "citizenUrlCaseId", false, YES,
                List.of(PERSONALISATION_ROLE_CREATOR, PERSONALISATION_ROLE_CLAIMANT_SOLICITOR));

        for (Map.Entry<String, Object> entry : expected.entrySet()) {
            if (LINK_TO_DOCUMENT.equals(entry.getKey())) {
                continue;
            }
            assertEquals(entry.getValue(), actual.get(entry.getKey()));
        }
    }

    @ParameterizedTest
    @MethodSource("applicationTypes")
    void getPersonalisationForResponse_withResponse_Welsh(
            String applicationTypeKey) throws NotificationClientException {
        caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
        caseData.getGenericTseApplicationCollection().getFirst().getValue().setType(applicationTypeKey);
        caseData.getTseRespondSelectApplication().setValue(SELECT_APPLICATION);
        caseData.setTseResponseText("TseResponseText");
        caseData.setClaimantHearingPreference(new ClaimantHearingPreference());
        caseData.getClaimantHearingPreference().setContactLanguage(WELSH_LANGUAGE);
        when(featureToggleService.isWelshEnabled()).thenReturn(true);

        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(TEST_CASE_ID);
        caseDetails.setCaseData(caseData);
        byte[] document = {};

        Map<String, Object> expected = new ConcurrentHashMap<>();
        expected.put("linkToCitizenHub", "citizenUrlCaseId" + WELSH_LANGUAGE_PARAM);
        expected.put("caseNumber", TEST_ETHOS_CASE_NUMBER);
        expected.put("applicationType", CY_RESPONDING_TO_APP_TYPE_MAP.get(applicationTypeKey));
        expected.put("response", "TseResponseText");
        expected.put("claimant", "First Last");
        expected.put("respondents", "Respondent Name");
        expected.put(LINK_TO_DOCUMENT, NotificationClient.prepareUpload(
                document,
                true,
                new RetentionPeriodDuration(52, ChronoUnit.WEEKS)
        ));
        expected.put(PERSONALISATION_KEY_CASE_ID, TEST_CASE_ID);
        expected.put(PERSONALISATION_KEY_CCD_ID, TEST_CASE_ID);
        Map<String, Object> actual = TseHelper.getPersonalisationForResponse(
                caseDetails, document, "citizenUrlCaseId", true, YES,
                List.of(PERSONALISATION_ROLE_CREATOR, PERSONALISATION_ROLE_CLAIMANT_SOLICITOR));
        for (Map.Entry<String, Object> entry : expected.entrySet()) {
            if (LINK_TO_DOCUMENT.equals(entry.getKey())) {
                continue;
            }
            assertEquals(entry.getValue(), actual.get(entry.getKey()));
        }
    }

    static Stream<String> applicationTypes() {
        return CY_RESPONDING_TO_APP_TYPE_MAP.keySet().stream();
    }

    @Test
    void getPersonalisationForResponse_withoutResponse() throws NotificationClientException {
        caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
        caseData.getTseRespondSelectApplication().setValue(SELECT_APPLICATION);
        caseData.setClaimantHearingPreference(new ClaimantHearingPreference());
        caseData.getClaimantHearingPreference().setContactLanguage(ENGLISH_LANGUAGE);

        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(TEST_CASE_ID);
        caseDetails.setCaseData(caseData);
        byte[] document = {};

        Map<String, Object> expected = new ConcurrentHashMap<>();
        expected.put("linkToCitizenHub", "citizenUrlCaseId");
        expected.put("caseNumber", TEST_ETHOS_CASE_NUMBER);
        expected.put("applicationType", "Withdraw my claim");
        expected.put("response", "");
        expected.put("claimant", "First Last");
        expected.put("respondents", "Respondent Name");
        expected.put(LINK_TO_DOCUMENT, NotificationClient.prepareUpload(
                document,
                true,
                new RetentionPeriodDuration(52, ChronoUnit.WEEKS)
        ));
        expected.put(PERSONALISATION_KEY_CASE_ID, TEST_CASE_ID);
        expected.put(PERSONALISATION_KEY_CCD_ID, TEST_CASE_ID);
        Map<String, Object> actual = TseHelper.getPersonalisationForResponse(
                caseDetails, document, "citizenUrlCaseId", false, YES,
                List.of(PERSONALISATION_ROLE_CREATOR, PERSONALISATION_ROLE_CLAIMANT_SOLICITOR));
        for (Map.Entry<String, Object> entry : expected.entrySet()) {
            if (LINK_TO_DOCUMENT.equals(entry.getKey())) {
                continue;
            }
            assertEquals(entry.getValue(), actual.get(entry.getKey()));
        }
    }

    @Nested
    class GetRespondentSelectedApplicationTypeItem {
        @Test
        void findExistingApplication() {
            caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
            caseData.getTseRespondSelectApplication().setValue(SELECT_APPLICATION);

            GenericTseApplicationType actualApplication = getRespondentSelectedApplicationType(caseData);

            assertEquals(genericTseApplicationTypeItem.getValue(), actualApplication);
        }

        @Test
        void nullWhenApplicationDoesNotExist() {
            caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
            caseData.getTseRespondSelectApplication().setValue(DynamicValueType.create("3", ""));

            assertNull(getRespondentSelectedApplicationType(caseData));
        }
    }

    @Nested
    class GetClaimantRepSelectedApplicationTypItem {
        @Test
        void findExistingApplication() {
            caseData.setClaimantRepRespondSelectApplication(TseHelper.populateClaimantRepSelectApplication(caseData));
            caseData.getClaimantRepRespondSelectApplication().setValue(SELECT_APPLICATION);

            GenericTseApplicationType actualApplication = getClaimantRepSelectedApplicationType(caseData);

            assertEquals(genericTseApplicationTypeItem.getValue(), actualApplication);
        }

        @Test
        void nullWhenApplicationDoesNotExist() {
            caseData.setClaimantRepRespondSelectApplication(TseHelper.populateClaimantRepSelectApplication(caseData));
            caseData.getClaimantRepRespondSelectApplication().setValue(DynamicValueType.create("3", ""));

            assertNull(getClaimantRepSelectedApplicationType(caseData));
        }
    }

    @Nested
    class SetRespondentApplicationState {
        @Test
        void shouldUpdateApplicationStateForValidRespondentStates() {
            TseStatusTypeItem item1 = new TseStatusTypeItem();
            TseStatusTypeItem item2 = new TseStatusTypeItem();

            TseStatusType status1 = new TseStatusType();
            TseStatusType status2 = new TseStatusType();

            item1.setValue(status1);
            item2.setValue(status2);

            List<TseStatusTypeItem> respondentStateList = List.of(item1, item2);

            GenericTseApplicationType applicationType = new GenericTseApplicationType();
            applicationType.setRespondentState(respondentStateList);

            TseHelper.setRespondentApplicationState(applicationType, UPDATED);

            assertEquals(UPDATED, status1.getApplicationState());
            assertEquals(UPDATED, status2.getApplicationState());
        }

        @Test
        void shouldDoNothingWhenRespondentStateListIsNull() {
            GenericTseApplicationType applicationType = new GenericTseApplicationType();
            TseHelper.setRespondentApplicationState(applicationType, UPDATED);
            assertNull(applicationType.getRespondentState());
        }
    }

    @Test
    void theGetPersonalisationForAcknowledgement_Respondent_Rep() {
        // when respondent representative
        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(TEST_CASE_ID);
        caseData.setTseRespondSelectApplication(TseHelper.populateRespondentSelectApplication(caseData));
        caseData.getTseRespondSelectApplication().setValue(DynamicValueType.create("1", ""));
        caseDetails.setCaseData(caseData);
        Map<String, Object> personalisation = TseHelper.getPersonalisationForAcknowledgement(caseDetails,
                EXUI_CASE_DETAILS_LINK, false, YES,
                List.of(PERSONALISATION_ROLE_DEFENDANT, PERSONALISATION_ROLE_SOLICITOR));
        assertThat(personalisation).containsEntry("caseNumber", TEST_ETHOS_CASE_NUMBER)
                .containsEntry("claimant", "First Last")
                .containsEntry("respondents", "Respondent Name")
                .containsEntry("shortText", "Withdraw my claim")
                .containsEntry("linkToExUI", EXUI_CASE_DETAILS_LINK)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, TEST_CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, TEST_CASE_ID);
    }

    @Test
    void theGetPersonalisationForAcknowledgement_Claimant_Rep() {
        // when claimant representative
        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(TEST_CASE_ID);
        caseData.setClaimantRepRespondSelectApplication(TseHelper.populateClaimantRepSelectApplication(caseData));
        caseData.getClaimantRepRespondSelectApplication().setValue(DynamicValueType.create("1", ""));
        caseDetails.setCaseData(caseData);
        Map<String, Object> personalisation = TseHelper.getPersonalisationForAcknowledgement(caseDetails,
                EXUI_CASE_DETAILS_LINK, true, YES,
                List.of(PERSONALISATION_ROLE_CLAIMANT_SOLICITOR, PERSONALISATION_ROLE_CREATOR));
        assertThat(personalisation).containsEntry("caseNumber", TEST_ETHOS_CASE_NUMBER)
                .containsEntry("claimant", "First Last")
                .containsEntry("respondents", "Respondent Name")
                .containsEntry("shortText", "Withdraw my claim")
                .containsEntry("linkToExUI", EXUI_CASE_DETAILS_LINK)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, TEST_CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, TEST_CASE_ID);
    }
}
