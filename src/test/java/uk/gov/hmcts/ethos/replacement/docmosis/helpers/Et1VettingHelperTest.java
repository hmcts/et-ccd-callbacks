package uk.gov.hmcts.ethos.replacement.docmosis.helpers;

import org.junit.jupiter.api.Test;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicFixedListType;
import uk.gov.hmcts.et.common.model.bulk.types.DynamicValueType;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.items.DocumentTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.JurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.items.VettingJurCodesTypeItem;
import uk.gov.hmcts.et.common.model.ccd.types.JurCodesType;
import uk.gov.hmcts.et.common.model.ccd.types.UploadedDocumentType;
import uk.gov.hmcts.et.common.model.ccd.types.VettingJurisdictionCodesType;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;
import static uk.gov.hmcts.ecm.common.model.helper.DocumentConstants.ET1;
import static uk.gov.hmcts.ecm.common.model.helper.DocumentConstants.STARTING_A_CLAIM;
import static uk.gov.hmcts.ethos.replacement.docmosis.service.EmploymentRightsActService.NOT_APPLICABLE;

class Et1VettingHelperTest {

    @Test
    void applyMultipleVettingToSingleCaseCopiesFieldsMergesJurCodesIdempotentlyAndSetsEra() {
        CaseData target = buildSingleCase(List.of("ADT"));
        MultipleData source = buildShellVetting(YES);

        Et1VettingHelper.applyMultipleVettingToSingleCase(source, target);
        Et1VettingHelper.applyMultipleVettingToSingleCase(source, target);

        assertThat(target.getEt1VettingCompletedBy()).isEqualTo("Case Worker");
        assertThat(target.getEt1DateCompleted()).isEqualTo("08 December 2026");
        assertThat(target.getTrackType()).isEqualTo("Open");
        assertThat(target.getSuggestedHearingVenues().getValue().getCode()).isEqualTo("Manchester");
        assertThat(target.getAdditionalCaseInfoType().getEra()).isEqualTo(YES);
        assertThat(target.getJurCodesCollection()).hasSize(2);
        assertThat(target.getJurCodesCollection().stream()
                .map(item -> item.getValue().getJuridictionCodesList())
                .toList()).containsExactlyInAnyOrder("ADT", "DAG");
    }

    @Test
    void applyMultipleVettingToSingleCaseHandlesNullJurCodesAndAllEraStates() {
        CaseData noEraCase = buildSingleCase(List.of());
        Et1VettingHelper.applyMultipleVettingToSingleCase(buildShellVetting(NO), noEraCase);
        assertThat(noEraCase.getAdditionalCaseInfoType().getEra()).isEqualTo(NO);
        assertThat(noEraCase.getJurCodesCollection()).hasSize(2);

        CaseData notApplicableCase = buildSingleCase(List.of());
        Et1VettingHelper.applyMultipleVettingToSingleCase(buildShellVetting(NOT_APPLICABLE), notApplicableCase);
        assertThat(notApplicableCase.getAdditionalCaseInfoType().getEra()).isEqualTo(NO);

        CaseData nullEraCase = buildSingleCase(List.of());
        Et1VettingHelper.applyMultipleVettingToSingleCase(buildShellVetting(null), nullEraCase);
        assertThat(nullEraCase.getAdditionalCaseInfoType().getEra()).isNull();
    }

    @Test
    void addEt1VettingToDocTabReplacesExistingVettingDocAndKeepsOtherDocs() {
        MultipleData multipleData = new MultipleData();
        DocumentTypeItem et1Doc = DocumentHelper.createDocumentTypeItemFromTopLevel(
                UploadedDocumentType.builder().documentFilename("ET1.pdf").build(), STARTING_A_CLAIM, ET1, null);
        multipleData.setDocumentCollection(new ArrayList<>(List.of(et1Doc)));

        multipleData.setEt1VettingDocument(UploadedDocumentType.builder()
                .documentFilename("ET1 Vetting - first.pdf")
                .documentUrl("http://dm-store/documents/first")
                .build());
        Et1VettingHelper.addEt1VettingToDocTab(multipleData);
        assertThat(multipleData.getDocumentCollection()).hasSize(2);

        multipleData.setEt1VettingDocument(UploadedDocumentType.builder()
                .documentFilename("ET1 Vetting - second.pdf")
                .documentUrl("http://dm-store/documents/second")
                .build());
        Et1VettingHelper.addEt1VettingToDocTab(multipleData);

        assertThat(multipleData.getDocumentCollection()).hasSize(2);
        assertThat(multipleData.getDocumentCollection().stream()
                .map(item -> item.getValue().getUploadedDocument().getDocumentFilename())
                .toList()).containsExactly("ET1.pdf", "ET1 Vetting - second.pdf");
    }

    private CaseData buildSingleCase(List<String> existingCodes) {
        CaseData caseData = new CaseData();
        caseData.setEthosCaseReference("6000001/2026");
        if (!existingCodes.isEmpty()) {
            List<JurCodesTypeItem> items = new ArrayList<>();
            for (String code : existingCodes) {
                JurCodesType jurType = new JurCodesType();
                jurType.setJuridictionCodesList(code);
                JurCodesTypeItem item = new JurCodesTypeItem();
                item.setId("existing-" + code);
                item.setValue(jurType);
                items.add(item);
            }
            caseData.setJurCodesCollection(items);
        }
        return caseData;
    }

    private MultipleData buildShellVetting(String eraAnswer) {
        MultipleData shellData = new MultipleData();
        shellData.setEt1VettingCompletedBy("Case Worker");
        shellData.setEt1DateCompleted("08 December 2026");
        shellData.setTrackType("Open");
        shellData.setEt1HearingVenues(DynamicFixedListType.of(DynamicValueType.create("Manchester", "Manchester")));
        shellData.setEt1VettingEra(eraAnswer);
        shellData.setEt1VettingCanServeClaimYesOrNo(YES);
        shellData.setVettingJurisdictionCodeCollection(List.of(vettingJurItem("ADT"), vettingJurItem("DAG")));
        return shellData;
    }

    private VettingJurCodesTypeItem vettingJurItem(String code) {
        VettingJurisdictionCodesType value = new VettingJurisdictionCodesType();
        value.setEt1VettingJurCodeList(code);
        VettingJurCodesTypeItem item = new VettingJurCodesTypeItem();
        item.setValue(value);
        return item;
    }
}
