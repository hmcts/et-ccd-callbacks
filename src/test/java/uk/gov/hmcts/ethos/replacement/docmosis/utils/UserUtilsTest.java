package uk.gov.hmcts.ethos.replacement.docmosis.utils;

import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseUserAssignment;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.AccountIdByEmailResponse;
import uk.gov.hmcts.ethos.replacement.docmosis.exceptions.GenericServiceException;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class UserUtilsTest {

    private static final String DUMMY_SUBMISSION_REFERENCE = "1234567890123456";
    private static final String USER_IDENTIFIER = "dda9d1c3-1a11-3c3a-819e-74174fbec26b";

    private static final String EXPECTED_EXCEPTION_INVALID_USER_TOKEN = "Invalid user token";

    @Test
    @SneakyThrows
    void theValidateToken() {
        // When token is empty should throw exception.
        GenericServiceException gse = assertThrows(GenericServiceException.class,
                () -> UserUtils.validateToken(null, DUMMY_SUBMISSION_REFERENCE));
        assertThat(gse.getMessage()).isEqualTo(EXPECTED_EXCEPTION_INVALID_USER_TOKEN);

        // When token is not empty, should not throw exception.
        final CaseData caseData = new CaseData();
        assertDoesNotThrow(() -> CaseDataUtils.validateCaseData(caseData, DUMMY_SUBMISSION_REFERENCE));
    }

    @Test
    void theExtractUserIdentifier() {
        // when account id by email response entity is empty should return empty string
        assertThat(UserUtils.extractUserIdentifier(null)).isEmpty();
        // when account id by email response entity status code is not successful should return empty string
        AccountIdByEmailResponse accountIdByEmailResponse = new AccountIdByEmailResponse();
        ResponseEntity<AccountIdByEmailResponse> accountIdByEmailResponseEntity =
                new ResponseEntity<>(accountIdByEmailResponse, HttpStatus.NOT_FOUND);
        assertThat(UserUtils.extractUserIdentifier(accountIdByEmailResponseEntity)).isEmpty();
        // when account id by email response entity does not have body should return empty string
        accountIdByEmailResponseEntity = new ResponseEntity<>((AccountIdByEmailResponse) null, HttpStatus.OK);
        assertThat(UserUtils.extractUserIdentifier(accountIdByEmailResponseEntity)).isEmpty();
        // when account id by email response entity body does not have user identifier should return empty string
        accountIdByEmailResponseEntity = new ResponseEntity<>(accountIdByEmailResponse, HttpStatus.OK);
        assertThat(UserUtils.extractUserIdentifier(accountIdByEmailResponseEntity)).isEmpty();
        // when account id by email response entity body has user identifier should return user identifier
        accountIdByEmailResponse.setUserIdentifier(USER_IDENTIFIER);
        accountIdByEmailResponseEntity = new ResponseEntity<>(accountIdByEmailResponse, HttpStatus.OK);
        assertThat(UserUtils.extractUserIdentifier(accountIdByEmailResponseEntity)).isEqualTo(USER_IDENTIFIER);
    }

    @Test
    void theHasCaseAssignment() {
        CaseUserAssignment nullUserAssignment = CaseUserAssignment.builder().userId(null).build();
        CaseUserAssignment otherAssignment = CaseUserAssignment.builder().userId("other-user-id").build();
        CaseUserAssignment matchingAssignment = CaseUserAssignment.builder().userId(USER_IDENTIFIER).build();

        assertThat(UserUtils.hasCaseAssignment(null, USER_IDENTIFIER)).isFalse();
        assertThat(UserUtils.hasCaseAssignment(List.of(), USER_IDENTIFIER)).isFalse();
        assertThat(UserUtils.hasCaseAssignment(List.of(nullUserAssignment), null)).isFalse();
        assertThat(UserUtils.hasCaseAssignment(List.of(matchingAssignment), "   ")).isFalse();
        assertThat(UserUtils.hasCaseAssignment(Arrays.asList(null, nullUserAssignment, otherAssignment),
                USER_IDENTIFIER)).isFalse();
        assertThat(UserUtils.hasCaseAssignment(Arrays.asList(null, otherAssignment, matchingAssignment),
                USER_IDENTIFIER)).isTrue();
        assertThat(UserUtils.hasCaseAssignment(List.of(matchingAssignment),
                USER_IDENTIFIER.toUpperCase(Locale.ROOT))).isTrue();
    }
}
