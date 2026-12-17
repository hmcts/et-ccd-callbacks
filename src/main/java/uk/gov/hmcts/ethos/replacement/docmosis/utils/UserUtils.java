package uk.gov.hmcts.ethos.replacement.docmosis.utils;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.springframework.http.ResponseEntity;
import uk.gov.hmcts.et.common.model.ccd.CaseUserAssignment;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.AccountIdByEmailResponse;
import uk.gov.hmcts.ethos.replacement.docmosis.exceptions.GenericServiceException;

import java.util.List;
import java.util.Objects;

import static uk.gov.hmcts.ethos.replacement.docmosis.constants.ET3ResponseConstants.ERROR_INVALID_USER_TOKEN;

public final class UserUtils {

    private static final String CLASS_NAME = RespondentUtils.class.getSimpleName();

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
     * Checks whether the given user identifier is present in the list of case user assignments.
     *
     * <p>Comparison against each assignment's {@code userId} is case-insensitive. Returns
     * {@code false} if {@code caseAssignments} is {@code null} or empty, or if {@code idamId}
     * is {@code null} or blank. Any {@code null} elements in the list are safely ignored.</p>
     *
     * @param caseAssignments the case user assignments to search, or {@code null}
     * @param idamId the IDAM user identifier to match, or {@code null}
     * @return {@code true} if a non-null assignment has a {@code userId} matching {@code idamId}
     *         (ignoring case); {@code false} otherwise
     */
    public static boolean hasCaseAssignment(List<CaseUserAssignment> caseAssignments, String idamId) {
        if (CollectionUtils.isEmpty(caseAssignments) || StringUtils.isBlank(idamId)) {
            return false;
        }
        return caseAssignments.stream()
                .filter(Objects::nonNull)
                .map(CaseUserAssignment::getUserId)
                .anyMatch(userId -> Strings.CI.equals(userId, idamId));
    }
}
