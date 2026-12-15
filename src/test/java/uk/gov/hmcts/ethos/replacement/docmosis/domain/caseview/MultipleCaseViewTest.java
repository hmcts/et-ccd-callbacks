package uk.gov.hmcts.ethos.replacement.docmosis.domain.caseview;

import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.ethos.replacement.docmosis.service.FeatureToggleService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.caseview.MultipleCasesRenderer;
import uk.gov.hmcts.ethos.replacement.docmosis.service.caseview.MultipleCasesRenderer.RenderedMultipleCases;
import uk.gov.hmcts.ethos.replacement.docmosis.service.multiples.MultipleVettingCaseRepository;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_BULK_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ET1_ONLINE_CASE_SOURCE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SCOTLAND_BULK_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

class MultipleCaseViewTest {

    private static final long CASE_REFERENCE = 1_234_567_890_123_456L;

    @Test
    void returnsConfiguredCaseTypesAndCase() {
        MultipleCasesRenderer multipleCasesRenderer = mock(MultipleCasesRenderer.class);
        MultipleVettingCaseRepository vettingCaseRepository = mock(MultipleVettingCaseRepository.class);
        FeatureToggleService featureToggleService = mock(FeatureToggleService.class);
        when(featureToggleService.isMultiplesEnabled()).thenReturn(true);
        when(multipleCasesRenderer.renderWithStatus(CASE_REFERENCE, null))
                .thenReturn(new RenderedMultipleCases("Rendered cases", false, false));
        when(vettingCaseRepository.findLeadCaseDataByMultipleCaseRef(CASE_REFERENCE, null, null))
                .thenReturn(Optional.empty());

        MultipleCaseView caseView = new MultipleCaseView(
                multipleCasesRenderer, vettingCaseRepository, featureToggleService);
        MultipleData multipleData = new MultipleData();

        assertEquals(Set.of(ENGLANDWALES_BULK_CASE_TYPE_ID, SCOTLAND_BULK_CASE_TYPE_ID), caseView.caseTypeIds());
        assertSame(multipleData, caseView.getCase(new CaseViewRequest<>(CASE_REFERENCE, null), multipleData));
        assertEquals("Rendered cases", multipleData.getMultipleCasesMarkdown());
        assertEquals(NO, multipleData.getPreAcceptEnabled());
        verify(multipleCasesRenderer).renderWithStatus(CASE_REFERENCE, null);
    }

    @Test
    void fallsBackToLeadCaseVettingDataWhenShellHasNoVettingDataAndKeepsPreAcceptDisabled() {
        UploadedDocumentType leadDoc = UploadedDocumentType.builder()
                .documentFilename("ET1 Vetting - New Lead.pdf")
                .documentBinaryUrl("http://dm-store/documents/lead/binary")
                .build();
        CaseData leadCaseData = new CaseData();
        leadCaseData.setEt1VettingCompletedBy("Lead Case Vetter");
        leadCaseData.setEt1VettingCanServeClaimYesOrNo(YES);
        leadCaseData.setEt1VettingDocument(leadDoc);

        MultipleCasesRenderer multipleCasesRenderer = mock(MultipleCasesRenderer.class);
        when(multipleCasesRenderer.renderWithStatus(CASE_REFERENCE, "6000001"))
                .thenReturn(new RenderedMultipleCases("Rendered cases", false, true));
        MultipleVettingCaseRepository vettingCaseRepository = mock(MultipleVettingCaseRepository.class);
        when(vettingCaseRepository.findLeadCaseDataByMultipleCaseRef(CASE_REFERENCE, "6000001", "6000002/2026"))
                .thenReturn(Optional.of(leadCaseData));
        FeatureToggleService featureToggleService = mock(FeatureToggleService.class);
        when(featureToggleService.isMultiplesEnabled()).thenReturn(true);

        MultipleData multipleData = new MultipleData();
        multipleData.setMultipleReference("6000001");
        multipleData.setMultipleSource(ET1_ONLINE_CASE_SOURCE);
        multipleData.setLeadEthosCaseRef("6000002/2026");

        MultipleCaseView caseView = new MultipleCaseView(
                multipleCasesRenderer, vettingCaseRepository, featureToggleService);
        MultipleData result = caseView.getCase(new CaseViewRequest<>(CASE_REFERENCE, null), multipleData);

        assertEquals("Lead Case Vetter", result.getEt1VettingCompletedBy());
        assertEquals(YES, result.getEt1VettingCanServeClaimYesOrNo());
        assertEquals(leadDoc, result.getEt1VettingDocument());
        assertEquals(NO, result.getPreAcceptEnabled());
    }

    @Test
    void enablesPreAcceptWhenShellAndAllChildrenAreVettedAndNotDraining() {
        MultipleCasesRenderer multipleCasesRenderer = mock(MultipleCasesRenderer.class);
        when(multipleCasesRenderer.renderWithStatus(CASE_REFERENCE, "6000001"))
                .thenReturn(new RenderedMultipleCases("Rendered cases", false, true));

        UploadedDocumentType shellDoc = UploadedDocumentType.builder()
                .documentFilename("ET1 Vetting - 6000001.pdf")
                .documentBinaryUrl("http://dm-store/documents/shell/binary")
                .build();
        MultipleData multipleData = new MultipleData();
        multipleData.setMultipleReference("6000001");
        multipleData.setMultipleSource(ET1_ONLINE_CASE_SOURCE);
        multipleData.setEt1VettingCompletedBy("Shell Vetter");
        multipleData.setEt1VettingDocument(shellDoc);

        MultipleVettingCaseRepository vettingCaseRepository = mock(MultipleVettingCaseRepository.class);
        when(vettingCaseRepository.isVettingInProgress("6000001")).thenReturn(false);
        FeatureToggleService featureToggleService = mock(FeatureToggleService.class);
        when(featureToggleService.isMultiplesEnabled()).thenReturn(true);

        MultipleCaseView caseView = new MultipleCaseView(
                multipleCasesRenderer, vettingCaseRepository, featureToggleService);
        MultipleData result = caseView.getCase(new CaseViewRequest<>(CASE_REFERENCE, null), multipleData);

        assertEquals("Shell Vetter", result.getEt1VettingCompletedBy());
        assertEquals(shellDoc, result.getEt1VettingDocument());
        assertEquals(YES, result.getPreAcceptEnabled());
        verify(vettingCaseRepository).isVettingInProgress("6000001");
    }

    @Test
    void disablesPreAcceptWhenSubmittedChildRemainsOrVettingInProgress() {
        MultipleData withSubmitted = new MultipleData();
        withSubmitted.setMultipleReference("6000001");
        withSubmitted.setMultipleSource(ET1_ONLINE_CASE_SOURCE);
        withSubmitted.setEt1VettingCompletedBy("Shell Vetter");

        MultipleCasesRenderer multipleCasesRenderer = mock(MultipleCasesRenderer.class);
        when(multipleCasesRenderer.renderWithStatus(CASE_REFERENCE, "6000001"))
                .thenReturn(new RenderedMultipleCases("Rendered cases", true, true));
        MultipleVettingCaseRepository vettingCaseRepository = mock(MultipleVettingCaseRepository.class);
        FeatureToggleService featureToggleService = mock(FeatureToggleService.class);
        when(featureToggleService.isMultiplesEnabled()).thenReturn(true);

        MultipleCaseView caseView = new MultipleCaseView(
                multipleCasesRenderer, vettingCaseRepository, featureToggleService);
        assertEquals(NO, caseView.getCase(new CaseViewRequest<>(CASE_REFERENCE, null), withSubmitted)
                .getPreAcceptEnabled());
        verifyNoInteractions(vettingCaseRepository);

        MultipleData whileDraining = new MultipleData();
        whileDraining.setMultipleReference("6000002");
        whileDraining.setMultipleSource(ET1_ONLINE_CASE_SOURCE);
        whileDraining.setEt1VettingCompletedBy("Shell Vetter");
        when(multipleCasesRenderer.renderWithStatus(CASE_REFERENCE, "6000002"))
                .thenReturn(new RenderedMultipleCases("Rendered cases", false, true));
        when(vettingCaseRepository.isVettingInProgress("6000002")).thenReturn(true);

        assertEquals(NO, caseView.getCase(new CaseViewRequest<>(CASE_REFERENCE, null), whileDraining)
                .getPreAcceptEnabled());
    }

    @Test
    void enablesPreAcceptWhenMultiplesToggleIsDisabledForProdSafety() {
        MultipleCasesRenderer multipleCasesRenderer = mock(MultipleCasesRenderer.class);
        MultipleVettingCaseRepository vettingCaseRepository = mock(MultipleVettingCaseRepository.class);
        FeatureToggleService featureToggleService = mock(FeatureToggleService.class);
        when(featureToggleService.isMultiplesEnabled()).thenReturn(false);
        when(multipleCasesRenderer.renderWithStatus(CASE_REFERENCE, "6000001"))
                .thenReturn(new RenderedMultipleCases("Rendered cases", true, false));
        when(vettingCaseRepository.findLeadCaseDataByMultipleCaseRef(CASE_REFERENCE, "6000001", null))
                .thenReturn(Optional.empty());

        MultipleData multipleData = new MultipleData();
        multipleData.setMultipleReference("6000001");
        multipleData.setMultipleSource(ET1_ONLINE_CASE_SOURCE);

        MultipleCaseView caseView = new MultipleCaseView(
                multipleCasesRenderer, vettingCaseRepository, featureToggleService);
        assertEquals(YES, caseView.getCase(new CaseViewRequest<>(CASE_REFERENCE, null), multipleData)
                .getPreAcceptEnabled());
    }
}
