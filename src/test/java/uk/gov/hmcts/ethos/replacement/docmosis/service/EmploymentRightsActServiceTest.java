package uk.gov.hmcts.ethos.replacement.docmosis.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.JurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.AdditionalCaseInfoType;
import uk.gov.hmcts.et.common.model.ccd.types.JurCodesType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@ExtendWith(MockitoExtension.class)
class EmploymentRightsActServiceTest {

    private EmploymentRightsActService employmentRightsActService;
    private CaseData caseData;
    @Mock
    private FeatureToggleService featureToggleService;

    @BeforeEach
    void setUp() {
        employmentRightsActService = new EmploymentRightsActService(featureToggleService,
                LocalDate.of(2026, 10, 1));
        caseData = new CaseData();
        lenient().when(featureToggleService.isEraOctober2026Enabled()).thenReturn(true);
        lenient().when(featureToggleService.isEraJanuary2027Enabled()).thenReturn(true);
    }

    @Test
    void setEraFlagByReceiptDate_BeforeOctoberFirst2026_SetsEraToNo() {
        caseData.setReceiptDate("2026-09-30");
        employmentRightsActService.setEraFlagByReceiptDate(caseData);
        assertEquals(NO, caseData.getAdditionalCaseInfoType().getEra());
    }

    @Test
    void setEraFlagByReceiptDate_OnOrAfterOctoberFirst2026_DoesNotSetEraToNo() {
        caseData.setReceiptDate("2026-10-01");
        employmentRightsActService.setEraFlagByReceiptDate(caseData);
        assertNull(caseData.getAdditionalCaseInfoType());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void setEraFlagByReceiptDate_NullOrBlankReceiptDate_DoesNothing(String receiptDate) {
        caseData.setReceiptDate(receiptDate);
        employmentRightsActService.setEraFlagByReceiptDate(caseData);
        assertNull(caseData.getAdditionalCaseInfoType());
    }

    @Test
    void setEraFlagByReceiptDate_NullCaseData_HandlesGracefully() {
        assertDoesNotThrow(() -> employmentRightsActService.setEraFlagByReceiptDate(null));
    }

    @Test
    void setEraFlagByReceiptDate_InvalidReceiptDate_DoesNotSetEra() {
        caseData.setReceiptDate("not-a-date");

        employmentRightsActService.setEraFlagByReceiptDate(caseData);

        assertNull(caseData.getAdditionalCaseInfoType());
    }

    @Test
    void setEraFlagByReceiptDate_ReceiptDateWithWhitespace_SetsEraToNo() {
        caseData.setReceiptDate(" 2026-09-30 ");

        employmentRightsActService.setEraFlagByReceiptDate(caseData);

        assertEquals(NO, caseData.getAdditionalCaseInfoType().getEra());
    }

    @Test
    void setEraFlagByReceiptDate_ExistingAdditionalCaseInfo_SetsEraWithoutReplacingIt() {
        AdditionalCaseInfoType additionalCaseInfo = new AdditionalCaseInfoType();
        caseData.setAdditionalCaseInfoType(additionalCaseInfo);
        caseData.setReceiptDate("2026-09-30");

        employmentRightsActService.setEraFlagByReceiptDate(caseData);

        assertEquals(additionalCaseInfo, caseData.getAdditionalCaseInfoType());
        assertEquals(NO, additionalCaseInfo.getEra());
    }

    @Test
    void setUnfairDismissalEraByReceiptDate_BeforeOctoberFirst2026_SetsIcUnfairDismissalToNotApplicable() {
        caseData.setReceiptDate("2026-09-30");
        employmentRightsActService.setUnfairDismissalEraByReceiptDate(caseData);
        assertEquals("Not applicable", caseData.getEtICUnfairDismissalEra());
    }

    @Test
    void setUnfairDismissalEraByReceiptDate_OnOrAfterOctoberFirst2026_DoesNotSetIcUnfairDismissal() {
        caseData.setReceiptDate("2026-10-01");
        employmentRightsActService.setUnfairDismissalEraByReceiptDate(caseData);
        assertNull(caseData.getEtICUnfairDismissalEra());
    }

    @Test
    void setUnfairDismissalEraByReceiptDate_NullCaseData_HandlesGracefully() {
        assertDoesNotThrow(() -> employmentRightsActService.setUnfairDismissalEraByReceiptDate(null));
    }

    @Test
    void setUnfairDismissalEraByReceiptDate_InvalidReceiptDate_DoesNotSetIcUnfairDismissal() {
        caseData.setReceiptDate("2026/09/30");

        employmentRightsActService.setUnfairDismissalEraByReceiptDate(caseData);

        assertNull(caseData.getEtICUnfairDismissalEra());
    }

    @Test
    void processUnfairDismissalEra_ResponseYes_UdlDoesNotExist_AddsUdlAndSetsEraFlags() {
        caseData.setEtICUnfairDismissalEra(YES);
        employmentRightsActService.processUnfairDismissalEra(ENGLANDWALES_CASE_TYPE_ID, caseData);

        assertEquals(YES, caseData.getAdditionalCaseInfoType().getEra());
        assertEquals(1, caseData.getJurCodesCollection().size());
        assertEquals("UDL", caseData.getJurCodesCollection().getFirst().getValue().getJuridictionCodesList());
    }

    @Test
    void processUnfairDismissalEra_ResponseYes_UdlExists_DoesNotAddDuplicateUdl() {
        caseData.setEtICUnfairDismissalEra("yes");
        JurCodesType jurCodesType = new JurCodesType();
        jurCodesType.setJuridictionCodesList("udl");
        JurCodesTypeItem item = new JurCodesTypeItem();
        item.setValue(jurCodesType);
        caseData.setJurCodesCollection(new ArrayList<>(List.of(item)));

        employmentRightsActService.processUnfairDismissalEra("ET_EnglandWales", caseData);

        assertEquals(1, caseData.getJurCodesCollection().size());
    }

    @Test
    void processUnfairDismissalEra_NullCaseData_HandlesGracefully() {
        assertDoesNotThrow(() -> employmentRightsActService.processUnfairDismissalEra(
                ENGLANDWALES_CASE_TYPE_ID, null));
    }

    @Test
    void processUnfairDismissalEra_ResponseNo_NoChangesMade() {
        caseData.setEtICUnfairDismissalEra(NO);
        employmentRightsActService.processUnfairDismissalEra("ET_EnglandWales", caseData);

        assertNull(caseData.getJurCodesCollection());
    }

    @Test
    void processUnfairDismissalEra_ResponseNotApplicable_NoChangesMade() {
        caseData.setEtICUnfairDismissalEra("Not applicable");
        employmentRightsActService.processUnfairDismissalEra("ET_EnglandWales", caseData);

        assertNull(caseData.getJurCodesCollection());
    }

    @Test
    void setEraFlagByReceiptDate_EraFeatureDisabled_DoesNotSetEraToNo() {
        when(featureToggleService.isEraOctober2026Enabled()).thenReturn(false);
        caseData.setReceiptDate("2026-09-30");

        employmentRightsActService.setEraFlagByReceiptDate(caseData);

        assertEquals(NO, caseData.getAdditionalCaseInfoType().getEra());
    }

    @Test
    void setUnfairDismissalEraByReceiptDate_EraFeatureDisabled_DoesNotSetIcUnfairDismissal() {
        when(featureToggleService.isEraJanuary2027Enabled()).thenReturn(false);
        caseData.setReceiptDate("2026-09-30");

        employmentRightsActService.setUnfairDismissalEraByReceiptDate(caseData);

        assertNull(caseData.getEtICUnfairDismissalEra());
    }

    @Test
    void processUnfairDismissalEra_EraFeatureDisabled_DoesNotSetEraOrUdl() {
        when(featureToggleService.isEraJanuary2027Enabled()).thenReturn(false);
        caseData.setEtICUnfairDismissalEra(YES);

        employmentRightsActService.processUnfairDismissalEra(ENGLANDWALES_CASE_TYPE_ID, caseData);

        assertNull(caseData.getAdditionalCaseInfoType());
        assertNull(caseData.getJurCodesCollection());
    }

    @Test
    void isEraOctober2026_OnOrAfterOctoberFirst2026_ReturnsTrue() {
        caseData.setReceiptDate("2026-10-01");
        assertTrue(employmentRightsActService.isEraOctober2026(caseData));
    }

    @Test
    void isEraOctober2026_BeforeOctoberFirst2026_ReturnsFalse() {
        caseData.setReceiptDate("2026-09-30");
        assertFalse(employmentRightsActService.isEraOctober2026(caseData));
    }

    @Test
    void isEraOctober2026_UsesConfiguredEraStartDate() {
        employmentRightsActService = new EmploymentRightsActService(featureToggleService,
                LocalDate.of(2025, 1, 1));
        caseData.setReceiptDate("2025-01-01");

        assertTrue(employmentRightsActService.isEraOctober2026(caseData));
    }

    @Test
    void isEraOctober2026_FeatureDisabled_ReturnsFalse() {
        when(featureToggleService.isEraOctober2026Enabled()).thenReturn(false);
        caseData.setReceiptDate("2026-10-01");
        assertFalse(employmentRightsActService.isEraOctober2026(caseData));
    }

    @Test
    void isEraOctober2026_NullOrInvalidReceiptDate_ReturnsFalse() {
        caseData.setReceiptDate(null);
        assertFalse(employmentRightsActService.isEraOctober2026(caseData));
    }

    @Test
    void isEraOctober2026_NullCaseData_ReturnsFalse() {
        assertFalse(employmentRightsActService.isEraOctober2026(null));
    }

    @Test
    void isEraOctober2026_InvalidOrBlankReceiptDate_ReturnsFalse() {
        caseData.setReceiptDate("invalid");
        assertFalse(employmentRightsActService.isEraOctober2026(caseData));

        caseData.setReceiptDate("   ");
        assertFalse(employmentRightsActService.isEraOctober2026(caseData));
    }

    @Test
    void isEraOctober2026_ReceiptDateWithWhitespace_ReturnsTrue() {
        caseData.setReceiptDate(" 2026-10-01 ");

        assertTrue(employmentRightsActService.isEraOctober2026(caseData));
    }

    @Test
    void gettersExposeConfiguredEraStartDateAndFeatureFlags() {
        assertEquals(LocalDate.of(2026, 10, 1), employmentRightsActService.getEraStartDate());
        assertTrue(employmentRightsActService.isEraOctober2026Enabled());
        assertTrue(employmentRightsActService.isEraJanuary2027Enabled());

        when(featureToggleService.isEraOctober2026Enabled()).thenReturn(false);
        when(featureToggleService.isEraJanuary2027Enabled()).thenReturn(false);
        assertFalse(employmentRightsActService.isEraOctober2026Enabled());
        assertFalse(employmentRightsActService.isEraJanuary2027Enabled());
    }
}
