package uk.gov.hmcts.ethos.replacement.docmosis.service;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.util.ReflectionTestUtils;
import uk.gov.hmcts.ecm.common.model.helper.Constants;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.ccd.items.ListTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.CaseLink;
import uk.gov.hmcts.et.common.model.ccd.types.ClaimantIndType;
import uk.gov.hmcts.et.common.model.ccd.types.LinkReason;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.Helper;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.CASE_NUMBER;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CCD_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_EXPECTED_ROLE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_SHOULD_CHECK_ACCESS;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CLAIMANT_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CREATOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_DEFENDANT;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.CaseLinksEmailService.CASE_LINK;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.CaseLinksEmailService.CASE_TITLE;

@ExtendWith(SpringExtension.class)
class CaseLinksEmailServiceTest {
    private static final String RESPONDENT_NAME = "Respondent";
    private static final String REP_EMAIL = "rep1@test.com";
    private static final String CLAIMANT_UNREPRESENTED_EMAIL = "claimant@unrepresented.com";
    private static final String LEGAL_REP = "legalRep";
    private static final String AUTH_TOKEN = "Bearer eyJhbGJbpjciOiJIUzI1NiJ9";
    private static final String ETHOS_CASE_REFERENCE = "6000001/2026";
    private static final String CASE_ID = "1234567890123456";
    private static final String CLAIMANT_FIRST_NAME = "Claimant";
    private static final String CLAIMANT_LAST_NAME = "Last";

    private static final String CASE_LINKED_TEMPLATE_ID_FIELD_NAME = "caseLinkedTemplateId";
    private static final String CASE_LINKED_TEMPLATE_ID_VALUE = "1";
    private static final String CASE_UNLINKED_TEMPLATE_ID_FIELD_NAME = "caseUnlinkedTemplateId";
    private static final String CASE_UNLINKED_TEMPLATE_ID_VALUE = "2";
    private static final String CASE_LINKED_LEGAL_REP_TEMPLATE_ID_FIELD_NAME = "caseLinkedLegalRepTemplateId";
    private static final String CASE_LINKED_LEGAL_REP_TEMPLATE_ID_VALUE = "3";
    private static final String CASE_UNLINKED_LEGAL_REP_TEMPLATE_ID_FIELD_NAME = "caseUnlinkedLegalRepTemplateId";
    private static final String CASE_UNLINKED_LEGAL_REP_TEMPLATE_ID_VALUE = "4";

    private CaseLinksEmailService caseLinksEmailService;
    @MockitoBean
    private EmailService emailService;
    @MockitoBean
    private CaseRetrievalForCaseWorkerService caseRetrievalForCaseWorkerService;
    private CCDRequest ccdRequest;
    private SubmitEvent submitEvent;
    private CaseDetails caseDetails;
    private Map<String, Object> claimantPersonalisation;
    private Map<String, Object> repPersonalisation;

    @BeforeEach
    void setUp() {
        caseLinksEmailService = new CaseLinksEmailService(
                caseRetrievalForCaseWorkerService,
                emailService);
        ReflectionTestUtils.setField(caseLinksEmailService, CASE_LINKED_TEMPLATE_ID_FIELD_NAME,
                CASE_LINKED_TEMPLATE_ID_VALUE);
        ReflectionTestUtils.setField(caseLinksEmailService, CASE_UNLINKED_TEMPLATE_ID_FIELD_NAME,
                CASE_UNLINKED_TEMPLATE_ID_VALUE);
        ReflectionTestUtils.setField(caseLinksEmailService, CASE_LINKED_LEGAL_REP_TEMPLATE_ID_FIELD_NAME,
                CASE_LINKED_LEGAL_REP_TEMPLATE_ID_VALUE);
        ReflectionTestUtils.setField(caseLinksEmailService, CASE_UNLINKED_LEGAL_REP_TEMPLATE_ID_FIELD_NAME,
                CASE_UNLINKED_LEGAL_REP_TEMPLATE_ID_VALUE);
        when(emailService.getCitizenCaseLink("1234")).thenReturn("citizenUrl/1234");
        when(emailService.getExuiCaseLink("1234")).thenReturn("manageCase/1234");

        claimantPersonalisation = Map.of(
                "caseNumber", "12345/6789",
                "linkToManageCase", "To manage your case, go to citizenUrl/1234",
                PERSONALISATION_KEY_CASE_ID, "1234",
                PERSONALISATION_KEY_CCD_ID, "1234",
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE,
                List.of(PERSONALISATION_ROLE_CREATOR, PERSONALISATION_ROLE_CLAIMANT_SOLICITOR));

        repPersonalisation = Map.of(
                "caseTitle", "Claimant LastName vs Respondent, Respondent Unrepresented, Respondent Represented",
                "caseNumber", "12345/6789",
                "linkToManageCase", "manageCase/1234",
                PERSONALISATION_KEY_CASE_ID, "1234",
                PERSONALISATION_KEY_CCD_ID, "1234",
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_EXPECTED_ROLE,
                List.of(PERSONALISATION_ROLE_DEFENDANT, PERSONALISATION_ROLE_SOLICITOR));

        RespondentSumType respondentSumType = new RespondentSumType();
        respondentSumType.setRespondentName(RESPONDENT_NAME);
        respondentSumType.setRespondentEmail("res@rep.com");

        CaseLink caseLink = getCaseLink("CLRC017");
        ListTypeItem<CaseLink> caseLinks = ListTypeItem.from(caseLink);

        caseDetails = CaseDataBuilder.builder()
                .withEthosCaseReference("12345/6789")
                .withClaimantType(CLAIMANT_UNREPRESENTED_EMAIL)
                .withClaimantRepresentedQuestion("No")
                .withRepresentativeClaimantType("Claimant Rep", "claimant@represented.com")
                .withClaimantIndType("Claimant", "LastName", "Mr", "Mr")
                .withRespondent(respondentSumType)
                .withRespondentWithAddress("Respondent Unrepresented",
                        "32 Sweet Street", "14 House", null,
                        "Manchester", "M11 4ED", "United Kingdom",
                        null, "respondent@unrepresented.com")
                .withRespondentWithAddress("Respondent Represented",
                        "32 Sweet Street", "14 House", null,
                        "Manchester", "M11 4ED", "United Kingdom",
                        null)
                .withRespondentRepresentative("Respondent Represented", LEGAL_REP, REP_EMAIL)
                .withHearing(CASE_LINKED_TEMPLATE_ID_VALUE, "test", "Judy", "Venue", List.of("Telephone", "Video"),
                        "length num", "type", "Yes")
                .withHearingSession(
                        0, "2029-11-25T12:11:00.000",
                        Constants.HEARING_STATUS_LISTED,
                        true)
                .withCaseLinks(caseLinks)
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);

        caseDetails.setCaseId("1234");
        ccdRequest = new CCDRequest(caseDetails);

        submitEvent = new SubmitEvent();
        submitEvent.setCaseData(new CaseData());
        when(caseRetrievalForCaseWorkerService.caseRetrievalRequest(eq(AUTH_TOKEN), any(), any(), any()))
                .thenReturn(submitEvent);
    }

    @Test
    void shouldSendCaseLinkingEmailsToAllParties() {
        caseLinksEmailService.sendMailWhenCaseLinkForHearing(ccdRequest,
                AUTH_TOKEN,
                true);
        verify(emailService, times(2)).sendEmail(any(), any(), any());
        verify(emailService).sendEmail(CASE_LINKED_TEMPLATE_ID_VALUE, CLAIMANT_UNREPRESENTED_EMAIL,
                claimantPersonalisation);
        verify(emailService).sendEmail(CASE_LINKED_LEGAL_REP_TEMPLATE_ID_VALUE, REP_EMAIL, repPersonalisation);
    }

    @Test
    void shouldNotSendCaseLinkingEmailWhenNoRespondentEmail() {
        ccdRequest.getCaseDetails().getCaseData().getRespondentCollection().getFirst().getValue()
                .setRespondentEmail(StringUtils.EMPTY);
        caseLinksEmailService.sendMailWhenCaseLinkForHearing(ccdRequest, AUTH_TOKEN, true);
        verify(emailService, times(2)).sendEmail(any(), any(), any());
        verify(emailService).sendEmail(CASE_LINKED_TEMPLATE_ID_VALUE, CLAIMANT_UNREPRESENTED_EMAIL,
                claimantPersonalisation);
        verify(emailService).sendEmail(CASE_LINKED_LEGAL_REP_TEMPLATE_ID_VALUE, REP_EMAIL, repPersonalisation);
    }

    @Test
    void shouldNotSendCaseLinkingEmailWhenRespondentEmailNull() {
        ccdRequest.getCaseDetails().getCaseData().getRespondentCollection().getFirst().getValue()
                .setRespondentEmail(null);
        caseLinksEmailService.sendMailWhenCaseLinkForHearing(ccdRequest, AUTH_TOKEN, true);
        verify(emailService, times(2)).sendEmail(any(), any(), any());
        verify(emailService).sendEmail(CASE_LINKED_TEMPLATE_ID_VALUE, CLAIMANT_UNREPRESENTED_EMAIL,
                claimantPersonalisation);
        verify(emailService).sendEmail(CASE_LINKED_LEGAL_REP_TEMPLATE_ID_VALUE, REP_EMAIL, repPersonalisation);
    }

    @Test
    void shouldNotSendCaseLinkingEmailsWhenNonHearingCaseLink() {
        CaseLink caseLink1 = getCaseLink("CLRC016");
        ListTypeItem<CaseLink> caseLinks = ListTypeItem.from(caseLink1);
        ccdRequest.getCaseDetails().getCaseData().setCaseLinks(caseLinks);

        caseLinksEmailService.sendMailWhenCaseLinkForHearing(ccdRequest,
                AUTH_TOKEN,
                true);

        verify(emailService, times(0)).sendEmail(any(), any(), any());
    }

    @Test
    void shouldSendEmailsWhenExistingCaseLinksAndAddingCaseLink() {
        CaseLink caseLink = getCaseLink("CLRC017");
        CaseLink caseLink1 = getCaseLink("CLRC016");
        ListTypeItem<CaseLink> caseLinksAfterSubmit = ListTypeItem.from(caseLink, caseLink1);
        caseDetails.getCaseData().setCaseLinks(caseLinksAfterSubmit);
        var caseLinksBeforeSubmit = ListTypeItem.from(caseLinksAfterSubmit.get(1));
        submitEvent.getCaseData().setCaseLinks(caseLinksBeforeSubmit);

        caseLinksEmailService.sendMailWhenCaseLinkForHearing(ccdRequest,
                AUTH_TOKEN,
                true);

        verify(emailService, times(2)).sendEmail(any(), any(), any());
        verify(emailService).sendEmail(CASE_LINKED_TEMPLATE_ID_VALUE, CLAIMANT_UNREPRESENTED_EMAIL,
                claimantPersonalisation);
        verify(emailService).sendEmail(CASE_LINKED_LEGAL_REP_TEMPLATE_ID_VALUE, REP_EMAIL, repPersonalisation);
    }

    @Test
    void shouldSendCaseUnLinkingEmailsWhenExistingCaseLinks() {
        CaseLink caseLink = getCaseLink("CLRC017");
        CaseLink caseLink1 = getCaseLink("CLRC016");
        ListTypeItem<CaseLink> caseLinksBeforeSubmit = ListTypeItem.from(caseLink, caseLink1);
        var caseLinksAfterSubmit = ListTypeItem.from(caseLinksBeforeSubmit.get(1));
        submitEvent.getCaseData().setCaseLinks(caseLinksBeforeSubmit);
        caseDetails.getCaseData().setCaseLinks(caseLinksAfterSubmit);

        caseLinksEmailService.sendMailWhenCaseLinkForHearing(ccdRequest,
                AUTH_TOKEN,
                false);

        verify(emailService, times(2)).sendEmail(any(), any(), any());
        verify(emailService).sendEmail(CASE_UNLINKED_TEMPLATE_ID_VALUE, CLAIMANT_UNREPRESENTED_EMAIL,
                claimantPersonalisation);
        verify(emailService).sendEmail(CASE_UNLINKED_LEGAL_REP_TEMPLATE_ID_VALUE, REP_EMAIL, repPersonalisation);
    }

    @Test
    void shouldSendCaseUnLinkingEmailsWhenRemovingLastCaseLink() {
        CaseLink caseLink = getCaseLink("CLRC017");
        ListTypeItem<CaseLink> caseLinksBeforeSubmit = ListTypeItem.from(caseLink);
        submitEvent.getCaseData().setCaseLinks(caseLinksBeforeSubmit);

        caseDetails.getCaseData().setCaseLinks(null);

        caseLinksEmailService.sendMailWhenCaseLinkForHearing(ccdRequest,
                AUTH_TOKEN,
                false);

        verify(emailService, times(2)).sendEmail(any(), any(), any());
        verify(emailService).sendEmail(CASE_UNLINKED_TEMPLATE_ID_VALUE, CLAIMANT_UNREPRESENTED_EMAIL,
                claimantPersonalisation);
        verify(emailService).sendEmail(CASE_UNLINKED_LEGAL_REP_TEMPLATE_ID_VALUE, REP_EMAIL, repPersonalisation);
    }

    @Test
    void shouldSendCaseUnLinkingEmailsWhenRemovingLastCaseLinkFromEmptyList() {
        CaseLink caseLink = getCaseLink("CLRC017");
        ListTypeItem<CaseLink> caseLinksBeforeSubmit = ListTypeItem.from(caseLink);
        submitEvent.getCaseData().setCaseLinks(caseLinksBeforeSubmit);
        ListTypeItem<CaseLink> caseLinkListTypeItem = new ListTypeItem<>();
        caseDetails.getCaseData().setCaseLinks(caseLinkListTypeItem);

        caseLinksEmailService.sendMailWhenCaseLinkForHearing(ccdRequest,
                AUTH_TOKEN,
                false);

        verify(emailService, times(2)).sendEmail(any(), any(), any());
        verify(emailService).sendEmail(CASE_UNLINKED_TEMPLATE_ID_VALUE, CLAIMANT_UNREPRESENTED_EMAIL,
                claimantPersonalisation);
        verify(emailService).sendEmail(CASE_UNLINKED_LEGAL_REP_TEMPLATE_ID_VALUE, REP_EMAIL, repPersonalisation);
    }

    @Test
    void shouldNotSendCaseUnLinkingEmailsWhenRemovingNonHearingLink() {
        ListTypeItem<CaseLink> caseLinkListTypeItem = new ListTypeItem<>();
        CaseLink caseLink1 = getCaseLink("CLRC016");
        ListTypeItem<CaseLink> caseLinksBeforeSubmit = ListTypeItem.from(caseLink1);
        submitEvent.getCaseData().setCaseLinks(caseLinksBeforeSubmit);
        caseDetails.getCaseData().setCaseLinks(caseLinkListTypeItem);

        caseLinksEmailService.sendMailWhenCaseLinkForHearing(ccdRequest,
                AUTH_TOKEN,
                false);

        verify(emailService, times(0)).sendEmail(any(), any(), any());
    }

    private CaseLink getCaseLink(String linkReasonCode) {
        LinkReason linkReason = new LinkReason();
        linkReason.setReason(linkReasonCode);
        ListTypeItem<LinkReason> linkReasons = ListTypeItem.from(linkReason, CASE_LINKED_TEMPLATE_ID_VALUE);

        return CaseLink.builder().caseReference(CASE_LINKED_TEMPLATE_ID_VALUE).caseType(ENGLANDWALES_CASE_TYPE_ID)
                .reasonForLink(linkReasons).build();
    }

    @Test
    void theGetClaimantPersonalisation() {
        CaseData caseData = new CaseData();
        caseData.setEthosCaseReference(ETHOS_CASE_REFERENCE);
        when(emailService.getCitizenCaseLink(CASE_ID)).thenReturn(CASE_LINK);
        Map<String, Object> tmpClaimantPersonalisation = caseLinksEmailService
                .getClaimantPersonalisation(CASE_ID, caseData);
        assertThat(tmpClaimantPersonalisation).containsEntry("caseNumber", ETHOS_CASE_REFERENCE)
                .containsEntry("linkToManageCase", "To manage your case, go to " + CASE_LINK)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void theGetLegalRepPersonalisation() {
        CaseData caseData = new CaseData();
        caseData.setEthosCaseReference(ETHOS_CASE_REFERENCE);
        ClaimantIndType claimantIndType = new ClaimantIndType();
        claimantIndType.setClaimantFirstNames(CLAIMANT_FIRST_NAME);
        claimantIndType.setClaimantLastName(CLAIMANT_LAST_NAME);
        caseData.setClaimantIndType(claimantIndType);
        RespondentSumTypeItem respondent = new RespondentSumTypeItem();
        respondent.setValue(new RespondentSumType());
        respondent.getValue().setRespondentName(RESPONDENT_NAME);
        caseData.setRespondentCollection(List.of(respondent));
        String claimant = caseData.getClaimantIndType().getClaimantFirstNames()
                + StringUtils.SPACE
                + caseData.getClaimantIndType().getClaimantLastName();
        String respondents = Helper.getRespondentNames(caseData);
        when(emailService.getExuiCaseLink(CASE_ID)).thenReturn(CASE_LINK);
        Map<String, Object> tmpRepPersonalisation = caseLinksEmailService.getLegalRepPersonalisation(caseData, CASE_ID);
        assertThat(tmpRepPersonalisation).containsEntry(CASE_TITLE, claimant + " vs " + respondents)
                .containsEntry(CASE_NUMBER, caseData.getEthosCaseReference())
                .containsEntry(CASE_LINK, CASE_LINK)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }

    @Test
    void theGetRespondentPersonalisation() {
        CaseData caseData = new CaseData();
        caseData.setEthosCaseReference(ETHOS_CASE_REFERENCE);
        Map<String, Object> respondentPersonalisation = caseLinksEmailService
                .getRespondentPersonalisation(caseData, CASE_ID);
        assertThat(respondentPersonalisation).containsEntry(CASE_NUMBER, caseData.getEthosCaseReference())
                .containsEntry(CASE_LINK, StringUtils.EMPTY)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, CASE_ID);
    }
}
