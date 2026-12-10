package uk.gov.hmcts.ethos.replacement.docmosis.service.excel;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import uk.gov.hmcts.et.common.model.ccd.types.CasePreAcceptType;
import uk.gov.hmcts.et.common.model.multiples.MultipleDetails;
import uk.gov.hmcts.ethos.replacement.docmosis.helpers.MultipleUtil;
import uk.gov.hmcts.ethos.replacement.docmosis.service.multiples.MultipleVettingCaseRepository;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_BULK_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ENGLANDWALES_CASE_TYPE_ID;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.ET1_ONLINE_CASE_SOURCE;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.MANUALLY_CREATED_POSITION;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.NO;
import static uk.gov.hmcts.ecm.common.model.helper.Constants.YES;

@MockitoSettings(strictness = Strictness.LENIENT)
@ExtendWith(MockitoExtension.class)
class MultiplePreAcceptServiceTest {

    private static final List<String> ELIGIBLE_REFS = List.of("6000082/2026", "6000083/2026");

    @Mock
    private MultipleHelperService multipleHelperService;
    @Mock
    private MultipleVettingCaseRepository multipleVettingCaseRepository;
    @InjectMocks
    private MultiplePreAcceptService multiplePreAcceptService;

    private MultipleDetails multipleDetails;
    private String userToken;
    private List<String> errors;

    @BeforeEach
    public void setUp() {
        multipleDetails = new MultipleDetails();
        multipleDetails.setCaseTypeId(ENGLANDWALES_BULK_CASE_TYPE_ID);
        multipleDetails.setCaseData(MultipleUtil.getMultipleData());
        multipleDetails.getCaseData().setMultipleReference("6000005");
        userToken = "authString";
        errors = new ArrayList<>();
        CasePreAcceptType casePreAcceptType = new CasePreAcceptType();
        casePreAcceptType.setCaseAccepted(YES);
        casePreAcceptType.setDateAccepted("2021-02-23");
        multipleDetails.getCaseData().setPreAcceptCase(casePreAcceptType);
    }

    @Test
    void bulkPreAcceptLogicETOnline() {
        multipleDetails.getCaseData().setMultipleSource(ET1_ONLINE_CASE_SOURCE);
        when(multipleVettingCaseRepository.findEligibleSingleCaseRefsForPreAccept(
                ENGLANDWALES_CASE_TYPE_ID, "6000005", true))
                .thenReturn(ELIGIBLE_REFS);

        multiplePreAcceptService.bulkPreAcceptLogic(userToken, multipleDetails, errors);

        verify(multipleHelperService, times(1))
                .sendPreAcceptToSinglesWithConfirmation(userToken, multipleDetails, ELIGIBLE_REFS, errors);
        verifyNoMoreInteractions(multipleHelperService);
        assertEquals(0, errors.size());
    }

    @Test
    void bulkPreAcceptLogicETOnlineWithStalePreAcceptDoneFlagStillAcceptsEligibleCases() {
        multipleDetails.getCaseData().setMultipleSource(ET1_ONLINE_CASE_SOURCE);
        multipleDetails.getCaseData().setPreAcceptDone(YES);
        when(multipleVettingCaseRepository.findEligibleSingleCaseRefsForPreAccept(
                ENGLANDWALES_CASE_TYPE_ID, "6000005", true))
                .thenReturn(ELIGIBLE_REFS);

        multiplePreAcceptService.bulkPreAcceptLogic(userToken, multipleDetails, errors);

        verify(multipleHelperService, times(1))
                .sendPreAcceptToSinglesWithConfirmation(userToken, multipleDetails, ELIGIBLE_REFS, errors);
        assertEquals(0, errors.size());
    }

    @Test
    void bulkPreAcceptLogicETOnlineNoEligibleCasesReturnsError() {
        multipleDetails.getCaseData().setMultipleSource(ET1_ONLINE_CASE_SOURCE);
        when(multipleVettingCaseRepository.findEligibleSingleCaseRefsForPreAccept(
                ENGLANDWALES_CASE_TYPE_ID, "6000005", true))
                .thenReturn(List.of());
        when(multipleVettingCaseRepository.hasSubmittedSingleCases(ENGLANDWALES_CASE_TYPE_ID, "6000005"))
                .thenReturn(false);

        multiplePreAcceptService.bulkPreAcceptLogic(userToken, multipleDetails, errors);

        verifyNoMoreInteractions(multipleHelperService);
        assertEquals(1, errors.size());
        assertEquals(MultiplePreAcceptService.ALL_CASES_ACCEPTED_OR_CLOSED_ERROR, errors.getFirst());
    }

    @Test
    void bulkPreAcceptLogicETOnlineSubmittedNotYetVettedReturnsNotVettedError() {
        multipleDetails.getCaseData().setMultipleSource(ET1_ONLINE_CASE_SOURCE);
        when(multipleVettingCaseRepository.findEligibleSingleCaseRefsForPreAccept(
                ENGLANDWALES_CASE_TYPE_ID, "6000005", true))
                .thenReturn(List.of());
        when(multipleVettingCaseRepository.hasSubmittedSingleCases(ENGLANDWALES_CASE_TYPE_ID, "6000005"))
                .thenReturn(true);

        multiplePreAcceptService.bulkPreAcceptLogic(userToken, multipleDetails, errors);

        verifyNoMoreInteractions(multipleHelperService);
        assertEquals(1, errors.size());
        assertEquals(MultiplePreAcceptService.CASES_NOT_VETTED_ERROR, errors.getFirst());
    }

    @Test
    void bulkPreAcceptLogicAllAccepted() {
        multipleDetails.getCaseData().setMultipleSource(MANUALLY_CREATED_POSITION);
        multiplePreAcceptService.bulkPreAcceptLogic(userToken, multipleDetails, errors);
        verifyNoMoreInteractions(multipleHelperService);
        assertEquals(1, errors.size());
    }

    @Test
    void bulkPreAcceptLogicRejected() {
        multipleDetails.getCaseData().getPreAcceptCase().setCaseAccepted(NO);
        multipleDetails.getCaseData().setMultipleSource(ET1_ONLINE_CASE_SOURCE);
        when(multipleVettingCaseRepository.findEligibleSingleCaseRefsForPreAccept(
                ENGLANDWALES_CASE_TYPE_ID, "6000005", false))
                .thenReturn(ELIGIBLE_REFS);

        multiplePreAcceptService.bulkPreAcceptLogic(userToken, multipleDetails, errors);

        verify(multipleHelperService, times(1))
                .sendRejectToSinglesWithConfirmation(userToken, multipleDetails, ELIGIBLE_REFS, errors);
        verifyNoMoreInteractions(multipleHelperService);
        assertEquals(0, errors.size());
    }
}