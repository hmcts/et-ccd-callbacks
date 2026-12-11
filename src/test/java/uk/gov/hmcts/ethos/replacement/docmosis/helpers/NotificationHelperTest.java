package uk.gov.hmcts.ethos.replacement.docmosis.helpers;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.et.common.model.ccd.items.RespondentSumTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.RespondentSumType;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.NotificationServiceConstants.MIGRATED_FROM_ECM;

class NotificationHelperTest {
    private CaseData caseData;
    private CaseDetails caseDetails;

    @BeforeEach
    void setUp() {
        caseDetails = CaseDataBuilder.builder()
            .withEthosCaseReference("12345/6789")
            .withClaimantType("claimant@unrepresented.com")
            .withRepresentativeClaimantType("Claimant Rep", "claimant@represented.com")
            .withClaimantIndType("Claimant", "LastName", "Mr", "Mr")
            .withClaimant("Claimant LastName")
            .withRespondentWithAddress("Respondent Unrepresented",
                "32 Sweet Street", "14 House", null,
                "Manchester", "M11 4ED", "United Kingdom",
                null, "respondent@unrepresented.com")
            .withRespondentWithAddress("Respondent Represented",
                "32 Sweet Street", "14 House", null,
                "Manchester", "M11 4ED", "United Kingdom",
                null)
            .withRespondentRepresentative("Respondent Represented", "Rep LastName", "res@rep.com")
            .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);

        caseDetails.setCaseId("1234");
        caseData = caseDetails.getCaseData();
        caseData.setClaimant("Claimant LastName");
    }

    @Test
    void getParties_withRepresentedClaimant_shouldReturnClaimantRep() {
        String actual = NotificationHelper.getParties(caseData);

        assertThat(actual).isEqualTo("Claimant Rep, Respondent Unrepresented, Rep LastName");
    }

    @Test
    void getParties_withUnrepresentedClaimant_shouldReturnClaimant() {
        caseData.setRepresentativeClaimantType(null);
        String actual = NotificationHelper.getParties(caseData);

        assertThat(actual).isEqualTo("Claimant LastName, Respondent Unrepresented, Rep LastName");
    }

    @Test
    void buildMapForClaimant_withRepresentedClaimant_shouldReturnClaimantRepDetails() {
        Map<String, String> actual = NotificationHelper.buildMapForClaimantRepresentative(caseData);

        assertThat(actual).containsEntry("emailAddress", "claimant@represented.com")
            .containsEntry("name", "Claimant Rep")
            .containsEntry("caseNumber", "12345/6789");
    }

    @Test
    void buildMapForClaimant_withRepresentedClaimantWithNoEmail_shouldReturnClaimantRepDetails() {
        caseData.getRepresentativeClaimantType().setRepresentativeEmailAddress(null);
        Map<String, String> actual = NotificationHelper.buildMapForClaimantRepresentative(caseData);

        assertThat(actual).containsEntry("emailAddress", "")
            .containsEntry("name", "Claimant Rep")
            .containsEntry("caseNumber", "12345/6789");
    }

    @Test
    void buildMapForClaimant_withUnrepresentedClaimant_shouldReturnClaimantDetails() {
        caseData.setRepresentativeClaimantType(null);
        Map<String, String> actual = NotificationHelper.buildMapForClaimant(caseDetails);

        assertThat(actual).containsEntry("emailAddress", "claimant@unrepresented.com")
            .containsEntry("name", "Claimant LastName")
            .containsEntry("caseNumber", "12345/6789");
    }

    @Test
    void buildMapForRespondent_withUnrepresentedRespondent_shouldReturnNull() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType unrepresentedRespondent = respondents.getFirst().getValue();
        Map<String, String> actual = NotificationHelper.buildMapForRespondent(caseDetails, unrepresentedRespondent);

        assertThat(actual).containsEntry("emailAddress", "")
            .containsEntry("name", "Respondent Unrepresented")
            .containsEntry("caseNumber", "12345/6789");
    }

    @Test
    void buildMapForRespondent_withRespondentRepresentative_shouldReturnRepresentativeDetails() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType representedRespondent = respondents.get(1).getValue();
        Map<String, String> actual = NotificationHelper.buildMapForRespondent(caseDetails, representedRespondent);

        assertThat(actual).containsEntry("emailAddress", "res@rep.com")
            .containsEntry("name", "R LastName")
            .containsEntry("caseNumber", "12345/6789");
    }

    @Test
    void buildMapForRespondent_withRespondentRepresentativeWithNoEmail_shouldReturnRepresentativeDetails() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType representedRespondent = respondents.get(1).getValue();
        caseData.getRepCollection().getFirst().getValue().setRepresentativeEmailAddress(null);
        Map<String, String> actual = NotificationHelper.buildMapForRespondent(caseDetails, representedRespondent);

        assertThat(actual).containsEntry("emailAddress", "")
            .containsEntry("name", "R LastName")
            .containsEntry("caseNumber", "12345/6789");
    }

    @Test
    void buildMapForRespondent_withUnrepresentedRespondentWithNoEmail_shouldReturnRepresentativeDetails() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType unrepresentedRespondent = respondents.getFirst().getValue();
        unrepresentedRespondent.setRespondentEmail(null);
        Map<String, String> actual = NotificationHelper.buildMapForRespondent(caseDetails, unrepresentedRespondent);

        assertThat(actual).containsEntry("emailAddress", "")
            .containsEntry("name", "Respondent Unrepresented")
            .containsEntry("caseNumber", "12345/6789");
    }

    @Test
    void shouldGetRespondentEmailAddressWhenUnrepresented() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType unrepresentedRespondent = respondents.getFirst().getValue();
        String result = NotificationHelper.getEmailAddressForUnrepresentedRespondent(caseData, unrepresentedRespondent);

        assertThat(result).isEqualTo("respondent@unrepresented.com");
    }

    @Test
    void shouldReturnNullWhenRepresented() {
        List<RespondentSumTypeItem> respondents = caseData.getRespondentCollection();
        RespondentSumType representedRespondent = respondents.getFirst().getValue();
        representedRespondent.setRespondentName("Respondent Represented");
        String result = NotificationHelper.getEmailAddressForUnrepresentedRespondent(caseData, representedRespondent);

        assertThat(result).isNull();
    }

    @ParameterizedTest
    @MethodSource("migratedFromEcmArguments")
    void buildMaps_withMigratedFromEcm(String migratedFromEcm, String expectedMigratedFromEcm) {
        caseData.setMigratedFromEcm(migratedFromEcm);
        RespondentSumType unrepresentedRespondent = caseData.getRespondentCollection().getFirst().getValue();

        Map<String, String> claimantMap = NotificationHelper.buildMapForClaimant(caseDetails);
        Map<String, String> respondentMap = NotificationHelper.buildMapForRespondent(caseDetails,
                unrepresentedRespondent);
        Map<String, String> claimantRepMap = NotificationHelper.buildMapForClaimantRepresentative(caseData);

        assertThat(claimantMap).containsEntry(MIGRATED_FROM_ECM, expectedMigratedFromEcm);
        assertThat(respondentMap).containsEntry(MIGRATED_FROM_ECM, expectedMigratedFromEcm);
        assertThat(claimantRepMap).containsEntry(MIGRATED_FROM_ECM, expectedMigratedFromEcm);
    }

    private static Stream<Arguments> migratedFromEcmArguments() {
        return Stream.of(
                Arguments.of(null, ""),
                Arguments.of("   ", ""),
                Arguments.of(YES, YES),
                Arguments.of(NO, NO)
        );
    }

    @Test
    void buildMapForRespondent_withEmptyRepCollectionAndTrailingSpaceRepName() {
        RespondentSumType representedRespondent = caseData.getRespondentCollection().get(1).getValue();
        caseData.getRepCollection().getFirst().getValue().setNameOfRepresentative("Rep ");

        Map<String, String> repNameMap = NotificationHelper.buildMapForRespondent(caseDetails, representedRespondent);
        assertThat(repNameMap).containsEntry("name", "R");

        caseData.setRepCollection(List.of());
        assertThat(NotificationHelper.getRespondentRepresentative(caseData, representedRespondent)).isNull();
    }
}
