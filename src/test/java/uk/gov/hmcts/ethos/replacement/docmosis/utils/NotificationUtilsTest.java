package uk.gov.hmcts.ethos.replacement.docmosis.utils;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.items.RepresentedTypeRItem;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.Organisation;
import uk.gov.hmcts.et.common.model.ccd.types.RepresentedTypeC;
import uk.gov.hmcts.et.common.model.ccd.types.RepresentedTypeR;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.replacement.docmosis.test.utils.LoggerTestUtils;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CASE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_CCD_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_EXPECTED_ROLE;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.PERSONALISATION_KEY_SHOULD_CHECK_ACCESS;

final class NotificationUtilsTest {

    private static final String TEST_CASE_ID = "1234567890123456";
    private static final String ETHOS_CASE_REFERENCE = "6000001/2026";
    private static final String CLAIMANT_NAME = "Claimant Name";
    private static final String RESPONDENT_ID = "Respondent ID";
    private static final String RESPONDENT_NAME = "Respondent Name";
    private static final String RESPONDENT_EMAIL = "respondent@hmcts.org";
    private static final String REPRESENTATIVE_ID = "Representative ID";
    private static final String ORGANISATION_ID = "Organisation ID";

    @BeforeEach
    void setUp() {
        LoggerTestUtils.initializeLogger(NotificationUtils.class);
    }

    @Test
    void theIsCaseDetailsValidForNotification() {
        // when case details is empty should return false
        assertThat(NotificationUtils.isCaseValidForNotification(null)).isFalse();
        // when case details not have case id should return false
        CaseDetails caseDetails = new CaseDetails();
        assertThat(NotificationUtils.isCaseValidForNotification(caseDetails)).isFalse();
        // when case details not have case data should return false
        caseDetails.setCaseId(TEST_CASE_ID);
        assertThat(NotificationUtils.isCaseValidForNotification(caseDetails)).isFalse();
        // when case data not has ethos case reference should return false
        CaseData caseData = new CaseData();
        caseDetails.setCaseData(caseData);
        assertThat(NotificationUtils.isCaseValidForNotification(caseDetails)).isFalse();
        // when case data not has claimant should return false
        caseData.setEthosCaseReference(ETHOS_CASE_REFERENCE);
        assertThat(NotificationUtils.isCaseValidForNotification(caseDetails)).isFalse();
        // when case data not has respondent should return false
        caseData.setClaimant(CLAIMANT_NAME);
        assertThat(NotificationUtils.isCaseValidForNotification(caseDetails)).isFalse();
        // when case data has respondent should return true
        RespondentSumType respondentSumType = new RespondentSumType();
        respondentSumType.setRespondentName(RESPONDENT_NAME);
        respondentSumType.setRespondentEmail(RESPONDENT_EMAIL);
        RespondentSumTypeItem respondent = new RespondentSumTypeItem();
        respondent.setId(RESPONDENT_ID);
        respondent.setValue(respondentSumType);
        caseData.setRespondentCollection(List.of(respondent));
        assertThat(NotificationUtils.isCaseValidForNotification(caseDetails)).isTrue();
    }

    @Test
    void theCanNotifyRespondentRepresentativeOrganisation() {
        // when representative is empty should return false
        assertThat(NotificationUtils.canNotifyRespondentRepresentativeOrganisation(null)).isFalse();
        // when representative does not have id should return false
        RepresentedTypeRItem representative = new RepresentedTypeRItem();
        assertThat(NotificationUtils.canNotifyRespondentRepresentativeOrganisation(representative)).isFalse();
        // when representative does not have value should return false
        representative.setId(REPRESENTATIVE_ID);
        assertThat(NotificationUtils.canNotifyRespondentRepresentativeOrganisation(representative)).isFalse();
        // when representative does not have organisation should return false
        representative.setValue(RepresentedTypeR.builder().build());
        assertThat(NotificationUtils.canNotifyRespondentRepresentativeOrganisation(representative)).isFalse();
        // when representative does not have organisation id should return false
        representative.getValue().setRespondentOrganisation(Organisation.builder().build());
        assertThat(NotificationUtils.canNotifyRespondentRepresentativeOrganisation(representative)).isFalse();
        // when representative is valid should return true
        representative.getValue().getRespondentOrganisation().setOrganisationID(ORGANISATION_ID);
        assertThat(NotificationUtils.canNotifyRespondentRepresentativeOrganisation(representative)).isTrue();
    }

    @Test
    void theFindClaimantRepresentativeOrganisationId() {
        // when claimant representative is empty should return empty string
        assertThat(NotificationUtils.findClaimantRepresentativeOrganisationId(null)).isEmpty();
        // when claimant representative does not have organisation should return empty string
        RepresentedTypeC claimantRepresentative = RepresentedTypeC.builder().build();
        assertThat(NotificationUtils.findClaimantRepresentativeOrganisationId(claimantRepresentative)).isEmpty();
        // when claimant representative does not have organisation id should return empty string
        claimantRepresentative.setMyHmctsOrganisation(Organisation.builder().build());
        assertThat(NotificationUtils.findClaimantRepresentativeOrganisationId(claimantRepresentative)).isEmpty();
        // when claimant representative has organisation id should return organisation id
        claimantRepresentative.getMyHmctsOrganisation().setOrganisationID(ORGANISATION_ID);
        assertThat(NotificationUtils.findClaimantRepresentativeOrganisationId(claimantRepresentative))
                .isEqualTo(ORGANISATION_ID);
    }

    @Test
    void theAddCaseIdToPersonalisation() {
        // when 4-arg overload is called with null/blank access check and empty/blank roles should omit them
        Map<String, Object> withoutAccessMetadata = NotificationUtils.addCaseIdToPersonalisation(
                null, TEST_CASE_ID, "   ", Arrays.asList(null, "", "  "));
        assertThat(withoutAccessMetadata).hasSize(LoggerTestUtils.INTEGER_TWO)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, TEST_CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, TEST_CASE_ID)
                .doesNotContainKeys(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, PERSONALISATION_KEY_EXPECTED_ROLE);

        // when 4-arg overload is called with String map, shouldCheckAccess, and expectedRoles should populate all
        Map<String, String> existingStringMap = Map.of(REPRESENTATIVE_ID, REPRESENTATIVE_ID);
        Map<String, Object> withAccessMetadata = NotificationUtils.addCaseIdToPersonalisation(
                existingStringMap,
                TEST_CASE_ID,
                " Yes ",
                Arrays.asList(null, "  ", "[CLAIMANTSOLICITOR]", " [SOLICITORA] "));
        assertThat(withAccessMetadata)
                .containsEntry(REPRESENTATIVE_ID, REPRESENTATIVE_ID)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, TEST_CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, TEST_CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, "Yes")
                .containsEntry(PERSONALISATION_KEY_EXPECTED_ROLE, List.of("[CLAIMANTSOLICITOR]", "[SOLICITORA]"));
        assertThat(NotificationUtils.getShouldCheckAccessFromPersonalisation(withAccessMetadata)).isEqualTo("Yes");
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(withAccessMetadata))
                .containsExactly("[CLAIMANTSOLICITOR]", "[SOLICITORA]");
    }

    @Test
    void theAddCaseIdToStringPersonalisation() {
        // when personalisation is null and access metadata is blank/empty should only set caseId and ccdId
        Map<String, String> withoutAccessMetadata = NotificationUtils.addCaseIdToStringPersonalisation(
                null, TEST_CASE_ID, "   ", Arrays.asList(null, "", "  "));
        assertThat(withoutAccessMetadata).hasSize(LoggerTestUtils.INTEGER_TWO)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, TEST_CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, TEST_CASE_ID)
                .doesNotContainKeys(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, PERSONALISATION_KEY_EXPECTED_ROLE);

        // when personalisation, shouldCheckAccess, and expectedRoles are provided should store comma-separated roles
        Map<String, String> existing = Map.of(REPRESENTATIVE_ID, REPRESENTATIVE_ID);
        Map<String, String> withAccessMetadata = NotificationUtils.addCaseIdToStringPersonalisation(
                existing,
                TEST_CASE_ID,
                " Yes ",
                Arrays.asList(null, "  ", "CREATOR", " CLAIMANTSOLICITOR "));
        assertThat(withAccessMetadata)
                .containsEntry(REPRESENTATIVE_ID, REPRESENTATIVE_ID)
                .containsEntry(PERSONALISATION_KEY_CASE_ID, TEST_CASE_ID)
                .containsEntry(PERSONALISATION_KEY_CCD_ID, TEST_CASE_ID)
                .containsEntry(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, "Yes")
                .containsEntry(PERSONALISATION_KEY_EXPECTED_ROLE, "CREATOR,CLAIMANTSOLICITOR");
        assertThat(NotificationUtils.getShouldCheckAccessFromPersonalisation(withAccessMetadata)).isEqualTo("Yes");
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(withAccessMetadata))
                .containsExactly("CREATOR", "CLAIMANTSOLICITOR");
    }

    @Test
    void theGetCaseIdFromPersonalisation() {
        assertThat(NotificationUtils.getCaseIdFromPersonalisation(null)).isEmpty();
        assertThat(NotificationUtils.getCaseIdFromPersonalisation(Map.of())).isEmpty();
        assertThat(NotificationUtils.getCaseIdFromPersonalisation(Map.of(REPRESENTATIVE_ID, REPRESENTATIVE_ID)))
                .isEmpty();

        assertThat(NotificationUtils.getCaseIdFromPersonalisation(Map.of(PERSONALISATION_KEY_CASE_ID, TEST_CASE_ID)))
                .isEqualTo(TEST_CASE_ID);
        assertThat(NotificationUtils.getCaseIdFromPersonalisation(Map.of(PERSONALISATION_KEY_CCD_ID, TEST_CASE_ID)))
                .isEqualTo(TEST_CASE_ID);
        assertThat(NotificationUtils.getCaseIdFromPersonalisation(
                Map.of(PERSONALISATION_KEY_CASE_ID, TEST_CASE_ID, PERSONALISATION_KEY_CCD_ID, "9999999999999999")))
                .isEqualTo(TEST_CASE_ID);

        Map<String, Object> blankCaseIdWithCcdId = new HashMap<>();
        blankCaseIdWithCcdId.put(PERSONALISATION_KEY_CASE_ID, "   ");
        blankCaseIdWithCcdId.put(PERSONALISATION_KEY_CCD_ID, TEST_CASE_ID);
        assertThat(NotificationUtils.getCaseIdFromPersonalisation(blankCaseIdWithCcdId)).isEqualTo(TEST_CASE_ID);

        Map<String, Object> nullValues = new HashMap<>();
        nullValues.put(PERSONALISATION_KEY_CASE_ID, null);
        nullValues.put(PERSONALISATION_KEY_CCD_ID, null);
        assertThat(NotificationUtils.getCaseIdFromPersonalisation(nullValues)).isEmpty();
    }

    @Test
    void theGetShouldCheckAccessFromPersonalisation() {
        // when personalisation is null, empty, or does not contain shouldCheckAccess should return empty string
        assertThat(NotificationUtils.getShouldCheckAccessFromPersonalisation(null)).isEmpty();
        assertThat(NotificationUtils.getShouldCheckAccessFromPersonalisation(Map.of())).isEmpty();
        assertThat(NotificationUtils.getShouldCheckAccessFromPersonalisation(
                Map.of(REPRESENTATIVE_ID, REPRESENTATIVE_ID))).isEmpty();

        // when shouldCheckAccess value is null or blank should return empty string
        Map<String, Object> nullValue = new HashMap<>();
        nullValue.put(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, null);
        assertThat(NotificationUtils.getShouldCheckAccessFromPersonalisation(nullValue)).isEmpty();
        assertThat(NotificationUtils.getShouldCheckAccessFromPersonalisation(
                Map.of(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, "   "))).isEmpty();

        // when shouldCheckAccess value is present should return its string value
        assertThat(NotificationUtils.getShouldCheckAccessFromPersonalisation(
                Map.of(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, "Yes"))).isEqualTo("Yes");
        assertThat(NotificationUtils.getShouldCheckAccessFromPersonalisation(
                Map.of(PERSONALISATION_KEY_SHOULD_CHECK_ACCESS, "No"))).isEqualTo("No");
    }

    @Test
    void theGetExpectedRolesFromPersonalisation() {
        // when personalisation is null, empty, or does not contain expectedRole should return empty list
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(null)).isEmpty();
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(Map.of())).isEmpty();
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(
                Map.of(REPRESENTATIVE_ID, REPRESENTATIVE_ID))).isEmpty();

        // when expectedRole value is null, blank, or only commas/blank collection entries should return empty list
        Map<String, Object> nullValue = new HashMap<>();
        nullValue.put(PERSONALISATION_KEY_EXPECTED_ROLE, null);
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(nullValue)).isEmpty();
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(
                Map.of(PERSONALISATION_KEY_EXPECTED_ROLE, "   "))).isEmpty();
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(
                Map.of(PERSONALISATION_KEY_EXPECTED_ROLE, " , , "))).isEmpty();
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(
                Map.of(PERSONALISATION_KEY_EXPECTED_ROLE, List.of()))).isEmpty();
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(
                Map.of(PERSONALISATION_KEY_EXPECTED_ROLE, Arrays.asList(null, "", "   ")))).isEmpty();

        // when expectedRole is a single or comma-separated string should return trimmed non-blank roles
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(
                Map.of(PERSONALISATION_KEY_EXPECTED_ROLE, "[CLAIMANTSOLICITOR]")))
                .containsExactly("[CLAIMANTSOLICITOR]");
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(
                Map.of(PERSONALISATION_KEY_EXPECTED_ROLE, " [CLAIMANTSOLICITOR] , , [SOLICITORA] ")))
                .containsExactly("[CLAIMANTSOLICITOR]", "[SOLICITORA]");

        // when expectedRole is a collection should return trimmed non-blank roles ignoring null/blank entries
        assertThat(NotificationUtils.getExpectedRolesFromPersonalisation(
                Map.of(PERSONALISATION_KEY_EXPECTED_ROLE,
                        Arrays.asList(null, "  ", "[CLAIMANTSOLICITOR]", " [SOLICITORA] "))))
                .containsExactly("[CLAIMANTSOLICITOR]", "[SOLICITORA]");
    }
}
