package uk.gov.hmcts.ethos.replacement.docmosis.utils;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.http.ResponseEntity;
import uk.gov.hmcts.ecm.common.idam.models.UserDetails;
import uk.gov.hmcts.et.common.model.ccd.CaseUserAssignment;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.AccountIdByEmailResponse;
import uk.gov.hmcts.ethos.replacement.docmosis.exceptions.GenericServiceException;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

import static uk.gov.hmcts.ethos.replacement.docmosis.constants.ET3ResponseConstants.ERROR_INVALID_USER_TOKEN;

public final class UserUtils {

    private static final String CLASS_NAME = RespondentUtils.class.getSimpleName();
    private static final Set<String> CASEWORKER_ROLES = Set.of(
            "caseworker-employment-api",
            "caseworker-employment-englandwales",
            "caseworker-employment-scotland",
            "caseworker-employment",
            "caseworker"
    );

    private UserUtils() {
        // Utility classes should not have a public or default constructor.
    }

    public static void validateToken(String token, String submissionReference) throws GenericServiceException {
        String methodName = "validateToken";
        if (StringUtils.isBlank(token)) {
            throw new GenericServiceException(ERROR_INVALID_USER_TOKEN,
                    new Exception(ERROR_INVALID_USER_TOKEN),
                    ERROR_INVALID_USER_TOKEN,
                    submissionReference,
                    CLASS_NAME,
                    methodName + " - userToken is blank");
        }
    }

    /**
     * Extracts the user identifier from an account-by-email HTTP response.
     *
     * <p>Returns the {@code userIdentifier} from the response body only when
     * {@code accountIdByEmailResponseEntity} is non-{@code null}, has a 2xx HTTP status code,
     * contains a non-{@code null} {@link AccountIdByEmailResponse} body, and has a non-blank
     * {@code userIdentifier}.
     *
     * @param accountIdByEmailResponseEntity the HTTP response entity returned when looking up
     *     a user account by email
     * @return the non-blank user identifier if present in a successful response, or an empty
     *     string otherwise
     */
    public static String extractUserIdentifier(
            ResponseEntity<AccountIdByEmailResponse> accountIdByEmailResponseEntity) {
        if (accountIdByEmailResponseEntity != null
                && accountIdByEmailResponseEntity.getStatusCode().is2xxSuccessful()
                && accountIdByEmailResponseEntity.getBody() != null
                && StringUtils.isNotBlank(accountIdByEmailResponseEntity.getBody().getUserIdentifier())) {
            return accountIdByEmailResponseEntity.getBody().getUserIdentifier();
        }
        return StringUtils.EMPTY;
    }

    /**
     * Checks whether the given user identifier has a matching assignment in the list of case user
     * assignments, optionally filtered by one or more expected case roles.
     *
     * <p>Comparison against each assignment's {@code userId} is case-insensitive. When
     * {@code expectedRoles} contains at least one non-blank role, the assignment's
     * {@code caseRole} must contain at least one of those roles (ignoring leading/trailing
     * whitespace and case). When {@code expectedRoles} is {@code null}, empty, or contains only
     * {@code null}/blank entries, any role (including {@code null}) matches. Returns {@code false}
     * if {@code caseAssignments} is {@code null} or empty, or if {@code idamId} is {@code null} or
     * blank. Any {@code null} elements in {@code caseAssignments} are safely ignored.</p>
     *
     * @param caseAssignments the case user assignments to search, or {@code null}
     * @param idamId the IDAM user identifier to match, or {@code null}
     * @param expectedRoles the expected case role substrings to match (ignoring case and
     *     surrounding whitespace), or {@code null}/empty to match any role
     * @return {@code true} if a non-null assignment matches {@code idamId} and (when provided) at
     *     least one non-blank role in {@code expectedRoles}; {@code false} otherwise
     */
    public static boolean hasCaseAssignment(List<CaseUserAssignment> caseAssignments,
                                            String idamId,
                                            List<String> expectedRoles) {
        if (CollectionUtils.isEmpty(caseAssignments) || StringUtils.isBlank(idamId)) {
            return false;
        }
        List<String> normalizedRoles = CollectionUtils.isEmpty(expectedRoles)
                ? List.of()
                : expectedRoles.stream()
                        .map(StringUtils::trimToNull)
                        .filter(Objects::nonNull)
                        .toList();
        return caseAssignments.stream()
                .filter(Objects::nonNull)
                .filter(assignment -> Strings.CI.equals(assignment.getUserId(), idamId))
                .anyMatch(assignment -> normalizedRoles.isEmpty()
                        || normalizedRoles.stream()
                                .anyMatch(role -> Strings.CI.contains(assignment.getCaseRole(), role)));
    }

    /**
     * Checks whether the given user holds at least one recognised caseworker role.
     *
     * <p>Role matching is case-insensitive and ignores leading/trailing whitespace. Returns
     * {@code false} if {@code userDetails} is {@code null} or has no roles. Any {@code null}
     * or blank entries in the roles list are safely ignored.</p>
     *
     * @param userDetails the IDAM user details to inspect, or {@code null}
     * @return {@code true} if the user has at least one matching caseworker role;
     *         {@code false} otherwise
     */
    public static boolean isCaseWorker(UserDetails userDetails) {
        if (userDetails == null || CollectionUtils.isEmpty(userDetails.getRoles())) {
            return false;
        }
        return userDetails.getRoles().stream()
                .filter(StringUtils::isNotBlank)
                .map(role -> role.trim().toLowerCase(Locale.ROOT))
                .anyMatch(CASEWORKER_ROLES::contains);
    }
}
