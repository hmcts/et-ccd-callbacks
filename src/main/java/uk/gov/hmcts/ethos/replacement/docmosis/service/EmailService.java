package uk.gov.hmcts.ethos.replacement.docmosis.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.NotificationUtils;
import uk.gov.service.notify.NotificationClient;
import uk.gov.service.notify.NotificationClientException;

import java.util.Map;
import java.util.UUID;

import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.HEARING_DOCUMENTS_PATH;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.WELSH_LANGUAGE_PARAM;

/**
 * EmailService is a class that is used for sending email via the GOV.UK Notify service.
 * For more detail, please view the documentation
 * <a href="https://docs.notifications.service.gov.uk/java.html#send-an-email">...</a>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailService {
    private final NotificationClient emailClient;

    @Value("${case-details-url.exui}")
    private String exuiUrl;
    @Value("${case-details-url.citizen}")
    private String citizenUrl;
    @Value("${case-details-url.syr}")
    private String syrUrl;

    /**
     * Sends an email notification using the specified template and personalisation fields.
     *
     * <p>If the case has been migrated from ECM (as determined by
     * {@link NotificationUtils#isCaseMigratedFromEcm(Map)}), the email is not sent and the method
     * returns immediately. Otherwise, a unique reference ID is generated for tracking, and any
     * {@link NotificationClientException} thrown by the email client is caught and logged.
     *
     * @param templateId      the identifier of the email template to use
     * @param emailAddress    the recipient's email address
     * @param personalisation a map of key-value pairs used to populate template placeholders
     */
    public void sendEmail(String templateId, String emailAddress, Map<String, ?> personalisation) {
        if (NotificationUtils.isCaseMigratedFromEcm(personalisation)) {
            return;
        }
        String referenceId = UUID.randomUUID().toString();
        try {
            emailClient.sendEmail(
                templateId,
                emailAddress,
                personalisation,
                referenceId
            );
            log.info("Sending email success. Reference ID: {}", referenceId);

        } catch (NotificationClientException e) {
            log.error("Failed to send email. Reference ID: {}. Reason:", referenceId, e);
        }
    }

    public String getCitizenCaseLink(String caseId) {
        return citizenUrl + caseId;
    }

    public String getExuiCaseLink(String caseId) {
        return exuiUrl + caseId;
    }

    public String getSyrCaseLink(String caseId, String respondentId) {
        return syrUrl + caseId + "/" + respondentId;
    }

    /**
     * Citizen respondent case page. Deployed portal roots are the host only, so the case-details path
     * is added when it is not already part of the configured root.
     * English is the portal default and has no language query. Pass {@code welsh} to append
     * {@code ?lng=cy}, matching other citizen notification links.
     */
    public String getRespondentCitizenCaseLink(String caseId, String respondentId, boolean welsh) {
        String link = respondentCitizenCaseBase() + caseId + "/" + respondentId;
        if (welsh) {
            return link + WELSH_LANGUAGE_PARAM;
        }
        return link;
    }

    private String respondentCitizenCaseBase() {
        String base = syrUrl.endsWith("/") ? syrUrl : syrUrl + "/";
        if (base.endsWith("/case-details/")) {
            return base;
        }
        return base + "case-details/";
    }

    public String getClaimantRepExuiCaseNotificationsLink(String caseId) {
        return exuiUrl + caseId + "#Notifications";
    }

    public String getExuiHearingDocumentsLink(String caseId) {
        return exuiUrl + caseId + HEARING_DOCUMENTS_PATH;
    }
}
