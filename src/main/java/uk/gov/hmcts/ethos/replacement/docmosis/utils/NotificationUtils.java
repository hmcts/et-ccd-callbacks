package uk.gov.hmcts.ethos.replacement.docmosis.utils;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.items.RepresentedTypeRItem;
import uk.gov.hmcts.et.common.model.ccd.types.RepresentedTypeC;

import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CCD_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_EXPECTED_ROLE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_SHOULD_CHECK_ACCESS;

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
     * Populates the {@code ccdId}, {@code caseId}, and optional access-check metadata
     * ({@code shouldCheckAccess} and {@code expectedRole}) in a new mutable map containing
     * the entries from the given notification personalisation map.
     *
     * <p>If {@code personalisation} is {@code null} or empty, a new mutable {@link HashMap}
     * is created; otherwise a mutable copy of the supplied map is created. {@code shouldCheckAccess}
     * is added only when non-blank (trimmed), and {@code expectedRoles} is added only when it
     * contains at least one non-blank role (each trimmed, with {@code null}/blank entries ignored).</p>
     *
     * @param personalisation the notification personalisation map to populate, or {@code null}/empty
     * @param caseId the CCD case identifier to set for both {@code ccdId} and {@code caseId}
     * @param shouldCheckAccess the access-check flag (e.g. {@code "Yes"} or {@code "No"}), or
     *     {@code null}/blank to omit
     * @param expectedRoles the expected case roles to store under {@code expectedRole}, or
     *     {@code null}/empty to omit
     * @return a mutable {@code Map<String, Object>} containing the existing entries plus the case
     *     ID and any provided access-check metadata
     */
    public static Map<String, Object> addCaseIdToPersonalisation(Map<String, ?> personalisation,
                                                                 String caseId,
                                                                 String shouldCheckAccess,
                                                                 List<String> expectedRoles) {
        Map<String, Object> updatedPersonalisation = MapUtils.isEmpty(personalisation)
                ? new HashMap<>() : new HashMap<>(personalisation);
        updatedPersonalisation.put(PERSONALISATION_KEY_CCD_ID, caseId);
        updatedPersonalisation.put(PERSONALISATION_KEY_CASE_ID, caseId);
        if (StringUtils.isNotBlank(shouldCheckAccess)) {
            updatedPersonalisation.put(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, shouldCheckAccess.trim());
        }
        List<String> validExpectedRoles = normalizeExpectedRoles(expectedRoles);
        if (!validExpectedRoles.isEmpty()) {
            updatedPersonalisation.put(PERSONALISATION_KEY_EXPECTED_ROLE, validExpectedRoles);
        }
        return updatedPersonalisation;
    }

    /**
     * Populates the {@code ccdId}, {@code caseId}, and optional access-check metadata
     * ({@code shouldCheckAccess} and comma-separated {@code expectedRole}) in a new mutable
     * {@code Map<String, String>} containing the entries from the given personalisation map.
     *
     * <p>If {@code personalisation} is {@code null} or empty, a new mutable {@link HashMap}
     * is created; otherwise a mutable copy of the supplied map is created. {@code shouldCheckAccess}
     * is added only when non-blank (trimmed), and non-blank roles in {@code expectedRoles} are
     * trimmed and joined with {@code ","} under {@code expectedRole} (parsed back by
     * {@link #getExpectedRolesFromPersonalisation(Map)}).</p>
     *
     * @param personalisation the string notification personalisation map to populate, or {@code null}/empty
     * @param caseId the CCD case identifier to set for both {@code ccdId} and {@code caseId}
     * @param shouldCheckAccess the access-check flag (e.g. {@code "Yes"} or {@code "No"}), or
     *     {@code null}/blank to omit
     * @param expectedRoles the expected case roles to store under {@code expectedRole}, or
     *     {@code null}/empty to omit
     * @return a mutable {@code Map<String, String>} containing the existing entries plus the case
     *     ID and any provided access-check metadata
     */
    public static Map<String, String> addCaseIdToStringPersonalisation(Map<String, String> personalisation,
                                                                       String caseId,
                                                                       String shouldCheckAccess,
                                                                       List<String> expectedRoles) {
        Map<String, String> updatedPersonalisation = MapUtils.isEmpty(personalisation)
                ? new HashMap<>() : new HashMap<>(personalisation);
        updatedPersonalisation.put(PERSONALISATION_KEY_CCD_ID, caseId);
        updatedPersonalisation.put(PERSONALISATION_KEY_CASE_ID, caseId);
        if (StringUtils.isNotBlank(shouldCheckAccess)) {
            updatedPersonalisation.put(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, shouldCheckAccess.trim());
        }
        List<String> validExpectedRoles = normalizeExpectedRoles(expectedRoles);
        if (!validExpectedRoles.isEmpty()) {
            updatedPersonalisation.put(PERSONALISATION_KEY_EXPECTED_ROLE, String.join(",", validExpectedRoles));
        }
        return updatedPersonalisation;
    }

    private static List<String> normalizeExpectedRoles(List<String> expectedRoles) {
        if (CollectionUtils.isEmpty(expectedRoles)) {
            return List.of();
        }
        return expectedRoles.stream()
                .map(StringUtils::trimToNull)
                .filter(Objects::nonNull)
                .toList();
    }

    /**
     * Extracts the CCD case identifier from the given notification personalisation map.
     *
     * <p>Looks up {@code caseId} first and falls back to {@code ccdId} if {@code caseId}
     * is absent, {@code null}, or blank. Returns an empty string if the map is {@code null}
     * or empty, or if neither key maps to a non-blank value.</p>
     *
     * @param personalisation the notification personalisation map to inspect, or {@code null}
     * @return the extracted case identifier, or an empty string if unavailable
     */
    public static String getCaseIdFromPersonalisation(Map<String, ?> personalisation) {
        return getFirstNonBlankValue(personalisation, PERSONALISATION_KEY_CASE_ID, PERSONALISATION_KEY_CCD_ID);
    }

    /**
     * Extracts the access-check flag ({@code shouldCheckAccess}) from the given notification
     * personalisation map.
     *
     * <p>Returns an empty string if {@code personalisation} is {@code null} or empty, or if the
     * {@code shouldCheckAccess} entry is absent, {@code null}, or blank.</p>
     *
     * @param personalisation the notification personalisation map to inspect, or {@code null}
     * @return the extracted {@code shouldCheckAccess} value as a string, or an empty string if
     *     unavailable
     */
    public static String getShouldCheckAccessFromPersonalisation(Map<String, ?> personalisation) {
        return getFirstNonBlankValue(personalisation, PERSONALISATION_KEY_SHOULD_CHECK_ACCESS);
    }

    /**
     * Extracts the expected case roles ({@code expectedRole}) from the given notification
     * personalisation map.
     *
     * <p>Supports values stored either as a {@link Collection} of role entries or as a single or
     * comma-separated string. Each role entry is trimmed and any {@code null} or blank entries
     * are ignored. Returns an empty list if {@code personalisation} is {@code null} or empty, or
     * if the {@code expectedRole} entry is absent, {@code null}, or yields no non-blank roles.</p>
     *
     * @param personalisation the notification personalisation map to inspect, or {@code null}
     * @return an unmodifiable list of non-blank expected role values, or an empty list if
     *     unavailable
     */
    public static List<String> getExpectedRolesFromPersonalisation(Map<String, ?> personalisation) {
        if (MapUtils.isEmpty(personalisation)) {
            return List.of();
        }
        Object rawRoles = personalisation.get(PERSONALISATION_KEY_EXPECTED_ROLE);
        if (rawRoles == null) {
            return List.of();
        }
        Stream<?> roleStream = rawRoles instanceof Collection<?> collection
                ? collection.stream()
                : Stream.of(rawRoles);
        return roleStream
                .filter(Objects::nonNull)
                .map(Object::toString)
                .flatMap(value -> Arrays.stream(value.split(",")))
                .map(StringUtils::trimToNull)
                .filter(Objects::nonNull)
                .toList();
    }

    private static String getFirstNonBlankValue(Map<String, ?> personalisation, String... keys) {
        if (MapUtils.isEmpty(personalisation)) {
            return StringUtils.EMPTY;
        }
        return Stream.of(keys)
                .map(personalisation::get)
                .filter(Objects::nonNull)
                .map(Object::toString)
                .filter(StringUtils::isNotBlank)
                .findFirst()
                .orElse(StringUtils.EMPTY);
    }
}
