package uk.gov.hmcts.ethos.replacement.docmosis.controllers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import uk.gov.hmcts.et.common.model.ccd.CCDCallbackResponse;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageService;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class Et3CoverageControllerTest {

    @Mock
    private Et3CoverageService et3CoverageService;

    @InjectMocks
    private Et3CoverageController controller;

    @Test
    void returnsCoverageWarningsForTheOpenCase() {
        CaseData caseData = new CaseData();
        CaseDetails caseDetails = new CaseDetails();
        caseDetails.setCaseData(caseData);
        caseDetails.setCaseId("1756969501994958");
        CCDRequest request = new CCDRequest();
        request.setCaseDetails(caseDetails);
        when(et3CoverageService.check(caseData, "1756969501994958", "Bearer token"))
                .thenReturn(List.of("Missing: I am owed holiday pay."));

        ResponseEntity<CCDCallbackResponse> response = controller.aboutToSubmit(request, "Bearer token");

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getWarnings()).containsExactly("Missing: I am owed holiday pay.");
        assertThat(response.getBody().getErrors()).isEmpty();
    }

    @Test
    void returnsAnErrorWhenTheCaseDataIsMissing() {
        CCDRequest request = new CCDRequest();

        ResponseEntity<CCDCallbackResponse> response = controller.aboutToSubmit(request, "Bearer token");

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().getErrors()).containsExactly("The case data is missing.");
        verify(et3CoverageService, never()).check(any(), any(), any());
    }
}
