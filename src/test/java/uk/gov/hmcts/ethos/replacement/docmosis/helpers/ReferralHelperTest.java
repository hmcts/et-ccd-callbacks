package uk.gov.hmcts.ethos.replacement.docmosis.helpers;

import com.fasterxml.jackson.core.JsonProcessingException;
import lombok.SneakyThrows;
import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.webjars.NotFoundException;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicValueType;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.items.DateListedTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.HearingTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.ListTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.ReferralReplyTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.ReferralTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.DateListedType;
import uk.gov.hmcts.et.common.model.ccd.types.DocumentType;
import uk.gov.hmcts.et.common.model.ccd.types.HearingType;
import uk.gov.hmcts.et.common.model.ccd.types.ReferralReplyType;
import uk.gov.hmcts.et.common.model.ccd.types.ReferralType;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.et.common.model.ccd.types.UpdateReferralType;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.CONCILIATION_TRACK_FAST_TRACK;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.CONCILIATION_TRACK_NO_CONCILIATION;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.HEARING_STATUS_LISTED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.HEARING_STATUS_POSTPONED;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.OLD_DATE_TIME_PATTERN;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CCD_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_EXPECTED_ROLE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_SHOULD_CHECK_ACCESS;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CREATOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_DEFENDANT;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.ReferralHelper.PARTY_NOT_RESPONDED_COMPILED;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.ReferralHelper.PARTY_NOT_RESPONDED_COMPLIED;

class ReferralHelperTest {
    private CaseData caseData;
    private static final String JUDGE_ROLE_ENG = "caseworker-employment-etjudge-englandwales";
    private static final String JUDGE_ROLE_SCOT = "caseworker-employment-etjudge-scotland";
    private static final String TRUE = "True";
    private static final String FALSE = "False";
    private static final String INVALID_EMAIL_ERROR_MESSAGE = "The email address entered is invalid.";
    private static final DateTimeFormatter REFERRAL_DATE_PATTERN = DateTimeFormatter.ofPattern("dd MMM yyyy");
    private static final String TEST_CASE_ID = "1234567890123456";
    private static final String REFERRAL_NUMBER = "1";
    private static final String USER_NAME = "First Last";
    private static final String LINK_TO_EXUI = "linkToExui";

    @BeforeEach
    void setUp() {
        caseData = CaseDataBuilder.builder().build();
        caseData.setReferralDocument(List.of(createDocumentType(REFERRAL_NUMBER), createDocumentType("2")));
        addHearingToCaseData(caseData);
    }

    @Test
    void populateSingleHearingDetails() {
        caseData = CaseDataBuilder.builder()
            .withHearing(REFERRAL_NUMBER, "Costs Hearing", "Judy", "Venue", List.of("Telephone", "Video"),
                "length num", "type", "Yes")
            .withHearingSession(0, LocalDateTime.now().plusYears(1).format(OLD_DATE_TIME_PATTERN),
                HEARING_STATUS_LISTED, false)
            .build();

        String markdown = ReferralHelper.populateHearingDetails(caseData);
        assertTrue(markdown.contains("|Hearing 1||"));
        assertTrue(markdown.contains("|Hearing venue|Venue|"));
    }

    @Test
    void populateMultipleHearingDetails() {
        caseData = CaseDataBuilder.builder()
            .withHearing(REFERRAL_NUMBER, "Costs Hearing", "Judy", "Venue", List.of("Telephone", "Video"),
                "length num", "type", "Yes")
            .withHearingSession(0, LocalDateTime.now().plusYears(1).format(OLD_DATE_TIME_PATTERN),
                HEARING_STATUS_POSTPONED, false)
            .withHearing("2", "test", "Judy", "Venue", List.of("Telephone", "Video"),
                "length num", "type", "Yes")
            .withHearingSession(1, LocalDateTime.now().plusYears(1).format(OLD_DATE_TIME_PATTERN),
                HEARING_STATUS_LISTED, false)
            .build();

        String markdown = ReferralHelper.populateHearingDetails(caseData);
        assertFalse(markdown.contains("|Hearing 1||")); // Should be false as first hearing is postponed
        assertTrue(markdown.contains("|Hearing 2||"));
        assertTrue(markdown.contains("|Hearing venue|Venue|"));
    }

    @Test
    void saveReferralToTheReferralCollection() {
        caseData.setReferCaseTo("Judge Judy");
        caseData.setIsUrgent("Yes");
        caseData.setReferentEmail("judge.judy@aol.com");
        caseData.setReferralSubject("Subject line here");
        caseData.setReferralSubjectSpecify("Custom subject line");
        caseData.setReferralDetails("This is an explanation");
        caseData.setReferralInstruction("Custom instructions for judge");

        ReferralHelper.createReferral(caseData, "Judge Judy", null);

        String expected = "ReferralType(referralNumber=1, referralHearingDate=11 Nov 2030, referCaseTo=Judge Judy, "
                + "referentEmail=judge.judy@aol.com, isUrgent=Yes, referralSubject=Subject line here, "
                + "referralSubjectSpecify=Custom subject line, referralDetails=This is an explanation, "
                + "referralDocument=[GenericTypeItem(id=1, value=DocumentType(typeOfDocument=null, "
                + "uploadedDocument=UploadedDocumentType(documentBinaryUrl=binaryUrl/documents/, "
                + "documentFilename=testFileName, documentUrl=null, categoryId=null, uploadTimestamp=null, "
                + "documentHash=null), "
                + "ownerDocument=null, creationDate=null, "
                + "shortDescription=null, topLevelDocuments=null, startingClaimDocuments=null, "
                + "responseClaimDocuments=null, initialConsiderationDocuments=null, caseManagementDocuments=null, "
                + "eccDocuments=null, withdrawalSettledDocuments=null, hearingsDocuments=null, "
                + "judgmentAndReasonsDocuments=null, "
                + "reconsiderationDocuments=null, miscDocuments=null, documentType=null, dateOfCorrespondence=null"
                + ", docNumber=null, tornadoEmbeddedPdfUrl=null, excludeFromDcf=null, documentIndex=null)), "
                + "GenericTypeItem(id=2, "
                + "value=DocumentType(typeOfDocument=null, uploadedDocument=UploadedDocumentType("
                + "documentBinaryUrl=binaryUrl/documents/, documentFilename=testFileName, documentUrl=null, "
                + "categoryId=null, uploadTimestamp=null, documentHash=null), "
                + "ownerDocument=null, creationDate=null, shortDescription=null, topLevelDocuments=null, "
                + "startingClaimDocuments=null, responseClaimDocuments=null, initialConsiderationDocuments=null, "
                + "caseManagementDocuments=null, eccDocuments=null, withdrawalSettledDocuments=null, "
                + "hearingsDocuments=null, judgmentAndReasonsDocuments=null, "
                + "reconsiderationDocuments=null, miscDocuments=null, "
                + "documentType=null, dateOfCorrespondence=null, docNumber=null, tornadoEmbeddedPdfUrl=null, "
                + "excludeFromDcf=null, documentIndex=null))], "
                + "referralInstruction=Custom instructions for judge, "
                + "referredBy=Judge Judy, "
                + "referralDate=" + Helper.getCurrentDate() + ", referralStatus=Awaiting instructions, "
                + "closeReferralGeneralNotes=null, "
                + "referralReplyCollection=null, updateReferralCollection=null, referralSummaryPdf=null)";

        String actual = caseData.getReferralCollection().getFirst().getValue().toString();
        assertEquals(expected, actual);
    }

    @Test
    void addNewReferralToReferralCollection() {
        ReferralHelper.createReferral(caseData, "", null);
        ReferralHelper.createReferral(caseData, "", null);

        assertEquals(2, caseData.getReferralCollection().size());
    }

    @Test
    void saveTheUserDetailsOfTheReferrerWithTheReferral() {
        ReferralHelper.createReferral(caseData, "Judge Judy", null);

        String referredBy = caseData.getReferralCollection().getFirst().getValue().getReferredBy();

        assertEquals("Judge Judy", referredBy);
    }

    @Test
    void whenCalledWithNoReferrals_ReturnEmptyDropdown() {
        ReferralHelper.populateSelectReferralDropdown(caseData.getReferralCollection());

        assertNull(caseData.getSelectReferral());
    }

    @Test
    void whenCalledWithOneReferral_ReturnOneDropdownItem() {
        caseData.setReferralCollection(List.of(createReferralTypeItem()));
        caseData.setSelectReferral(ReferralHelper.populateSelectReferralDropdown(caseData.getReferralCollection()));
        assertEquals(1, caseData.getSelectReferral().getListItems().size());
    }

    @Test
    void whenCalledWithMultipleReferrals_ReturnMultipleDropdownItems() {
        ReferralTypeItem referralTypeItem = createReferralTypeItem();
        caseData.setReferralCollection(List.of(referralTypeItem, referralTypeItem, referralTypeItem));
        caseData.setSelectReferral(ReferralHelper.populateSelectReferralDropdown(caseData.getReferralCollection()));
        assertEquals(3, caseData.getSelectReferral().getListItems().size());
    }

    @Test
    void isJudge() {
        assertEquals(TRUE, ReferralHelper.isJudge(List.of(JUDGE_ROLE_ENG)));
        assertEquals(TRUE, ReferralHelper.isJudge(List.of(JUDGE_ROLE_SCOT)));
        assertEquals(FALSE, ReferralHelper.isJudge(List.of()));
    }

    @Test
    void populateHearingReferralDetails_SingleReply() {
        String replyDateTime = Helper.getCurrentDateTime();
        caseData.setSelectReferral(new DynamicFixedListType(REFERRAL_NUMBER));
        ReferralType referral = new ReferralType();
        referral.setReferralReplyCollection(List.of(createReferralReplyTypeItem(REFERRAL_NUMBER, replyDateTime)));
        referral.setReferralDocument(List.of(createDocumentType(REFERRAL_NUMBER), createDocumentType("2")));
        ReferralTypeItem referralTypeItem = new ReferralTypeItem();
        referralTypeItem.setId(REFERRAL_NUMBER);
        referralTypeItem.setValue(referral);
        caseData.setReferralCollection(List.of(referralTypeItem));
        caseData.setConciliationTrack(CONCILIATION_TRACK_NO_CONCILIATION);

        String markdown = ReferralHelper.populateHearingReferralDetails(caseData);
        assertTrue(markdown.contains("|Reply 1||"));
        assertTrue(markdown.contains("|<pre>Reply by|replyBy|"));
    }

    @Test
    void populateHearingReferralDetails_SingleReply_MultipleCaseType() {
        String replyDateTime = Helper.getCurrentDateTime();

        ReferralType referral = new ReferralType();
        referral.setReferralReplyCollection(List.of(createReferralReplyTypeItem(REFERRAL_NUMBER, replyDateTime)));
        referral.setReferralDocument(List.of(createDocumentType(REFERRAL_NUMBER), createDocumentType("2")));
        ReferralTypeItem referralTypeItem = new ReferralTypeItem();
        referralTypeItem.setId(REFERRAL_NUMBER);
        referralTypeItem.setValue(referral);

        MultipleData multipleCase = new MultipleData();
        multipleCase.setReferralCollection(List.of(referralTypeItem));
        multipleCase.setSelectReferral(new DynamicFixedListType(REFERRAL_NUMBER));
        caseData.setConciliationTrack(CONCILIATION_TRACK_NO_CONCILIATION);

        String markdown = ReferralHelper.populateHearingReferralDetails(multipleCase, caseData);
        assertTrue(markdown.contains("|Reply 1||"));
        assertTrue(markdown.contains("|<pre>Reply by|replyBy|"));
    }

    @Test
    void populateHearingReferralDetails_MultipleReplies() {
        String replyDateTime = Helper.getCurrentDateTime();
        caseData.setSelectReferral(new DynamicFixedListType(REFERRAL_NUMBER));
        ReferralType referral = new ReferralType();
        referral.setReferralReplyCollection(List.of(
                createReferralReplyTypeItem(REFERRAL_NUMBER, replyDateTime),
                createReferralReplyTypeItem("2", replyDateTime)));
        referral.setReferralDocument(List.of(createDocumentType(REFERRAL_NUMBER), createDocumentType("2")));
        ReferralTypeItem referralTypeItem = new ReferralTypeItem();
        referralTypeItem.setId(REFERRAL_NUMBER);
        referralTypeItem.setValue(referral);
        caseData.setReferralCollection(List.of(referralTypeItem));
        caseData.setConciliationTrack(CONCILIATION_TRACK_FAST_TRACK);

        String markdown = ReferralHelper.populateHearingReferralDetails(caseData);
        assertTrue(markdown.contains("|Reply 1||"));
        assertTrue(markdown.contains("|Reply 2||"));
    }

    @Test
    void populateUpdateDetails() {
        caseData.setSelectReferral(new DynamicFixedListType(REFERRAL_NUMBER));
        ReferralType referral = new ReferralType();
        referral.setUpdateReferralCollection(ListTypeItem.from(createUpdateReferralType()));
        ReferralTypeItem referralTypeItem = new ReferralTypeItem();
        referralTypeItem.setId(REFERRAL_NUMBER);
        referralTypeItem.setValue(referral);
        caseData.setReferralCollection(List.of(referralTypeItem));
        String markdown = ReferralHelper.populateHearingReferralDetails(caseData);
        assertTrue(markdown.contains("|Update 1||"));
        assertTrue(markdown.contains("|Updated by|FullName|"));
    }

    @Test
    void populateHearingReferralDetails_MultipleReplies_MultipleCaseType() {
        String replyDateTime = Helper.getCurrentDateTime();

        ReferralType referral = new ReferralType();
        referral.setReferralReplyCollection(List.of(
                createReferralReplyTypeItem(REFERRAL_NUMBER, replyDateTime),
                createReferralReplyTypeItem("2", replyDateTime)));
        referral.setReferralDocument(List.of(createDocumentType(REFERRAL_NUMBER), createDocumentType("2")));
        ReferralTypeItem referralTypeItem = new ReferralTypeItem();
        referralTypeItem.setId(REFERRAL_NUMBER);
        referralTypeItem.setValue(referral);

        MultipleData multipleCase = new MultipleData();
        multipleCase.setReferralCollection(List.of(referralTypeItem));
        multipleCase.setSelectReferral(new DynamicFixedListType(REFERRAL_NUMBER));

        caseData.setConciliationTrack(CONCILIATION_TRACK_FAST_TRACK);

        String markdown = ReferralHelper.populateHearingReferralDetails(multipleCase, caseData);
        assertTrue(markdown.contains("|Reply 1||"));
        assertTrue(markdown.contains("|Reply 2||"));
    }

    @Test
    void populateUpdateReferralDetails() {
        caseData.setSelectReferral(new DynamicFixedListType(REFERRAL_NUMBER));
        caseData.setReferralCollection(List.of(createReferralTypeItem()));
        ReferralType referral = caseData.getReferralCollection().getFirst().getValue();
        referral.setReferCaseTo("Judge");
        referral.setReferralSubject("Subject");
        referral.setReferralDetails("Details");
        referral.setIsUrgent("Yes");
        referral.setReferralInstruction("Instruction");
        referral.setReferralSubjectSpecify("Subject Specify");
        ReferralHelper.populateUpdateReferralDetails(caseData);
        assertEquals("Judge", caseData.getUpdateReferCaseTo());
        assertEquals("Subject", caseData.getUpdateReferralSubject());
        assertEquals("Details", caseData.getUpdateReferralDetails());
        assertEquals("Yes", caseData.getUpdateIsUrgent());
        assertEquals("Instruction", caseData.getUpdateReferralInstruction());
        assertEquals("Subject Specify", caseData.getUpdateReferralSubjectSpecify());
    }

    @ParameterizedTest
    @MethodSource("handleIncorrectAndRuleChangeSubjects")
    void handlePartyNotCompliedCorrectly(String subject, String expected) {
        caseData.setSelectReferral(new DynamicFixedListType(REFERRAL_NUMBER));
        caseData.setReferralCollection(List.of(createReferralTypeItem()));
        ReferralType referral = caseData.getReferralCollection().getFirst().getValue();
        referral.setReferralSubject(subject);
        ReferralHelper.populateUpdateReferralDetails(caseData);
        assertEquals(expected, caseData.getUpdateReferralSubject());
    }

    public static Stream<Arguments> handleIncorrectAndRuleChangeSubjects() {
        return Stream.of(
                Arguments.of(PARTY_NOT_RESPONDED_COMPLIED, PARTY_NOT_RESPONDED_COMPILED),
                Arguments.of(PARTY_NOT_RESPONDED_COMPILED, PARTY_NOT_RESPONDED_COMPILED),
                Arguments.of("Rule 49 Application", "Rule 50 application"),
                Arguments.of("Rule 50 application", "Rule 50 application"),
                Arguments.of("Rule 22", "Rule 21"),
                Arguments.of("Rule 21", "Rule 21"),
                Arguments.of("Other", "Other"),
                Arguments.of("ET1", "ET1")
        );
    }

    @Test
    void updateReferral() {
        caseData.setSelectReferral(new DynamicFixedListType(REFERRAL_NUMBER));
        caseData.setReferralCollection(List.of(createReferralTypeItem()));
        caseData.setUpdateReferCaseTo("Judge");
        caseData.setUpdateReferralSubject("Subject");
        caseData.setUpdateReferralDetails("Details");
        caseData.setUpdateIsUrgent("Yes");
        caseData.setUpdateReferralInstruction("Instruction");
        caseData.setUpdateReferralSubjectSpecify("Subject Specify");
        ReferralHelper.updateReferral(caseData, "FullName", "None", true);
        ReferralType referral = caseData.getReferralCollection().getFirst().getValue();
        UpdateReferralType updateReferralType = referral.getUpdateReferralCollection().getFirst().getValue();
        assertEquals("Judge", updateReferralType.getUpdateReferCaseTo());
        assertEquals("Subject", updateReferralType.getUpdateReferralSubject());
        assertEquals("Details", updateReferralType.getUpdateReferralDetails());
        assertEquals("Yes", updateReferralType.getUpdateIsUrgent());
        assertEquals("Instruction", updateReferralType.getUpdateReferralInstruction());
        assertEquals("Subject Specify", updateReferralType.getUpdateReferralSubjectSpecify());
    }

    @Test
    void clearReferralReplyDataFromCaseData() {
        setSelectReferralData();
        setReferralReplyData();

        ReferralHelper.clearReferralReplyDataFromCaseData(caseData);
        assertNull(caseData.getSelectReferral());
        assertNull(caseData.getHearingAndReferralDetails());
        assertNull(caseData.getDirectionTo());
        assertNull(caseData.getReplyToEmailAddress());
        assertNull(caseData.getIsUrgentReply());
        assertNull(caseData.getDirectionDetails());
        assertNull(caseData.getReplyGeneralNotes());
        assertNull(caseData.getReplyTo());
        assertNull(caseData.getReplyDetails());
    }

    @Test
    @SneakyThrows
    void createReferralReply() {
        caseData.setReferralCollection(List.of(createReferralTypeItem()));
        DynamicFixedListType selectReferralList =
            ReferralHelper.populateSelectReferralDropdown(caseData.getReferralCollection());
        if (selectReferralList == null) {
            throw new AssertionError();
        }
        selectReferralList.setValue(new DynamicValueType());
        selectReferralList.getValue().setCode(REFERRAL_NUMBER);
        caseData.setSelectReferral(selectReferralList);
        setReferralReplyData();

        ReferralHelper.createReferralReply(caseData, "Judge Alex", true);

        ReferralReplyType testReply = caseData.getReferralCollection()
                .getFirst().getValue().getReferralReplyCollection()
                .getFirst().getValue();

        assertEquals("directionTo", testReply.getDirectionTo());
        assertEquals("replyTo", testReply.getReplyToEmailAddress());
        assertEquals("isUrgent", testReply.getIsUrgentReply());
        assertEquals("directionDetails", testReply.getDirectionDetails());
        assertEquals("generalNotes", testReply.getReplyGeneralNotes());
        assertEquals("Judge Alex", testReply.getReplyBy());
        assertEquals("Other", testReply.getReferralSubject());

        LocalDate replyDate = LocalDate.parse(testReply.getReplyDate(), REFERRAL_DATE_PATTERN);
        assertEquals(LocalDate.now(), replyDate);

        LocalDateTime replyDateTime = LocalDateTime.parse(testReply.getReplyDateTime(), OLD_DATE_TIME_PATTERN);
        assertTrue(LocalDateTime.now().isAfter(replyDateTime));
    }

    @Test
    void clearCloseReferralDataFromCaseData() {
        caseData.setSelectReferral(new DynamicFixedListType());
        caseData.setCloseReferralHearingDetails("hearingDetails");
        caseData.setConfirmCloseReferral(new ArrayList<>());
        caseData.setCloseReferralGeneralNotes("generalNotes");

        ReferralHelper.clearCloseReferralDataFromCaseData(caseData);

        assertNull(caseData.getSelectReferral());
        assertNull(caseData.getCloseReferralHearingDetails());
        assertNull(caseData.getConfirmCloseReferral());
        assertNull(caseData.getCloseReferralGeneralNotes());
    }

    @Test
    void setReferralStatusToClosed() {
        caseData.setReferralCollection(List.of(createReferralTypeItem()));
        DynamicFixedListType selectReferralList =
                ReferralHelper.populateSelectReferralDropdown(caseData.getReferralCollection());
        if (selectReferralList == null) {
            throw new AssertionError();
        }
        selectReferralList.setValue(new DynamicValueType());
        selectReferralList.getValue().setCode(REFERRAL_NUMBER);
        caseData.setSelectReferral(selectReferralList);

        ReferralHelper.setReferralStatusToClosed(caseData);
        assertEquals(ReferralStatus.CLOSED, caseData.getReferralCollection().getFirst().getValue().getReferralStatus());
    }

    @Test
    void validateEmail() {
        assertTrue(ReferralHelper.validateEmail("valid.email@example.com").isEmpty());
        assertThat(ReferralHelper.validateEmail("invalid.email.example")).contains(INVALID_EMAIL_ERROR_MESSAGE);
        assertThat(ReferralHelper.validateEmail("invalid.email@")).contains(INVALID_EMAIL_ERROR_MESSAGE);
        assertThat(ReferralHelper.validateEmail("@example")).contains(INVALID_EMAIL_ERROR_MESSAGE);
        assertThat(ReferralHelper.validateEmail("invalid@example")).contains(INVALID_EMAIL_ERROR_MESSAGE);
        assertThat(ReferralHelper.validateEmail("invalid @example")).contains(INVALID_EMAIL_ERROR_MESSAGE);
        assertThat(ReferralHelper.validateEmail("invalid@example com")).contains(INVALID_EMAIL_ERROR_MESSAGE);
    }

    @Test
    void buildPersonalisation() {
        caseData.setReferralCollection(List.of(createReferralTypeItem()));
        caseData.setEthosCaseReference("caseRef");
        caseData.setClaimant("claimant");
        caseData.setIsUrgent("Yes");
        caseData.setRespondentCollection(new ArrayList<>(Collections.singletonList(createRespondentType())));
        caseData.setReferralSubject("ET1");

        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(TEST_CASE_ID);
        caseDetails.setCaseData(caseData);

        Map<String, String> actual = ReferralHelper.buildPersonalisation(
                caseDetails.getCaseData(),
                REFERRAL_NUMBER,
                true,
                USER_NAME,
                LINK_TO_EXUI,
                caseDetails.getCaseId()
        );
        assertEquals(getExpectedPersonalisation(), actual);
    }

    @Test
    void buildPersonalisation_multiple() {
        caseData.setReferralCollection(List.of(createReferralTypeItem()));
        caseData.setClaimant("claimant");
        caseData.setRespondentCollection(new ArrayList<>(Collections.singletonList(createRespondentType())));

        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(TEST_CASE_ID);
        caseDetails.setCaseData(caseData);

        MultipleData multipleData = new MultipleData();
        multipleData.setMultipleReference("caseRef");
        multipleData.setReferralCollection(caseData.getReferralCollection());
        multipleData.setIsUrgent("Yes");
        multipleData.setReferralSubject("ET1");

        Map<String, String> actual = ReferralHelper.buildPersonalisation(
                multipleData, caseDetails.getCaseData(), REFERRAL_NUMBER, true, USER_NAME, LINK_TO_EXUI,
                caseDetails.getCaseId());
        assertEquals(getExpectedPersonalisation(), actual);
    }

    @Test
    void buildPersonalisation_multipleReply() {
        caseData.setReferralCollection(List.of(createReferralTypeItem()));
        caseData.setClaimant("claimant");
        caseData.setRespondentCollection(new ArrayList<>(Collections.singletonList(createRespondentType())));

        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseId(TEST_CASE_ID);
        caseDetails.setCaseData(caseData);

        MultipleData multipleData = new MultipleData();
        multipleData.setMultipleReference("caseRef");
        multipleData.setReferralCollection(caseData.getReferralCollection());
        multipleData.setIsUrgentReply("Yes");
        multipleData.setReferralSubject("ET1");
        multipleData.setSelectReferral(new DynamicFixedListType(REFERRAL_NUMBER));
        multipleData.getReferralCollection().getFirst().getValue().setReferralSubject("ET1");

        var expected = getExpectedPersonalisation();
        expected.put("body", "You have a reply to a referral on this case.");
        expected.put("replyReferral", "Reply by");
        expected.put(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES);
        expected.put(PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_DEFENDANT + ","
                + PERSONALISATION_ROLE_CREATOR + ","
                + PERSONALISATION_ROLE_SOLICITOR);
        Map<String, String> actual = ReferralHelper.buildPersonalisation(multipleData, caseDetails.getCaseData(),
                REFERRAL_NUMBER, false, USER_NAME, LINK_TO_EXUI, caseDetails.getCaseId());
        assertEquals(expected, actual);
    }

    @Test
    void documentRequestNewReferral() throws JsonProcessingException {
        setReferralReplyData();
        caseData.setReferentEmail("info@test.com");

        String expectedDocumentSummaryNew = "{\"accessKey\":\"key\",\"templateName\":\"EM-TRB-EGW-ENG-00067."
            + "docx\",\"outputName\":\"Referral Summary.pdf\",\"data\":{\"referralStatus\":\"Awaiting instructions\","
            + "\"caseNumber\":null,\"referralDate\":\"" + Helper.getCurrentDate()
            + "\",\"referredBy\":null,\"referCaseTo\":null,"
            + "\"referentEmail\":\"info@test.com\",\"isUrgent\":null,\"nextHearingDate\":\"11 Nov 2030\","
            + "\"referralSubject\":null,\"referralDetails\":null,"
            + "\"referralDocument\":[{\"id\":\"1\",\"value\":{\"typeOfDocument\":null,"
            + "\"uploadedDocument\":{\"document_binary_url\":\"binaryUrl/documents/\","
            + "\"document_filename\":\"testFileName\",\"document_url\":null,\"category_id\":null,"
            + "\"upload_timestamp\":null,\"document_hash\":null},\"ownerDocument\":null,"
            + "\"creationDate\":null,\"shortDescription\":null,\"topLevelDocuments\":null,\""
            + "startingClaimDocuments\":null,\"responseClaimDocuments\":null,\""
            + "initialConsiderationDocuments\":null,\"caseManagementDocuments\":null,\"eccDocuments\":null,\""
            + "withdrawalSettledDocuments\":null,\"hearingsDocuments\":null,\"judgmentAndReasonsDocuments\":null,\""
            + "reconsiderationDocuments\":null,\"miscDocuments\":null,\"documentType\":null,\""
            + "dateOfCorrespondence\":null,\"docNumber\":null,\"tornadoEmbeddedPdfUrl\":null,\"excludeFromDcf\":null,"
            + "\"documentIndex\":null}},{\"id\":\"2\",\"value\":{\"typeOfDocument\":null,"
            + "\"uploadedDocument\":{\"document_binary_url\":\"binaryUrl/documents/\","
            + "\"document_filename\":\"testFileName\",\"document_url\":null,\"category_id\":null,\"upload_timestamp\""
            + ":null,\"document_hash\":null},\"ownerDocument\":null,"
            + "\"creationDate\":null,\"shortDescription\":null,\"topLevelDocuments\":null,\""
            + "startingClaimDocuments\":null,\"responseClaimDocuments\":null,\"initialConsiderationDocuments\":null"
            + ",\"caseManagementDocuments\":null,\"eccDocuments\":null,\""
            + "withdrawalSettledDocuments\":null,\"hearingsDocuments\":null,\""
            + "judgmentAndReasonsDocuments\":null,\"reconsiderationDocuments\":null,\"miscDocuments\":null,\""
            + "documentType\":null,\"dateOfCorrespondence\":null,\"docNumber\":null,\"tornadoEmbeddedPdfUrl\":null,"
            + "\"excludeFromDcf\":null,\"documentIndex\":null}}],"
            + "\"referralInstruction\":null,\"referralReplyCollection\":null,\"updateReferralCollection\":null}}";

        String result = ReferralHelper.getDocumentRequest(caseData, "key");
        assertEquals(expectedDocumentSummaryNew, result);
    }

    @Test
    void documentRequestNewReferralOnMultiple() throws JsonProcessingException {
        setReferralReplyData();
        caseData.setReferentEmail("info@test.com");
        caseData.setMultipleReference("123456");

        String expectedDocumentSummaryNew = "{\"accessKey\":\"key\",\"templateName\":\"EM-TRB-EGW-ENG-00067."
            + "docx\",\"outputName\":\"Referral Summary.pdf\",\"data\":{\"referralStatus\":\"Awaiting instructions\","
            + "\"caseNumber\":\"123456\",\"referralDate\":\"" + Helper.getCurrentDate()
            + "\",\"referredBy\":null,\"referCaseTo\":null,"
            + "\"referentEmail\":\"info@test.com\",\"isUrgent\":null,\"nextHearingDate\":\"11 Nov 2030\","
            + "\"referralSubject\":null,\"referralDetails\":null,"
            + "\"referralDocument\":[{\"id\":\"1\",\"value\":{\"typeOfDocument\":null,"
            + "\"uploadedDocument\":{\"document_binary_url\":\"binaryUrl/documents/\","
            + "\"document_filename\":\"testFileName\",\"document_url\":null,\"category_id\":null,"
            + "\"upload_timestamp\":null,\"document_hash\":null},\"ownerDocument\":null,"
            + "\"creationDate\":null,\"shortDescription\":null,\"topLevelDocuments\":null,\""
            + "startingClaimDocuments\":null,\"responseClaimDocuments\":null,\""
            + "initialConsiderationDocuments\":null,\"caseManagementDocuments\":null,\"eccDocuments\":null,\""
            + "withdrawalSettledDocuments\":null,\"hearingsDocuments\":null,\"judgmentAndReasonsDocuments\":null,\""
            + "reconsiderationDocuments\":null,\"miscDocuments\":null,\"documentType\":null,\""
            + "dateOfCorrespondence\":null,\"docNumber\":null,\"tornadoEmbeddedPdfUrl\":null,\"excludeFromDcf\":null,"
            + "\"documentIndex\":null}},{\"id\":\"2\",\"value\":{\"typeOfDocument\":null,"
            + "\"uploadedDocument\":{\"document_binary_url\":\"binaryUrl/documents/\","
            + "\"document_filename\":\"testFileName\",\"document_url\":null,\"category_id\":null,\"upload_timestamp\""
            + ":null,\"document_hash\":null},\"ownerDocument\":null,"
            + "\"creationDate\":null,\"shortDescription\":null,\"topLevelDocuments\":null,\""
            + "startingClaimDocuments\":null,\"responseClaimDocuments\":null,\"initialConsiderationDocuments\":null,"
            + "\"caseManagementDocuments\":null,\"eccDocuments\":null,\""
            + "withdrawalSettledDocuments\":null,\"hearingsDocuments\":null,\""
            + "judgmentAndReasonsDocuments\":null,\"reconsiderationDocuments\":null,\"miscDocuments\":null,\""
            + "documentType\":null,\"dateOfCorrespondence\":null,\"docNumber\":null,\"tornadoEmbeddedPdfUrl\":null,"
            + "\"excludeFromDcf\":null,\"documentIndex\":null}}],"
            + "\"referralInstruction\":null,\"referralReplyCollection\":null,\"updateReferralCollection\":null}}";

        String result = ReferralHelper.getDocumentRequest(caseData, "key");
        assertEquals(expectedDocumentSummaryNew, result);
    }

    @Test
    void documentRequestExistingReferral() throws JsonProcessingException {
        ReferralType referralType = createReferralTypeItem().getValue();
        String replyDateTime = Helper.getCurrentDateTime();
        referralType.setReferralReplyCollection(List.of(createReferralReplyTypeItem(REFERRAL_NUMBER, replyDateTime)));
        ReferralTypeItem referralTypeItem = new ReferralTypeItem();
        referralTypeItem.setValue(referralType);
        caseData.setReferralCollection(List.of(referralTypeItem));

        DynamicFixedListType selectReferralList =
            ReferralHelper.populateSelectReferralDropdown(caseData.getReferralCollection());
        if (selectReferralList == null) {
            throw new AssertionError();
        }
        selectReferralList.setValue(new DynamicValueType());
        selectReferralList.getValue().setCode(REFERRAL_NUMBER);
        caseData.setSelectReferral(selectReferralList);
        String replyDate = referralType.getReferralDate();

        String expectedDocumentSummaryExisting = "{\"accessKey\":\"key\",\"templateName\":\"EM-TRB-EGW-ENG-00067."
            + "docx\",\"outputName\":\"Referral Summary.pdf\",\"data\":{\"referralStatus\":\"Awaiting instructions\","
            + "\"caseNumber\":null,\"referralDate\":" + replyDate
            + ",\"referredBy\":null,\"referCaseTo\":null,"
            + "\"referentEmail\":null,\"isUrgent\":null,\"nextHearingDate\":\"11 Nov 2030\","
            + "\"referralSubject\":\"Other\",\"referralDetails\":null,"
            + "\"referralDocument\":null,\"referralInstruction\":null,\"referralReplyCollection\":[{\"id\":\"1\","
            + "\"value\":{\"directionTo\":\"directionTo\","
            + "\"replyToEmailAddress\":\"replyToEmail\",\"isUrgentReply\":\"isUrgent\","
            + "\"directionDetails\":\"details\",\"replyDocument\":[{\"id\":\"1\",\"value\":{\"typeOfDocument\":null,"
            + "\"uploadedDocument\":{\"document_binary_url\":\"binaryUrl/documents/\","
            + "\"document_filename\":\"testFileName\",\"document_url\":null,\"category_id\":null,\"upload_timestamp\""
            + ":null,\"document_hash\":null},\"ownerDocument\":null,"
            + "\"creationDate\":null,\"shortDescription\":null,\"topLevelDocuments\":null,\""
            + "startingClaimDocuments\":null,\"responseClaimDocuments\":null,\"initialConsiderationDocuments\":null,"
            + "\"caseManagementDocuments\":null,\"eccDocuments\":null,\""
            + "withdrawalSettledDocuments\":null,\"hearingsDocuments\":null,\""
            + "judgmentAndReasonsDocuments\":null,\"reconsiderationDocuments\":null,\"miscDocuments\":null,\""
            + "documentType\":null,\"dateOfCorrespondence\":null,\"docNumber\":null,\"tornadoEmbeddedPdfUrl\":null,"
            + "\"excludeFromDcf\":null,\"documentIndex\":null}}],"
            + "\"replyGeneralNotes\":\"replyNotes\",\"replyBy\":"
            + "\"replyBy\",\"replyDate\":\"" + Helper.getCurrentDate() + "\",\"replyDateTime\":\"" + replyDateTime
            + "\",\"referralSubject\":\"Other\",\"referralNumber\":\"1\"}}],\"updateReferralCollection\":null}}";

        String result = ReferralHelper.getDocumentRequest(caseData, "key");
        assertEquals(expectedDocumentSummaryExisting, result);
    }

    @Test
    void addErrorDocumentUpload() {
        DocumentTypeItem documentTypeItem = new DocumentTypeItem();
        DocumentType documentType = new DocumentType();
        documentType.setShortDescription("shortDescription");
        documentTypeItem.setId(UUID.randomUUID().toString());
        documentTypeItem.setValue(documentType);
        caseData = new CaseData();
        caseData.setReferralDocument(List.of(documentTypeItem));
        List<String> errors = new ArrayList<>();
        ReferralHelper.addDocumentUploadErrors(caseData.getReferralDocument(), errors);
        assertEquals("Short description is added but document is not uploaded.", errors.getFirst());
    }

    private Map<String, String> getExpectedPersonalisation() {
        Map<String, String> personalisation = new ConcurrentHashMap<>();
        personalisation.put("caseNumber", "caseRef");
        personalisation.put("emailFlag", "URGENT");
        personalisation.put("claimant", "claimant");
        personalisation.put("respondents", "Andrew Smith");
        personalisation.put("date", "11 Nov 2030");
        personalisation.put("body", "You have a new referral on this case.");
        personalisation.put("refNumber", REFERRAL_NUMBER);
        personalisation.put("subject", "ET1");
        personalisation.put("username", "First Last");
        personalisation.put("replyReferral", "Referred by");
        personalisation.put("linkToExUI", "linkToExui");
        personalisation.put(PERSONALISATION_KEY_CASE_ID, TEST_CASE_ID);
        personalisation.put(PERSONALISATION_KEY_CCD_ID, TEST_CASE_ID);
        personalisation.put(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES);
        personalisation.put(PERSONALISATION_KEY_EXPECTED_ROLE, PERSONALISATION_ROLE_DEFENDANT + ","
                + PERSONALISATION_ROLE_CREATOR + ","
                + PERSONALISATION_ROLE_SOLICITOR);
        return personalisation;
    }

    private RespondentSumTypeItem createRespondentType() {
        RespondentSumType respondentSumType = new RespondentSumType();
        respondentSumType.setRespondentName("Andrew Smith");
        RespondentSumTypeItem respondentSumTypeItem = new RespondentSumTypeItem();
        respondentSumTypeItem.setValue(respondentSumType);

        return respondentSumTypeItem;
    }

    private void setSelectReferralData() {
        caseData.setReferralCollection(List.of(createReferralTypeItem()));
        DynamicFixedListType selectReferralList =
                ReferralHelper.populateSelectReferralDropdown(caseData.getReferralCollection());
        if (selectReferralList == null) {
            throw new AssertionError();
        }
        selectReferralList.setValue(new DynamicValueType());
        selectReferralList.getValue().setCode(REFERRAL_NUMBER);
        caseData.setSelectReferral(selectReferralList);
    }

    private void setReferralReplyData() {
        caseData.setHearingAndReferralDetails("hearingDetails");
        caseData.setDirectionTo("directionTo");
        caseData.setReplyToEmailAddress("replyTo");
        caseData.setIsUrgentReply("isUrgent");
        caseData.setDirectionDetails("directionDetails");
        caseData.setReplyGeneralNotes("generalNotes");
        caseData.setReplyTo("replyTo");
        caseData.setReplyDetails("replyDetails");
    }

    private ReferralTypeItem createReferralTypeItem() {
        ReferralTypeItem referralTypeItem = new ReferralTypeItem();
        referralTypeItem.setId(REFERRAL_NUMBER);
        ReferralType referralType = new ReferralType();
        referralType.setReferralNumber(REFERRAL_NUMBER);
        referralType.setReferralSubject("Other");
        referralTypeItem.setValue(referralType);
        referralType.setReferralStatus(ReferralStatus.AWAITING_INSTRUCTIONS);
        return referralTypeItem;
    }

    private DocumentTypeItem createDocumentType(String id) {
        DocumentType documentType = new DocumentType();
        documentType.setUploadedDocument(new UploadedDocumentType());
        documentType.getUploadedDocument().setDocumentBinaryUrl("binaryUrl/documents/");
        documentType.getUploadedDocument().setDocumentFilename("testFileName");
        DocumentTypeItem document = new DocumentTypeItem();
        document.setId(id);
        document.setValue(documentType);
        return document;
    }

    private ReferralReplyTypeItem createReferralReplyTypeItem(String id, String replyDateTime) {
        ReferralReplyType referralReplyType = new ReferralReplyType();
        referralReplyType.setReplyDate(Helper.getCurrentDate());
        referralReplyType.setReplyBy("replyBy");
        referralReplyType.setReplyGeneralNotes("replyNotes");
        referralReplyType.setIsUrgentReply("isUrgent");
        referralReplyType.setDirectionDetails("details");
        referralReplyType.setReplyToEmailAddress("replyToEmail");
        referralReplyType.setDirectionTo("directionTo");
        referralReplyType.setReplyDocument(List.of(createDocumentType(REFERRAL_NUMBER)));
        referralReplyType.setReplyDateTime(replyDateTime);
        referralReplyType.setReferralSubject("Other");
        referralReplyType.setReferralNumber(REFERRAL_NUMBER);

        ReferralReplyTypeItem referralReplyTypeItem = new ReferralReplyTypeItem();
        referralReplyTypeItem.setId(id);
        referralReplyTypeItem.setValue(referralReplyType);

        return referralReplyTypeItem;
    }

    private UpdateReferralType createUpdateReferralType() {
        UpdateReferralType updateReferralType = new UpdateReferralType();
        updateReferralType.setUpdateReferCaseTo("Judge");
        updateReferralType.setUpdateReferralSubject("Subject");
        updateReferralType.setUpdateReferralDetails("Details");
        updateReferralType.setUpdateIsUrgent("Yes");
        updateReferralType.setUpdateReferralInstruction("Instruction");
        updateReferralType.setUpdateReferralSubjectSpecify("Subject Specify");
        updateReferralType.setUpdateReferredBy("FullName");
        updateReferralType.setUpdateReferralDate(Helper.getCurrentDate());
        return updateReferralType;
    }

    private static void addHearingToCaseData(CaseData caseData) {
        HearingType hearingType = new HearingType();
        hearingType.setHearingNumber(REFERRAL_NUMBER);
        DateListedType dateListedType = new DateListedType();
        dateListedType.setHearingVenueDay(DynamicFixedListType.of(DynamicValueType.create("Manchester", "Manchester")));
        dateListedType.setListedDate("2030-11-11T00:00:00.000");
        dateListedType.setHearingStatus("Listed");
        DateListedTypeItem dateListedTypeItem = new DateListedTypeItem();
        dateListedTypeItem.setValue(dateListedType);
        hearingType.setHearingDateCollection(List.of(dateListedTypeItem));
        HearingTypeItem hearingTypeItem = new HearingTypeItem();
        hearingTypeItem.setValue(hearingType);
        caseData.setHearingCollection(List.of(hearingTypeItem));
    }

    @Test
    void addReferralDocumentToDocumentCollection() {
        caseData.setReferralCollection(List.of(createReferralTypeItem()));
        UploadedDocumentType doc = UploadedDocumentType.builder().documentFilename("fileName").documentUrl("url")
                .documentBinaryUrl("binaryUrl").build();
        caseData.getReferralCollection().getFirst().getValue().setReferralSummaryPdf(doc);
        DynamicFixedListType selectReferralList =
            ReferralHelper.populateSelectReferralDropdown(caseData.getReferralCollection());
        if (selectReferralList == null) {
            throw new AssertionError();
        }
        selectReferralList.setValue(new DynamicValueType());
        selectReferralList.getValue().setCode(REFERRAL_NUMBER);
        caseData.setSelectReferral(selectReferralList);
        ReferralHelper.addReferralDocumentToDocumentCollection(caseData);
        assertEquals(1, caseData.getDocumentCollection().size());

    }

    @ParameterizedTest
    @MethodSource("provideReferralSubject")
    void updateReferralSubject(String initialSubject, String expectedSubject) {
        assertEquals(expectedSubject, ReferralHelper.setReferralSubject(initialSubject));
    }

    private static Stream<Arguments> provideReferralSubject() {
        return Stream.of(
                Arguments.of(PARTY_NOT_RESPONDED_COMPILED, PARTY_NOT_RESPONDED_COMPLIED),
                Arguments.of("Rule 50 application", "Rule 49 Application"),
                Arguments.of("Rule 21", "Rule 22"),
                Arguments.of("Other", "Other"),
                Arguments.of("ET1", "ET1")
        );
    }

    @Test
    void populateHearingReferralDetails_WithReferralNumber() {
        caseData.setSelectReferral(new DynamicFixedListType(REFERRAL_NUMBER));
        ReferralType referral = new ReferralType();
        referral.setReferralNumber("5");
        referral.setReferralDocument(List.of(createDocumentType(REFERRAL_NUMBER), createDocumentType("2")));
        ReferralTypeItem referralTypeItem = new ReferralTypeItem();
        referralTypeItem.setId(REFERRAL_NUMBER);
        referralTypeItem.setValue(referral);
        caseData.setReferralCollection(List.of(referralTypeItem));
        caseData.setConciliationTrack(CONCILIATION_TRACK_NO_CONCILIATION);

        String markdown = ReferralHelper.populateHearingReferralDetails(caseData);
        assertTrue(markdown.contains("|Referral 5||"));
    }

    @Test
    void populateHearingReferralDetails_WithEmptyReferralNumber() {
        caseData.setSelectReferral(new DynamicFixedListType(REFERRAL_NUMBER));
        ReferralType referral = new ReferralType();
        referral.setReferralNumber("");
        referral.setReferralDocument(List.of(createDocumentType(REFERRAL_NUMBER)));
        ReferralTypeItem referralTypeItem = new ReferralTypeItem();
        referralTypeItem.setId(REFERRAL_NUMBER);
        referralTypeItem.setValue(referral);
        caseData.setReferralCollection(List.of(referralTypeItem));
        caseData.setConciliationTrack(CONCILIATION_TRACK_NO_CONCILIATION);

        String markdown = ReferralHelper.populateHearingReferralDetails(caseData);
        assertTrue(markdown.contains("|Referral||"));
    }

    @Test
    void shouldReturnSelectedReferral_whenValidDataProvided() {
        ReferralType referralType = new ReferralType();
        referralType.setReferralNumber(REFERRAL_NUMBER);
        ReferralTypeItem item = new ReferralTypeItem();
        item.setId(REFERRAL_NUMBER);
        item.setValue(referralType);
        CaseData caseDataWithSelectedReferral = new CaseData();
        caseDataWithSelectedReferral.setReferralCollection(List.of(item));
        DynamicFixedListType selectReferral = new DynamicFixedListType();
        DynamicValueType value = new DynamicValueType();
        value.setCode(REFERRAL_NUMBER);
        selectReferral.setValue(value);
        caseDataWithSelectedReferral.setSelectReferral(selectReferral);

        ReferralType result = ReferralHelper.getSelectedReferral(caseDataWithSelectedReferral);
        Assertions.assertNotNull(result);
        assertEquals(REFERRAL_NUMBER, result.getReferralNumber());
    }

    @Test
    void shouldThrowNotFoundException_whenReferralCollectionIsNull() {
        CaseData caseDataWithNullReferralCollection = new CaseData();
        caseDataWithNullReferralCollection.setReferralCollection(null);
        caseDataWithNullReferralCollection.setSelectReferral(new DynamicFixedListType());
        assertThrows(NotFoundException.class, () ->
                ReferralHelper.getSelectedReferral(caseDataWithNullReferralCollection));
    }

    @Test
    void shouldThrowNotFoundException_whenReferralCollectionIsEmpty() {
        CaseData caseDataWithEmptyCaseDataWithNullReferralCollection = new CaseData();
        caseDataWithEmptyCaseDataWithNullReferralCollection.setReferralCollection(List.of());
        caseDataWithEmptyCaseDataWithNullReferralCollection.setSelectReferral(new DynamicFixedListType());
        assertThrows(NotFoundException.class, () ->
                ReferralHelper.getSelectedReferral(caseDataWithEmptyCaseDataWithNullReferralCollection));
    }

    @ParameterizedTest
    @MethodSource("provideInvalidSelectReferralCases")
    void shouldThrowNotFoundException_whenSelectReferralIsInvalid(
            CaseData caseData) {
        assertThrows(NotFoundException.class, () -> ReferralHelper.getSelectedReferral(caseData));
    }

    private static Stream<Arguments> provideInvalidSelectReferralCases() {
        // Case 1: selectReferral is null
        CaseData caseDataWithNullSelectReferral = new CaseData();
        ReferralType referralType1 = new ReferralType();
        ReferralTypeItem item1 = new ReferralTypeItem();
        item1.setId(REFERRAL_NUMBER);
        item1.setValue(referralType1);
        caseDataWithNullSelectReferral.setReferralCollection(List.of(item1));
        caseDataWithNullSelectReferral.setSelectReferral(null);

        // Case 2: selectReferral value is null
        CaseData caseDataWithNullSelectReferralValue = new CaseData();
        ReferralType referralType2 = new ReferralType();
        ReferralTypeItem item2 = new ReferralTypeItem();
        item2.setId(REFERRAL_NUMBER);
        item2.setValue(referralType2);
        caseDataWithNullSelectReferralValue.setReferralCollection(List.of(item2));
        DynamicFixedListType selectReferral2 = new DynamicFixedListType();
        selectReferral2.setValue(null);
        caseDataWithNullSelectReferralValue.setSelectReferral(selectReferral2);

        // Case 3: selectReferral code is null or empty
        CaseData caseDataWithEmptyCode = getCaseDataWithEmptyCode();

        return Stream.of(
                Arguments.of(caseDataWithNullSelectReferral),
                Arguments.of(caseDataWithNullSelectReferralValue),
                Arguments.of(caseDataWithEmptyCode)
        );
    }

    private static @NonNull CaseData getCaseDataWithEmptyCode() {
        ReferralType referralType3 = new ReferralType();
        ReferralTypeItem item3 = new ReferralTypeItem();
        item3.setId(REFERRAL_NUMBER);
        item3.setValue(referralType3);
        CaseData caseDataWithEmptyCode = new CaseData();
        caseDataWithEmptyCode.setReferralCollection(List.of(item3));
        DynamicFixedListType selectReferral3 = new DynamicFixedListType();
        DynamicValueType value3 = new DynamicValueType();
        value3.setCode("");
        selectReferral3.setValue(value3);
        caseDataWithEmptyCode.setSelectReferral(selectReferral3);
        return caseDataWithEmptyCode;
    }

    @Test
    void shouldThrowNotFoundException_whenSelectReferralCodeIsNotANumber() {
        CaseData caseDataWithInvalidSelectReferralCode = new CaseData();
        ReferralType referralType = new ReferralType();
        ReferralTypeItem item = new ReferralTypeItem();
        item.setId(REFERRAL_NUMBER);
        item.setValue(referralType);
        caseDataWithInvalidSelectReferralCode.setReferralCollection(List.of(item));
        DynamicFixedListType selectReferral = new DynamicFixedListType();
        DynamicValueType value = new DynamicValueType();
        value.setCode("abc");
        selectReferral.setValue(value);
        caseDataWithInvalidSelectReferralCode.setSelectReferral(selectReferral);
        assertThrows(NotFoundException.class, () ->
                ReferralHelper.getSelectedReferral(caseDataWithInvalidSelectReferralCode));
    }

    @Test
    void shouldThrowNotFoundException_whenReferralIndexOutOfBounds() {
        CaseData caseDataWithReferralIndexOutOfBounds = new CaseData();
        ReferralType referralType = new ReferralType();
        ReferralTypeItem item = new ReferralTypeItem();
        item.setId(REFERRAL_NUMBER);
        item.setValue(referralType);
        caseDataWithReferralIndexOutOfBounds.setReferralCollection(List.of(item));
        DynamicFixedListType selectReferral = new DynamicFixedListType();
        DynamicValueType value = new DynamicValueType();
        value.setCode("2"); // Only one item, index 1 is out of bounds
        selectReferral.setValue(value);
        caseDataWithReferralIndexOutOfBounds.setSelectReferral(selectReferral);
        assertThrows(NotFoundException.class, () ->
                ReferralHelper.getSelectedReferral(caseDataWithReferralIndexOutOfBounds));
    }
}
