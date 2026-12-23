package uk.gov.hmcts.ethos.replacement.docmosis.service;

import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.SubmitEvent;
import uk.gov.hmcts.et.common.model.ccd.items.GenericTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.ListTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.CaseLink;
import uk.gov.hmcts.et.common.model.ccd.types.RepresentedTypeR;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.CaseLinksHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.Helper;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.NotificationHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.NotificationUtils;

import java.util.List;
import java.util.Map;

import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CLAIMANT_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_CREATOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_DEFENDANT;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLE_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.NotificationHelper.getRespondentRepresentative;

@Service
@RequiredArgsConstructor
public class CaseLinksEmailService {
    public static final String CASE_NUMBER = "caseNumber";
    public static final String CASE_LINK = "linkToManageCase";
    public static final String CASE_TITLE = "caseTitle";
    private final CaseRetrievalForCaseWorkerService caseRetrievalForCaseWorkerService;
    private final EmailService emailService;
    @Value("${template.case-links.linked}")
    private String caseLinkedTemplateId;
    @Value("${template.case-links.unlinked}")
    private String caseUnlinkedTemplateId;
    @Value("${template.case-links.linked-rep}")
    private String caseLinkedLegalRepTemplateId;
    @Value("${template.case-links.unlinked-rep}")
    private String caseUnlinkedLegalRepTemplateId;

    /**
     * Called on about to submit case linking update.
     * Sends email to claimant and respondents that are unrepresented
     *
     * @param ccdRequest holds the request and case data
     * @param userToken  auth token
     * @param isLinking  determines if a case is being linked or unlinked
     */
    public void sendMailWhenCaseLinkForHearing(CCDRequest ccdRequest, String userToken, boolean isLinking) {
        SubmitEvent currentCase = caseRetrievalForCaseWorkerService.caseRetrievalRequest(userToken,
                ccdRequest.getCaseDetails().getCaseTypeId(), ccdRequest.getCaseDetails().getJurisdiction(),
                ccdRequest.getCaseDetails().getCaseId());
        ListTypeItem<CaseLink> caseLinksBeforeSubmit = currentCase.getCaseData().getCaseLinks();
        ListTypeItem<CaseLink> caseLinksAfterSubmit = ccdRequest.getCaseDetails().getCaseData().getCaseLinks();

        if (isLinking) {
            sendCaseLinkingEmails(ccdRequest.getCaseDetails(), caseLinksBeforeSubmit, caseLinksAfterSubmit, true);
        } else {
            // When removing case links we reverse the order of the lists passed to this function
            sendCaseLinkingEmails(ccdRequest.getCaseDetails(), caseLinksAfterSubmit, caseLinksBeforeSubmit, false);
        }
    }

    private void sendCaseLinkingEmails(CaseDetails caseDetails,
                                       ListTypeItem<CaseLink> list1,
                                       ListTypeItem<CaseLink> list2,
                                       Boolean isLinking) {
        boolean isLinkedForHearing;
        if (list1 == null || list1.isEmpty()) {
            isLinkedForHearing = CaseLinksHelper.isLinkedForHearing(list2);
        } else {
            List<GenericTypeItem<CaseLink>> diff = list2.stream()
                    .filter(element -> !list1.contains(element))
                    .toList();
            isLinkedForHearing = CaseLinksHelper.isLinkedForHearing(diff);
        }
        if (isLinkedForHearing) {
            sendEmails(caseDetails, isLinking);
        }
    }

    private void sendEmails(CaseDetails caseDetails, boolean isLinking) {
        CaseData caseData = caseDetails.getCaseData();
        String templateId = isLinking ? caseLinkedTemplateId : caseUnlinkedTemplateId;
        String caseId = caseDetails.getCaseId();

        sendEmailToClaimant(caseId, caseData, templateId);

        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        for (RespondentSumTypeItem respondent : respondents) {
            RepresentedTypeR representative = getRespondentRepresentative(caseData, respondent.getValue());
            if (representative != null) {
                sendEmailToLegalRep(caseId, representative, caseData, isLinking);
            } else {
                sendEmailToUnrepresentedRespondent(caseDetails.getCaseId(), respondent, caseData, templateId);
            }
        }
    }

    private void sendEmailToClaimant(String caseId, CaseData caseData, String templateId) {
        if (NO.equals(caseData.getClaimantRepresentedQuestion())) {
            Map<String, Object> claimantPersonalisation = getClaimantPersonalisation(caseId, caseData);
            String emailAddress = caseData.getClaimantType().getClaimantEmailAddress();
            if (StringUtils.isNotEmpty(emailAddress)) {
                emailService.sendEmail(templateId,
                        emailAddress,
                        claimantPersonalisation);
            }
        }
    }

    /**
     * Builds the email personalisation map for case linking and unlinking notifications sent to a claimant.
     *
     * <p>Populates the Ethos case reference ({@code caseNumber}), the Citizen Hub manage-case link
     * ({@code linkToManageCase}), and the CCD case identifiers ({@code ccdId} and {@code caseId}).</p>
     *
     * @param caseId   the CCD case identifier used for the Citizen Hub link and case ID fields
     * @param caseData the case data containing the Ethos case reference
     * @return a personalisation map populated with claimant notification fields
     */
    public Map<String, Object> getClaimantPersonalisation(String caseId, CaseData caseData) {
        Map<String, Object> claimantPersonalisation = Map.of(
                CASE_NUMBER, caseData.getEthosCaseReference(),
                CASE_LINK, "To manage your case, go to "
                        + emailService.getCitizenCaseLink(caseId)
        );
        return NotificationUtils.addCaseIdToPersonalisation(claimantPersonalisation, caseId, YES,
                List.of(PERSONALISATION_ROLE_CREATOR, PERSONALISATION_ROLE_CLAIMANT_SOLICITOR));
    }

    private void sendEmailToLegalRep(String caseId,
                                     RepresentedTypeR representative,
                                     CaseData caseData,
                                     boolean isLinking) {
        String legalRepEmail = representative.getRepresentativeEmailAddress();

        if (StringUtils.isNotEmpty(legalRepEmail)) {
            String repEmailTemplateId = isLinking ? caseLinkedLegalRepTemplateId : caseUnlinkedLegalRepTemplateId;
            Map<String, Object> repPersonalisation = getLegalRepPersonalisation(caseData, caseId);
            emailService.sendEmail(repEmailTemplateId, legalRepEmail, repPersonalisation);
        }
    }

    /**
     * Builds the email personalisation map for case linking and unlinking notifications sent to a legal representative.
     *
     * <p>Populates the case title ({@code caseTitle}), the Ethos case reference ({@code caseNumber}),
     * the ExUI manage-case link ({@code linkToManageCase}), and the CCD case identifiers
     * ({@code ccdId} and {@code caseId}).</p>
     *
     * @param caseData the case data containing claimant, respondent, and Ethos case reference details
     * @param caseId   the CCD case identifier used for the ExUI link and case ID fields
     * @return a personalisation map populated with legal representative notification fields
     */
    public Map<String, Object> getLegalRepPersonalisation(CaseData caseData, String caseId) {
        String claimant = caseData.getClaimantIndType().getClaimantFirstNames()
                + StringUtils.SPACE
                + caseData.getClaimantIndType().getClaimantLastName();
        String respondents = Helper.getRespondentNames(caseData);
        Map<String, Object> repPersonalisation = Map.of(
                CASE_TITLE, claimant + " vs " + respondents,
                CASE_NUMBER, caseData.getEthosCaseReference(),
                CASE_LINK, emailService.getExuiCaseLink(caseId)
        );
        return NotificationUtils.addCaseIdToPersonalisation(repPersonalisation, caseId, YES,
                List.of(PERSONALISATION_ROLE_DEFENDANT, PERSONALISATION_ROLE_SOLICITOR));
    }

    private void sendEmailToUnrepresentedRespondent(String caseId,
                                                    RespondentSumTypeItem respondent,
                                                    CaseData caseData,
                                                    String templateId) {
        String respondentEmail =
                NotificationHelper.getEmailAddressForRespondent(caseData, respondent.getValue());
        if (StringUtils.isNotEmpty(respondentEmail)) {
            Map<String, Object> respondentPersonalisation = getRespondentPersonalisation(caseData, caseId);
            emailService.sendEmail(templateId, respondentEmail, respondentPersonalisation);
        }
    }

    /**
     * Builds the email personalisation map for case linking and unlinking notifications sent to an
     * unrepresented respondent.
     *
     * <p>Populates the Ethos case reference ({@code caseNumber}), an empty manage-case link
     * ({@code linkToManageCase}), and the CCD case identifiers ({@code ccdId} and {@code caseId}).</p>
     *
     * @param caseData the case data containing the Ethos case reference
     * @param caseId   the CCD case identifier used for the case ID fields
     * @return a personalisation map populated with respondent notification fields
     */
    public Map<String, Object> getRespondentPersonalisation(CaseData caseData, String caseId) {
        Map<String, Object> respondentPersonalisation = Map.of(
                CASE_NUMBER, caseData.getEthosCaseReference(),
                CASE_LINK, StringUtils.EMPTY
        );
        return NotificationUtils.addCaseIdToPersonalisation(respondentPersonalisation, caseId, YES,
                List.of(PERSONALISATION_ROLE_DEFENDANT, PERSONALISATION_ROLE_SOLICITOR));
    }
}
