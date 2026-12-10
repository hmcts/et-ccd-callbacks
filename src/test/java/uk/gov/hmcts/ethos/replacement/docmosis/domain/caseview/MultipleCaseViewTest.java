package uk.gov.hmcts.ethos.replacement.docmosis.domain.caseview;

import org.junit.jupiter.api.Test;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.ethos.replacement.docmosis.service.caseview.MultipleCasesRenderer;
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
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SCOTLAND_BULK_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

class MultipleCaseViewTest {

    private static final long CASE_REFERENCE = 1_234_567_890_123_456L;

    @Test
    void returnsConfiguredCaseTypesAndCase() {
        MultipleCasesRenderer multipleCasesRenderer = mock(MultipleCasesRenderer.class);
        MultipleVettingCaseRepository vettingCaseRepository = mock(MultipleVettingCaseRepository.class);
        when(multipleCasesRenderer.render(CASE_REFERENCE, null)).thenReturn("Rendered cases");
        when(vettingCaseRepository.findLeadCaseDataByMultipleCaseRef(CASE_REFERENCE, null, null))
                .thenReturn(Optional.empty());

        MultipleCaseView caseView = new MultipleCaseView(multipleCasesRenderer, vettingCaseRepository);
        MultipleData multipleData = new MultipleData();

        assertEquals(Set.of(ENGLANDWALES_BULK_CASE_TYPE_ID, SCOTLAND_BULK_CASE_TYPE_ID), caseView.caseTypeIds());
        assertSame(multipleData, caseView.getCase(new CaseViewRequest<>(CASE_REFERENCE, null), multipleData));
        assertEquals("Rendered cases", multipleData.getMultipleCasesMarkdown());
        verify(multipleCasesRenderer).render(CASE_REFERENCE, null);
    }

    @Test
    void fallsBackToLeadCaseVettingDataWhenShellHasNoVettingData() {
        UploadedDocumentType leadDoc = UploadedDocumentType.builder()
                .documentFilename("ET1 Vetting - New Lead.pdf")
                .documentBinaryUrl("http://dm-store/documents/lead/binary")
                .build();
        CaseData leadCaseData = new CaseData();
        leadCaseData.setEt1VettingCompletedBy("Lead Case Vetter");
        leadCaseData.setEt1VettingCanServeClaimYesOrNo(YES);
        leadCaseData.setEt1VettingDocument(leadDoc);

        MultipleCasesRenderer multipleCasesRenderer = mock(MultipleCasesRenderer.class);
        when(multipleCasesRenderer.render(CASE_REFERENCE, "6000001")).thenReturn("Rendered cases");
        MultipleVettingCaseRepository vettingCaseRepository = mock(MultipleVettingCaseRepository.class);
        when(vettingCaseRepository.findLeadCaseDataByMultipleCaseRef(CASE_REFERENCE, "6000001", "6000002/2026"))
                .thenReturn(Optional.of(leadCaseData));

        MultipleData multipleData = new MultipleData();
        multipleData.setMultipleReference("6000001");
        multipleData.setLeadEthosCaseRef("6000002/2026");

        MultipleCaseView caseView = new MultipleCaseView(multipleCasesRenderer, vettingCaseRepository);
        MultipleData result = caseView.getCase(new CaseViewRequest<>(CASE_REFERENCE, null), multipleData);

        assertEquals("Lead Case Vetter", result.getEt1VettingCompletedBy());
        assertEquals(YES, result.getEt1VettingCanServeClaimYesOrNo());
        assertEquals(leadDoc, result.getEt1VettingDocument());
    }

    @Test
    void preservesShellVettingDataAndShellPdfWithoutQueryingLeadCase() {
        MultipleCasesRenderer multipleCasesRenderer = mock(MultipleCasesRenderer.class);
        when(multipleCasesRenderer.render(CASE_REFERENCE, "6000001")).thenReturn("Rendered cases");

        UploadedDocumentType shellDoc = UploadedDocumentType.builder()
                .documentFilename("ET1 Vetting - 6000001.pdf")
                .documentBinaryUrl("http://dm-store/documents/shell/binary")
                .build();
        MultipleData multipleData = new MultipleData();
        multipleData.setMultipleReference("6000001");
        multipleData.setEt1VettingCompletedBy("Shell Vetter");
        multipleData.setEt1VettingDocument(shellDoc);

        MultipleVettingCaseRepository vettingCaseRepository = mock(MultipleVettingCaseRepository.class);
        MultipleCaseView caseView = new MultipleCaseView(multipleCasesRenderer, vettingCaseRepository);
        MultipleData result = caseView.getCase(new CaseViewRequest<>(CASE_REFERENCE, null), multipleData);

        assertEquals("Shell Vetter", result.getEt1VettingCompletedBy());
        assertEquals(shellDoc, result.getEt1VettingDocument());
        verifyNoInteractions(vettingCaseRepository);
    }
}
