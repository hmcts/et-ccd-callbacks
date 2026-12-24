package uk.gov.hmcts.ethos.replacement.docmosis.constants;

import java.util.List;

public final class NotificationServiceConstants {

    public static final String CASE_NUMBER = "caseNumber";
    public static final String APPLICATION_TYPE = "applicationType";
    public static final String PERSONALISATION_KEY_CASE_ID = "caseId";
    public static final String PERSONALISATION_KEY_SHOULD_CHECK_ACCESS = "shouldCheckAccess";
    public static final String PERSONALISATION_KEY_EXPECTED_ROLE = "expectedRole";
    public static final String PERSONALISATION_ROLE_CREATOR = "CREATOR";
    public static final String PERSONALISATION_ROLE_CLAIMANT_SOLICITOR = "CLAIMANTSOLICITOR";
    public static final String PERSONALISATION_ROLE_DEFENDANT = "DEFENDANT";
    public static final String PERSONALISATION_ROLE_SOLICITOR = "SOLICITOR";
    public static final String PERSONALISATION_ROLE_SOLICITOR_A = "SOLICITORA";
    public static final String PERSONALISATION_ROLE_SOLICITOR_B = "SOLICITORB";
    public static final String PERSONALISATION_ROLE_SOLICITOR_C = "SOLICITORC";
    public static final String PERSONALISATION_ROLE_SOLICITOR_D = "SOLICITORD";
    public static final String PERSONALISATION_ROLE_SOLICITOR_E = "SOLICITORE";
    public static final String PERSONALISATION_ROLE_SOLICITOR_F = "SOLICITORF";
    public static final String PERSONALISATION_ROLE_SOLICITOR_G = "SOLICITORG";
    public static final String PERSONALISATION_ROLE_SOLICITOR_H = "SOLICITORH";
    public static final String PERSONALISATION_ROLE_SOLICITOR_I = "SOLICITORI";
    public static final String PERSONALISATION_ROLE_SOLICITOR_J = "SOLICITORJ";
    public static final List<String> PERSONALISATION_ROLES_RESPONDENT_SOLICITOR = List.of(
            PERSONALISATION_ROLE_SOLICITOR_A,
            PERSONALISATION_ROLE_SOLICITOR_B,
            PERSONALISATION_ROLE_SOLICITOR_C,
            PERSONALISATION_ROLE_SOLICITOR_D,
            PERSONALISATION_ROLE_SOLICITOR_E,
            PERSONALISATION_ROLE_SOLICITOR_F,
            PERSONALISATION_ROLE_SOLICITOR_G,
            PERSONALISATION_ROLE_SOLICITOR_H,
            PERSONALISATION_ROLE_SOLICITOR_I,
            PERSONALISATION_ROLE_SOLICITOR_J);
    public static final List<String> PERSONALISATION_ROLES_DEFENDANT_AND_RESPONDENT_SOLICITOR = List.of(
            PERSONALISATION_ROLE_DEFENDANT,
            PERSONALISATION_ROLE_SOLICITOR_A,
            PERSONALISATION_ROLE_SOLICITOR_B,
            PERSONALISATION_ROLE_SOLICITOR_C,
            PERSONALISATION_ROLE_SOLICITOR_D,
            PERSONALISATION_ROLE_SOLICITOR_E,
            PERSONALISATION_ROLE_SOLICITOR_F,
            PERSONALISATION_ROLE_SOLICITOR_G,
            PERSONALISATION_ROLE_SOLICITOR_H,
            PERSONALISATION_ROLE_SOLICITOR_I,
            PERSONALISATION_ROLE_SOLICITOR_J);
    public static final List<String> PERSONALISATION_ROLES_DEFENDANT_CREATOR_SOLICITOR = List.of(
            PERSONALISATION_ROLE_DEFENDANT,
            PERSONALISATION_ROLE_CREATOR,
            PERSONALISATION_ROLE_SOLICITOR);
    public static final String CLAIMANT = "claimant";
    public static final String RESPONDENTS = "respondents";
    public static final String RESPONDENT_NAMES = "respondentNames";
    public static final String EXUI_CASE_DETAILS_LINK = "exuiCaseDetailsLink";
    public static final String EXUI_HEARING_DOCUMENTS_LINK = "exuiHearingDocumentsLink";
    public static final String HEARING_DOCUMENTS_PATH = "#Hearing%20Documents";
    public static final String HEARING_DATE = "hearingDate";
    public static final String NOT_SET = "Not set";
    public static final String NOT_SET_CY = "Heb ei anfon";
    public static final String APPLICATION = "application";
    public static final String PERSONALISATION_KEY_CCD_ID = "ccdId";
    public static final String DATE = "date";
    public static final String EMAIL_FLAG = "emailFlag";
    public static final String LINK_TO_CITIZEN_HUB = "linkToCitizenHub";
    public static final String LINK_TO_EXUI = "linkToExUI";
    public static final String LINK_TO_DOCUMENT = "linkToDocument";
    public static final String DATE_PLUS_7 = "datePlus7";
    public static final String SHORT_TEXT = "shortText";
    public static final String WELSH_LANGUAGE = "Welsh";
    public static final String WELSH_LANGUAGE_PARAM = "?lng=cy";
    public static final String ENGLISH_LANGUAGE = "English";
    public static final String EMAIL_ADDRESS = "emailAddress";
    public static final String NAME = "name";
    public static final String APPLICANT_NAME = "applicantName";
    public static final String LINK_TO_CIT_UI = "linkToCitUI";
    public static final String PARTY_NAME = "party_name";
    public static final String REASON_FOR_PUBLICATION = "reasonForPublication";
    public static final String SUBMITTED_DATE = "submittedDate";
    public static final String USER_NAME = "userName";
    public static final String NOT_PROVIDED = "Not provided";
    public static final String PERSONALISATION_KEY_LIST_OF_RESPONDENTS = "list_of_respondents";
    public static final String PERSONALISATION_KEY_CASE_NUMBER_WITH_UNDERSCORE = "case_number";
    public static final String PERSONALISATION_KEY_RESPONDENT_NAME_WITH_UNDERSCORE = "respondent_name";
    public static final String INITIAL_TITLE = "initialTitle";
    public static final String LAST_NAME = "lastName";

    private NotificationServiceConstants() {
        // restrict instantiation
    }
}
