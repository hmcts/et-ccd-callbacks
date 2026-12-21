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
import uk.gov.hmcts.et.common.model.ccd.CaseUserAssignment;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.AccountIdByEmailResponse;
import uk.gov.hmcts.ethos.replacement.docmosis.exceptions.GenericServiceException;
import uk.gov.hmcts.ethos.replacement.docmosis.rdprofessional.OrganisationClient;
import uk.gov.hmcts.reform.authorisation.generators.AuthTokenGenerator;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CCD_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_EXPECTED_ROLE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_SHOULD_CHECK_ACCESS;
import static uk.gov.hmcts.reform.et.syaapi.constants.EtSyaConstants.NO;
import static uk.gov.hmcts.reform.et.syaapi.constants.EtSyaConstants.YES;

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
    @MockitoBean
    private CaseAccessService caseAccessService;

    private static final String USER_TOKEN = "dummy user token";
    private static final String ADMIN_USER_TOKEN = "dummy admin user token";
    private static final String AUTHORISATION_TOKEN = "dummy authorisation token";
    private static final String SUBMISSION_REFERENCE = "dummy submission reference";
    private static final String CASE_ID = "1234567890123456";
    private static final String USER_ID = "dda9d1c3-1a11-3c3a-819e-74174fbec26b";
    private static final String OTHER_USER_ID = "11111111-2222-3333-4444-555555555555";
    private static final String USER_EMAIL = "dummy_user@hmcts.org";

    private static final String EXPECTED_EXCEPTION_USER_NOT_FOUND = "User not found";
    private static final String EXPECTED_EXCEPTION_USER_ID_NOT_FOUND = "User ID not found";

    @BeforeEach
    @SneakyThrows
    void setUp() {
        userService = new UserService(
                adminUserService, authTokenGenerator, userIdamService, organisationClient, caseAccessService);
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
        // when email is null or empty should return empty string without calling organisation client
        assertThat(userService.getAccountIdByEmail(null)).isEmpty();
        assertThat(userService.getAccountIdByEmail(StringUtils.EMPTY)).isEmpty();
        verifyNoInteractions(organisationClient);

        // when organisation client returns non-2xx response should return empty string
        stubAccountIdLookup(USER_ID, HttpStatus.NOT_FOUND);
        assertThat(userService.getAccountIdByEmail(USER_EMAIL)).isEmpty();

        // when organisation client returns valid account id should return that id
        stubAccountIdLookup(USER_ID, HttpStatus.OK);
        assertThat(userService.getAccountIdByEmail(USER_EMAIL)).isEqualTo(USER_ID);

        // when organisation client throws an exception should return empty string
        when(organisationClient.getAccountIdByEmail(ADMIN_USER_TOKEN, AUTHORISATION_TOKEN, USER_EMAIL))
                .thenThrow(new RuntimeException("Service unavailable"));
        assertThat(userService.getAccountIdByEmail(USER_EMAIL)).isEmpty();
    }

    @Test
    void theHasAccessToCase() {
        // when shouldCheckAccess is absent or No should return true without calling downstream services
        assertThat(userService.hasAccessToCase(Map.of(PERSONALISATION_KEY_CASE_ID, CASE_ID), USER_EMAIL)).isTrue();
        assertThat(userService.hasAccessToCase(
                Map.of(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, NO, PERSONALISATION_KEY_CASE_ID, CASE_ID), USER_EMAIL))
                .isTrue();
        verifyNoInteractions(organisationClient, userIdamService, caseAccessService);

        // when shouldCheckAccess is Yes but personalisation has no case id should return true without downstream calls
        assertThat(userService.hasAccessToCase(Map.of(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES), USER_EMAIL))
                .isTrue();
        verifyNoInteractions(organisationClient, userIdamService, caseAccessService);

        // when email is blank should return false without calling downstream services
        Map<String, Object> checkAccessWithCaseId = Map.of(
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_CASE_ID, CASE_ID
        );
        assertThat(userService.hasAccessToCase(checkAccessWithCaseId, StringUtils.EMPTY)).isFalse();
        verifyNoInteractions(organisationClient, userIdamService, caseAccessService);

        // when account id is not found should return false without calling user idam or case access service
        stubAccountIdLookup(null, HttpStatus.NOT_FOUND);
        assertThat(userService.hasAccessToCase(checkAccessWithCaseId, USER_EMAIL)).isFalse();
        verifyNoInteractions(userIdamService, caseAccessService);

        // when user details are not found should return false without calling case access service
        stubAccountIdLookup(USER_ID, HttpStatus.OK);
        when(userIdamService.getUserDetailsById(ADMIN_USER_TOKEN, USER_ID)).thenReturn(null);
        assertThat(userService.hasAccessToCase(checkAccessWithCaseId, USER_EMAIL)).isFalse();
        verifyNoInteractions(caseAccessService);

        // when user does not have a recognised caseworker role should return false without calling case access service
        UserDetails userDetails = new UserDetails();
        userDetails.setRoles(List.of("citizen"));
        when(userIdamService.getUserDetailsById(ADMIN_USER_TOKEN, USER_ID)).thenReturn(userDetails);
        assertThat(userService.hasAccessToCase(checkAccessWithCaseId, USER_EMAIL)).isFalse();
        verifyNoInteractions(caseAccessService);

        // when case assignments list is empty should return false
        userDetails.setRoles(List.of("caseworker"));
        when(caseAccessService.getCaseUserAssignmentsById(CASE_ID)).thenReturn(List.of());
        assertThat(userService.hasAccessToCase(checkAccessWithCaseId, USER_EMAIL)).isFalse();

        // when user is not in case assignments should return false
        when(caseAccessService.getCaseUserAssignmentsById(CASE_ID))
                .thenReturn(List.of(CaseUserAssignment.builder().userId(OTHER_USER_ID).build()));
        assertThat(userService.hasAccessToCase(checkAccessWithCaseId, USER_EMAIL)).isFalse();

        // when user is assigned to case using caseId key without expectedRole should return true
        when(caseAccessService.getCaseUserAssignmentsById(CASE_ID))
                .thenReturn(List.of(CaseUserAssignment.builder().userId(USER_ID).build()));
        assertThat(userService.hasAccessToCase(checkAccessWithCaseId, USER_EMAIL)).isTrue();

        // when user is assigned to case using ccdId fallback with case-insensitive user id match should return true
        when(caseAccessService.getCaseUserAssignmentsById(CASE_ID))
                .thenReturn(List.of(CaseUserAssignment.builder()
                        .userId(USER_ID.toUpperCase(Locale.ROOT))
                        .build()));
        assertThat(userService.hasAccessToCase(
                Map.of(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES, PERSONALISATION_KEY_CCD_ID, CASE_ID), USER_EMAIL))
                .isTrue();

        // when expectedRole is specified and user's assignment does not match any role should return false
        Map<String, Object> checkAccessWithExpectedRole = Map.of(
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_EXPECTED_ROLE, "SOLICITOR,DEFENDANT"
        );
        when(caseAccessService.getCaseUserAssignmentsById(CASE_ID))
                .thenReturn(List.of(CaseUserAssignment.builder()
                        .userId(USER_ID)
                        .caseRole("[CREATOR]")
                        .build()));
        assertThat(userService.hasAccessToCase(checkAccessWithExpectedRole, USER_EMAIL)).isFalse();

        // when expectedRole is specified as comma-separated roles and user's assignment matches one should return true
        when(caseAccessService.getCaseUserAssignmentsById(CASE_ID))
                .thenReturn(List.of(CaseUserAssignment.builder()
                        .userId(USER_ID)
                        .caseRole("[CLAIMANTSOLICITOR]")
                        .build()));
        assertThat(userService.hasAccessToCase(checkAccessWithExpectedRole, USER_EMAIL)).isTrue();

        // when expectedRole is specified as a list of roles and user's assignment matches one should return true
        Map<String, Object> checkAccessWithExpectedRoleList = Map.of(
                PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, YES,
                PERSONALISATION_KEY_CASE_ID, CASE_ID,
                PERSONALISATION_KEY_EXPECTED_ROLE, List.of("DEFENDANT", "SOLICITOR")
        );
        assertThat(userService.hasAccessToCase(checkAccessWithExpectedRoleList, USER_EMAIL)).isTrue();
    }

    @Test
    void theGetUserDetails() {
        when(adminUserService.getAdminUserToken()).thenReturn(ADMIN_USER_TOKEN);

        // when user idam service returns user details should return those user details
        UserDetails expectedUserDetails = new UserDetails();
        expectedUserDetails.setUid(USER_ID);
        expectedUserDetails.setEmail(USER_EMAIL);
        when(userIdamService.getUserDetailsById(ADMIN_USER_TOKEN, USER_ID)).thenReturn(expectedUserDetails);
        assertThat(userService.getUserDetails(USER_ID)).isEqualTo(expectedUserDetails);

        // when user idam service throws an exception should return null
        when(userIdamService.getUserDetailsById(ADMIN_USER_TOKEN, USER_ID))
                .thenThrow(new RuntimeException("IDAM error"));
        assertThat(userService.getUserDetails(USER_ID)).isNull();
    }

    private void stubAccountIdLookup(String userIdentifier, HttpStatus status) {
        when(adminUserService.getAdminUserToken()).thenReturn(ADMIN_USER_TOKEN);
        when(authTokenGenerator.generate()).thenReturn(AUTHORISATION_TOKEN);
        AccountIdByEmailResponse response = new AccountIdByEmailResponse();
        response.setUserIdentifier(userIdentifier);
        when(organisationClient.getAccountIdByEmail(ADMIN_USER_TOKEN, AUTHORISATION_TOKEN, USER_EMAIL))
                .thenReturn(new ResponseEntity<>(response, status));
    }
}
