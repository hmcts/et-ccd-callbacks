package uk.gov.hmcts.ethos.replacement.docmosis.utils;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.items.RepresentedTypeRItem;
import uk.gov.hmcts.et.common.model.ccd.types.RepresentedTypeC;

import java.util.Map;

import static uk.gov.hmcts.ecm.compat.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.MIGRATED_FROM_ECM;

@Slf4j
public final class NotificationUtils {

    private NotificationUtils() {
        // Utility classes should not have a public or default constructor.
    }

    /**
     * Indicates whether the given case contains sufficient information
     * to allow notification messages to be sent.
     *
     * <p>A case is considered valid for notification when it includes the
     * minimum required identifiers and parties needed to construct and
     * deliver a notification.</p>
     *
     * <p>This method performs a defensive validation only and does not
     * log, throw exceptions, or modify the provided case details.</p>
     *
     * @param caseDetails the case details to evaluate
     * @return {@code true} if the case is non-null and contains all required
     *         data for sending notifications; {@code false} otherwise
     */
    public static boolean isCaseValidForNotification(CaseDetails caseDetails) {
        return ObjectUtils.isNotEmpty(caseDetails)
                && StringUtils.isNotBlank(caseDetails.getCaseId())
                && ObjectUtils.isNotEmpty(caseDetails.getCaseData())
                && StringUtils.isNotBlank(caseDetails.getCaseData().getEthosCaseReference())
                && StringUtils.isNotBlank(caseDetails.getCaseData().getClaimant())
                && CollectionUtils.isNotEmpty(caseDetails.getCaseData().getRespondentCollection());
    }

    /**
     * Determines whether a notification can be sent to a representative’s organisation.
     *
     * <p>A representative is considered eligible for organisation-level notification
     * when the representative exists, has an identifier, and is associated with a
     * respondent organisation that has a valid organisation ID.</p>
     *
     * <p>This method performs a defensive, read-only check and does not log,
     * throw exceptions, or modify the supplied representative.</p>
     *
     * @param representative the representative to evaluate for organisation
     *                       notification eligibility
     * @return {@code true} if sufficient representative and organisation
     *         information is present to allow a notification to be sent;
     *         {@code false} otherwise
     */
    public static boolean canNotifyRespondentRepresentativeOrganisation(RepresentedTypeRItem representative) {
        return ObjectUtils.isNotEmpty(representative)
                && StringUtils.isNotBlank(representative.getId())
                && ObjectUtils.isNotEmpty(representative.getValue())
                && ObjectUtils.isNotEmpty(representative.getValue().getRespondentOrganisation())
                && StringUtils.isNotBlank(representative.getValue().getRespondentOrganisation().getOrganisationID());
    }

    /**
     * Attempts to retrieve the organisation ID associated with the given claimant representative.
     *
     * <p>If the representative, their organisation details, or the organisation ID
     * is null, empty, or blank, this method returns an empty string.</p>
     *
     * @param claimantRepresentative the claimant representative whose organisation ID is to be retrieved
     * @return the organisation ID if available; otherwise an empty string
     */
    public static String findClaimantRepresentativeOrganisationId(RepresentedTypeC claimantRepresentative) {
        return ObjectUtils.isEmpty(claimantRepresentative)
                || ObjectUtils.isEmpty(claimantRepresentative.getMyHmctsOrganisation())
                || StringUtils.isBlank(claimantRepresentative.getMyHmctsOrganisation().getOrganisationID())
                ? StringUtils.EMPTY : claimantRepresentative.getMyHmctsOrganisation().getOrganisationID();
    }

    /**
     * Checks whether the case was migrated from ECM based on the provided personalisation map.
     *
     * @param personalisation a map containing personalisation key-value pairs; may be {@code null}
     * @return {@code true} if the map is non-null and the {@code MIGRATED_FROM_ECM} entry equals
     *         {@code YES} (case-insensitive); {@code false} otherwise
     */
    public static boolean isCaseMigratedFromEcm(Map<String, ?> personalisation) {
        return personalisation != null
                && Strings.CI.equals(YES, String.valueOf(personalisation.get(MIGRATED_FROM_ECM)));
    }

    /**
     * Safely retrieves the {@code migratedFromEcm} flag value from the provided {@link CaseData}.
     *
     * @param caseData the case data object to extract the value from; may be {@code null}
     * @return the {@code migratedFromEcm} value if {@code caseData} is non-null and the value is not
     *         blank; an empty string ({@link StringUtils#EMPTY}) otherwise
     */
    public static String getMigratedFromEcmOrEmpty(CaseData caseData) {
        return caseData == null || StringUtils.isBlank(caseData.getMigratedFromEcm())
                ? StringUtils.EMPTY : caseData.getMigratedFromEcm();
    }
}
