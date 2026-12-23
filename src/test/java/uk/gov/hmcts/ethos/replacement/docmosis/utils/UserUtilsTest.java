package uk.gov.hmcts.ethos.replacement.docmosis.utils;

import lombok.SneakyThrows;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import uk.gov.hmcts.ecm.common.idam.models.UserDetails;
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
        CaseUserAssignment otherAssignment = CaseUserAssignment.builder()
                .userId("other-user-id")
                .caseRole("[CLAIMANTSOLICITOR]")
                .build();
        CaseUserAssignment matchingWithoutRole = CaseUserAssignment.builder()
                .userId(USER_IDENTIFIER)
                .caseRole(null)
                .build();
        CaseUserAssignment matchingCreatorRole = CaseUserAssignment.builder()
                .userId(USER_IDENTIFIER)
                .caseRole("[CREATOR]")
                .build();
        CaseUserAssignment matchingSolicitorRole = CaseUserAssignment.builder()
                .userId(USER_IDENTIFIER)
                .caseRole("[CLAIMANTSOLICITOR]")
                .build();

        // when case assignments is null or empty should return false
        assertThat(UserUtils.hasCaseAssignment(null, USER_IDENTIFIER, null)).isFalse();
        assertThat(UserUtils.hasCaseAssignment(List.of(), USER_IDENTIFIER, List.of())).isFalse();

        // when idam id is null or blank should return false
        assertThat(UserUtils.hasCaseAssignment(List.of(nullUserAssignment), null, null)).isFalse();
        assertThat(UserUtils.hasCaseAssignment(List.of(matchingSolicitorRole), "   ", List.of("SOLICITOR"))).isFalse();

        // when no assignment matches idam id should return false
        assertThat(UserUtils.hasCaseAssignment(Arrays.asList(null, nullUserAssignment, otherAssignment),
                USER_IDENTIFIER, null)).isFalse();

        // when expected roles is null, empty, or only null/blank should match on user id regardless of role and case
        assertThat(UserUtils.hasCaseAssignment(Arrays.asList(null, otherAssignment, matchingWithoutRole),
                USER_IDENTIFIER, null)).isTrue();
        assertThat(UserUtils.hasCaseAssignment(List.of(matchingWithoutRole),
                USER_IDENTIFIER.toUpperCase(Locale.ROOT), List.of())).isTrue();
        assertThat(UserUtils.hasCaseAssignment(List.of(matchingCreatorRole),
                USER_IDENTIFIER, Arrays.asList(null, "", "   "))).isTrue();

        // when expected roles are provided and user's assignment has null or non-matching role should return false
        assertThat(UserUtils.hasCaseAssignment(List.of(matchingWithoutRole),
                USER_IDENTIFIER, List.of("SOLICITOR"))).isFalse();
        assertThat(UserUtils.hasCaseAssignment(Arrays.asList(otherAssignment, matchingCreatorRole),
                USER_IDENTIFIER, Arrays.asList(null, "  ", "SOLICITOR", "DEFENDANT"))).isFalse();

        // when expected roles are provided and at least one matches user's assignment role should return true
        assertThat(UserUtils.hasCaseAssignment(Arrays.asList(null, matchingCreatorRole, matchingSolicitorRole),
                USER_IDENTIFIER, List.of("DEFENDANT", "SOLICITOR"))).isTrue();
        assertThat(UserUtils.hasCaseAssignment(List.of(matchingSolicitorRole),
                USER_IDENTIFIER.toUpperCase(Locale.ROOT), Arrays.asList(null, "  claimantsolicitor  "))).isTrue();
    }

    @Test
    void theCheckUserRoles() {
        // when user details is null should return false
        assertThat(UserUtils.isCaseWorker(null)).isFalse();

        // when user details has null roles should return false
        UserDetails userDetails = new UserDetails();
        assertThat(UserUtils.isCaseWorker(userDetails)).isFalse();

        // when user details has empty roles should return false
        userDetails.setRoles(List.of());
        assertThat(UserUtils.isCaseWorker(userDetails)).isFalse();

        // when user details has only null, blank, or non-caseworker roles should return false
        userDetails.setRoles(Arrays.asList(null, "", "   ", "citizen"));
        assertThat(UserUtils.isCaseWorker(userDetails)).isFalse();

        // when user details has a matching caseworker role should return true
        userDetails.setRoles(Arrays.asList(null, "citizen", "caseworker-employment-api"));
        assertThat(UserUtils.isCaseWorker(userDetails)).isTrue();
        userDetails.setRoles(List.of("caseworker-employment-englandwales"));
        assertThat(UserUtils.isCaseWorker(userDetails)).isTrue();
        userDetails.setRoles(List.of("caseworker-employment-scotland"));
        assertThat(UserUtils.isCaseWorker(userDetails)).isTrue();
        userDetails.setRoles(List.of("caseworker-employment"));
        assertThat(UserUtils.isCaseWorker(userDetails)).isTrue();
        userDetails.setRoles(List.of("caseworker"));
        assertThat(UserUtils.isCaseWorker(userDetails)).isTrue();

        // when user details has a matching role with different case and surrounding whitespace should return true
        userDetails.setRoles(List.of("  CASEWORKER-EMPLOYMENT-SCOTLAND  "));
        assertThat(UserUtils.isCaseWorker(userDetails)).isTrue();
    }
}
