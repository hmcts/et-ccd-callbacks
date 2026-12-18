package uk.gov.hmcts.reform.et.syaapi.controllers;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageView;
import uk.gov.hmcts.reform.et.syaapi.model.Et3CoverageCitizenRequest;
import uk.gov.hmcts.reform.et.syaapi.service.Et3CitizenCoverageService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class Et3CitizenCoverageControllerTest {

    @Mock
    private Et3CitizenCoverageService et3CitizenCoverageService;

    @InjectMocks
    private Et3CitizenCoverageController controller;

    @Test
    void returnsTheReadOnlyView() {
        Et3CoverageCitizenRequest request = new Et3CoverageCitizenRequest();
        Et3CoverageView view = Et3CoverageView.statusOnly(Et3CoverageView.SHOWN);
        when(et3CitizenCoverageService.check("Bearer citizen", request)).thenReturn(view);

        ResponseEntity<Et3CoverageView> response = controller.coverage("Bearer citizen", request);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).isSameAs(view);
    }
}
