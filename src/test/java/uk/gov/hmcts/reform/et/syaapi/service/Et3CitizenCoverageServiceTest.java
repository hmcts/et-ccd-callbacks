package uk.gov.hmcts.reform.et.syaapi.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageService;
import uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage.Et3CoverageView;
import uk.gov.hmcts.reform.authorisation.generators.AuthTokenGenerator;
import uk.gov.hmcts.reform.ccd.client.CoreCaseDataApi;
import uk.gov.hmcts.reform.ccd.client.model.CaseDetails;
import uk.gov.hmcts.reform.et.syaapi.model.Et3CoverageCitizenRequest;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class Et3CitizenCoverageServiceTest {

    private static final String TOKEN = "Bearer citizen";
    private static final String CASE_ID = "1795442088890216";

    @Mock
    private CoreCaseDataApi ccdApi;
    @Mock
    private AuthTokenGenerator authTokenGenerator;
    @Mock
    private Et3CoverageService et3CoverageService;

    private Et3CitizenCoverageService service;

    @BeforeEach
    void setUp() {
        service = new Et3CitizenCoverageService(ccdApi, authTokenGenerator, et3CoverageService, true);
    }

    @Test
    void returnsDisabledWithoutReadingTheCaseWhenTheCheckIsOff() {
        Et3CitizenCoverageService disabled = new Et3CitizenCoverageService(
            ccdApi, authTokenGenerator, et3CoverageService, false);

        Et3CoverageView view = disabled.check(TOKEN, request("Yes", "The respondent denies the claim."));

        assertThat(view.getStatus()).isEqualTo(Et3CoverageView.DISABLED);
        verify(ccdApi, never()).getCase(any(), any(), any());
    }

    @Test
    void returnsEmptyWithoutReadingTheCaseWhenTheRespondentDoesNotContest() {
        Et3CoverageView view = service.check(TOKEN, request("No", "The respondent denies the claim."));

        assertThat(view.getStatus()).isEqualTo(Et3CoverageView.EMPTY);
        verify(ccdApi, never()).getCase(any(), any(), any());
    }

    @Test
    void checksTheTypedTextAgainstTheStoredEt1() {
        when(authTokenGenerator.generate()).thenReturn("s2s");
        when(ccdApi.getCase(TOKEN, "s2s", CASE_ID)).thenReturn(storedCase());
        when(et3CoverageService.view(any(), eq(CASE_ID)))
            .thenReturn(Et3CoverageView.statusOnly(Et3CoverageView.SHOWN));

        Et3CoverageView view = service.check(TOKEN, request("Yes", " The respondent denies the holiday pay claim. "));

        ArgumentCaptor<CaseData> caseData = ArgumentCaptor.forClass(CaseData.class);
        verify(et3CoverageService).view(caseData.capture(), eq(CASE_ID));
        assertThat(view.getStatus()).isEqualTo(Et3CoverageView.SHOWN);
        assertThat(caseData.getValue().getEt3ResponseContestClaimDetails())
            .isEqualTo("The respondent denies the holiday pay claim.");
        assertThat(caseData.getValue().getRespondentCollection().get(0).getValue()
            .getEt3ResponseContestClaimDetails()).isNull();
    }

    @Test
    void returnsUnavailableWhenTheCaseCannotBeRead() {
        when(authTokenGenerator.generate()).thenReturn("s2s");
        when(ccdApi.getCase(TOKEN, "s2s", CASE_ID)).thenThrow(new IllegalStateException("ccd"));

        Et3CoverageView view = service.check(TOKEN, request("Yes", "The respondent denies the claim."));

        assertThat(view.getStatus()).isEqualTo(Et3CoverageView.UNAVAILABLE);
        verify(et3CoverageService, never()).view(any(), any());
    }

    private static Et3CoverageCitizenRequest request(String contest, String details) {
        Et3CoverageCitizenRequest request = new Et3CoverageCitizenRequest();
        request.setCaseId(CASE_ID);
        request.setEt3ResponseRespondentContestClaim(contest);
        request.setEt3ResponseContestClaimDetails(details);
        return request;
    }

    private static CaseDetails storedCase() {
        Map<String, Object> respondent = new HashMap<>();
        respondent.put("et3ResponseContestClaimDetails", "Another respondent already answered.");
        Map<String, Object> item = new HashMap<>();
        item.put("value", respondent);
        Map<String, Object> data = new HashMap<>();
        data.put("respondentCollection", List.of(item));
        data.put("et3ResponseContestClaimDetails", "A draft left on the case.");
        return CaseDetails.builder().id(1L).data(data).build();
    }
}
