package uk.gov.hmcts.ethos.replacement.docmosis.service;

import org.apache.commons.lang3.StringUtils;

import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLES_DEFENDANT_AND_RESPONDENT_SOLICITOR;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_ROLES_RESPONDENT_SOLICITOR;

public final class NotificationTestConstants {

    private static final String LEFT_SQUARE_BRACKET = "[";
    private static final String RIGHT_SQUARE_BRACKET = "]";
    public static final String PERSONALISATION_ROLES_RESPONDENT_SOLICITOR_STRING_VALUE =
            PERSONALISATION_ROLES_RESPONDENT_SOLICITOR
                    .toString()
                    .replace(LEFT_SQUARE_BRACKET, StringUtils.EMPTY)
                    .replace(RIGHT_SQUARE_BRACKET, StringUtils.EMPTY)
                    .replace(StringUtils.SPACE, StringUtils.EMPTY);
    public static final String PERSONALISATION_ROLES_DEFENDANT_AND_RESPONDENT_SOLICITOR_STRING_VALUE =
            PERSONALISATION_ROLES_DEFENDANT_AND_RESPONDENT_SOLICITOR
                    .toString()
                    .replace(LEFT_SQUARE_BRACKET, StringUtils.EMPTY)
                    .replace(RIGHT_SQUARE_BRACKET, StringUtils.EMPTY)
                    .replace(StringUtils.SPACE, StringUtils.EMPTY);

    private NotificationTestConstants() {
        // Add a private constructor to hide the implicit public one.
    }
}
