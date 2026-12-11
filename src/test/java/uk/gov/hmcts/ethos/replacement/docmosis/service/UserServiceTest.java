package uk.gov.hmcts.ethos.replacement.docmosis.service;

import lombok.SneakyThrows;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import uk.gov.hmcts.ecm.common.idam.models.UserDetails;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.AccountIdByEmailResponse;
import uk.gov.hmcts.ethos.replacement.docmosis.exceptions.GenericServiceException;
import uk.gov.hmcts.ethos.replacement.docmosis.rdprofessional.OrganisationClient;
import uk.gov.hmcts.reform.authorisation.generators.AuthTokenGenerator;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

@ExtendWith(SpringExtension.class)
class UserServiceTest {

    private UserService userService;
    @MockitoBean
    private AdminUserService adminUserService;
    @MockitoBean
    private AuthTokenGenerator authTokenGenerator;
    @MockitoBean
    private UserIdamService userIdamService;
    @MockitoBean
    private OrganisationClient organisationClient;

    private static final String USER_TOKEN = "dummy user token";
    private static final String ADMIN_USER_TOKEN = "dummy admin user token";
    private static final String AUTHORISATION_TOKEN = "dummy authorisation token";
    private static final String SUBMISSION_REFERENCE = "dummy submission reference";
    private static final String USER_ID = "dda9d1c3-1a11-3c3a-819e-74174fbec26b";
    private static final String USER_EMAIL = "dummy_user@hmcts.org";

    private static final String EXPECTED_EXCEPTION_USER_NOT_FOUND = "User not found";
    private static final String EXPECTED_EXCEPTION_USER_ID_NOT_FOUND = "User ID not found";

    @BeforeEach
    @SneakyThrows
    void setUp() {
        userService = new UserService(adminUserService, authTokenGenerator, userIdamService, organisationClient);
    }

    @Test
    @SneakyThrows
    void theGetValidatedUserDetails() {
        // when user idam service returns empty user details should throw GenericServiceException
        when(userIdamService.getUserDetails(USER_TOKEN)).thenReturn(null);
        GenericServiceException gse = assertThrows(GenericServiceException.class, () ->
                userService.getValidatedUserDetails(USER_TOKEN, SUBMISSION_REFERENCE));
        assertThat(gse.getMessage()).isEqualTo(EXPECTED_EXCEPTION_USER_NOT_FOUND);
        // when user idam service returns user details without user id should throw GenericServiceException
        UserDetails userDetails = new UserDetails();
        when(userIdamService.getUserDetails(USER_TOKEN)).thenReturn(userDetails);
        gse = assertThrows(GenericServiceException.class, () ->
                userService.getValidatedUserDetails(USER_TOKEN, SUBMISSION_REFERENCE));
        assertThat(gse.getMessage()).isEqualTo(EXPECTED_EXCEPTION_USER_ID_NOT_FOUND);
        // when user idam service returns correct user details should return the same user details
        userDetails.setUid(USER_ID);
        assertThat(userService.getValidatedUserDetails(USER_TOKEN, SUBMISSION_REFERENCE))
                .isEqualTo(userDetails);
    }

    @Test
    void theGetAccountIdByEmail() {
        // when email is empty should return empty string
        assertThat(userService.getAccountIdByEmail(StringUtils.EMPTY)).isEmpty();
        // when organisation client returns valid account id should return that id
        when(adminUserService.getAdminUserToken()).thenReturn(ADMIN_USER_TOKEN);
        when(authTokenGenerator.generate()).thenReturn(AUTHORISATION_TOKEN);
        AccountIdByEmailResponse accountIdByEmailResponse = new AccountIdByEmailResponse();
        accountIdByEmailResponse.setUserIdentifier(USER_ID);
        ResponseEntity<AccountIdByEmailResponse> accountIdByEmailResponseResponseEntity =
                new ResponseEntity<>(accountIdByEmailResponse, HttpStatus.OK);
        when(organisationClient.getAccountIdByEmail(ADMIN_USER_TOKEN, AUTHORISATION_TOKEN, USER_EMAIL))
                .thenReturn(accountIdByEmailResponseResponseEntity);
        assertThat(userService.getAccountIdByEmail(USER_EMAIL)).isEqualTo(USER_ID);
    }
}
