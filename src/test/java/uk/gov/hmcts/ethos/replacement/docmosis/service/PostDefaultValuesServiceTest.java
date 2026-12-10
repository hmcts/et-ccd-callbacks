package uk.gov.hmcts.ethos.replacement.docmosis.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import uk.gov.hmcts.ecm.common.model.helper.Constants;
import uk.gov.hmcts.et.common.model.ccd.CCDRequest;
import uk.gov.hmcts.et.common.model.ccd.CaseData;
import uk.gov.hmcts.et.common.model.ccd.CaseDetails;
import uk.gov.hmcts.ethos.replacement.docmosis.service.noc.NocRespondentRepresentativeService;
import uk.gov.hmcts.ethos.utils.CCDRequestBuilder;
import uk.gov.hmcts.ethos.utils.CaseDataBuilder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ethos.replacement.docmosis.constants.SupportTaskConstants.EVENT_SUBMIT_CASE_DRAFT;

@ExtendWith(MockitoExtension.class)
class PostDefaultValuesServiceTest {

    private static final String USER_TOKEN = "Bearer token";

    @Mock
    private EventValidationService eventValidationService;
    @Mock
    private EmploymentRightsActService employmentRightsActService;
    @Mock
    private DefaultValuesReaderService defaultValuesReaderService;
    @Mock
    private CaseManagementForCaseWorkerService caseManagementForCaseWorkerService;
    @Mock
    private SingleReferenceService singleReferenceService;
    @Mock
    private NocRespondentRepresentativeService nocRespondentRepresentativeService;
    @Mock
    private CaseFlagsService caseFlagsService;
    @Mock
    private SupportTaskService supportTaskService;
    @Mock
    private FeatureToggleService featureToggleService;
    @Mock
    private CaseManagementLocationService caseManagementLocationService;
    @Mock
    private Et1SubmissionService et1SubmissionService;

    @InjectMocks
    private PostDefaultValuesService postDefaultValuesService;

    @BeforeEach
    void setUp() {
        lenient().when(eventValidationService.validateReceiptDate(any())).thenReturn(List.of());
        lenient().when(nocRespondentRepresentativeService.prepopulateOrgPolicyAndNoc(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {Constants.NO})
    void applyPostDefaultValuesRunsVexationCheckForUnrepresentedClaimant(String claimantRepresentedQuestion) {
        when(featureToggleService.citizenEt1Generation()).thenReturn(true);
        CCDRequest ccdRequest = buildSubmitCaseDraftRequest(claimantRepresentedQuestion);

        List<String> errors = postDefaultValuesService.applyPostDefaultValues(ccdRequest, USER_TOKEN);

        assertThat(errors).isEmpty();
        verify(et1SubmissionService).createAndUploadEt1Docs(ccdRequest.getCaseDetails(), USER_TOKEN);
        verify(et1SubmissionService).vexationCheck(ccdRequest.getCaseDetails(), USER_TOKEN);
    }

    @Test
    void applyPostDefaultValuesSkipsVexationCheckForNonMyHmctsRepresentative() {
        when(featureToggleService.citizenEt1Generation()).thenReturn(true);
        CCDRequest ccdRequest = buildSubmitCaseDraftRequest(Constants.YES);

        List<String> errors = postDefaultValuesService.applyPostDefaultValues(ccdRequest, USER_TOKEN);

        assertThat(errors).isEmpty();
        verify(et1SubmissionService).createAndUploadEt1Docs(ccdRequest.getCaseDetails(), USER_TOKEN);
        verify(et1SubmissionService, never()).vexationCheck(any(), any());
    }

    @Test
    void applyPostDefaultValuesSkipsEt1SubmissionWhenCitizenEt1GenerationDisabled() {
        when(featureToggleService.citizenEt1Generation()).thenReturn(false);
        CCDRequest ccdRequest = buildSubmitCaseDraftRequest(Constants.NO);

        List<String> errors = postDefaultValuesService.applyPostDefaultValues(ccdRequest, USER_TOKEN);

        assertThat(errors).isEmpty();
        verify(et1SubmissionService, never()).createAndUploadEt1Docs(any(), any());
        verify(et1SubmissionService, never()).vexationCheck(any(), any());
    }

    @Test
    void applyPostDefaultValuesSkipsEt1SubmissionForOtherEvents() {
        when(featureToggleService.citizenEt1Generation()).thenReturn(true);
        CCDRequest ccdRequest = buildSubmitCaseDraftRequest(Constants.NO);
        ccdRequest.setEventId("initiateCase");

        List<String> errors = postDefaultValuesService.applyPostDefaultValues(ccdRequest, USER_TOKEN);

        assertThat(errors).isEmpty();
        verify(et1SubmissionService, never()).createAndUploadEt1Docs(any(), any());
        verify(et1SubmissionService, never()).vexationCheck(any(), any());
    }

    private CCDRequest buildSubmitCaseDraftRequest(String claimantRepresentedQuestion) {
        CaseDetails caseDetails = CaseDataBuilder.builder()
                .withEthosCaseReference("6000001/2026")
                .buildAsCaseDetails(ENGLANDWALES_CASE_TYPE_ID);
        CaseData caseData = caseDetails.getCaseData();
        caseData.setClaimantRepresentedQuestion(claimantRepresentedQuestion);
        CCDRequest ccdRequest = CCDRequestBuilder.builder()
                .withCaseData(caseData)
                .withCaseId("1234567890123456")
                .build();
        ccdRequest.setEventId(EVENT_SUBMIT_CASE_DRAFT);
        return ccdRequest;
    }
}
