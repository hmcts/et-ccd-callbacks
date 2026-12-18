package uk.gov.hmcts.ethos.replacement.docmosis.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.ObjectUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import uk.gov.hmcts.ecm.common.idam.models.UserDetails;
import uk.gov.hmcts.et.common.model.ccd.CaseUserAssignment;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.AccountIdByEmailResponse;
import uk.gov.hmcts.ethos.replacement.docmosis.exceptions.GenericServiceException;
import uk.gov.hmcts.ethos.replacement.docmosis.rdprofessional.OrganisationClient;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.NotificationUtils;
import uk.gov.hmcts.ethos.replacement.docmosis.utils.UserUtils;
import uk.gov.hmcts.reform.authorisation.generators.AuthTokenGenerator;

import java.util.List;
import java.util.Map;

import static uk.gov.hmcts.ethos.replacement.docmosis.constants.ET3ResponseConstants.ERROR_USER_ID_NOT_FOUND;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.ET3ResponseConstants.ERROR_USER_NOT_FOUND;

@Service("userService")
@Slf4j
@RequiredArgsConstructor
public class UserService {

    private final AdminUserService adminUserService;
    private final AuthTokenGenerator authTokenGenerator;
    private final UserIdamService userIdamService;
    private final OrganisationClient organisationClient;
    private final CaseAccessService caseAccessService;

    private static final String CLASS_NAME = UserService.class.getName();

    public UserDetails getValidatedUserDetails(String userToken, String submissionReference)
            throws GenericServiceException {
        final String methodName = "getUserDetails";
        UserDetails userDetails = userIdamService.getUserDetails(userToken);
        if (ObjectUtils.isEmpty(userDetails)) {
            throw new GenericServiceException(ERROR_USER_NOT_FOUND,
                    new Exception(ERROR_USER_NOT_FOUND),
                    ERROR_USER_NOT_FOUND,
                    submissionReference,
                    CLASS_NAME,
                    methodName);
        }
        if (StringUtils.isBlank(userDetails.getUid())) {
            throw new GenericServiceException(ERROR_USER_ID_NOT_FOUND,
                    new Exception(ERROR_USER_ID_NOT_FOUND),
                    ERROR_USER_ID_NOT_FOUND,
                    submissionReference,
                    CLASS_NAME,
                    methodName);
        }
        return userDetails;
    }

    /**
     * Retrieves the user account identifier associated with the given email address.
     *
     * <p>If {@code email} is {@code null} or blank, an empty string is returned immediately
     * without calling the organisation service. Otherwise, the RD Professional organisation
     * client is queried using an admin user token and a generated service authorisation token,
     * and the user identifier is extracted via {@link UserUtils#extractUserIdentifier(ResponseEntity)}.
     *
     * @param email the email address of the user whose account identifier is to be retrieved
     * @return the user account identifier if a 2xx response containing a non-blank
     *     {@code userIdentifier} is returned, or an empty string otherwise
     */
    public String getAccountIdByEmail(String email) {
        if (StringUtils.isBlank(email)) {
            return StringUtils.EMPTY;
        }
        ResponseEntity<AccountIdByEmailResponse> accountIdByEmailResponseEntity;
        try {
            accountIdByEmailResponseEntity = organisationClient.getAccountIdByEmail(
                    adminUserService.getAdminUserToken(), authTokenGenerator.generate(), email);
        } catch (Exception e) {
            log.error("Error retrieving account ID by email: {}", email, e);
            return StringUtils.EMPTY;
        }
        return UserUtils.extractUserIdentifier(accountIdByEmailResponseEntity);
    }

    /**
     * Checks whether the user identified by the given email address has an assignment on the case
     * referenced in the notification personalisation map.
     *
     * <p>Extracts the CCD case identifier via {@link NotificationUtils#getCaseIdFromPersonalisation(Map)}.
     * If no case identifier is present, access is allowed and {@code true} is returned without
     * querying downstream services. Otherwise, resolves the user's IDAM identifier via
     * {@link #getAccountIdByEmail(String)}; if unavailable, {@code false} is returned immediately
     * without querying case assignments. Finally, fetches the case's user assignments via
     * {@link CaseAccessService#getCaseUserAssignmentsById(String)} and checks for a matching
     * assignment via {@link UserUtils#hasCaseAssignment(List, String)}.</p>
     *
     * @param personalisation the notification personalisation map containing {@code caseId} or {@code ccdId}
     * @param emailAddress the email address of the user whose case access is being checked
     * @return {@code true} if no case identifier is present or the user has a case assignment for
     *     the resolved case; {@code false} otherwise
     */
    public boolean hasAccessToCase(Map<String, ?> personalisation, String emailAddress) {
        String caseId = NotificationUtils.getCaseIdFromPersonalisation(personalisation);
        if (StringUtils.isBlank(caseId)) {
            return true;
        }
        String idamId = getAccountIdByEmail(emailAddress);
        if (StringUtils.isBlank(idamId)) {
            return false;
        }
        UserDetails userDetails = getUserDetails(idamId);
        if (!UserUtils.checkUserRoles(userDetails)) {
            return false;
        }
        List<CaseUserAssignment> caseAssignments = caseAccessService.getCaseUserAssignmentsById(caseId);
        return UserUtils.hasCaseAssignment(caseAssignments, idamId);
    }

    /**
     * Retrieves the IDAM user details for the given user identifier.
     *
     * <p>Obtains an admin user authorisation token via {@link AdminUserService#getAdminUserToken()}
     * and queries IDAM via {@link UserIdamService#getUserDetailsById(String, String)}.</p>
     *
     * @param userId the IDAM user identifier whose details are to be retrieved
     * @return the {@link UserDetails} returned by IDAM for the specified user
     */
    public UserDetails getUserDetails(String userId) {
        try {
            return userIdamService.getUserDetailsById(adminUserService.getAdminUserToken(), userId);
        } catch (Exception ex) {
            log.warn("Failed to retrieve user details for user ID: {}", userId, ex);
        }
        return null;
    }
}
