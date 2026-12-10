package uk.gov.hmcts.ethos.replacement.docmosis.utils;

import org.apache.commons.lang3.StringUtils;
import org.springframework.http.ResponseEntity;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.AccountIdByEmailResponse;
import uk.gov.hmcts.ethos.replacement.docmosis.exceptions.GenericServiceException;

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
}
