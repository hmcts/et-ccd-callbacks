package uk.gov.hmcts.ethos.replacement.docmosis.service;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.NotificationHelper;

import java.util.Map;

import static com.google.common.base.Strings.isNullOrEmpty;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.LINK_TO_CITIZEN_HUB;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.LINK_TO_EXUI;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CCD_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Helper.isClaimantNonSystemUser;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Helper.isClaimantRepresentedByMyHmctsOrganisation;

/**
 * Service to support ET3 Notification journey.
 */
@RequiredArgsConstructor
@Service("et3NotificationService")
public class Et3NotificationService {
    public static final String EMAIL_ADDRESS = "emailAddress";
    private final EmailService emailService;
    @Value("${template.et3Notification.myhmcts}")
    private String et3MyHmctsTemplateId;
    @Value("${template.et3Notification.citizen}")
    private String et3CitizenTemplateId;

    /**
     * Sends notification emails to the claimant and respondent (or their reps if applicable).
     */
    public void sendNotifications(CaseDetails caseDetails) {
        String caseId = caseDetails.getCaseId();
        caseDetails.getCaseData().getRespondentCollection()
            .forEach(obj -> {
                Map<String, String> respondent = NotificationHelper.buildMapForRespondent(caseDetails, obj.getValue());
                respondent.put(LINK_TO_EXUI, emailService.getExuiCaseLink(caseId));
                String respondentEmail = respondent.get(EMAIL_ADDRESS);
                if (isNullOrEmpty(respondentEmail)) {
                    return;
                }
                emailService.sendEmail(et3MyHmctsTemplateId, respondentEmail, respondent);
            });

        Map<String, String> personalisation;
        if (isClaimantRepresentedByMyHmctsOrganisation(caseDetails.getCaseData())) {
            personalisation = NotificationHelper.buildMapForClaimantRepresentative(caseDetails);
            personalisation.put(PERSONALISATION_KEY_CCD_ID, caseDetails.getCaseId());
            personalisation.put(PERSONALISATION_KEY_CASE_ID, caseDetails.getCaseId());
            personalisation.put(LINK_TO_EXUI, emailService.getExuiCaseLink(caseDetails.getCaseId()));
            if (isNullOrEmpty(personalisation.get(EMAIL_ADDRESS))) {
                return;
            }
            emailService.sendEmail(et3MyHmctsTemplateId, personalisation.get(EMAIL_ADDRESS), personalisation);
        } else if (!isClaimantNonSystemUser(caseDetails.getCaseData())) {
            personalisation = NotificationHelper.buildMapForClaimant(caseDetails);
            personalisation.put(PERSONALISATION_KEY_CCD_ID, caseDetails.getCaseId());
            personalisation.put(PERSONALISATION_KEY_CASE_ID, caseDetails.getCaseId());
            personalisation.put(LINK_TO_CITIZEN_HUB, emailService.getCitizenCaseLink(caseDetails.getCaseId()));
            if (isNullOrEmpty(personalisation.get(EMAIL_ADDRESS))) {
                return;
            }
            emailService.sendEmail(et3CitizenTemplateId, personalisation.get(EMAIL_ADDRESS), personalisation);
        }
    }
}