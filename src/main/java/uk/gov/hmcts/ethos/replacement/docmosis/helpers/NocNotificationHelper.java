package uk.gov.hmcts.ethos.replacement.docmosis.helpers;

import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.NotNull;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.types.ChangeOrganisationRequest;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.SolicitorRole;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.NotificationUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static com.google.common.base.Strings.isNullOrEmpty;
import static java.util.Locale.UK;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.CLAIMANT;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.DATE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.LINK_TO_CIT_UI;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PARTY_NAME;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_NUMBER_WITH_UNDERSCORE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_LIST_OF_RESPONDENTS;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_RESPONDENT_NAME_WITH_UNDERSCORE;
import static uk.gov.hmcts.ethos.replacement.docmosis.helpers.Constants.MONTH_STRING_DATE_FORMAT;

@Slf4j
public final class NocNotificationHelper {

    private static final String UNKNOWN = "Unknown";
    private static final String NOT_SET = "Not set";
    private static final String TRIBUNAL = "tribunal";
    private static final DateTimeFormatter HEARING_DATE_INPUT_FORMATTER =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS", UK);
    private static final DateTimeFormatter HEARING_DATE_OUTPUT_FORMATTER =
            DateTimeFormatter.ofPattern(MONTH_STRING_DATE_FORMAT, UK);

    private NocNotificationHelper() {
        // Access through static methods
    }

    public static String getRespondentNameForNewSolicitor(ChangeOrganisationRequest changeRequest,
                                                          CaseData caseDataNew) {
        if (changeRequest == null || changeRequest.getCaseRoleId() == null || caseDataNew == null) {
            log.warn("Failed to get RespondentNameForNewSolicitor - changeRequest, caseRoleId, or caseDataNew is null");
            return UNKNOWN;
        }

        String selectedRole = changeRequest.getCaseRoleId().getSelectedCode();
        if (isNullOrEmpty(selectedRole)) {
            log.warn("Failed to get RespondentNameForNewSolicitor - selectedRole is null or empty");
            return UNKNOWN;
        }

        return SolicitorRole.from(selectedRole)
                .flatMap(role -> role.getRepresentationItem(caseDataNew))
                .map(item -> item.getValue().getRespondentName())
                .filter(name -> !isNullOrEmpty(name))
                .orElse(UNKNOWN);
    }

    public static RespondentSumType getRespondent(ChangeOrganisationRequest changeRequest, CaseData caseData,
                                                  NocRespondentHelper nocRespondentHelper) {
        if (changeRequest == null || changeRequest.getCaseRoleId() == null 
                || caseData == null || nocRespondentHelper == null) {
            return null;
        }

        String selectedRole = changeRequest.getCaseRoleId().getSelectedCode();
        if (isNullOrEmpty(selectedRole)) {
            return null;
        }

        return SolicitorRole.from(selectedRole)
                .flatMap(role -> role.getRepresentationItem(caseData))
                .map(item -> nocRespondentHelper.getRespondent(
                        item.getValue().getRespondentName(), caseData))
                .orElse(null);
    }

    public static Map<String, String> buildPersonalisationWithPartyName(CaseDetails caseDetails, String partyName,
                                                                        String linkToCitUI,
                                                                        String shouldCheckAccess,
                                                                        List<String> expectedRoles) {
        Map<String, String> personalisation = addCommonEmailValues(caseDetails.getCaseData(), caseDetails.getCaseId(),
                shouldCheckAccess, expectedRoles);
        personalisation.put(PARTY_NAME, partyName);
        personalisation.put(LINK_TO_CIT_UI, linkToCitUI);
        return personalisation;
    }

    public static Map<String, String> addCommonEmailValues(CaseData caseData,
                                                           String caseId,
                                                           String shouldCheckAccess,
                                                           List<String> expectedRoles) {
        Map<String, String> personalisation = NotificationUtils.addCaseIdToStringPersonalisation(null,
                caseId, shouldCheckAccess, expectedRoles);
        personalisation.put(CLAIMANT, caseData.getClaimant());
        personalisation.put(PERSONALISATION_KEY_LIST_OF_RESPONDENTS, getListOfRespondents(caseData));
        personalisation.put(PERSONALISATION_KEY_CASE_NUMBER_WITH_UNDERSCORE, caseData.getEthosCaseReference());
        return personalisation;
    }

    public static Map<String, String> buildNoCPersonalisation(CaseDetails detail,
                                                              String partyName,
                                                              String shouldCheckAccess,
                                                              List<String> expectedRoles) {
        CaseData caseData = detail.getCaseData();
        Map<String, String> personalisation = addCommonEmailValues(caseData, detail.getCaseId(), shouldCheckAccess,
                expectedRoles);
        personalisation.put(PERSONALISATION_KEY_RESPONDENT_NAME_WITH_UNDERSCORE, partyName);
        personalisation.put(DATE, NOT_SET);

        String nextHearingDate = HearingsHelper.getEarliestFutureHearingDate(caseData.getHearingCollection());

        if (nextHearingDate != null) {
            try {
                LocalDateTime hearingStartDate = LocalDateTime.parse(nextHearingDate, HEARING_DATE_INPUT_FORMATTER);
                personalisation.put(DATE, hearingStartDate.format(HEARING_DATE_OUTPUT_FORMATTER));
            } catch (DateTimeParseException ignored) {
                log.warn("Failed to parse nextHearingDate");
            }
        }

        return personalisation;
    }

    public static Map<String, String> buildTribunalPersonalisation(CaseData caseData,
                                                                   String caseId,
                                                                   String shouldCheckAccess,
                                                                   List<String> expectedRoles) {
        Map<String, String> personalisation = addCommonEmailValues(caseData, caseId, shouldCheckAccess, expectedRoles);
        personalisation.put(DATE, ReferralHelper.getNearestHearingToReferral(caseData, NOT_SET));
        personalisation.put(TRIBUNAL, isNullOrEmpty(caseData.getTribunalAndOfficeLocation())
                ? UNKNOWN : caseData.getTribunalAndOfficeLocation());

        return personalisation;
    }

    @NotNull
    private static String getListOfRespondents(CaseData caseData) {
        return caseData.getRespondentCollection().stream()
                .map(respondent -> respondent.getValue().getRespondentName())
                .collect(Collectors.joining(" "));
    }
}
