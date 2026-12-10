package uk.gov.hmcts.ethos.replacement.docmosis.domain.caseview;

import lombok.RequiredArgsConstructor;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import uk.gov.hmcts.ccd.sdk.CaseView;
import uk.gov.hmcts.ccd.sdk.CaseViewRequest;
import uk.gov.hmcts.et.common.model.generic.BaseCaseData;
import uk.gov.hmcts.et.common.model.multiples.MultipleData;
import uk.gov.hmcts.ethos.replacement.docmosis.domain.caseview.state.MultipleCaseState;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.Et1VettingHelper;
import uk.gov.hmcts.ethos.replacement.docmosis.service.caseview.MultipleCasesRenderer;
import uk.gov.hmcts.ethos.replacement.docmosis.service.multiples.MultipleVettingCaseRepository;

import java.util.Set;

import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_BULK_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.SCOTLAND_BULK_CASE_TYPE_ID;

@Component
@RequiredArgsConstructor
public class MultipleCaseView implements CaseView<MultipleData, MultipleCaseState> {

    private final MultipleCasesRenderer multipleCasesRenderer;
    private final MultipleVettingCaseRepository multipleVettingCaseRepository;

    @Override
    public Set<String> caseTypeIds() {
        return Set.of(ENGLANDWALES_BULK_CASE_TYPE_ID, SCOTLAND_BULK_CASE_TYPE_ID);
    }

    @Override
    public MultipleData getCase(CaseViewRequest<MultipleCaseState> request, MultipleData blobCase) {
        blobCase.setMultipleCasesMarkdown(
            multipleCasesRenderer.render(request.caseRef(), blobCase.getMultipleReference())
        );
        if (!hasVettingData(blobCase)) {
            multipleVettingCaseRepository.findLeadCaseDataByMultipleCaseRef(
                    request.caseRef(), blobCase.getMultipleReference(), blobCase.getLeadEthosCaseRef())
                .filter(this::hasVettingData)
                .ifPresent(leadCaseData -> {
                    Et1VettingHelper.copyVettingFields(leadCaseData, blobCase);
                    blobCase.setEt1VettingDocument(leadCaseData.getEt1VettingDocument());
                });
        }
        return blobCase;
    }

    private boolean hasVettingData(BaseCaseData vettingData) {
        return StringUtils.isNotBlank(vettingData.getEt1VettingCompletedBy())
            || vettingData.getEt1VettingDocument() != null;
    }
}
